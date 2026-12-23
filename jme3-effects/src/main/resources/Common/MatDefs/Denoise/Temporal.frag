/*
 * Averages noisy values between 0 and 1 at each surface point over the last frames.
 */

#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

layout(location = 0) out vec4 outSignal;
/** How many frames the signal was averaged over. */
layout(location = 1) out vec4 outLength;

in vec2 texCoord;

uniform sampler2D m_Signal;
uniform sampler2D m_Surface;
uniform sampler2D m_PreviousSurface;
uniform sampler2D m_PreviousSignal;
uniform sampler2D m_PreviousLength;
uniform sampler2D m_Depth;
#ifdef HAS_VELOCITY
uniform sampler2D m_Velocity;
#endif
uniform mat4 g_ProjectionMatrix;
uniform mat4 g_ViewMatrix;
uniform vec3 g_CameraPosition;
uniform mat4 m_PreviousViewProjection;
uniform vec3 m_PreviousLocation;
uniform vec3 m_PreviousForward;
uniform bool m_HistoryValid;
uniform float m_MaxLength;

const int RADIUS = 3;
/** By how many standard deviations the surroundings may change before the history is dropped. */
const float NOISE_LIMIT = 1.5;

/**
 * Reads the history with a Catmull-Rom filter. Reading it with a linear one would blur it a
 * little more in each frame while the camera moves.
 */
vec4 readSharp(vec2 place, vec2 size) {
    vec2 corner = place * size - 0.5;
    vec2 base = floor(corner);
    vec2 f = corner - base;
    vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f));
    vec2 w1 = 1.0 + f * f * (-2.5 + 1.5 * f);
    vec2 w2 = f * (0.5 + f * (2.0 - 1.5 * f));
    vec2 w3 = f * f * (-0.5 + 0.5 * f);
    // The two pixels in the middle are read at once, between them.
    vec2 w12 = w1 + w2;
    vec2 p0 = (base - 0.5) / size;
    vec2 p12 = (base + 0.5 + w2 / w12) / size;
    vec2 p3 = (base + 2.5) / size;
    // The corners hardly count, so they are left out.
    vec4 sum = textureLod(m_PreviousSignal, p12, 0.0) * (w12.x * w12.y);
    sum += textureLod(m_PreviousSignal, vec2(p0.x, p12.y), 0.0) * (w0.x * w12.y);
    sum += textureLod(m_PreviousSignal, vec2(p3.x, p12.y), 0.0) * (w3.x * w12.y);
    sum += textureLod(m_PreviousSignal, vec2(p12.x, p0.y), 0.0) * (w12.x * w0.y);
    sum += textureLod(m_PreviousSignal, vec2(p12.x, p3.y), 0.0) * (w12.x * w3.y);
    return clamp(sum / (w12.x * w12.y + (w0.x + w3.x) * w12.y + w12.x * (w0.y + w3.y)), 0.0, 1.0);
}

/** Reads the history between four pixels, leaving out those that show another surface. */
bool readHistory(vec2 place, ivec2 size, float expectedDistance, vec3 normal, out vec4 signal,
        out float frames) {
    vec2 corner = place * vec2(size) - 0.5;
    ivec2 base = ivec2(floor(corner));
    vec2 blend = corner - vec2(base);
    signal = vec4(0.0);
    frames = 0.0;
    float sum = 0.0;
    for (int i = 0; i < 4; i++) {
        ivec2 offset = ivec2(i & 1, i >> 1);
        ivec2 q = base + offset;
        if (any(lessThan(q, ivec2(0))) || any(greaterThanEqual(q, size))) {
            continue;
        }
        vec4 surface = texelFetch(m_PreviousSurface, q, 0);
        if (surface.x <= 0.0 || abs(surface.x - expectedDistance) > 0.02 * expectedDistance + 0.02
                || dot(GBuffer_unpackNormal(surface.yz), normal) < 0.8) {
            continue;
        }
        vec2 w = mix(1.0 - blend, blend, vec2(offset));
        float weight = w.x * w.y;
        signal += weight * texelFetch(m_PreviousSignal, q, 0);
        frames += weight * texelFetch(m_PreviousLength, q, 0).r;
        sum += weight;
    }
    if (sum < 0.01) {
        return false;
    }
    signal /= sum;
    frames /= sum;
    if (sum > 0.999) {
        signal = readSharp(place, vec2(size));
    }
    return true;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 size = textureSize(m_Surface, 0);
    vec4 current = texelFetch(m_Signal, pixel, 0);
    vec4 surface = texelFetch(m_Surface, pixel, 0);
    outSignal = current;
    outLength = vec4(0.0);
    if (surface.x <= 0.0) {
        return;
    }
    vec3 normal = GBuffer_unpackNormal(surface.yz);

    float depth = texelFetch(m_Depth, pixel, 0).r;
    vec3 world = Depth_toViewPosition(depth, texCoord, g_ProjectionMatrix) * mat3(g_ViewMatrix) + g_CameraPosition;
    float expectedDistance = dot(world - m_PreviousLocation, m_PreviousForward);
#ifdef HAS_VELOCITY
    vec2 place = texCoord - texelFetch(m_Velocity, pixel, 0).rg;
#else
    vec4 clip = m_PreviousViewProjection * vec4(world, 1.0);
    vec2 place = clip.xy / clip.w * 0.5 + 0.5;
#endif

    // What the surroundings look like now, and what they looked like in the history. Both
    // cover the same surface, so they differ only by noise unless something has changed.
    vec4 mean = vec4(0.0);
    vec4 oldMean = vec4(0.0);
    float count = 0.0;
    for (int y = -RADIUS; y <= RADIUS; y++) {
        for (int x = -RADIUS; x <= RADIUS; x++) {
            ivec2 q = clamp(pixel + ivec2(x, y), ivec2(0), size - 1);
            vec4 other = texelFetch(m_Surface, q, 0);
            if (abs(other.x - surface.x) < 0.03 * surface.x && dot(GBuffer_unpackNormal(other.yz), normal) > 0.8) {
                mean += texelFetch(m_Signal, q, 0);
                oldMean += textureLod(m_PreviousSignal, place + vec2(q - pixel) / vec2(size), 0.0);
                count += 1.0;
            }
        }
    }
    mean /= count; // the pixel itself always counts
    oldMean /= count;

    vec4 history;
    float frames;
    if (m_HistoryValid && expectedDistance > 0.0
            && readHistory(place, size, expectedDistance, normal, history, frames)) {
        // Values between 0 and 1 vary the most if all of them are 0 or 1, so the mean gives a
        // limit. Even if all of them agree, a few in a hundred may still be different.
        vec4 middle = clamp(0.5 * (mean + oldMean), 0.0, 1.0);
        vec4 noise = sqrt((middle * (1.0 - middle) + 0.25 / count) / count);
        vec4 excess = clamp(abs(mean - oldMean) / (NOISE_LIMIT * noise) - 1.0, 0.0, 1.0);
        float stale = max(max(excess.x, excess.y), max(excess.z, excess.w));
        vec4 margin = sqrt(max(mean * (1.0 - mean), 0.0)) + 2.0 / (count + 2.0);
        history = clamp(history, mean - margin, mean + margin);
        // What has changed needs new values soon.
        frames = min(frames, m_MaxLength) * (1.0 - stale) + 1.0;
        outLength = vec4(frames);
        // Few frames are still noisy, so start from the surroundings.
        outSignal = mix(mean, mix(history, current, 1.0 / frames), min(frames / 4.0, 1.0));
    } else {
        outSignal = mean;
        outLength = vec4(1.0);
    }
}
