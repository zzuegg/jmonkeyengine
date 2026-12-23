/**
 * Deforms the positions of a mesh like the vertex shader does, so that rays can
 * hit it.
 */

struct BindVertex {
    float3 position;
    uint unused;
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
    if (weights.x != 0.0) {
        uint4 bones = unpack(vertex.bones);
        result = 0;
        [ForceUnroll]
        for (int i = 0; i < 4; i++) {
            Bone bone = m_Bones[bones[i]];
            result += weights[i] * float3(dot(bone.rows[0], position), dot(bone.rows[1], position),
                    dot(bone.rows[2], position));
        }
        result /= weights.x + weights.y + weights.z + weights.w;
    }
    m_Positions[id.x] = float4(result, 1);
}
