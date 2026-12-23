/**
 * Deforms the positions of a mesh like the vertex shader does, so that rays can
 * hit it.
 */

struct BindVertex {
    float3 position;
    /** Two numbers with 16 bits each, see HitSurfaces.packDirection(). */
    uint normal;
    /** Four indices with 16 bits each. */
    uint2 bones;
    /** Four weights with 16 bits each. */
    uint2 weights;
}

struct Bone {
    float4 rows[3];
}

StructuredBuffer<BindVertex> m_BindPose;
StructuredBuffer<Bone> m_Bones;
RWStructuredBuffer<float4> m_Positions;
#ifdef NORMALS
RWStructuredBuffer<uint> m_Normals;
/** Where the normals of this mesh start. */
uniform int m_FirstNormal;

float3 unpackDirection(uint packed) {
    int2 bits = int2(int(packed << 16) >> 16, int(packed) >> 16);
    float2 p = max(float2(bits) / 32767, -1);
    float3 n = float3(p, 1 - abs(p.x) - abs(p.y));
    if (n.z < 0) {
        n.xy = (1 - abs(n.yx)) * float2(n.x >= 0 ? 1 : -1, n.y >= 0 ? 1 : -1);
    }
    return n;
}

uint packDirection(float3 n) {
    n /= max(abs(n.x) + abs(n.y) + abs(n.z), 1e-20);
    if (n.z < 0) {
        n.xy = (1 - abs(n.yx)) * float2(n.x >= 0 ? 1 : -1, n.y >= 0 ? 1 : -1);
    }
    int2 bits = int2(round(n.xy * 32767));
    return uint(bits.x & 0xffff) | uint(bits.y) << 16;
}
#endif

uint4 unpack(uint2 values) {
    return uint4(values.x & 0xffff, values.x >> 16, values.y & 0xffff, values.y >> 16);
}

[shader("compute")]
[numthreads(64, 1, 1)]
void main(uint3 id : SV_DispatchThreadID) {
    uint count;
    uint stride;
    m_BindPose.GetDimensions(count, stride);
    if (id.x >= count) {
        return;
    }
    BindVertex vertex = m_BindPose[id.x];
    float4 position = float4(vertex.position, 1);
    float4 weights = unpack(vertex.weights) / 65535.0;
    float3 result = vertex.position;
#ifdef NORMALS
    float3 bindNormal = unpackDirection(vertex.normal);
    float3 normal = bindNormal;
#endif
    if (weights.x != 0.0) {
        uint4 bones = unpack(vertex.bones);
        result = 0;
#ifdef NORMALS
        normal = 0;
#endif
        [ForceUnroll]
        for (int i = 0; i < 4; i++) {
            Bone bone = m_Bones[bones[i]];
            result += weights[i] * float3(dot(bone.rows[0], position), dot(bone.rows[1], position),
                    dot(bone.rows[2], position));
#ifdef NORMALS
            normal += weights[i] * float3(dot(bone.rows[0].xyz, bindNormal),
                    dot(bone.rows[1].xyz, bindNormal), dot(bone.rows[2].xyz, bindNormal));
#endif
        }
        result /= weights.x + weights.y + weights.z + weights.w;
    }
    m_Positions[id.x] = float4(result, 1);
#ifdef NORMALS
    m_Normals[m_FirstNormal + id.x] = packDirection(normal);
#endif
}
