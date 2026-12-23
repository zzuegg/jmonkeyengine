import Common.MatDefs.Terrain.PhongTerrainMaterial;
import Common.ShaderLib.TextureCoord;

RWTexture2D<float4> m_Result;

[shader("compute")]
[numthreads(8, 8, 1)]
void computeMain(uint3 pixel : SV_DispatchThreadID) {
    SurfaceInput input;
    input.position = pixel;
    input.normal = float3(0, 1, 0);
    input.tangent = float4(1, 0, 0, 1);
    input.texCoord = TextureCoord(pixel.xy / 256.0, float2(1 / 256.0, 0), float2(0, 1 / 256.0));
    input.localPosition = pixel;
    input.localNormal = float3(0, 1, 0);
    input.localPositionDx = float3(1, 0, 0);
    input.localPositionDy = float3(0, 0, 1);

    float alpha;
    PhongTerrainSurface surface = evaluateSurface(input, alpha);
    m_Result[pixel.xy] = float4(shade(surface), alpha);
}
