/**
 * Moves texture coordinates so that a flat surface seems to have the heights
 * of a height map.
 *
 * The view direction is in tangent space and points to the camera. The channel
 * is the one that holds the height: 0 for red, 3 for alpha.
 */
module Parallax;

/**
 * Moves the coordinates once, by the height at their old place.
 */
public float2 parallaxOffset(Sampler2D heightMap, constexpr int channel, float3 viewDirection,
        float2 texCoord, float scale) {
    float3 view = normalize(viewDirection);
    float height = heightMap.Sample(texCoord)[channel];
    return texCoord + (height - 0.6) * scale * view.z * view.xy;
}

/**
 * Follows the view ray through the height map until it hits the surface.
 */
public float2 steepParallaxOffset(Sampler2D heightMap, constexpr int channel,
        float3 viewDirection, float2 texCoord, float scale) {
    // The loop needs derivatives from outside of it.
    float2 dx = ddx(texCoord);
    float2 dy = ddy(texCoord);

    float3 view = normalize(viewDirection);
    scale *= 0.3;
    float2 maxOffset = view.xy / view.z * scale;
    float stepCount = lerp(6.0, 1000.0 * scale, 1.0 - view.z);
    float stepSize = 1.0 / stepCount;
    float2 stepOffset = stepSize * maxOffset;

    float2 current = texCoord;
    float height = 0.0;
    float previousHeight = 1.0;
    float bound = 1.0;
    for (float i = 0.0; i < stepCount && height <= bound; i += 1.0) {
        current -= stepOffset;
        previousHeight = height;
        height = heightMap.SampleGrad(current, dx, dy)[channel];
        bound -= stepSize;
    }

    // Where the ray crosses the line between the last two heights.
    float before = bound + stepSize - previousHeight;
    float after = bound - height;
    float amount = (bound * before - (bound + stepSize) * after) / (before - after);
    return texCoord - maxOffset * (1.0 - amount);
}
