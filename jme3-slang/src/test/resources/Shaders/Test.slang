import Shaders.Scale;

uniform float4x4 g_WorldViewProjectionMatrix;
uniform float3x3 g_NormalMatrix;
uniform float4 m_Color;
uniform float2 m_Offsets[3];
uniform int m_Index;
Sampler2D m_ColorMap;

struct Material {
    float4 tint;
};
ConstantBuffer<Material> m_Material;

#ifdef USE_DATA
StructuredBuffer<float4> m_Data;
#endif

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
    float2 inTexCoord;
};

struct Varyings {
    float4 position : SV_Position;
    float3 normal;
    float2 texCoord;
};

[shader("vertex")]
Varyings vertexMain(VertexInput input) {
    Varyings output;
    output.position = mul(g_WorldViewProjectionMatrix, float4(input.inPosition, 1));
    output.normal = mul(g_NormalMatrix, input.inNormal);
    output.texCoord = scale(input.inTexCoord) + m_Offsets[m_Index];
    return output;
}

[shader("fragment")]
float4 fragmentMain(Varyings input) : SV_Target {
    float4 color = m_Color * m_ColorMap.Sample(input.texCoord) * m_Material.tint;
#ifdef USE_DATA
    color += m_Data[0];
#endif
    return color + float4(input.normal, 0);
}

[shader("fragment")]
float4 depthMain(Varyings input) : SV_Target {
    return float4(input.position.z);
}
