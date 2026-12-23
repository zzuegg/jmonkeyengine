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
// PbrMaterial.slang and PBRLighting.slang have the same condition.
#if defined(TWO_SIDED) || defined(TRANSMISSION) || defined(DIFFUSE_TRANSMISSION)
#define HAS_TWO_SIDES
#endif

#ifdef TRANSMISSION
import Common.ShaderLib.Refraction;
#endif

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

uniform float m_Ior;
uniform float m_SpecularFactor;
uniform float4 m_SpecularColor;
uniform float m_Clearcoat;
uniform float m_ClearcoatRoughness;
uniform float m_ClearcoatNormalScale;
uniform float4 m_SheenColor;
uniform float m_SheenRoughness;
uniform float m_AnisotropyStrength;
uniform float m_AnisotropyRotation;
uniform float m_Iridescence;
uniform float m_IridescenceIor;
uniform float m_IridescenceThicknessMin;
uniform float m_IridescenceThicknessMax;
uniform float m_DiffuseTransmission;
uniform float4 m_DiffuseTransmissionColor;
uniform float m_Retroreflection;
uniform float m_Transmission;
uniform float m_Thickness;
uniform float m_Subsurface;
uniform float m_SubsurfaceTranslucency;
uniform float4 m_AttenuationColor;
uniform float m_AttenuationDistance;
uniform float m_Dispersion;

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
Sampler2D m_SpecularFactorMap;
Sampler2D m_SpecularColorMap;
Sampler2D m_ClearcoatMap;
Sampler2D m_ClearcoatRoughnessMap;
Sampler2D m_ClearcoatNormalMap;
Sampler2D m_SheenColorMap;
Sampler2D m_SheenRoughnessMap;
Sampler2D m_AnisotropyMap;
Sampler2D m_IridescenceMap;
Sampler2D m_IridescenceThicknessMap;
Sampler2D m_DiffuseTransmissionMap;
Sampler2D m_DiffuseTransmissionColorMap;
Sampler2D m_RetroreflectionMap;
Sampler2D m_TransmissionMap;
Sampler2D m_ThicknessMap;
Sampler2D m_SubsurfaceMap;

#ifdef TEXTURE_TRANSFORMS
// Where each texture lies on the surface.
uniform float3x3 m_BaseColorMapTransform;
uniform float3x3 m_MetallicMapTransform;
uniform float3x3 m_RoughnessMapTransform;
uniform float3x3 m_MetallicRoughnessMapTransform;
uniform float3x3 m_SpecularMapTransform;
uniform float3x3 m_GlossinessMapTransform;
uniform float3x3 m_SpecularGlossinessMapTransform;
uniform float3x3 m_NormalMapTransform;
uniform float3x3 m_EmissiveMapTransform;
uniform float3x3 m_SunLightExposureMapTransform;
uniform float3x3 m_SpecularFactorMapTransform;
uniform float3x3 m_SpecularColorMapTransform;
uniform float3x3 m_ClearcoatMapTransform;
uniform float3x3 m_ClearcoatRoughnessMapTransform;
uniform float3x3 m_ClearcoatNormalMapTransform;
uniform float3x3 m_SheenColorMapTransform;
uniform float3x3 m_SheenRoughnessMapTransform;
uniform float3x3 m_AnisotropyMapTransform;
uniform float3x3 m_IridescenceMapTransform;
uniform float3x3 m_IridescenceThicknessMapTransform;
uniform float3x3 m_DiffuseTransmissionMapTransform;
uniform float3x3 m_DiffuseTransmissionColorMapTransform;
uniform float3x3 m_RetroreflectionMapTransform;
uniform float3x3 m_TransmissionMapTransform;
uniform float3x3 m_ThicknessMapTransform;
uniform float3x3 m_SubsurfaceMapTransform;
uniform float3x3 m_LightMapTransform;
uniform int m_BaseColorMapTexCoord;
uniform int m_MetallicMapTexCoord;
uniform int m_RoughnessMapTexCoord;
uniform int m_MetallicRoughnessMapTexCoord;
uniform int m_SpecularMapTexCoord;
uniform int m_GlossinessMapTexCoord;
uniform int m_SpecularGlossinessMapTexCoord;
uniform int m_NormalMapTexCoord;
uniform int m_EmissiveMapTexCoord;
uniform int m_SunLightExposureMapTexCoord;
uniform int m_SpecularFactorMapTexCoord;
uniform int m_SpecularColorMapTexCoord;
uniform int m_ClearcoatMapTexCoord;
uniform int m_ClearcoatRoughnessMapTexCoord;
uniform int m_ClearcoatNormalMapTexCoord;
uniform int m_SheenColorMapTexCoord;
uniform int m_SheenRoughnessMapTexCoord;
uniform int m_AnisotropyMapTexCoord;
uniform int m_IridescenceMapTexCoord;
uniform int m_IridescenceThicknessMapTexCoord;
uniform int m_DiffuseTransmissionMapTexCoord;
uniform int m_DiffuseTransmissionColorMapTexCoord;
uniform int m_RetroreflectionMapTexCoord;
uniform int m_TransmissionMapTexCoord;
uniform int m_ThicknessMapTexCoord;
uniform int m_SubsurfaceMapTexCoord;

typealias MapCoord = TextureCoordSets;
#define SAMPLE(coords, name) coords.sample(m_##name, m_##name##Transform, m_##name##TexCoord)
#else
typealias MapCoord = TextureCoord;
#define SAMPLE(coords, name) coords.sample(m_##name)
#endif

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
#if defined(SEPARATE_TEXCOORD) || defined(TEXTURE_TRANSFORMS)
    /** The second coordinates of the mesh, for example for light maps. */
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
#ifdef TRANSMISSION
    /** The size of the object in the world, relative to that of its mesh. */
    public float scale;
#endif
#ifdef HAS_TWO_SIDES
    /** False if the camera sees the back of the mesh. */
    public bool isFrontFace;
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

float4 getBaseColor(SurfaceInput input, MapCoord texCoord) {
    float4 color = input.color;
#ifdef BASECOLORMAP
    color *= SAMPLE(texCoord, BaseColorMap);
#endif
#ifdef HSV_OFFSET
    color.rgb = offsetHsv(color.rgb, m_HSVOffset);
#endif
    return color;
}

float3 readNormal(TangentFrame frame, float3 texel, float scale) {
    float3 normal = texel * 2.0 - 1.0;
#ifdef NORMAL_TYPE
    // The type is -1 for DirectX maps, whose green channel points down.
    normal.y *= NORMAL_TYPE;
#endif
    normal.xy *= scale;
    return frame.isValid ? normalize(frame.fromTangent(normalize(normal))) : frame.normal;
}

float3 getNormal(TangentFrame frame, MapCoord texCoord) {
#ifdef NORMALMAP
#ifdef NORMALSCALE
    float scale = m_NormalScale;
#else
    float scale = 1.0;
#endif
    return readNormal(frame, SAMPLE(texCoord, NormalMap).xyz, scale);
#else
    return frame.normal;
#endif
}

float getIor() {
#ifdef IOR
    return m_Ior;
#else
    return 1.5;
#endif
}

/**
 * Reads the reflectivity of parts that are not metallic.
 */
void readSpecular(inout PbrSurface surface, MapCoord texCoord) {
    float strength = 1.0;
#ifdef SPECULAR_FACTOR
    strength = m_SpecularFactor;
#endif
#ifdef SPECULAR_FACTOR_MAP
    strength *= SAMPLE(texCoord, SpecularFactorMap).a;
#endif
    float3 color = 1.0;
#ifdef SPECULAR_COLOR
    color = m_SpecularColor.rgb;
#endif
#ifdef SPECULAR_COLOR_MAP
    color *= SAMPLE(texCoord, SpecularColorMap).rgb;
#endif
    float ratio = (getIor() - 1.0) / (getIor() + 1.0);
    surface.dielectricSpecular = min(ratio * ratio * color, 1.0) * strength;
    surface.dielectricGrazing = strength;
}

/**
 * Reads the layers on the surface and other optional effects. Each is left out
 * of the shader if its first parameter is not set.
 */
void readLayers(inout PbrSurface surface, TangentFrame frame, MapCoord texCoord,
        float scale) {
#ifdef CLEARCOAT
    surface.clearcoat = m_Clearcoat;
#ifdef CLEARCOAT_MAP
    surface.clearcoat *= SAMPLE(texCoord, ClearcoatMap).r;
#endif
    surface.clearcoatRoughness = m_ClearcoatRoughness;
#ifdef CLEARCOAT_ROUGHNESS_MAP
    surface.clearcoatRoughness *= SAMPLE(texCoord, ClearcoatRoughnessMap).g;
#endif
    surface.clearcoat = saturate(surface.clearcoat);
    surface.clearcoatRoughness = clamp(surface.clearcoatRoughness, 1e-4, 1.0);
#ifdef CLEARCOAT_NORMAL_MAP
    surface.clearcoatNormal = readNormal(frame, SAMPLE(texCoord, ClearcoatNormalMap).xyz,
            m_ClearcoatNormalScale);
#endif
#endif

#ifdef SHEEN
    surface.sheenColor = m_SheenColor.rgb;
#ifdef SHEEN_COLOR_MAP
    surface.sheenColor *= SAMPLE(texCoord, SheenColorMap).rgb;
#endif
    surface.sheenRoughness = m_SheenRoughness;
#ifdef SHEEN_ROUGHNESS_MAP
    surface.sheenRoughness *= SAMPLE(texCoord, SheenRoughnessMap).a;
#endif
    // Smoother fibers would only shine in single pixels.
    surface.sheenRoughness = clamp(surface.sheenRoughness, 0.1, 1.0);
#endif

#ifdef ANISOTROPY
    float2 direction = float2(cos(m_AnisotropyRotation), sin(m_AnisotropyRotation));
    surface.anisotropy = m_AnisotropyStrength;
#ifdef ANISOTROPY_MAP
    float3 anisotropy = SAMPLE(texCoord, AnisotropyMap).rgb;
    surface.anisotropy *= anisotropy.b;
    float2 mapped = anisotropy.rg * 2.0 - 1.0;
    direction = float2(direction.x * mapped.x - direction.y * mapped.y,
            direction.y * mapped.x + direction.x * mapped.y);
#endif
    // The direction has to lie in the plane of the normal with its details.
    float3 tangent = frame.tangent * direction.x + frame.bitangent * direction.y;
    tangent -= surface.normal * dot(tangent, surface.normal);
    float lengthSquared = dot(tangent, tangent);
    if (!frame.isValid || lengthSquared < 1e-6) {
        surface.anisotropy = 0.0;
        tangent = getPerpendicular(surface.normal);
        lengthSquared = dot(tangent, tangent);
    }
    surface.anisotropy = saturate(surface.anisotropy);
    surface.anisotropyTangent = tangent * rsqrt(lengthSquared);
    surface.anisotropyBitangent = cross(surface.normal, surface.anisotropyTangent);
#endif

#ifdef IRIDESCENCE
    surface.iridescence = m_Iridescence;
#ifdef IRIDESCENCE_MAP
    surface.iridescence *= SAMPLE(texCoord, IridescenceMap).r;
#endif
    surface.iridescence = saturate(surface.iridescence);
    surface.iridescenceIor = m_IridescenceIor;
    surface.iridescenceThickness = m_IridescenceThicknessMax;
#ifdef IRIDESCENCE_THICKNESS_MAP
    surface.iridescenceThickness = lerp(m_IridescenceThicknessMin, m_IridescenceThicknessMax,
            SAMPLE(texCoord, IridescenceThicknessMap).g);
#endif
#endif

#ifdef DIFFUSE_TRANSMISSION
    surface.diffuseTransmission = m_DiffuseTransmission;
#ifdef DIFFUSE_TRANSMISSION_MAP
    surface.diffuseTransmission *= SAMPLE(texCoord, DiffuseTransmissionMap).a;
#endif
    surface.diffuseTransmission = saturate(surface.diffuseTransmission);
    surface.diffuseTransmissionColor = m_DiffuseTransmissionColor.rgb;
#ifdef DIFFUSE_TRANSMISSION_COLOR_MAP
    surface.diffuseTransmissionColor *= SAMPLE(texCoord, DiffuseTransmissionColorMap).rgb;
#endif
#endif

#ifdef RETROREFLECTION
    surface.retroreflection = m_Retroreflection;
#ifdef RETROREFLECTION_MAP
    surface.retroreflection *= SAMPLE(texCoord, RetroreflectionMap).r;
#endif
    surface.retroreflection = saturate(surface.retroreflection);
#endif

#ifdef SUBSURFACE
    surface.subsurface = saturate(m_Subsurface);
    surface.translucency = saturate(m_SubsurfaceTranslucency);
#ifdef SUBSURFACE_MAP
    float2 subsurface = SAMPLE(texCoord, SubsurfaceMap).rg;
    surface.subsurface *= subsurface.r;
    surface.translucency *= subsurface.g;
#endif
#endif

#ifdef TRANSMISSION
    surface.transmission = m_Transmission;
#ifdef TRANSMISSION_MAP
    surface.transmission *= SAMPLE(texCoord, TransmissionMap).r;
#endif
    surface.transmission = saturate(surface.transmission);
    surface.volume.thickness = m_Thickness * scale;
#ifdef THICKNESS_MAP
    surface.volume.thickness *= SAMPLE(texCoord, ThicknessMap).g;
#endif
    surface.volume.ior = getIor();
    surface.volume.attenuationColor = m_AttenuationColor.rgb;
    surface.volume.attenuationDistance = m_AttenuationDistance;
    surface.volume.dispersion = m_Dispersion;
#endif
}

float3 getPerpendicular(float3 v) {
    return abs(v.z) < 0.9 ? float3(v.y, -v.x, 0.0) : float3(0.0, v.z, -v.y);
}

float getSunExposure(SurfaceInput input, MapCoord texCoord) {
    float exposure = 1.0;
#ifdef EXPOSUREMAP
    exposure *= SAMPLE(texCoord, SunLightExposureMap).r;
#endif
#ifdef STATIC_SUN_INTENSITY
    exposure *= m_StaticSunIntensity;
#endif
#ifdef USE_VERTEX_COLORS_AS_SUN_INTENSITY
    exposure *= input.sunIntensity;
#endif
    return exposure;
}

float3 getEmission(MapCoord texCoord) {
#if defined(EMISSIVE) || defined(EMISSIVEMAP)
    float4 emissive = 1.0;
#ifdef EMISSIVEMAP
    emissive *= SAMPLE(texCoord, EmissiveMap);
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
    float3 normal = input.normal;
    float4 tangent = input.tangent;
#ifdef HAS_TWO_SIDES
    if (!input.isFrontFace) {
        // Turns the whole tangent frame around, so the light on the back is
        // that of a surface that faces the other way.
        normal = -normal;
        tangent = -tangent;
    }
#endif
    surface = PbrSurface(input.position, normal, getDirectionToCamera(input.position));
#ifdef EXPLICIT_GRADIENTS
    surface.normalDx = input.normalDx;
    surface.normalDy = input.normalDy;
#endif
    TangentFrame frame = TangentFrame(surface.geometryNormal, tangent);
#ifdef TEXTURE_TRANSFORMS
    MapCoord texCoord;
    texCoord.first = getSurfaceTexCoord(input, frame, surface.viewDirection);
    texCoord.second = input.texCoord2;
#else
    MapCoord texCoord = getSurfaceTexCoord(input, frame, surface.viewDirection);
#endif
    float4 baseColor = getBaseColor(input, texCoord);
#ifdef IGNORE_ALPHA
    alpha = 1.0;
#else
    alpha = baseColor.a;
#endif
    surface.normal = getNormal(frame, texCoord);
    surface.sunExposure = getSunExposure(input, texCoord);
    surface.emission = getEmission(texCoord);

    float metallic = max(m_Metallic, 0.0);
    surface.roughness = max(m_Roughness, 1e-4);
#ifdef USE_PACKED_MR
    // red: occlusion, green: roughness, blue: metallic
    float3 packedValues = SAMPLE(texCoord, MetallicRoughnessMap).rgb;
    surface.roughness *= packedValues.g;
    metallic *= packedValues.b;
#else
#ifdef ROUGHNESSMAP
    surface.roughness *= SAMPLE(texCoord, RoughnessMap).r;
#endif
#ifdef METALLICMAP
    metallic *= SAMPLE(texCoord, MetallicMap).r;
#endif
#endif
    surface.albedo = baseColor.rgb;
    surface.metallic = saturate(metallic);
    readSpecular(surface, texCoord);
#ifdef TRANSMISSION
    float scale = input.scale;
#else
    float scale = 1.0;
#endif
    readLayers(surface, frame, texCoord, scale);

#ifdef SPECGLOSSPIPELINE
    float3 specular = m_Specular.rgb;
    float glossiness = m_Glossiness;
#ifdef USE_PACKED_SG
    float4 specularGlossiness = SAMPLE(texCoord, SpecularGlossinessMap);
    specular *= specularGlossiness.rgb;
    glossiness *= specularGlossiness.a;
#else
#ifdef SPECULARMAP
    specular *= SAMPLE(texCoord, SpecularMap).rgb;
#endif
#ifdef GLOSSINESSMAP
    glossiness *= SAMPLE(texCoord, GlossinessMap).r;
#endif
#endif
    // What is reflected at the surface does not reach the diffuse layer.
    surface.albedo *= 1.0 - saturate(max(max(specular.r, specular.g), specular.b));
    surface.metallic = 0.0;
    surface.dielectricSpecular = specular;
    surface.dielectricGrazing = 1.0;
    surface.roughness = 1.0 - glossiness;
#endif
    surface.roughness = clamp(surface.roughness, 1e-4, 1.0);

#ifdef LIGHTMAP
#ifdef SEPARATE_TEXCOORD
    TextureCoord lightCoord = input.texCoord2;
#else
    TextureCoord lightCoord = input.texCoord;
#endif
#ifdef TEXTURE_TRANSFORMS
    lightCoord = lightCoord.transformBy(m_LightMapTransform);
#endif
    float3 lightMap = lightCoord.sample(m_LightMap).rgb;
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
