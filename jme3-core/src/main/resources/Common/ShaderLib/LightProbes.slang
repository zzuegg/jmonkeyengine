/**
 * The light from the environment, as the closest light probes captured it.
 *
 * Defines: NB_PROBES, USE_AMBIENT_LIGHT, HORIZON_FADE.
 */
module LightProbes;

import Common.ShaderLib.PBR;

#ifndef NB_PROBES
#define NB_PROBES 0
#endif

#if NB_PROBES >= 1
uniform float4x4 g_LightProbeData;
uniform float3 g_ShCoeffs[9];
SamplerCube g_PrefEnvMap;
#endif
#if NB_PROBES >= 2
uniform float4x4 g_LightProbeData2;
uniform float3 g_ShCoeffs2[9];
SamplerCube g_PrefEnvMap2;
#endif
#if NB_PROBES >= 3
uniform float4x4 g_LightProbeData3;
uniform float3 g_ShCoeffs3[9];
SamplerCube g_PrefEnvMap3;
#endif
#ifdef USE_AMBIENT_LIGHT
uniform float4 g_AmbientLightColor;
#endif

/**
 * The properties of a surface that decide how it reflects its environment.
 */
public struct ProbeSurface {
    public float3 position;
    public float3 viewDirection;
    public float3 normal;
    /** The normal without a normal map. */
    public float3 geometryNormal;
    public float normalDotView;
    public float roughness;
    public float3 diffuseColor;
    public float3 specularColor;
    public float occlusion;
}

float3x3 inverse(float3x3 m) {
    float3 a = cross(m[1], m[2]);
    float3 b = cross(m[2], m[0]);
    float3 c = cross(m[0], m[1]);
    return transpose(float3x3(a, b, c)) / dot(m[0], a);
}

float3 safeReciprocal(float3 value) {
    float3 limit = select(value < 0.0, float3(-1e-6), float3(1e-6));
    return 1.0 / select(abs(value) < 1e-6, limit, value);
}

/**
 * One light probe.
 */
struct Probe {
    float3x3 toLocal;
    float3 position;
    /** Half the size of a box probe. */
    float3 scale;
    bool isBox;
    float inverseRadius;
    float mipMapCount;
    bool isEnabled;

    /**
     * Reads the matrix that LightProbe builds. Its first three columns are the
     * rotation with the scale in the last row, and the last column is the
     * position with the number of mip maps + 1 / radius.
     */
    __init(float4x4 data) {
        position = float3(data[0][3], data[1][3], data[2][3]);
        isBox = data[3][0] != 0.0;
        toLocal = isBox ? inverse((float3x3) data) : float3x3(1, 0, 0, 0, 1, 0, 0, 0, 1);
        scale = max(abs(data[3].xyz), 1e-6);
        inverseRadius = frac(data[3][3]);
        mipMapCount = data[3][3] - inverseRadius;
        isEnabled = data[3][3] >= 0.0;
    }

    /**
     * Returns how far a point is from the center, where 1 is the border.
     */
    float getDistance(float3 worldPosition) {
        if (isBox) {
            float3 local = abs(mul(toLocal, worldPosition) - position) / scale;
            return max(max(local.x, local.y), local.z);
        }
        return length(worldPosition - position) * inverseRadius;
    }

    /**
     * Finds the direction from the center to the place that a reflected ray
     * hits, so that reflections stay in place when the camera moves.
     *
     * See https://seblagarde.wordpress.com/2012/09/29/image-based-lighting-approaches-and-parallax-corrected-cubemap/
     */
    float3 correctParallax(float3 worldPosition, float3 direction) {
        float3 offset = worldPosition - position;
        if (!isBox) {
            return inverseRadius * offset + direction;
        }
        float3 origin = mul(toLocal, offset) / scale;
        float3 inverseRay = safeReciprocal(mul(toLocal, direction) / scale);
        float3 furthest = max((1.0 - origin) * inverseRay, (-1.0 - origin) * inverseRay);
        float distance = min(min(furthest.x, furthest.y), furthest.z);
        return offset + direction * distance;
    }
}

float3 sphericalHarmonics(float3 n, float3 coefficients[9]) {
    return max(coefficients[0]
            + coefficients[1] * n.y
            + coefficients[2] * n.z
            + coefficients[3] * n.x
            + coefficients[4] * (n.y * n.x)
            + coefficients[5] * (n.y * n.z)
            + coefficients[6] * (3.0 * n.z * n.z - 1.0)
            + coefficients[7] * (n.z * n.x)
            + coefficients[8] * (n.x * n.x - n.y * n.y), 0.0);
}

/**
 * Computes the light that a surface reflects from the environment of a probe.
 */
float3 reflectProbe(ProbeSurface surface, Probe probe, float3 coefficients[9],
        SamplerCube environment) {
    if (!probe.isEnabled) {
        return 0.0;
    }
    float3 diffuse = sphericalHarmonics(surface.normal, coefficients) * surface.diffuseColor;

    float3 direction = probe.correctParallax(surface.position,
            reflect(-surface.viewDirection, surface.normal));
    float roughness = saturate(surface.roughness);
    float3 dominant = dominantReflection(surface.normal, direction, roughness * roughness);
    // The mip maps are baked for the square of their relative level.
    float level = sqrt(roughness) * max(probe.mipMapCount - 1.0, 0.0);
    float3 specular = environment.SampleLevel(dominant, level).rgb
            * environmentBrdf(surface.specularColor, roughness, saturate(surface.normalDotView));

#ifdef HORIZON_FADE
    // See http://marmosetco.tumblr.com/post/81245981087
    float horizon = saturate(1.0 + (1.0 - surface.roughness)
            * dot(direction, surface.geometryNormal));
    specular *= horizon * horizon;
#endif

    float occlusion = saturate(surface.occlusion);
    return diffuse * occlusion + specular
            * specularOcclusion(occlusion, surface.roughness, surface.normalDotView);
}

/**
 * Computes the light that a surface reflects from its environment. Between
 * several probes it changes smoothly.
 */
public float3 reflectEnvironment(ProbeSurface surface) {
    float3 result = 0.0;
#if NB_PROBES >= 1
    Probe probe1 = Probe(g_LightProbeData);
    float3 color1 = reflectProbe(surface, probe1, g_ShCoeffs, g_PrefEnvMap);
#if NB_PROBES == 1
    result = color1;
#else
    Probe probe2 = Probe(g_LightProbeData2);
    float3 color2 = reflectProbe(surface, probe2, g_ShCoeffs2, g_PrefEnvMap2);
    float3 distances = float3(probe1.getDistance(surface.position),
            probe2.getDistance(surface.position), 0.0);
    float3 color3 = 0.0;
    float3 used = float3(1.0, 1.0, 0.0);
#if NB_PROBES >= 3
    Probe probe3 = Probe(g_LightProbeData3);
    color3 = reflectProbe(surface, probe3, g_ShCoeffs3, g_PrefEnvMap3);
    distances.z = probe3.getDistance(surface.position);
    used.z = 1.0;
#endif

    float3 inside = max(1.0 - distances, 0.0) * used;
    float distanceSum = max(dot(distances, used), 1e-4);
    float insideSum = max(dot(inside, 1.0), 1e-4);
    float3 weights = (1.0 - distances / distanceSum) / (NB_PROBES - 1) * (inside / insideSum);
    float weightSum = dot(weights, 1.0);
    weights = weightSum > 1e-4 ? weights / weightSum : used / NB_PROBES;
    weights = saturate(weights);
    result = color1 * weights.x + color2 * weights.y + color3 * weights.z;
#endif
#ifdef USE_AMBIENT_LIGHT
    result *= g_AmbientLightColor.rgb;
#endif
#endif
    return result;
}
