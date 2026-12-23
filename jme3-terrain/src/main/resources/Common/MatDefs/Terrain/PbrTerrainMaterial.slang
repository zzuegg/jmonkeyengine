/**
 * Reads the parameters and textures of the materials PBRTerrain and
 * AdvancedPBRTerrain. It knows nothing of how the surface was drawn, so shaders
 * that find surfaces in other ways than PBRTerrain.slang can use it too.
 */
module PbrTerrainMaterial;

import Common.ShaderLib.World;
import Common.ShaderLib.PbrLighting;
import Common.ShaderLib.TextureCoord;
import Common.ShaderLib.TriPlanar;
import Common.MatDefs.Terrain.Affliction;
import Common.MatDefs.Terrain.TerrainLayers;

#ifndef NORMAL_TYPE
#define NORMAL_TYPE -1.0
#endif

uniform float m_AlphaDiscardThreshold;
uniform float m_StaticSunExposure;
Sampler2D m_SunLightExposureMap;

#ifdef USE_TEXTURE_ARRAYS
Sampler2DArray m_AlbedoTextureArray;
Sampler2DArray m_NormalParallaxTextureArray;
Sampler2DArray m_MetallicRoughnessAoEiTextureArray;
#endif

#for i=0..12 (#ifdef ALBEDOMAP_$i $0 #endif)
uniform int m_AfflictionMode_$i;
uniform float m_Roughness_$i;
uniform float m_Metallic_$i;
uniform float m_AlbedoMap_$i_scale;
uniform float4 m_EmissiveColor_$i;
#ifdef USE_TEXTURE_ARRAYS
uniform int m_AlbedoMap_$i;
uniform int m_NormalMap_$i;
uniform int m_MetallicRoughnessMap_$i;
#define ALBEDO_MAP_$i m_AlbedoTextureArray, m_AlbedoMap_$i
#define NORMAL_MAP_$i m_NormalParallaxTextureArray, m_NormalMap_$i
#define METALLIC_ROUGHNESS_MAP_$i \
        m_MetallicRoughnessAoEiTextureArray, m_MetallicRoughnessMap_$i
#else
Sampler2D m_AlbedoMap_$i;
Sampler2D m_NormalMap_$i;
Sampler2D m_MetallicRoughnessMap_$i;
#define ALBEDO_MAP_$i m_AlbedoMap_$i
#define NORMAL_MAP_$i m_NormalMap_$i
#define METALLIC_ROUGHNESS_MAP_$i m_MetallicRoughnessMap_$i
#endif
#if defined(TRI_PLANAR_MAPPING) || defined(TRI_PLANAR_MAPPING_$i)
#define IS_TRI_PLANAR_$i true
#else
#define IS_TRI_PLANAR_$i false
#endif
#endfor

/**
 * A point on terrain, as interpolated between its vertices.
 */
public struct SurfaceInput {
    /** In world space. */
    public float3 position;
    /** In world space, need not have a length of 1. */
    public float3 normal;
    /** The coordinates of the alpha maps. */
    public TextureCoord texCoord;
    /** The position relative to the terrain, for tri-planar mapping. */
    public float3 localPosition;
#ifdef EXPLICIT_GRADIENTS
    /** The change of the position to the next pixel on the right. */
    public float3 positionDx;
    /** The change of the position to the next pixel above. */
    public float3 positionDy;
    /** The change of the local position to the next pixel on the right. */
    public float3 localPositionDx;
    /** The change of the local position to the next pixel above. */
    public float3 localPositionDy;
    /** The change of the normal to the next pixel on the right. */
    public float3 normalDx;
    /** The change of the normal to the next pixel above. */
    public float3 normalDy;
#endif
#ifdef USE_VERTEX_COLORS_AS_SUN_EXPOSURE
    /** The part of the light of directional lights that arrives. */
    public float sunExposure;
#endif
}

float getSunExposure(SurfaceInput input) {
    float exposure = 1;
#ifdef EXPOSUREMAP
    exposure *= input.texCoord.sample(m_SunLightExposureMap).r;
#endif
#ifdef STATIC_SUN_EXPOSURE
    exposure *= m_StaticSunExposure;
#endif
#ifdef USE_VERTEX_COLORS_AS_SUN_EXPOSURE
    exposure *= input.sunExposure;
#endif
    return exposure;
}

bool isHole(LayerWeights weights) {
#if defined(USE_FIRST_LAYER_AS_TRANSPARENCY) && defined(ALBEDOMAP_0)
    return weights.get(0) > 0.01;
#else
    return false;
#endif
}

/**
 * Tests whether the material leaves out a point, like evaluateSurface() does.
 *
 * @param texCoord the coordinates of the alpha maps
 */
public bool isHole(TextureCoord texCoord) {
    return isHole(LayerWeights(texCoord));
}

/**
 * Finds the properties of the material at a point.
 *
 * @param surface receives the properties
 * @param alpha receives the opacity
 * @return false if the material leaves out this point
 */
public bool evaluateSurface(SurfaceInput input, out PbrSurface surface, out float alpha) {
    surface = PbrSurface(input.position, input.normal, getDirectionToCamera(input.position));
#ifdef EXPLICIT_GRADIENTS
    surface.normalDx = input.normalDx;
    surface.normalDy = input.normalDy;
    TriPlanarCoord fromSides = TriPlanarCoord(input.localPosition, input.localPositionDx,
            input.localPositionDy, surface.geometryNormal);
    TextureCoord worldCoord = TextureCoord(input.position.xz, input.positionDx.xz,
            input.positionDy.xz);
#else
    TriPlanarCoord fromSides = TriPlanarCoord(input.localPosition, surface.geometryNormal);
    TextureCoord worldCoord = TextureCoord(input.position.xz);
#endif
    LayerWeights weights = LayerWeights(input.texCoord);
#ifdef AFFLICTIONTEXTURE
    Affliction affliction = readAffliction(worldCoord, input.texCoord);
#endif
    alpha = 1;
    bool isVisible = !isHole(weights);

    // Each layer covers those before it.
#for i=0..12 (#ifdef ALBEDOMAP_$i $0 #endif)
    {
        float weight = weights.get($i);
        LayerCoord coord = LayerCoord(input.texCoord, fromSides, IS_TRI_PLANAR_$i,
                m_AlbedoMap_$i_scale, weight);

        float3 albedo = coord.sample(ALBEDO_MAP_$i).rgb;
        float3 normal = surface.geometryNormal;
        float roughness = m_Roughness_$i;
        float metallic = m_Metallic_$i;
        float3 emission = m_EmissiveColor_$i.rgb;
        float occlusion = 1;
#ifdef NORMALMAP_$i
        // The type is -1 for DirectX maps, whose green channel points down.
        float3 mapNormal = coord.sample(NORMAL_MAP_$i).xyz * 2 - 1;
        mapNormal.y *= NORMAL_TYPE;
        normal = applyGroundNormal(surface.geometryNormal, mapNormal);
#endif
#ifdef METALLICROUGHNESSMAP_$i
        // red: occlusion, green: roughness, blue: metallic, alpha: emission
        float4 packedValues = coord.sample(METALLIC_ROUGHNESS_MAP_$i);
        occlusion = packedValues.r;
        roughness *= packedValues.g;
        metallic *= packedValues.b;
        emission *= packedValues.a * m_EmissiveColor_$i.a;
#endif
#ifdef AFFLICTIONTEXTURE
        albedo = fadeColor(albedo, affliction.liveliness, m_AfflictionMode_$i);
#endif

        surface.albedo = lerp(surface.albedo, albedo, weight);
        surface.normal = normalize(lerp(surface.normal, normal, weight));
        surface.metallic = lerp(surface.metallic, metallic, weight);
        surface.roughness = lerp(surface.roughness, roughness, weight);
        surface.occlusion = lerp(surface.occlusion, occlusion, weight);
        surface.emission = lerp(surface.emission, emission, weight);
    }
#endfor

    surface.sunExposure = getSunExposure(input);
#ifdef AFFLICTIONTEXTURE
    applyAffliction(surface, affliction, fromSides, worldCoord);
#endif
    surface.roughness = clamp(surface.roughness, 1e-4, 1);

    // Last, because neighboring pixels need the texture coordinates of this
    // one to find their mip maps.
#ifdef DISCARD_ALPHA
    isVisible = isVisible && alpha >= m_AlphaDiscardThreshold;
#endif
    return isVisible;
}
