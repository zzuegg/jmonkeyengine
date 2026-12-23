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
 * STATIC_SUN_INTENSITY, USE_VERTEX_COLORS_AS_SUN_INTENSITY,
 * BRIGHTEN_INDOOR_SHADOWS, SUN_SHADOWS and EXPLICIT_GRADIENTS, see TextureCoord.
 */
module PbrLighting;

import Common.ShaderLib.PBR;
import Common.ShaderLib.Lights;
import Common.ShaderLib.LightProbes;
import Common.ShaderLib.SunShadows;

#if defined(EXPOSUREMAP) || defined(STATIC_SUN_INTENSITY) || defined(USE_VERTEX_COLORS_AS_SUN_INTENSITY)
#define SUN_EXPOSURE
#endif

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
#ifdef EXPLICIT_GRADIENTS
    /** The change of the normal to the next pixel on the right. */
    public float3 normalDx;
    /** The change of the normal to the next pixel above. */
    public float3 normalDy;
#endif

    public float3 albedo;
    public float metallic;
    /** What the parts that are not metallic reflect from the front (F0). */
    public float3 dielectricSpecular;
    public float roughness;
    /** The part of the light from the environment that arrives, 0 to 1. */
    public float occlusion;
    public float3 emission;
    /** Diffuse light from a light map. */
    public float3 bakedLight;
    /** The part of the light of directional lights that arrives. */
    public float sunExposure;

    public __init(float3 position, float3 normal, float3 cameraPosition) {
        this.position = position;
        this.geometryNormal = normalize(normal);
        this.normal = geometryNormal;
#ifdef EXPLICIT_GRADIENTS
        normalDx = 0.0;
        normalDy = 0.0;
#endif
        this.viewDirection = normalize(cameraPosition - position);
        albedo = 1.0;
        metallic = 0.0;
        dielectricSpecular = 0.04;
        roughness = 1.0;
        occlusion = 1.0;
        emission = 0.0;
        bakedLight = 0.0;
        sunExposure = 1.0;
    }

    public float3 getDiffuseColor() {
        return albedo * (1.0 - metallic);
    }

    /**
     * Returns the color of reflections from the front.
     */
    public float3 getSpecularColor() {
        return lerp(dielectricSpecular, albedo, metallic);
    }

    public float getNormalDotView() {
        return clamp(abs(dot(normal, viewDirection)), 0.001, 1.0);
    }
}

/**
 * Returns the squared roughness, increased where the normal changes quickly
 * from pixel to pixel if the material asks for it.
 */
public float getFilteredAlpha(PbrSurface surface) {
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
#ifdef EXPLICIT_GRADIENTS
    float3 dx = surface.normalDx;
    float3 dy = surface.normalDy;
#else
    float3 dx = ddx(surface.normal);
    float3 dy = ddy(surface.normal);
#endif
    alpha = antiAliasSpecular(dx, dy, alpha, strength, threshold);
#endif
    return alpha;
}

/**
 * Computes the light from a surface to the camera, for the lights of this
 * pass.
 */
public float3 shade(PbrSurface surface) {
    float normalDotView = surface.getNormalDotView();
    float3 diffuseColor = surface.getDiffuseColor();
    float3 specularColor = surface.getSpecularColor();
    float alpha = getFilteredAlpha(surface);

    float3 result = 0.0;
    float strongestLocalLight = 0.0;
    LightRange lights = findLights(surface.position);
    for (int i = 0; i < lights.count; i++) {
        LightSample light = lights.sample(i, surface.position);
        light.attenuation *= getSunLight(float(light.type), -light.direction, surface.position,
                surface.geometryNormal);
        Reflection reflection = reflectLight(surface.normal, light.direction,
                surface.viewDirection, normalDotView, specularColor, alpha);
        float3 reflected = diffuseColor * reflection.diffuse + reflection.specular;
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
    probeSurface.diffuseColor = diffuseColor;
    probeSurface.specularColor = specularColor;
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
    return result + environment + diffuseColor * surface.bakedLight + surface.emission;
}
