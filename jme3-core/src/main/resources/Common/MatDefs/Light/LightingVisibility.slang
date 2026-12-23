import Common.ShaderLib.GBuffer;
import Common.ShaderLib.TextureCoord;
import Common.ShaderLib.VisibilitySurface;
import Common.ShaderLib.World;
import Common.MatDefs.Light.PhongMaterial;

// Writes the surface of the Lighting material into the G-buffer, for pixels
// that VisibilityBuffer has filled. LightingGBuffer.frag does the same for
// objects that are drawn one by one.

uniform float4 m_Ambient;
uniform float4 m_Diffuse;
uniform float m_Shininess;
uniform int m_ExcludedDecalLayers;

[shader("vertex")]
float4 vertexMain(uint index : SV_VulkanVertexID) : SV_Position {
    return getMaterialVertex(index);
}

float getBrightest(float4 color) {
    return max(max(color.r, color.g), color.b);
}

// The other pixels have no valid triangle.
[earlydepthstencil]
[shader("fragment")]
GBufferOutput fragmentMain(float4 pixel : SV_Position) {
    VisiblePoint visible = loadVisiblePoint(pixel.xy);
    // The material works relative to the camera.
    float3x3 toView = float3x3(g_ViewMatrix);
    SurfaceInput input;
    input.position = mul(g_ViewMatrix, float4(visible.position, 1)).xyz;
    input.normal = mul(toView, visible.normal);
    input.isFrontFace = visible.isFrontFace;
#if defined(NORMALMAP) || defined(PARALLAXMAP)
    input.tangent = float4(mul(toView, visible.tangent.xyz), visible.tangent.w);
#endif
    input.texCoord = TextureCoord(visible.texCoord, visible.texCoordDx, visible.texCoordDy);
#ifdef VERTEX_COLOR
    input.color = visible.color;
#endif

    PhongSurface surface;
    float alpha;
    evaluateSurface(input, surface, alpha);

    // Ambient colors that can't be stored like this are kept out by GBufferObjects.
    float ambient = 1;
#ifdef MATERIAL_COLORS
    float brightest = getBrightest(m_Diffuse);
    ambient = brightest > 0 ? getBrightest(m_Ambient) / brightest : 0;
#endif
    // Vectors times the matrix turn from the view back to the world.
    GBufferSurface result = GBufferSurface(mul(surface.normal, toView));
    result.setPhong(surface.diffuse, ambient, surface.specular * surface.specularMap, m_Shininess);
#ifdef EXCLUDED_DECAL_LAYERS
    result.excludedDecalLayers = m_ExcludedDecalLayers;
#endif
    return packGBuffer(result, pixel.xy);
}
