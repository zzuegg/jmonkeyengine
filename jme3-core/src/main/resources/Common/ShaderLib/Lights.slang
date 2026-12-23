/**
 * The lights that the engine passes to materials with the light mode
 * SinglePassAndImageBased, in world space. (SinglePass passes them in the
 * space of the camera.)
 *
 *     for (int i = 0; i < getLightCount(); i++) {
 *         LightSample light = sampleLight(i, worldPosition);
 *         color += light.color * light.attenuation * ...
 *     }
 *
 * Define: NB_LIGHTS.
 */
module Lights;

#ifdef NB_LIGHTS
// Three values for each light, see SinglePassAndImageBasedLightingLogic.
uniform float4 g_LightData[NB_LIGHTS];
uniform int g_LightCount;
#endif

public enum LightType {
    Directional = 0,
    Point = 1,
    Spot = 2
}

/**
 * A light as a point in the world receives it.
 */
public struct LightSample {
    public LightType type;
    public float3 color;
    /** From the point to the light, with a length of 1. */
    public float3 direction;
    /** The part of the light that arrives, more than 1 near small lights. */
    public float attenuation;
}

public int getLightCount() {
#ifdef NB_LIGHTS
    return min(g_LightCount, NB_LIGHTS / 3);
#else
    return 0;
#endif
}

/**
 * Computes how a light arrives at a point, with physical falloff.
 *
 * @param index 0 to getLightCount() - 1
 */
public LightSample sampleLight(int index, float3 worldPosition) {
    LightSample result = {};
#ifdef NB_LIGHTS
    float4 colorAndType = g_LightData[index * 3];
    float4 position = g_LightData[index * 3 + 1];
    float4 spot = g_LightData[index * 3 + 2];

    result.type = LightType(int(colorAndType.w + 0.5));
    result.color = colorAndType.rgb;
    bool isDirectional = result.type == LightType::Directional;
    float3 toLight = isDirectional ? -position.xyz : position.xyz - worldPosition;
    float distanceSquared = dot(toLight, toLight);
    result.direction = distanceSquared > 0.0 ? toLight * rsqrt(distanceSquared) : 0.0;
    if (isDirectional) {
        result.attenuation = 1.0;
        return result;
    }

    // position.w is 1 / radius, or 0 if the light has no end.
    float relative = distanceSquared * position.w * position.w;
    result.attenuation = saturate(1.0 - relative * relative) / max(distanceSquared, 1e-10);
    if (result.type == LightType::Spot) {
        // Holds floor(1000 * inner cosine) + outer cosine.
        float innerCosine = floor(spot.w) * 0.001;
        float outerCosine = frac(spot.w);
        float cosine = dot(-result.direction, normalize(spot.xyz));
        result.attenuation *= saturate((cosine - outerCosine)
                / max(innerCosine - outerCosine, 0.0001));
    }
#endif
    return result;
}
