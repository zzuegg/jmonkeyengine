/**
 * Lights physically based surfaces with the lights and light probes of the
 * scene. A material fills in a PbrSurface and calls shade():
 *
 *     PbrSurface surface = PbrSurface(position, normal, cameraPosition);
 *     surface.albedo = m_ColorMap.Sample(texCoord).rgb;
 *     surface.roughness = 0.4;
 *     return float4(shade(surface), 1);
 *
 * Defines: those of Lights and LightProbes, SPECULAR_AA,
 * SPECULAR_AA_SCREEN_SPACE_VARIANCE, SPECULAR_AA_THRESHOLD, EXPOSUREMAP,
 * STATIC_SUN_INTENSITY, USE_VERTEX_COLORS_AS_SUN_INTENSITY and
 * BRIGHTEN_INDOOR_SHADOWS.
 */
module PbrLighting;

import Common.ShaderLib.PBR;
import Common.ShaderLib.Lights;
import Common.ShaderLib.LightProbes;

#if defined(EXPOSUREMAP) || defined(STATIC_SUN_INTENSITY) || defined(USE_VERTEX_COLORS_AS_SUN_INTENSITY)
#define SUN_EXPOSURE
#endif

// Lights that do not fit into one pass are added in more passes. Emission and
// indirect light belong to the first one.
uniform bool g_IsFirstLightPass;
#ifdef SPECULAR_AA_SCREEN_SPACE_VARIANCE
uniform float m_SpecularAASigma;
#endif
#ifdef SPECULAR_AA_THRESHOLD
uniform float m_SpecularAAKappa;
#endif

/**
 * A point on a surface, in world space.
 */
public struct PbrSurface {
    public float3 position;
    /** From the point to the camera, with a length of 1. */
    public float3 viewDirection;
    /** The normal of the mesh. */
    public float3 geometryNormal;
    /** The normal with the details of a normal map. */
    public float3 normal;

    public float3 albedo;
    public float metallic;
    public float roughness;
    /** The part of the light from the environment that arrives, 0 to 1. */
    public float occlusion;
    public float3 emission;
    /** Diffuse light from a light map. */
    public float3 bakedLight;
    /** The part of the light of directional lights that arrives. */
    public float sunExposure;

    /** Derived from albedo and metallic by setMetallic(). */
    public float3 diffuseColor;
    /** The color of reflections from the front, also known as F0. */
    public float3 specularColor;

    public __init(float3 position, float3 normal, float3 cameraPosition) {
        this.position = position;
        this.geometryNormal = normalize(normal);
        this.normal = geometryNormal;
        this.viewDirection = normalize(cameraPosition - position);
        albedo = 1.0;
        metallic = 0.0;
        roughness = 1.0;
        occlusion = 1.0;
        emission = 0.0;
        bakedLight = 0.0;
        sunExposure = 1.0;
        diffuseColor = 1.0;
        specularColor = 0.04;
    }

    /**
     * Sets the colors of a surface that is metallic to some degree. Other
     * materials reflect 4% of the light from the front.
     */
    [mutating]
    public void setMetallic(float3 albedo, float metallic) {
        this.albedo = albedo;
        this.metallic = metallic;
        diffuseColor = albedo * (1.0 - metallic);
        specularColor = lerp(0.04, albedo, metallic);
    }

    /**
     * Sets the colors of a surface with separate colors for its reflections.
     */
    [mutating]
    public void setSpecular(float3 albedo, float3 specularColor) {
        this.albedo = albedo;
        this.specularColor = specularColor;
        float strongest = max(max(specularColor.r, specularColor.g), specularColor.b);
        diffuseColor = albedo * (1.0 - saturate(strongest));
    }

    public float getNormalDotView() {
        return clamp(abs(dot(normal, viewDirection)), 0.001, 1.0);
    }
}

/**
 * Computes the light from a surface to the camera, for the lights of this
 * pass.
 */
public float3 shade(PbrSurface surface) {
    float normalDotView = surface.getNormalDotView();
    float alpha = surface.roughness * surface.roughness;
#ifdef SPECULAR_AA
#ifdef SPECULAR_AA_SCREEN_SPACE_VARIANCE
    float strength = m_SpecularAASigma;
#else
    float strength = 1.0;
#endif
#ifdef SPECULAR_AA_THRESHOLD
    float threshold = m_SpecularAAKappa;
#else
    float threshold = 0.18;
#endif
    alpha = antiAliasSpecular(surface.normal, alpha, strength, threshold);
#endif

    float3 result = 0.0;
    float strongestLocalLight = 0.0;
    for (int i = 0; i < getLightCount(); i++) {
        LightSample light = sampleLight(i, surface.position);
        Reflection reflection = reflectLight(surface.normal, light.direction,
                surface.viewDirection, normalDotView, surface.specularColor, alpha);
        float3 reflected = surface.diffuseColor * reflection.diffuse + reflection.specular;
#ifdef SUN_EXPOSURE
        if (light.type == LightType::Directional) {
            reflected *= surface.sunExposure;
        } else {
            strongestLocalLight = max(strongestLocalLight, saturate(light.attenuation));
        }
#endif
        result += reflected * light.color * light.attenuation;
    }
    if (!g_IsFirstLightPass) {
        return result;
    }

    ProbeSurface probeSurface;
    probeSurface.position = surface.position;
    probeSurface.viewDirection = surface.viewDirection;
    probeSurface.normal = surface.normal;
    probeSurface.geometryNormal = surface.geometryNormal;
    probeSurface.normalDotView = normalDotView;
    probeSurface.roughness = surface.roughness;
    probeSurface.diffuseColor = surface.diffuseColor;
    probeSurface.specularColor = surface.specularColor;
    probeSurface.occlusion = surface.occlusion;
    float3 environment = reflectEnvironment(probeSurface);
#ifdef SUN_EXPOSURE
#ifdef BRIGHTEN_INDOOR_SHADOWS
    float darkest = 0.0833;
#else
    float darkest = 0.0533;
#endif
    environment *= max(max(surface.sunExposure, strongestLocalLight), darkest);
#endif
    return result + environment + surface.diffuseColor * surface.bakedLight + surface.emission;
}
