/**
 * Turns a mesh to the camera, and keeps its size on the screen.
 */
import Common.ShaderLib.World;

/** The size in pixels of something with a height of 1 in the mesh. */
uniform float m_SpriteHeight;
Sampler2D m_Texture;

struct VertexInput {
    float3 inPosition;
    float2 inTexCoord;
    float4 inColor;
};

struct Varyings {
    float2 texCoord;
    float4 color;
};

struct VertexOutput {
    float4 position : SV_Position;
    Varyings varyings;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input) {
    float3 origin = mul(g_WorldMatrix, float4(0, 0, 0, 1)).xyz;
    float depth = dot(g_CameraDirection, origin - g_CameraPosition);
    float halfHeight = g_ViewPort.w * 0.5;
    float scale = depth / halfHeight * m_SpriteHeight / g_ProjectionMatrix[1][1];

    VertexOutput output;
    float4 position = mul(g_WorldViewMatrix, float4(0, 0, 0, 1));
    position.xyz += input.inPosition * scale;
    output.position = mul(g_ProjectionMatrix, position);
    output.varyings.texCoord = input.inTexCoord;
    output.varyings.color = input.inColor;
    return output;
}

[shader("fragment")]
float4 fragmentMain(Varyings input) : SV_Target {
    return m_Texture.Sample(input.texCoord) * input.color;
}
