uniform float4 m_Color;

[shader("fragment")]
float4 fragmentMain() : SV_Target {
    return m_Color;
}

[shader("fragment")]
float4 pushedMain(uniform float4 m_Tint) : SV_Target {
    return m_Tint;
}
