/**
 * Makes what faces the camera brighter, so that objects need no light.
 */
import Common.ShaderLib.VertexTransform;

uniform float4 m_Color;

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
};

struct VertexOutput {
    float4 position : SV_Position;
    float3 normal;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    return { transform.toClip(input.inPosition), transform.normalToView(input.inNormal) };
}

[shader("fragment")]
float4 fragmentMain(float3 normal) : SV_Target {
    return lerp(m_Color * 0.3, min(m_Color * 4, 1), normalize(normal).z);
}
