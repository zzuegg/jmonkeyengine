/**
 * Lights physically based surfaces with the lights and light probes of the
 * scene. A material fills in a PbrSurface and calls shade():
 *
 *     PbrSurface surface = PbrSurface(position, normal, getDirectionToCamera(position));
 *     surface.albedo = m_ColorMap.Sample(texCoord).rgb;
 *     surface.roughness = 0.4;
 *     return float4(shade(surface), 1);
 *
 * Defines: those of Lights and LightProbes, SPECULAR_AA,
 * SPECULAR_AA_SCREEN_SPACE_VARIANCE, SPECULAR_AA_THRESHOLD, EXPOSUREMAP,
 * STATIC_SUN_INTENSITY, USE_VERTEX_COLORS_AS_SUN_INTENSITY,
 * BRIGHTEN_INDOOR_SHADOWS, SUN_SHADOWS, LAMP_SHADOWS, GLOBAL_ILLUMINATION and EXPLICIT_GRADIENTS, see TextureCoord.
 * Terrain says EXPOSURE instead of INTENSITY. For the
 * optional parts of a surface: CLEARCOAT, SHEEN, ANISOTROPY, IRIDESCENCE,
 * DIFFUSE_TRANSMISSION, RETROREFLECTION and TRANSMISSION, for which see also
 * Refraction.
 */
module PbrLighting;

import Common.ShaderLib.PBR;
import Common.ShaderLib.Lights;
import Common.ShaderLib.AreaLights;
import Common.ShaderLib.AreaShadows;
import Common.ShaderLib.GlobalIllumination;
import Common.ShaderLib.LightProbes;
import Common.ShaderLib.LampShadows;
import Common.ShaderLib.SunShadows;
import Common.ShaderLib.PbrLayers;
#ifdef TRANSMISSION
import Common.ShaderLib.OpaqueScene;
import Common.ShaderLib.Refraction;
#endif

#if defined(EXPOSUREMAP) || defined(STATIC_SUN_INTENSITY) || defined(USE_VERTEX_COLORS_AS_SUN_INTENSITY) \
        || defined(STATIC_SUN_EXPOSURE) || defined(USE_VERTEX_COLORS_AS_SUN_EXPOSURE)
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
    /**
     * The normal of the mesh. If light can pass the surface, it has to be on
     * the side of the camera.
     */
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
    /** What the parts that are not metallic reflect at grazing angles (F90). */
    public float dielectricGrazing;
    public float roughness;
    /** The part of the light from the environment that arrives, 0 to 1. */
    public float occlusion;
    public float3 emission;
    /** Diffuse light from a light map. */
    public float3 bakedLight;
    /** The part of the light of directional lights that arrives. */
    public float sunExposure;
#ifdef CLEARCOAT
    /** The strength of a transparent coat over the surface, 0 to 1. */
    public float clearcoat;
    public float clearcoatRoughness;
    public float3 clearcoatNormal;
#endif
#ifdef SHEEN
    /** The color of fibers that stand up from the surface, as in velvet. */
    public float3 sheenColor;
    public float sheenRoughness;
#endif
#ifdef ANISOTROPY
    /** How much longer highlights are along the tangent, 0 to 1. */
    public float anisotropy;
    public float3 anisotropyTangent;
    public float3 anisotropyBitangent;
#endif
#ifdef IRIDESCENCE
    /** The strength of the colors of a thin film, 0 to 1. */
    public float iridescence;
    public float iridescenceIor;
    /** In nanometers. */
    public float iridescenceThickness;
#endif
#ifdef DIFFUSE_TRANSMISSION
    /** The part of the diffuse light that leaves on the other side. */
    public float diffuseTransmission;
    public float3 diffuseTransmissionColor;
#endif
#ifdef SUBSURFACE
    /** How far light spreads below the surface compared to the profile, 0 to 1. */
    public float subsurface;
    /** 0 where the object is thick, 1 where it is very thin. */
    public float translucency;
#endif
#ifdef RETROREFLECTION
    /** The part of the reflection that returns to the light, 0 to 1. */
    public float retroreflection;
#endif
#ifdef TRANSMISSION
    /** The part of the light that passes instead of reaching the diffuse layer. */
    public float transmission;
    public Volume volume;
#endif

    public __init(float3 position, float3 normal, float3 viewDirection) {
        this.position = position;
        this.geometryNormal = normalize(normal);
        this.normal = geometryNormal;
#ifdef EXPLICIT_GRADIENTS
        normalDx = 0.0;
        normalDy = 0.0;
#endif
        this.viewDirection = viewDirection;
        albedo = 1.0;
        metallic = 0.0;
        dielectricSpecular = 0.04;
        dielectricGrazing = 1.0;
        roughness = 1.0;
        occlusion = 1.0;
        emission = 0.0;
        bakedLight = 0.0;
        sunExposure = 1.0;
#ifdef CLEARCOAT
        clearcoat = 0.0;
        clearcoatRoughness = 0.0;
        clearcoatNormal = geometryNormal;
#endif
#ifdef SHEEN
        sheenColor = 0.0;
        sheenRoughness = 0.0;
#endif
#ifdef ANISOTROPY
        anisotropy = 0.0;
        anisotropyTangent = 0.0;
        anisotropyBitangent = 0.0;
#endif
#ifdef IRIDESCENCE
        iridescence = 0.0;
        iridescenceIor = 1.3;
        iridescenceThickness = 400.0;
#endif
#ifdef DIFFUSE_TRANSMISSION
        diffuseTransmission = 0.0;
        diffuseTransmissionColor = 1.0;
#endif
#ifdef SUBSURFACE
        subsurface = 0.0;
        translucency = 0.0;
#endif
#ifdef RETROREFLECTION
        retroreflection = 0.0;
#endif
#ifdef TRANSMISSION
        transmission = 0.0;
        volume.thickness = 0.0;
        volume.ior = 1.5;
        volume.attenuationColor = 1.0;
        volume.attenuationDistance = 0.0;
        volume.dispersion = 0.0;
#endif
    }

    public float3 getDiffuseColor() {
        return getDiffuseColor(albedo);
    }

    /**
     * Returns the part of a color that belongs to the diffuse layer, and not to
     * metal or glass.
     */
    public float3 getDiffuseColor(float3 color) {
#ifdef TRANSMISSION
        return color * (1.0 - metallic) * (1.0 - transmission);
#else
        return color * (1.0 - metallic);
#endif
    }

    /**
     * Returns the color of reflections from the front.
     */
    public float3 getSpecularColor() {
        return lerp(dielectricSpecular, albedo, metallic);
    }

    /**
     * Returns the color of reflections at grazing angles.
     */
    public float getGrazingColor() {
        return lerp(dielectricGrazing, 1.0, metallic);
    }

    public float getNormalDotView() {
        return clampCosine(dot(normal, viewDirection));
    }
}

float clampCosine(float cosine) {
    return clamp(abs(cosine), 0.001, 1.0);
}

/**
 * Widens highlights where the normal changes much from pixel to pixel.
 */
float antiAlias(PbrSurface surface, float alpha, float3 normal) {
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
    float3 dx = ddx(normal);
    float3 dy = ddy(normal);
#endif
    return antiAliasSpecular(dx, dy, alpha, strength, threshold);
#else
    return alpha;
#endif
}

/**
 * Returns the squared roughness, increased where the normal changes quickly
 * from pixel to pixel if the material asks for it.
 */
public float getFilteredAlpha(PbrSurface surface) {
    return antiAlias(surface, surface.roughness * surface.roughness, surface.normal);
}

/**
 * The light that the layers of a surface send to the camera.
 */
struct Layers {
    float3 diffuse;
    float3 specular;
#ifdef SHEEN
    float3 sheen;
    /** The part of the light that passes the fibers. */
    float belowSheen;
#endif
#ifdef CLEARCOAT
    float3 clearcoat;
#endif

    /**
     * @param belowClearcoat the part of the light that passes the clear coat
     */
    float3 combine(float belowClearcoat) {
        float3 result = diffuse + specular;
#ifdef SHEEN
        result = result * belowSheen + sheen;
#endif
#ifdef CLEARCOAT
        result = result * belowClearcoat + clearcoat;
#endif
        return result;
    }
}

#ifdef CLEARCOAT
// What a coat with an index of refraction of 1.5 reflects from the front.
static const float CLEARCOAT_F0 = 0.04;
#endif

/**
 * The properties of a surface that all lights share.
 */
struct Shading {
    PbrSurface surface;
    float normalDotView;
    float3 diffuseColor;
    float3 specularColor;
    float grazingColor;
    float alpha;
#ifdef ANISOTROPY
    float2 anisotropicAlpha;
#endif
#ifdef SHEEN
    float sheenAlbedoOfView;
#endif
#ifdef CLEARCOAT
    float clearcoatNormalDotView;
    float clearcoatAlpha;
#endif
    /** The part of the light that passes the clear coat on its way out. */
    float belowClearcoat;

    __init(PbrSurface surface) {
        this.surface = surface;
        normalDotView = surface.getNormalDotView();
        diffuseColor = surface.getDiffuseColor();
        specularColor = surface.getSpecularColor();
        grazingColor = surface.getGrazingColor();
        alpha = surface.roughness * surface.roughness;
#ifdef IRIDESCENCE
        float3 reflected = fresnelIridescent(surface.iridescenceIor,
                surface.iridescenceThickness, normalDotView, specularColor);
        specularColor = lerp(specularColor, fresnelToF0(reflected, normalDotView),
                surface.iridescence);
#endif
#ifdef ANISOTROPY
        anisotropicAlpha = float2(lerp(alpha, 1.0, surface.anisotropy * surface.anisotropy),
                alpha);
        anisotropicAlpha.x = antiAlias(surface, anisotropicAlpha.x, surface.normal);
        anisotropicAlpha.y = antiAlias(surface, anisotropicAlpha.y, surface.normal);
#endif
        alpha = getFilteredAlpha(surface);
#ifdef SHEEN
        sheenAlbedoOfView = sheenAlbedo(normalDotView, surface.sheenRoughness);
#endif
        belowClearcoat = 1.0;
#ifdef CLEARCOAT
        clearcoatNormalDotView
                = clampCosine(dot(surface.clearcoatNormal, surface.viewDirection));
        clearcoatAlpha = antiAlias(surface,
                surface.clearcoatRoughness * surface.clearcoatRoughness, surface.clearcoatNormal);
        belowClearcoat -= surface.clearcoat
                * fresnel(clearcoatNormalDotView, CLEARCOAT_F0).x;
#endif
    }

#ifdef SHEEN
    float getBelowSheen(float albedo) {
        float3 color = surface.sheenColor;
        return 1.0 - max(max(color.r, color.g), color.b) * albedo;
    }
#endif

    /**
     * Computes the reflection of a light with a color of 1.
     */
    Layers shadeLight(float3 lightDirection) {
        float3 normal = surface.normal;
        float3 view = surface.viewDirection;
#ifdef ANISOTROPY
        Reflection reflection = reflectLightAnisotropic(surface.anisotropyTangent,
                surface.anisotropyBitangent, normal, lightDirection, view, normalDotView,
                specularColor, anisotropicAlpha, grazingColor);
#else
        Reflection reflection = reflectLight(normal, lightDirection, view, normalDotView,
                specularColor, alpha, grazingColor);
#endif
#ifdef RETROREFLECTION
        // The reflection of a mirror, seen from where the mirror sends it.
        Reflection returned = reflectLight(normal, lightDirection, reflect(-view, normal),
                normalDotView, specularColor, alpha, grazingColor);
        reflection.specular = lerp(reflection.specular, returned.specular,
                surface.retroreflection);
#endif

        Layers result;
        result.diffuse = diffuseColor * reflection.diffuse;
        result.specular = reflection.specular;
#ifdef DIFFUSE_TRANSMISSION
        float fromBehind = max(-dot(normal, lightDirection), 0.0) / PI;
        result.diffuse = lerp(result.diffuse, surface.getDiffuseColor(
                surface.diffuseTransmissionColor) * fromBehind, surface.diffuseTransmission);
#endif
#ifdef SHEEN
        result.belowSheen = getBelowSheen(max(sheenAlbedoOfView,
                sheenAlbedo(clampCosine(dot(normal, lightDirection)), surface.sheenRoughness)));
        result.sheen = surface.sheenColor * reflectLightSheen(normal, lightDirection, view,
                normalDotView, surface.sheenRoughness);
#endif
#ifdef CLEARCOAT
        result.clearcoat = surface.clearcoat * reflectLight(surface.clearcoatNormal,
                lightDirection, view, clearcoatNormalDotView, CLEARCOAT_F0, clearcoatAlpha)
                .specular;
#endif
        return result;
    }

#if defined(AREA_LIGHTS) && defined(CLUSTERED_LIGHTS)
    /**
     * Computes the reflection of a light with a size and a color of 1.
     *
     * @param area the same light
     */
    Layers shadeArea(AreaView light, AreaLight area) {
        float3 normal = surface.normal;
        float3 view = surface.viewDirection;
#ifdef ANISOTROPY
        // Long highlights are only as large as they should be.
        float roughness = pow(anisotropicAlpha.x * anisotropicAlpha.y, 0.25);
#else
        float roughness = sqrt(alpha);
#endif
        float2 share;
        float reflection = light.getReflection(normal, view, roughness, share);
#ifdef RETROREFLECTION
        float2 returnedShare;
        reflection = lerp(reflection, light.getReflection(normal, reflect(-view, normal), roughness,
                returnedShare), surface.retroreflection);
#endif
        float3 reflected = specularColor * share.x + grazingColor * share.y;

        float diffuse = light.getDiffuse(normal);
        float2 lit = 1.0;
#if !defined(SHEEN) && !defined(CLEARCOAT)
        // No need to look for shadows on the back.
        if (diffuse + reflection > 0.0)
#endif
        {
            lit = getAreaShadow(area, surface.position, surface.geometryNormal, normal, view, roughness, 0.0);
        }

        Layers result;
        result.diffuse = diffuseColor * (1.0 - reflected) * (lit.x * diffuse);
        result.specular = reflected * (lit.y * reflection);
#ifdef DIFFUSE_TRANSMISSION
        float behind = light.getDiffuse(-normal);
        if (behind > 0.0) {
            behind *= getAreaShadow(area, surface.position, -surface.geometryNormal, -normal, -normal, 1.0, 0.0).x;
        }
        result.diffuse = lerp(result.diffuse, surface.getDiffuseColor(surface.diffuseTransmissionColor)
                * behind, surface.diffuseTransmission);
#endif
#ifdef SHEEN
        result.belowSheen = getBelowSheen(sheenAlbedoOfView);
        float2 sheenShare;
        result.sheen = surface.sheenColor * (lit.x * sheenAlbedoOfView)
                * light.getReflection(normal, view, surface.sheenRoughness, sheenShare);
#endif
#ifdef CLEARCOAT
        float2 clearcoatShare;
        float clearcoat = light.getReflection(surface.clearcoatNormal, view, sqrt(clearcoatAlpha), clearcoatShare);
        result.clearcoat = surface.clearcoat * (lit.y * clearcoat) * (CLEARCOAT_F0 * clearcoatShare.x + clearcoatShare.y);
#endif
        return result;
    }
#endif

#ifdef TRANSMISSION
    /**
     * Returns the part of the light from behind that reaches the camera.
     */
    float3 getTransmittance() {
        float3 reflected = environmentBrdf(specularColor, surface.roughness, normalDotView,
                grazingColor);
        float3 result = surface.transmission * (1.0 - surface.metallic) * surface.albedo
                * getVolumeTransmittance(surface.volume) * saturate(1.0 - reflected)
                * belowClearcoat;
#ifdef SHEEN
        result *= getBelowSheen(sheenAlbedoOfView);
#endif
        return result;
    }
#endif

    /**
     * Computes the reflection of the light from light probes, and of bounced
     * light where it is known.
     *
     * @param probeStrength how much of the light of the light probes arrives
     */
    Layers shadeEnvironment(float probeStrength) {
        Environment environment = Environment(surface.position, surface.geometryNormal);
        float3 normal = surface.normal;
        float3 view = surface.viewDirection;
        float occlusion = saturate(surface.occlusion);

        Layers result;
        float3 probeLight = environment.getDiffuse(normal);
        float4 bounced = getBouncedLight(surface.position, normal, view);
        result.diffuse = lerp(probeLight * probeStrength, bounced.rgb, bounced.a) * diffuseColor;
#ifdef DIFFUSE_TRANSMISSION
        float4 bouncedBehind = getBouncedLight(surface.position, -normal, view);
        float3 lightBehind = lerp(environment.getDiffuse(-normal) * probeStrength, bouncedBehind.rgb,
                bouncedBehind.a);
        result.diffuse = lerp(result.diffuse, surface.getDiffuseColor(
                surface.diffuseTransmissionColor) * lightBehind, surface.diffuseTransmission);
#endif
        // Where less light arrives than at the light probe, there is less to reflect too.
        static const float3 LUMINANCE = float3(0.2126, 0.7152, 0.0722);
        float share = dot(bounced.rgb, LUMINANCE) / max(dot(probeLight, LUMINANCE), 1e-4);
        float reflectionStrength = probeStrength * lerp(1.0, saturate(share), bounced.a);
        result.diffuse *= occlusion;

        float3 mirrorNormal = normal;
#ifdef ANISOTROPY
        // Highlights are long because the normals differ along the tangent.
        // Bending the normal to the camera imitates that with one sample.
        float3 bitangent = surface.anisotropyBitangent;
        float3 bent = cross(cross(bitangent, view), bitangent);
        float bend = 1.0 - surface.anisotropy * (1.0 - surface.roughness);
        bend *= bend;
        mirrorNormal = normalize(lerp(bent, normal, bend * bend));
#endif
        float3 mirrored = environment.getReflection(view, mirrorNormal, surface.roughness);
#ifdef RETROREFLECTION
        mirrored = lerp(mirrored, environment.getLightFrom(view, surface.roughness),
                surface.retroreflection);
#endif
        result.specular = mirrored * reflectionStrength * specularOcclusion(occlusion, surface.roughness, normalDotView)
                * environmentBrdf(specularColor, surface.roughness, normalDotView, grazingColor);
#ifdef SHEEN
        result.belowSheen = getBelowSheen(sheenAlbedoOfView);
        result.sheen = surface.sheenColor * sheenAlbedoOfView * occlusion * reflectionStrength
                * environment.getReflection(view, normal, surface.sheenRoughness);
#endif
#ifdef CLEARCOAT
        float roughness = surface.clearcoatRoughness;
        result.clearcoat = surface.clearcoat * reflectionStrength
                * environment.getReflection(view, surface.clearcoatNormal, roughness)
                * specularOcclusion(occlusion, roughness, clearcoatNormalDotView)
                * environmentBrdf(CLEARCOAT_F0, roughness, clearcoatNormalDotView);
#endif
        return result;
    }
}

/**
 * Computes the light from a surface to the camera, for the lights of this
 * pass.
 */
public float3 shade(PbrSurface surface) {
    LightFromBehind behind;
    float3 result = shade(surface, behind);
    return result + behind.light;
}

/**
 * What a surface lets through to the camera, in the first light pass. It is 0
 * in the other ones, and if the surface is opaque.
 */
public struct LightFromBehind {
    /** The part of the light from behind that passes. */
    public float3 transmittance;
    /** The light that passes, 0 if it is not known. */
    public float3 light;
    /** Whether the opaque scene could be read. If not, blending has to add the light. */
    public bool isKnown;
}

/**
 * Computes the light from a surface to the camera, for the lights of this
 * pass.
 *
 * @param behind receives the light from behind, which the result doesn't
 *     contain
 */
public float3 shade(PbrSurface surface, out LightFromBehind behind) {
    behind.transmittance = 0.0;
    behind.light = 0.0;
    behind.isKnown = false;
    Shading shading = Shading(surface);
    float3 result = 0.0;
    float strongestLocalLight = 0.0;
    LightRange lights = findLights(surface.position);
    for (int i = 0; i < lights.count; i++) {
#if defined(AREA_LIGHTS) && defined(CLUSTERED_LIGHTS)
        AreaLight area;
        if (readAreaLight(lights, i, area)) {
            AreaView view = AreaView(area, surface.position);
            if (any(view.color > 0.0)) {
                result += shading.shadeArea(view, area).combine(shading.belowClearcoat) * view.color;
            }
            continue;
        }
#endif
        LightSample light = lights.sample(i, surface.position);
        light.attenuation *= getSunLight(float(light.type), -light.direction, surface.position,
                surface.geometryNormal);
        if (light.attenuation > 0.0) {
            light.color *= getLampLight(light.shadowMap, light.fromLight, surface.geometryNormal, 0.0);
        }
        float3 reflected = shading.shadeLight(light.direction).combine(shading.belowClearcoat);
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

    float probeStrength = 1.0;
#ifdef SUN_EXPOSURE
#ifdef BRIGHTEN_INDOOR_SHADOWS
    float darkest = 0.0833;
#else
    float darkest = 0.0533;
#endif
    probeStrength = max(max(surface.sunExposure, strongestLocalLight), darkest);
#endif
    Layers environmentLayers = shading.shadeEnvironment(probeStrength);
    float3 environment = environmentLayers.combine(shading.belowClearcoat);
    float3 baked = shading.diffuseColor * surface.bakedLight;
#ifdef DIFFUSE_TRANSMISSION
    baked *= 1.0 - surface.diffuseTransmission;
#endif
#ifdef SHEEN
    baked *= environmentLayers.belowSheen;
#endif
#ifdef TRANSMISSION
    behind.transmittance = shading.getTransmittance();
    behind.isKnown = isOpaqueSceneAvailable();
    if (behind.isKnown) {
        behind.light = behind.transmittance * getRefractedLight(surface.position,
                surface.viewDirection, surface.normal, surface.roughness, surface.volume);
    }
#endif
    return result + environment + (baked + surface.emission) * shading.belowClearcoat;
}
