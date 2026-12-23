StructuredBuffer<uint> m_Arguments;

[shader("fragment")]
float4 fragmentMain(float4 position : SV_Position) : SV_Target {
    int index = int(position.x);
    return index < 32 ? float(m_Arguments[index]) : 0.0;
}
