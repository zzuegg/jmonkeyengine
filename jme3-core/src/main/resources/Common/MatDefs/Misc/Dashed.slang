/**
 * Draws lines with gaps. The first texture coordinate grows from 0 to 1 in each
 * dash and the gap before it.
 */
import Common.ShaderLib.VertexTransform;

uniform float4 m_Color;
/** The part of the length that is not a gap, 0 to 1. */
uniform float m_DashSize;

struct VertexInput {
    float3 inPosition;
    float2 inTexCoord;
};

struct VertexOutput {
    float4 position : SV_Position;
    float2 texCoord;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    return { transform.toClip(input.inPosition), input.inTexCoord };
}

[shader("fragment")]
float4 fragmentMain(float2 texCoord) : SV_Target {
    return float4(m_Color.rgb, texCoord.x >= 1 - m_DashSize ? 1 : 0);
}
