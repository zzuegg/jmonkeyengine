import Common.ShaderLib.Visibility;
import Common.ShaderLib.World;

// Writes the indices of the triangles that cover a pixel, for one meshlet in
// each work group.

StructuredBuffer<Instance> m_Instances;
StructuredBuffer<VisibleMeshlet> m_VisibleMeshlets;
RWStructuredBuffer<uint> m_Arguments;
RWStructuredBuffer<uint> m_TriangleIndices;

uniform float2 m_ViewportSize;

#ifdef RETEST
static const uint ROUND = DRAW_SIZE;
#else
static const uint ROUND = 0;
#endif

groupshared float4 positions[64];
groupshared uint kept[4];
groupshared uint firstIndex;

[shader("compute")]
[numthreads(64, 1, 1)]
void main(uint3 group : SV_GroupID, uint thread : SV_GroupIndex) {
    uint visible = group.x + group.y * GROUPS_PER_ROW;
#ifdef RETEST
    visible += m_Arguments[COUNT_FIRST_ROUND];
    uint count = m_Arguments[COUNT_VISIBLE];
#else
    uint count = m_Arguments[COUNT_FIRST_ROUND];
#endif
    if (visible >= count) {
        return;
    }
    VisibleMeshlet entry = m_VisibleMeshlets[visible];
    Instance instance = m_Instances[entry.instance];
    Meshlet meshlet = Meshlet(entry.meshlet);

    if (thread < meshlet.vertexCount()) {
        float3 position = loadPosition(instance, meshlet.vertex(thread));
        positions[thread] = mul(g_ViewProjectionMatrix, float4(transformPoint(instance.world, position), 1));
    }
    if (thread < 4) {
        kept[thread] = 0;
    }
    GroupMemoryBarrierWithGroupSync();

    uint triangleCount = meshlet.triangleCount();
    uint3 corners[2];
    bool keep[2];
    [ForceUnroll]
    for (int i = 0; i < 2; i++) {
        uint triangle = thread * 2 + i;
        keep[i] = false;
        if (triangle < triangleCount) {
            corners[i] = meshlet.triangle(triangle);
            keep[i] = isTriangleVisible(positions[corners[i].x], positions[corners[i].y],
                    positions[corners[i].z], instance.flags, m_ViewportSize);
            if (keep[i]) {
                InterlockedOr(kept[triangle >> 5], 1u << (triangle & 31));
            }
        }
    }
    GroupMemoryBarrierWithGroupSync();

    if (thread == 0) {
        uint draw = ((instance.flags & MASKED) != 0 ? ARGS_DRAW_MASKED : ARGS_DRAW) + ROUND;
        uint total = countbits(kept[0]) + countbits(kept[1]) + countbits(kept[2]) + countbits(kept[3]);
        uint first = 0;
        if (total > 0) {
            InterlockedAdd(m_Arguments[draw + DRAW_INDEX_COUNT], total * 3, first);
        }
        firstIndex = m_Arguments[draw + DRAW_FIRST_INDEX] + first;
    }
    GroupMemoryBarrierWithGroupSync();

    [ForceUnroll]
    for (int i = 0; i < 2; i++) {
        if (keep[i]) {
            uint triangle = thread * 2 + i;
            uint word = triangle >> 5;
            uint before = countbits(kept[word] & ((1u << (triangle & 31)) - 1));
            for (uint w = 0; w < word; w++) {
                before += countbits(kept[w]);
            }
            uint address = firstIndex + before * 3;
            uint base = visible << VERTEX_BITS;
            m_TriangleIndices[address] = base | corners[i].x;
            m_TriangleIndices[address + 1] = base | corners[i].y;
            m_TriangleIndices[address + 2] = base | corners[i].z;
        }
    }
}
