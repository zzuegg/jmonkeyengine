import Common.MatDefs.Light.PhongMaterial;
import Common.ShaderLib.TextureCoord;

RWTexture2D<float4> m_Result;

[shader("compute")]
[numthreads(8, 8, 1)]
void computeMain(uint3 pixel : SV_DispatchThreadID) {
    SurfaceInput input;
    input.position = pixel;
    input.normal = float3(0, 0, 1);
    input.isFrontFace = true;
    input.tangent = float4(1, 0, 0, 1);
    input.texCoord = TextureCoord(pixel.xy / 256.0, float2(1 / 256.0, 0), float2(0, 1 / 256.0));
    input.reflection = getReflection(pixel, float3(0, 0, 1));
    input.reflectionDx = 0;
    input.reflectionDy = 0;

    PhongSurface surface;
    float alpha;
    if (evaluateSurface(input, surface, alpha)) {
        m_Result[pixel.xy] = float4(shade(surface), alpha);
    }
}
