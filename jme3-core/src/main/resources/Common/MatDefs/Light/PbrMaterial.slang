/**
 * Reads the parameters and textures of the PBRLighting material. It knows
 * nothing of how the surface was drawn, so shaders that find surfaces in other
 * ways than PBRLighting.slang can use it too.
 */
module PbrMaterial;

import Common.ShaderLib.World;
import Common.ShaderLib.PbrLighting;
import Common.ShaderLib.TextureCoord;
import Common.ShaderLib.TangentFrame;
import Common.ShaderLib.ColorAdjust;
import Common.ShaderLib.Parallax;

#if defined(NORMALMAP) && defined(NORMALMAP_PARALLAX)
#define HEIGHT_MAP m_NormalMap
#define HEIGHT_CHANNEL 3
#elif defined(PARALLAXMAP)
#define HEIGHT_MAP m_ParallaxMap
#define HEIGHT_CHANNEL 0
#endif

uniform float m_AlphaDiscardThreshold;
uniform float3 m_HSVOffset;
uniform float m_Metallic;
uniform float m_Roughness;
uniform float4 m_Specular;
uniform float m_Glossiness;
uniform float m_NormalScale;
uniform float m_ParallaxHeight;
uniform float m_AoStrength;
uniform float4 m_Emissive;
uniform float m_EmissivePower;
uniform float m_EmissiveIntensity;
uniform float m_StaticSunIntensity;

Sampler2D m_BaseColorMap;
Sampler2D m_MetallicMap;
Sampler2D m_RoughnessMap;
Sampler2D m_MetallicRoughnessMap;
Sampler2D m_SpecularMap;
Sampler2D m_GlossinessMap;
Sampler2D m_SpecularGlossinessMap;
Sampler2D m_NormalMap;
Sampler2D m_ParallaxMap;
Sampler2D m_LightMap;
Sampler2D m_EmissiveMap;
Sampler2D m_SunLightExposureMap;

/**
 * A point on a mesh, as interpolated between its vertices. The directions are
 * in world space and need not have a length of 1.
 */
public struct SurfaceInput {
    public float3 position;
    public float3 normal;
    /** The side of the bitangent is in w. */
    public float4 tangent;
    public TextureCoord texCoord;
#ifdef SEPARATE_TEXCOORD
    /** The coordinates of the light map. */
    public TextureCoord texCoord2;
#endif
    /** The base color, multiplied by the color of the vertices if used. */
    public float4 color;
#ifdef USE_VERTEX_COLORS_AS_SUN_INTENSITY
    /** The part of the light of directional lights that arrives. */
    public float sunIntensity;
#endif
#ifdef EXPLICIT_GRADIENTS
    /** The change of the normal to the next pixel on the right. */
    public float3 normalDx;
    /** The change of the normal to the next pixel above. */
    public float3 normalDy;
#endif
}

TextureCoord getSurfaceTexCoord(SurfaceInput input, TangentFrame frame, float3 viewDirection) {
#ifdef HEIGHT_MAP
    if (frame.isValid) {
        float3 view = frame.toTangent(viewDirection);
#ifdef STEEP_PARALLAX
        return steepParallaxOffset(HEIGHT_MAP, HEIGHT_CHANNEL, view, input.texCoord,
                m_ParallaxHeight);
#else
        return parallaxOffset(HEIGHT_MAP, HEIGHT_CHANNEL, view, input.texCoord, m_ParallaxHeight);
#endif
    }
#endif
    return input.texCoord;
}

float4 getBaseColor(SurfaceInput input, TextureCoord texCoord) {
    float4 color = input.color;
#ifdef BASECOLORMAP
    color *= texCoord.sample(m_BaseColorMap);
#endif
#ifdef HSV_OFFSET
    color.rgb = offsetHsv(color.rgb, m_HSVOffset);
#endif
    return color;
}

float3 getNormal(TangentFrame frame, TextureCoord texCoord) {
#ifdef NORMALMAP
    if (frame.isValid) {
        // The type is -1 for DirectX maps, whose green channel points down.
        float3 normal = texCoord.sample(m_NormalMap).xyz * 2.0 - 1.0;
        normal.y *= NORMAL_TYPE;
#ifdef NORMALSCALE
        normal.xy *= m_NormalScale;
#endif
        return normalize(frame.fromTangent(normalize(normal)));
    }
#endif
    return frame.normal;
}

float getSunExposure(SurfaceInput input, TextureCoord texCoord) {
    float exposure = 1.0;
#ifdef EXPOSUREMAP
    exposure *= texCoord.sample(m_SunLightExposureMap).r;
#endif
#ifdef STATIC_SUN_INTENSITY
    exposure *= m_StaticSunIntensity;
#endif
#ifdef USE_VERTEX_COLORS_AS_SUN_INTENSITY
    exposure *= input.sunIntensity;
#endif
    return exposure;
}

float3 getEmission(TextureCoord texCoord) {
#if defined(EMISSIVE) || defined(EMISSIVEMAP)
    float4 emissive = 1.0;
#ifdef EMISSIVEMAP
    emissive *= texCoord.sample(m_EmissiveMap);
#endif
#ifdef EMISSIVE
    emissive *= m_Emissive;
#endif
    return emissive.rgb * pow(emissive.a, m_EmissivePower) * m_EmissiveIntensity;
#else
    return 0.0;
#endif
}

/**
 * Finds the properties of the material at a point.
 *
 * @param surface receives the properties
 * @param alpha receives the opacity
 * @return false if the material leaves out this point
 */
public bool evaluateSurface(SurfaceInput input, out PbrSurface surface, out float alpha) {
    surface = PbrSurface(input.position, input.normal, g_CameraPosition);
#ifdef EXPLICIT_GRADIENTS
    surface.normalDx = input.normalDx;
    surface.normalDy = input.normalDy;
#endif
    TangentFrame frame = TangentFrame(surface.geometryNormal, input.tangent);
    TextureCoord texCoord = getSurfaceTexCoord(input, frame, surface.viewDirection);
    float4 baseColor = getBaseColor(input, texCoord);
    alpha = baseColor.a;
    surface.normal = getNormal(frame, texCoord);
    surface.sunExposure = getSunExposure(input, texCoord);
    surface.emission = getEmission(texCoord);

    float metallic = max(m_Metallic, 0.0);
    surface.roughness = max(m_Roughness, 1e-4);
#ifdef USE_PACKED_MR
    // red: occlusion, green: roughness, blue: metallic
    float3 packedValues = texCoord.sample(m_MetallicRoughnessMap).rgb;
    surface.roughness *= packedValues.g;
    metallic *= packedValues.b;
#else
#ifdef ROUGHNESSMAP
    surface.roughness *= texCoord.sample(m_RoughnessMap).r;
#endif
#ifdef METALLICMAP
    metallic *= texCoord.sample(m_MetallicMap).r;
#endif
#endif
    surface.albedo = baseColor.rgb;
    surface.metallic = saturate(metallic);

#ifdef SPECGLOSSPIPELINE
    float3 specular = m_Specular.rgb;
    float glossiness = m_Glossiness;
#ifdef USE_PACKED_SG
    float4 specularGlossiness = texCoord.sample(m_SpecularGlossinessMap);
    specular *= specularGlossiness.rgb;
    glossiness *= specularGlossiness.a;
#else
#ifdef SPECULARMAP
    specular *= texCoord.sample(m_SpecularMap).rgb;
#endif
#ifdef GLOSSINESSMAP
    glossiness *= texCoord.sample(m_GlossinessMap).r;
#endif
#endif
    // What is reflected at the surface does not reach the diffuse layer.
    surface.albedo *= 1.0 - saturate(max(max(specular.r, specular.g), specular.b));
    surface.metallic = 0.0;
    surface.dielectricSpecular = specular;
    surface.roughness = 1.0 - glossiness;
#endif
    surface.roughness = clamp(surface.roughness, 1e-4, 1.0);

#ifdef LIGHTMAP
#ifdef SEPARATE_TEXCOORD
    float3 lightMap = input.texCoord2.sample(m_LightMap).rgb;
#else
    float3 lightMap = input.texCoord.sample(m_LightMap).rgb;
#endif
#ifdef AO_MAP
    surface.occlusion = lightMap.r;
#else
    surface.bakedLight = lightMap;
#endif
#endif
#if defined(AO_PACKED_IN_MR_MAP) && defined(USE_PACKED_MR)
    surface.occlusion = packedValues.r;
#endif
#ifdef AO_STRENGTH
    surface.occlusion = saturate(1.0 + m_AoStrength * (surface.occlusion - 1.0));
#endif

    // Last, because neighboring pixels need the texture coordinates of this
    // one to find their mip maps.
#ifdef DISCARD_ALPHA
    return alpha >= m_AlphaDiscardThreshold;
#else
    return true;
#endif
}
