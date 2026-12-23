/**
 * Fades colors into fog with their distance from the camera.
 */
module Fog;

/**
 * Applies fog that starts and ends at fixed distances.
 */
public float4 fogLinear(float4 color, float4 fogColor, float start, float end, float distance) {
    return lerp(fogColor, color, saturate((end - distance) / (end - start)));
}

/**
 * Applies fog of a constant density.
 */
public float4 fogExponential(float4 color, float4 fogColor, float density, float distance) {
    return lerp(fogColor, color, saturate(exp(-distance * density)));
}

/**
 * Applies fog that stays thin near the camera.
 */
public float4 fogExponentialSquared(float4 color, float4 fogColor, float density,
        float distance) {
    float amount = distance * density;
    return lerp(fogColor, color, saturate(exp(-amount * amount)));
}
