/**
 * Moves texture coordinates so that a flat surface seems to have the heights
 * of a height map.
 *
 * The view direction is in tangent space and points to the camera. The channel
 * is the one that holds the height: 0 for red, 3 for alpha.
 */
module Parallax;

import Common.ShaderLib.TextureCoord;

/**
 * Moves the coordinates once, by the height at their old place.
 */
public TextureCoord parallaxOffset(Sampler2D heightMap, constexpr int channel,
        float3 viewDirection, TextureCoord texCoord, float scale) {
    float3 view = normalize(viewDirection);
    float height = texCoord.sample(heightMap)[channel];
    return texCoord.moveTo(texCoord.uv + (height - 0.6) * scale * view.z * view.xy);
}

/**
 * Follows the view ray through the height map until it hits the surface.
 */
public TextureCoord steepParallaxOffset(Sampler2D heightMap, constexpr int channel,
        float3 viewDirection, TextureCoord texCoord, float scale) {
    // The loop needs derivatives from outside of it.
    float2 dx = texCoord.getDx();
    float2 dy = texCoord.getDy();

    float3 view = normalize(viewDirection);
    scale *= 0.3;
    float2 maxOffset = view.xy / view.z * scale;
    float stepCount = lerp(6.0, 1000.0 * scale, 1.0 - view.z);
    float stepSize = 1.0 / stepCount;
    float2 stepOffset = stepSize * maxOffset;

    float2 current = texCoord.uv;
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
    return texCoord.moveTo(texCoord.uv - maxOffset * (1.0 - amount));
}
