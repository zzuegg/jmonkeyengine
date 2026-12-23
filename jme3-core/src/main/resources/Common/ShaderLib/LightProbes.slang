/**
 * The light from the environment, as the closest light probes captured it.
 *
 * Defines: NB_PROBES, USE_AMBIENT_LIGHT, HORIZON_FADE, LOCAL_REFLECTIONS. With the last
 * one, every point uses the probes around it, see LocalReflections.slang.
 */
module LightProbes;

import Common.ShaderLib.PBR;
import Common.ShaderLib.LocalReflections;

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
            float3 local = abs(mul(toLocal, worldPosition - position)) / scale;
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
 * The light that arrives at a point from its environment. Between several
 * probes it changes smoothly.
 *
 *     Environment environment = Environment(position, geometryNormal);
 *     color = environment.getDiffuse(normal) * diffuseColor
 *             + environment.getReflection(viewDirection, normal, roughness)
 *                     * environmentBrdf(specularColor, roughness, normalDotView);
 */
public struct Environment {
    float3 position;
    float3 geometryNormal;
#ifdef LOCAL_REFLECTIONS
    LocalProbes probes;
#endif
#if NB_PROBES >= 1
    Probe probe1;
#endif
#if NB_PROBES >= 2
    Probe probe2;
    /** How much each probe adds. */
    float3 weights;
#endif
#if NB_PROBES >= 3
    Probe probe3;
#endif

    /**
     * @param geometryNormal the normal without a normal map
     */
    public __init(float3 position, float3 geometryNormal) {
        this.position = position;
        this.geometryNormal = geometryNormal;
#ifdef LOCAL_REFLECTIONS
        probes = findLocalProbes(position, geometryNormal);
#endif
#if NB_PROBES >= 1
        probe1 = Probe(g_LightProbeData);
#endif
#if NB_PROBES >= 2
        probe2 = Probe(g_LightProbeData2);
        float3 distances = float3(probe1.getDistance(position), probe2.getDistance(position), 0.0);
        float3 used = float3(1.0, 1.0, 0.0);
#if NB_PROBES >= 3
        probe3 = Probe(g_LightProbeData3);
        distances.z = probe3.getDistance(position);
        used.z = 1.0;
#endif
        float3 inside = max(1.0 - distances, 0.0) * used;
        float distanceSum = max(dot(distances, used), 1e-4);
        float insideSum = max(dot(inside, 1.0), 1e-4);
        weights = (1.0 - distances / distanceSum) / (NB_PROBES - 1) * (inside / insideSum);
        float weightSum = dot(weights, 1.0);
        weights = weightSum > 1e-4 ? weights / weightSum : used / NB_PROBES;
        weights = saturate(weights);
#endif
    }

    float3 combine(float3 value1, float3 value2, float3 value3) {
        float3 result = value1;
#if NB_PROBES >= 2
        result = value1 * weights.x + value2 * weights.y + value3 * weights.z;
#endif
#ifdef USE_AMBIENT_LIGHT
        result *= g_AmbientLightColor.rgb;
#endif
        return result;
    }

    /**
     * Returns the light that a white surface with this normal reflects evenly.
     */
    public float3 getDiffuse(float3 normal) {
#ifdef LOCAL_REFLECTIONS
        float3 light = probes.getDiffuse(normal);
#ifdef USE_AMBIENT_LIGHT
        light *= g_AmbientLightColor.rgb;
#endif
        return light;
#else
        float3 value1 = 0.0;
        float3 value2 = 0.0;
        float3 value3 = 0.0;
#if NB_PROBES >= 1
        value1 = probe1.isEnabled ? sphericalHarmonics(normal, g_ShCoeffs) : 0.0;
#endif
#if NB_PROBES >= 2
        value2 = probe2.isEnabled ? sphericalHarmonics(normal, g_ShCoeffs2) : 0.0;
#endif
#if NB_PROBES >= 3
        value3 = probe3.isEnabled ? sphericalHarmonics(normal, g_ShCoeffs3) : 0.0;
#endif
        return combine(value1, value2, value3);
#endif
    }

    /**
     * Returns the light that a mirror with this roughness reflects.
     */
    public float3 getReflection(float3 viewDirection, float3 normal, float roughness) {
        return getLight(reflect(-viewDirection, normal), normal, roughness, true);
    }

    /**
     * Returns the light that arrives from a direction, blurred as much as
     * reflections with this roughness are.
     */
    public float3 getLightFrom(float3 direction, float roughness) {
        return getLight(direction, direction, roughness, false);
    }

    float3 getLight(float3 direction, float3 normal, float roughness, bool isReflection) {
#ifdef LOCAL_REFLECTIONS
        float3 light = probes.getLight(position, direction, normal, roughness, isReflection);
#ifdef HORIZON_FADE
        if (isReflection) {
            float horizon = saturate(1.0 + (1.0 - roughness) * dot(direction, geometryNormal));
            light *= horizon * horizon;
        }
#endif
#ifdef USE_AMBIENT_LIGHT
        light *= g_AmbientLightColor.rgb;
#endif
        return light;
#else
        float3 value1 = 0.0;
        float3 value2 = 0.0;
        float3 value3 = 0.0;
#if NB_PROBES >= 1
        value1 = getLight(probe1, g_PrefEnvMap, direction, normal, roughness, isReflection);
#endif
#if NB_PROBES >= 2
        value2 = getLight(probe2, g_PrefEnvMap2, direction, normal, roughness, isReflection);
#endif
#if NB_PROBES >= 3
        value3 = getLight(probe3, g_PrefEnvMap3, direction, normal, roughness, isReflection);
#endif
        return combine(value1, value2, value3);
#endif
    }

    float3 getLight(Probe probe, SamplerCube map, float3 direction, float3 normal,
            float roughness, bool isReflection) {
        if (!probe.isEnabled) {
            return 0.0;
        }
        roughness = saturate(roughness);
        float3 corrected = probe.correctParallax(position, direction);
        float3 dominant = isReflection
                ? dominantReflection(normal, corrected, roughness * roughness) : corrected;
        // The mip maps are baked for the square of their relative level.
        float level = sqrt(roughness) * max(probe.mipMapCount - 1.0, 0.0);
        float3 light = map.SampleLevel(dominant, level).rgb;
#ifdef HORIZON_FADE
        if (isReflection) {
            // See http://marmosetco.tumblr.com/post/81245981087
            float horizon = saturate(1.0 + (1.0 - roughness) * dot(corrected, geometryNormal));
            light *= horizon * horizon;
        }
#endif
        return light;
    }
}
