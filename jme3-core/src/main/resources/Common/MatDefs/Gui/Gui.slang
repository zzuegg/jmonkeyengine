/**
 * Pictures and text of the user interface.
 */
import Common.ShaderLib.VertexTransform;

uniform float4 m_Color;
Sampler2D m_Texture;

struct VertexInput {
    float3 inPosition;
#ifdef VERTEX_COLOR
    float4 inColor;
#endif
#ifdef TEXTURE
    float2 inTexCoord;
#endif
};

struct Varyings {
    float4 color;
#ifdef TEXTURE
    float2 texCoord;
#endif
};

struct VertexOutput {
    float4 position : SV_Position;
    Varyings varyings;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    VertexOutput output;
    output.position = transform.toClip(input.inPosition);
    output.varyings.color = m_Color;
#ifdef VERTEX_COLOR
    output.varyings.color *= input.inColor;
#endif
#ifdef TEXTURE
    output.varyings.texCoord = input.inTexCoord;
#endif
    return output;
}

[shader("fragment")]
float4 fragmentMain(Varyings input) : SV_Target {
#ifdef TEXTURE
    return m_Texture.Sample(input.texCoord) * input.color;
#else
    return input.color;
#endif
}
