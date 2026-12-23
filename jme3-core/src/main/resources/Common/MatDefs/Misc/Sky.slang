/**
 * The sky, infinitely far away. Its texture is a cube map, or with SPHERE_MAP
 * or EQUIRECT_MAP a texture that shows all directions.
 */
import Common.ShaderLib.World;
import Common.ShaderLib.Equirect;
import Common.ShaderLib.SphereMap;

uniform float3 m_NormalScale;
#if defined(SPHERE_MAP) || defined(EQUIRECT_MAP)
Sampler2D m_Texture;
#else
SamplerCube m_Texture;
#endif

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
};

struct VertexOutput {
    float4 position : SV_Position;
    float3 direction;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input) {
    VertexOutput output;
    // The sky turns with the camera, but does not move with it.
    float3 position = mul(g_ViewMatrix, float4(input.inPosition, 0)).xyz;
    output.position = mul(g_ProjectionMatrix, float4(position, 1));
    output.direction = mul(g_WorldMatrixInverse, float4(input.inNormal * m_NormalScale, 0)).xyz;
    return output;
}

[shader("fragment")]
float4 fragmentMain(float3 direction) : SV_Target {
    direction = normalize(direction);
#if defined(SPHERE_MAP)
    return m_Texture.Sample(getSphereMapCoord(direction));
#elif defined(EQUIRECT_MAP)
    return m_Texture.Sample(getEquirectCoord(direction));
#else
    return m_Texture.Sample(direction);
#endif
}
