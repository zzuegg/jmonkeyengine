import Common.ShaderLib.VisibilitySurface;
import Common.ShaderLib.GBuffer;
import Common.ShaderLib.PbrLighting;
import Common.ShaderLib.TextureCoord;
import Common.ShaderLib.World;
import Common.MatDefs.Light.PbrMaterial;
import Common.MatDefs.Light.PbrGBuffer;

// Writes the surface of plants into the G-buffer, for pixels that VisibilityBuffer has filled.
// It has to match VegetationSurface.glsllib and VegetationGBuffer.frag.

uniform float4 m_BaseColor;
uniform float4 m_Translucency;
uniform float m_ColorVariation;
uniform int m_ExcludedDecalLayers;

[shader("vertex")]
float4 vertexMain(uint index : SV_VulkanVertexID) : SV_Position {
    return getMaterialVertex(index);
}

/** Returns whether the camera sees the side that the normal points away from. */
bool isBackSide(VisiblePoint visible) {
#if defined(BLADES) || defined(FIXED_NORMALS)
    return false;
#elif defined(VEGETATION_ALPHA)
    // Many models mix up the two sides of their leaves, so the order of vertices is no help.
    return dot(visible.normal, getDirectionToCamera(visible.position)) < 0;
#else
    return !visible.isFrontFace;
#endif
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
    input.isFrontFace = !isBackSide(visible);
    input.color = m_BaseColor;
#ifdef VERTEX_COLOR
    input.color *= visible.color;
#endif
#ifdef COLOR_VARIATION
    // Some plants are brighter, and some more yellow than others.
    float brightness = frac(visible.plantRank * 61) - 0.5;
    float hue = frac(visible.plantRank * 137) - 0.5;
    input.color.rgb *= max(0, 1 + m_ColorVariation * (brightness + float3(1.4, 0.3, -0.8) * hue));
#endif

    PbrSurface surface;
    float alpha;
    evaluateSurface(input, surface, alpha);

    GBufferSurface result = toGBuffer(surface);
#if defined(BLADES) || defined(VEGETATION_ALPHA) && defined(BASECOLORMAP)
    // Leaves cover each other from most of the reflected sky and sun.
    result.setDiffuseAndSpecular(surface.getDiffuseColor(), surface.getSpecularColor() * 0.4);
#endif
#ifdef TRANSLUCENCY
    if (all(result.emission == 0)) {
        result.setLeaf(m_Translucency.rgb);
    }
#endif
#ifdef EXCLUDED_DECAL_LAYERS
    result.excludedDecalLayers = m_ExcludedDecalLayers;
#endif
    return packGBuffer(result, pixel.xy);
}
