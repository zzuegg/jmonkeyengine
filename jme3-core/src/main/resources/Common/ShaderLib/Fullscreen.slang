/**
 * The vertex shader for passes that cover the whole target. Name it in the
 * material definition as "Common/ShaderLib/Fullscreen.slang".
 */
module Fullscreen;

public struct FullscreenVaryings {
    public float4 position : SV_Position;
    public float2 texCoord;
}

public struct FullscreenInput {
    public float3 inPosition;
    public float2 inTexCoord;
}

[shader("vertex")]
public FullscreenVaryings fullscreenVertex(FullscreenInput input) {
    FullscreenVaryings output;
    output.position = float4(input.inPosition.xy * 2.0 - 1.0, 0.0, 1.0);
    output.texCoord = input.inTexCoord;
    return output;
}
