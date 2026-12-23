/**
 * Terrain with three layers and without light.
 */
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.TextureCoord;
import Common.ShaderLib.TriPlanar;
#ifdef STREAMING_WEIGHTS
import Common.MatDefs.Terrain.StreamingTerrain;
#endif

// The red, green and blue channel hold the strength of the layers.
Sampler2D m_Alpha;
Sampler2D m_Tex1;
Sampler2D m_Tex2;
Sampler2D m_Tex3;
uniform float m_Tex1Scale;
uniform float m_Tex2Scale;
uniform float m_Tex3Scale;

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
    float2 inTexCoord;
};

struct Varyings {
    float2 texCoord;
#ifdef TRI_PLANAR_MAPPING
    float3 position;
    float3 normal;
#endif
};

struct VertexOutput {
    float4 position : SV_Position;
    Varyings varyings;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    VertexOutput output;
    float3 position = input.inPosition;
    float3 normal = input.inNormal;
    transform.deform(position, normal);
    output.position = transform.toClip(position);
    output.varyings.texCoord = transform.getTexCoord(position, input.inTexCoord);
#ifdef TRI_PLANAR_MAPPING
    output.varyings.position = transform.toObject(position);
    output.varyings.normal = normal;
#endif
    return output;
}

float4 sampleLayer(Sampler2D map, Varyings input, float scale) {
#ifdef TRI_PLANAR_MAPPING
    return TriPlanarCoord(input.position, input.normal).scale(scale).sample(map, 1);
#else
    return TextureCoord(input.texCoord).scale(scale).sample(map);
#endif
}

[shader("fragment")]
float4 fragmentMain(Varyings input) : SV_Target {
#ifdef STREAMING_WEIGHTS
    float4 weights = readTerrainWeights(m_Alpha, input.texCoord);
#else
    float4 weights = m_Alpha.Sample(input.texCoord);
#endif
    // Each layer covers those before it.
    float4 color = sampleLayer(m_Tex1, input, m_Tex1Scale) * weights.r;
    color = lerp(color, sampleLayer(m_Tex2, input, m_Tex2Scale), weights.g);
    return lerp(color, sampleLayer(m_Tex3, input, m_Tex3Scale), weights.b);
}
