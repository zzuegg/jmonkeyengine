/**
 * Shows what is behind transparent objects, bent and blurred. See OpaqueScene
 * for the parameters it needs.
 */
module Refraction;

import Common.ShaderLib.OpaqueScene;
import Common.ShaderLib.World;

/**
 * Glass that is thicker than a window, in world space.
 */
public struct Volume {
    /** How far light travels through it, 0 for a thin wall. */
    public float thickness;
    public float ior;
    /** The color of white light after the attenuation distance. */
    public float3 attenuationColor;
    /** 0 if the glass is clear. */
    public float attenuationDistance;
    /** How much colors are bent differently, 1 is strong. */
    public float dispersion;
}

float2 toScreen(float3 worldPosition) {
    float4 clip = mul(g_ViewProjectionMatrix, float4(worldPosition, 1.0));
    return clip.xy / clip.w * 0.5 + 0.5;
}

float3 refractScene(float3 position, float3 viewDirection, float3 normal, float thickness,
        float ior, float level) {
    float2 start = toScreen(position);
    if (thickness <= 0.0) {
        return getOpaqueSceneColor(start, level);
    }
    // Bumps can turn the normal away from the camera.
    normal = normalize(normal - viewDirection * min(dot(normal, viewDirection), 0.0));
    float3 ray = refract(-viewDirection, normal, 1.0 / max(ior, 1.0));
    return getRefractedColor(start, toScreen(position + ray * thickness),
            dot(position - g_CameraPosition, g_CameraDirection), level);
}

/**
 * Returns the light that reaches a point from behind. Only works if
 * isOpaqueSceneAvailable().
 *
 * @param viewDirection from the point to the camera
 * @param roughness 0 to 1
 */
public float3 getRefractedLight(float3 position, float3 viewDirection, float3 normal,
        float roughness, Volume volume) {
    float level = getOpaqueSceneBlur(roughness, volume.ior);
#ifdef DISPERSION
    float spread = (volume.ior - 1.0) * 0.025 * volume.dispersion;
    return float3(
            refractScene(position, viewDirection, normal, volume.thickness, volume.ior - spread, level).r,
            refractScene(position, viewDirection, normal, volume.thickness, volume.ior, level).g,
            refractScene(position, viewDirection, normal, volume.thickness, volume.ior + spread, level).b);
#else
    return refractScene(position, viewDirection, normal, volume.thickness, volume.ior, level);
#endif
}

/**
 * Returns the part of the light that a volume does not absorb, by Beer and
 * Lambert.
 */
public float3 getVolumeTransmittance(Volume volume) {
    if (volume.attenuationDistance <= 0.0) {
        return 1.0;
    }
    return pow(max(volume.attenuationColor, 1e-5), volume.thickness / volume.attenuationDistance);
}
