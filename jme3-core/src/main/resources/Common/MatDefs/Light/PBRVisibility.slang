import Common.ShaderLib.VisibilitySurface;
import Common.ShaderLib.GBuffer;
import Common.ShaderLib.PbrLighting;
import Common.ShaderLib.TextureCoord;
import Common.MatDefs.Light.PbrMaterial;
import Common.MatDefs.Light.PbrGBuffer;

// Writes the surface of the PBRLighting material into the G-buffer, for pixels
// that VisibilityBuffer has filled.

uniform float4 m_BaseColor;
uniform int m_ExcludedDecalLayers;

[shader("vertex")]
float4 vertexMain(uint index : SV_VulkanVertexID) : SV_Position {
    return getMaterialVertex(index);
}

// The other pixels have no valid triangle.
[earlydepthstencil]
[shader("fragment")]
GBufferOutput fragmentMain(float4 pixel : SV_Position) {
    VisiblePoint visible = loadVisiblePoint(pixel.xy);
    SurfaceInput input;
    input.position = visible.position;
    input.normal = visible.normal;
    input.normalDx = visible.normalDx;
    input.normalDy = visible.normalDy;
    input.tangent = visible.tangent;
    input.texCoord = TextureCoord(visible.texCoord, visible.texCoordDx, visible.texCoordDy);
#ifdef TWO_SIDED
    input.isFrontFace = visible.isFrontFace;
#endif
    input.color = m_BaseColor;
#ifdef VERTEX_COLOR
    input.color *= visible.color;
#endif

    PbrSurface surface;
    float alpha;
    evaluateSurface(input, surface, alpha);

    GBufferSurface result = toGBuffer(surface);
#ifdef EXCLUDED_DECAL_LAYERS
    result.excludedDecalLayers = m_ExcludedDecalLayers;
#endif
    return packGBuffer(result, pixel.xy);
}
