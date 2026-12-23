/**
 * Reads the parameters and textures of the material TerrainLighting, and lights
 * its surfaces. It knows nothing of how the surface was drawn, so shaders that
 * find surfaces in other ways than TerrainLighting.slang can use it too.
 *
 * All positions and directions are relative to the camera, unless noted.
 */
module PhongTerrainMaterial;

import Common.ShaderLib.BlinnPhong;
import Common.ShaderLib.Lights;
import Common.ShaderLib.SunShadows;
import Common.ShaderLib.TangentFrame;
import Common.ShaderLib.TextureCoord;
import Common.ShaderLib.TriPlanar;
import Common.ShaderLib.World;
import Common.MatDefs.Terrain.TerrainLayers;

// The parameters of the first layer have no number.
#ifdef DIFFUSEMAP
#define DIFFUSEMAP_0
#endif
#ifdef NORMALMAP
#define NORMALMAP_0
#endif
#define m_DiffuseMap_0 m_DiffuseMap
#define m_NormalMap_0 m_NormalMap

// TerrainLighting.slang has the same condition for the tangents.
#for i=0..12 (#ifdef NORMALMAP_$i $0 #endif)
#ifndef USE_TANGENTS
#define USE_TANGENTS
#endif
#endfor

// Without alpha maps, the first layer is the texture of the whole terrain.
#if defined(TRI_PLANAR_MAPPING) && defined(ALPHAMAP)
#define IS_TRI_PLANAR true
#else
#define IS_TRI_PLANAR false
#endif

uniform float m_Shininess;
Sampler2D m_SpecularMap;

#for i=0..12 (#ifdef DIFFUSEMAP_$i $0 #endif)
Sampler2D m_DiffuseMap_$i;
#endfor
#for i=0..12 (#ifdef NORMALMAP_$i $0 #endif)
Sampler2D m_NormalMap_$i;
#endfor
#for i=0..12 ($0)
#if defined(ALPHAMAP) && defined(DIFFUSEMAP_$i_SCALE)
uniform float m_DiffuseMap_$i_scale;
#define LAYER_SCALE_$i m_DiffuseMap_$i_scale
#else
#define LAYER_SCALE_$i 1
#endif
#endfor

uniform float4 g_AmbientLightColor;

/**
 * A point on terrain, as interpolated between its vertices. The directions need
 * not have a length of 1.
 */
public struct SurfaceInput {
    public float3 position;
    public float3 normal;
#ifdef USE_TANGENTS
    /** The side of the bitangent is in w. */
    public float4 tangent;
#endif
    public TextureCoord texCoord;
    /** The position relative to the terrain, for tri-planar mapping. */
    public float3 localPosition;
    /** The normal relative to the terrain, for tri-planar mapping. */
    public float3 localNormal;
#ifdef EXPLICIT_GRADIENTS
    /** The change of the local position to the next pixel on the right. */
    public float3 localPositionDx;
    /** The change of the local position to the next pixel above. */
    public float3 localPositionDy;
#endif
}

/**
 * What the textures and parameters of the material say about a point, before
 * light reaches it.
 */
public struct PhongTerrainSurface {
    public float3 position;
    /** Has a length of 1. */
    public float3 normal;
#ifdef SUN_SHADOWS
    /** The normal of the mesh, without a normal map. */
    public float3 geometryNormal;
#endif
    public float3 diffuse;
    public float3 specular;
    public float shininess;
}

/**
 * Finds the properties of the material at a point.
 *
 * @param alpha receives the opacity
 */
public PhongTerrainSurface evaluateSurface(SurfaceInput input, out float alpha) {
#ifdef EXPLICIT_GRADIENTS
    TriPlanarCoord fromSides = TriPlanarCoord(input.localPosition, input.localPositionDx,
            input.localPositionDy, input.localNormal);
#else
    TriPlanarCoord fromSides = TriPlanarCoord(input.localPosition, input.localNormal);
#endif
    LayerWeights weights = LayerWeights(input.texCoord);
    float4 diffuse = 0;
    // The layers add up to a direction, which starts out flat.
    float3 mapNormal = float3(0, 0, 2);

#for i=0..12 (#if defined(DIFFUSEMAP_$i) || defined(NORMALMAP_$i) $0 #endif)
    {
        float weight = weights.get($i);
        LayerCoord coord = LayerCoord(input.texCoord, fromSides, IS_TRI_PLANAR, LAYER_SCALE_$i,
                weight);
#ifdef NORMALMAP_$i
        mapNormal += (coord.sample(m_NormalMap_$i).xyz * 2 - 1) * weight;
#else
        mapNormal.z += weight;
#endif
#ifdef DIFFUSEMAP_$i
        // Each layer covers those before it.
        float4 layerDiffuse = coord.sample(m_DiffuseMap_$i);
#if defined(USE_ALPHA) && !defined(TRI_PLANAR_MAPPING)
        // Tri-planar mapping has always ignored USE_ALPHA.
        weight *= layerDiffuse.a;
#endif
        diffuse = lerp(diffuse, layerDiffuse, weight);
#endif
    }
#endfor
#ifndef DIFFUSEMAP
    diffuse = 1;
#endif

    PhongTerrainSurface surface;
    surface.position = input.position;
    surface.normal = normalize(input.normal);
#ifdef SUN_SHADOWS
    surface.geometryNormal = surface.normal;
#endif
#ifdef USE_TANGENTS
    TangentFrame frame = TangentFrame(surface.normal, input.tangent);
    if (frame.isValid) {
        surface.normal = normalize(frame.fromTangent(mapNormal));
    }
#endif
    surface.diffuse = diffuse.rgb;
    surface.specular = 1;
    surface.shininess = m_Shininess;
#ifdef SPECULARMAP
    float3 specularMap = input.texCoord.sample(m_SpecularMap).rgb;
#ifdef USE_SPECULARMAP_AS_SHININESS
    surface.shininess *= specularMap.r;
#else
    surface.specular = specularMap;
#endif
#endif
    alpha = diffuse.a;
    return surface;
}

/**
 * Returns what the surface reflects of the ambient light.
 */
public float3 shadeAmbient(PhongTerrainSurface surface) {
    return surface.diffuse * g_AmbientLightColor.rgb;
}

/**
 * Returns what the surface reflects of a light.
 */
public float3 shade(PhongTerrainSurface surface, LightData light) {
    float4 direction = getLightDirection(light.colorAndType.w, light.position, surface.position);
    float2 amount = getBlinnPhong(surface.normal, getViewDirectionToCamera(surface.position), direction.xyz,
            surface.shininess) * direction.w * getSpotFalloff(light.spot, direction.xyz);
#ifdef SUN_SHADOWS
    // Vectors times the matrix turn from the view back to the world.
    float3x3 toView = float3x3(g_ViewMatrix);
    if (light.colorAndType.w < 0.5 && isSun(mul(light.position.xyz, toView))) {
        amount *= getSunLight(mul(surface.position, toView), mul(surface.geometryNormal, toView), 0);
    }
#endif
    return light.colorAndType.rgb * (surface.diffuse * amount.x + surface.specular * amount.y);
}

/**
 * Returns what the surface reflects of the ambient light and all lights that
 * the light mode SinglePass sends, or that Forward+ lighting has found.
 */
public float3 shade(PhongTerrainSurface surface) {
    float3 color = shadeAmbient(surface);
    LightRange lights = findViewLights(surface.position);
    for (int i = 0; i < lights.count; i++) {
        color += shade(surface, lights.getViewData(i));
    }
    return color;
}
