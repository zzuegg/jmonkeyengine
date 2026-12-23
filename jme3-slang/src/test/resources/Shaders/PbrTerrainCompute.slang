import Common.MatDefs.Terrain.PbrTerrainMaterial;
import Common.ShaderLib.PbrLighting;
import Common.ShaderLib.TextureCoord;

RWTexture2D<float4> m_Result;

[shader("compute")]
[numthreads(8, 8, 1)]
void computeMain(uint3 pixel : SV_DispatchThreadID) {
    SurfaceInput input;
    input.position = pixel;
    input.normal = float3(0, 1, 0);
    input.texCoord = TextureCoord(pixel.xy / 256.0, float2(1 / 256.0, 0), float2(0, 1 / 256.0));
    input.positionDx = float3(1, 0, 0);
    input.positionDy = float3(0, 0, 1);
    input.localPosition = pixel;
    input.localPositionDx = float3(1, 0, 0);
    input.localPositionDy = float3(0, 0, 1);
    input.normalDx = 0;
    input.normalDy = 0;
    input.sunExposure = 1;

    PbrSurface surface;
    float alpha;
    if (evaluateSurface(input, surface, alpha)) {
        m_Result[pixel.xy] = float4(shade(surface), alpha);
    }
}
