uniform float4 m_Color;

[shader("vertex")]
float4 vertexMain(float3 inPosition) : SV_Position {
    return float4(inPosition, 1) * m_Color;
}
