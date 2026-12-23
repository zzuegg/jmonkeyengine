[shader("fragment")]
float4 firstMain() : SV_Target {
    return 1;
}

[shader("fragment")]
float4 secondMain() : SV_Target {
    return 0;
}
