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

bool isVisible(uint3 corners, uint flags) {
    float4 a = positions[corners.x];
    float4 b = positions[corners.y];
    float4 c = positions[corners.z];
    if ((flags & CULL_BACK_FACES) != 0) {
        float facing = determinant(float3x3(a.xyw, b.xyw, c.xyw));
        if (((flags & MIRRORED) != 0 ? -facing : facing) <= 0) {
            return false;
        }
    }
    if (a.w <= 0 || b.w <= 0 || c.w <= 0) {
        return true; // crosses the plane of the camera
    }
    // Pixel centers are at integers here.
    float2 pa = (a.xy / a.w * 0.5 + 0.5) * m_ViewportSize - 0.5;
    float2 pb = (b.xy / b.w * 0.5 + 0.5) * m_ViewportSize - 0.5;
    float2 pc = (c.xy / c.w * 0.5 + 0.5) * m_ViewportSize - 0.5;
    // Rasterizers move vertices by up to half of 1/256 of a pixel.
    float2 low = min(pa, min(pb, pc)) - 1.0 / 256;
    float2 high = max(pa, max(pb, pc)) + 1.0 / 256;
    return all(high >= 0) && all(low <= m_ViewportSize - 1) && all(ceil(low) <= floor(high));
}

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
            keep[i] = isVisible(corners[i], instance.flags);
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
