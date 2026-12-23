/*
 * Smooths the noise that is left where the values vary, and keeps everything else. Runs
 * several times with growing steps.
 */

#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

varying vec2 texCoord;

uniform sampler2D m_Signal;
/** The number of frames in the average, and how much more it varies than values from 0 to 1. */
uniform sampler2D m_Length;
uniform sampler2D m_Surface;
uniform int m_Step;
/** The size of a pixel at the distance 1. */
uniform float m_PixelSize;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 size = textureSize(m_Surface, 0);
    vec4 center = texelFetch(m_Signal, pixel, 0);
    vec4 surface = texelFetch(m_Surface, pixel, 0);
    if (surface.x <= 0.0) {
        gl_FragColor = center;
        return;
    }
    vec3 normal = GBuffer_unpackNormal(surface.yz);
    // Longer averages have less noise. The first frames start from 7x7 pixels.
    vec2 history = texelFetch(m_Length, pixel, 0).rg;
    float samples = max(history.r, 8.0);

    // The value of one pixel can't tell how noisy its surroundings are.
    vec4 mean = vec4(0.0);
    for (int i = 0; i < 9; i++) {
        ivec2 q = clamp(pixel + ivec2(i % 3 - 1, i / 3 - 1), ivec2(0), size - 1);
        mean += texelFetch(m_Signal, q, 0) / 9.0;
    }
    vec4 deviation = sqrt((max(mean * (1.0 - mean), 0.0) + history.g) / samples);
    vec4 scale = 1.0 / (deviation * (4.0 / float(m_Step)) + 0.005);

    vec4 sum = center * 0.25;
    vec4 total = vec4(0.25);
    vec4 nearSum = vec4(0.0);
    float nearTotal = 0.0;
    float similar = 0.0;
    for (int i = 0; i < 9; i++) {
        ivec2 offset = ivec2(i % 3 - 1, i / 3 - 1);
        ivec2 q = pixel + offset * m_Step;
        if (i == 4 || any(lessThan(q, ivec2(0))) || any(greaterThanEqual(q, size))) {
            continue;
        }
        vec4 other = texelFetch(m_Surface, q, 0);
        // Steep surfaces change their distance a lot from pixel to pixel.
        float slope = length(vec2(offset)) * float(m_Step) * m_PixelSize * surface.x;
        float distanceWeight = other.x <= 0.0 ? 0.0
                : exp(-abs(other.x - surface.x) / (4.0 * slope + 0.002 * surface.x));
        float normalWeight = pow(clamp(dot(GBuffer_unpackNormal(other.yz), normal), 0.0, 1.0), 32.0);
        float kernel = offset.x == 0 || offset.y == 0 ? 0.125 : 0.0625;
        vec4 value = texelFetch(m_Signal, q, 0);
        vec4 weight = kernel * distanceWeight * normalWeight * exp(-abs(value - center) * scale);
        sum += value * weight;
        total += weight;
        nearSum += value * distanceWeight;
        nearTotal += distanceWeight;
        similar += distanceWeight * normalWeight;
    }
    if (m_Step == 1 && similar < 0.02 && nearTotal > 0.5) {
        // Single pixels at edges can have a wrong normal. Nothing would smooth them, so take
        // what is next to them.
        gl_FragColor = nearSum / nearTotal;
        return;
    }
    gl_FragColor = sum / total;
}
