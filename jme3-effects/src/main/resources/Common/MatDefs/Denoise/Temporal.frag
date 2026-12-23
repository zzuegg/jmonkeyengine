/*
 * Averages noisy values at each surface point over the last frames. Their mean is between 0
 * and 1. Single values may be larger, see Denoiser.java.
 */

#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

layout(location = 0) out vec4 outSignal;
/** How many frames the signal was averaged over, and its variance beyond that of values from 0 to 1. */
layout(location = 1) out vec4 outLength;
/** What the surroundings looked like in the last few frames. */
layout(location = 2) out vec4 outRecent;

in vec2 texCoord;

uniform sampler2D m_Signal;
uniform sampler2D m_Surface;
uniform sampler2D m_PreviousSurface;
uniform sampler2D m_PreviousSignal;
uniform sampler2D m_PreviousLength;
uniform sampler2D m_PreviousRecent;
uniform sampler2D m_Depth;
uniform sampler2D m_Velocity;
uniform mat4 g_ProjectionMatrix;
uniform mat4 g_ViewMatrix;
uniform vec3 g_CameraPosition;
uniform vec3 m_PreviousLocation;
uniform vec3 m_PreviousForward;
uniform bool m_HistoryValid;
/** Shift of the previous picture minus that of this one. */
uniform vec2 m_JitterChange;
uniform float m_MaxLength;

const int RADIUS = 3;
/*
 * By how many standard deviations the surroundings may change before the history starts to count
 * less, and when it is dropped. If these are close together, neighbors decide differently, which
 * leaves streaks behind moving objects.
 */
const vec2 SUDDEN_LIMIT = vec2(2.0, 3.5);
const vec2 RECENT_LIMIT = vec2(1.0, 4.0);
/** How much the newest frame counts in the recent average. */
const float RECENT = 0.4;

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
    vec4 center = textureLod(m_PreviousSignal, p12, 0.0);
    vec4 left = textureLod(m_PreviousSignal, vec2(p0.x, p12.y), 0.0);
    vec4 right = textureLod(m_PreviousSignal, vec2(p3.x, p12.y), 0.0);
    vec4 bottom = textureLod(m_PreviousSignal, vec2(p12.x, p0.y), 0.0);
    vec4 top = textureLod(m_PreviousSignal, vec2(p12.x, p3.y), 0.0);
    vec4 sum = center * (w12.x * w12.y) + left * (w0.x * w12.y) + right * (w3.x * w12.y)
            + bottom * (w12.x * w0.y) + top * (w12.x * w3.y);
    vec4 highest = max(max(max(left, right), max(bottom, top)), max(center, 1.0));
    return clamp(sum / (w12.x * w12.y + (w0.x + w3.x) * w12.y + w12.x * (w0.y + w3.y)), vec4(0.0), highest);
}

/** Reads the history between four pixels, leaving out those that show another surface. */
bool readHistory(vec2 place, ivec2 size, float expectedDistance, vec3 normal, out vec4 signal,
        out float frames, out vec4 recent) {
    vec2 corner = place * vec2(size) - 0.5;
    ivec2 base = ivec2(floor(corner));
    vec2 blend = corner - vec2(base);
    signal = vec4(0.0);
    frames = 0.0;
    recent = vec4(0.0);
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
        recent += weight * texelFetch(m_PreviousRecent, q, 0);
        sum += weight;
    }
    if (sum < 0.01) {
        return false;
    }
    signal /= sum;
    frames /= sum;
    recent /= sum;
    if (sum > 0.999) {
        signal = readSharp(place, vec2(size));
    }
    return true;
}

/**
 * Compares two averages.
 *
 * @param variance how much noise the first one still has, compared with a single value
 * @param excess the variance that values from 0 to 1 can't have
 * @param limits the numbers of standard deviations that give 0 and 1
 * @return 0 if only noise makes them different, 1 if something has changed for sure
 */
float findChange(vec4 now, vec4 before, float variance, vec4 excess, vec2 limits) {
    // Values between 0 and 1 vary the most if all of them are 0 or 1, so the mean gives a
    // limit. Even if all of them agree, a few in a hundred may still be different.
    vec4 middle = clamp(0.5 * (now + before), 0.0, 1.0);
    vec4 noise = sqrt((middle * (1.0 - middle) + excess + 0.005) * variance);
    vec4 change = clamp((abs(now - before) / noise - limits.x) / (limits.y - limits.x), 0.0, 1.0);
    return max(max(change.x, change.y), max(change.z, change.w));
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 size = textureSize(m_Surface, 0);
    vec4 current = texelFetch(m_Signal, pixel, 0);
    vec4 surface = texelFetch(m_Surface, pixel, 0);
    outSignal = current;
    outLength = vec4(0.0);
    outRecent = current;
    if (surface.x <= 0.0) {
        return;
    }
    vec3 normal = GBuffer_unpackNormal(surface.yz);

    float depth = texelFetch(m_Depth, pixel, 0).r;
    vec3 world = Depth_toViewPosition(depth, texCoord, g_ProjectionMatrix) * mat3(g_ViewMatrix) + g_CameraPosition;
    float expectedDistance = dot(world - m_PreviousLocation, m_PreviousForward);
    vec2 place = texCoord - texelFetch(m_Velocity, pixel, 0).rg + m_JitterChange;

    // What the surroundings look like now, and what they looked like in the history. Both
    // cover the same surface, so they differ only by noise unless something has changed.
    vec4 mean = vec4(0.0);
    vec4 oldMean = vec4(0.0);
    vec4 squares = vec4(0.0);
    float count = 0.0;
    for (int y = -RADIUS; y <= RADIUS; y++) {
        for (int x = -RADIUS; x <= RADIUS; x++) {
            ivec2 q = clamp(pixel + ivec2(x, y), ivec2(0), size - 1);
            vec4 other = texelFetch(m_Surface, q, 0);
            if (abs(other.x - surface.x) < 0.03 * surface.x && dot(GBuffer_unpackNormal(other.yz), normal) > 0.8) {
                vec4 value = texelFetch(m_Signal, q, 0);
                mean += value;
                squares += value * value;
                oldMean += textureLod(m_PreviousSignal, place + vec2(q - pixel) / vec2(size), 0.0);
                count += 1.0;
            }
        }
    }
    mean /= count; // the pixel itself always counts
    oldMean /= count;
    // Values between 0 and 1 can't vary more than mean * (1 - mean), so this is 0 for them.
    vec4 excess = squares / count - mean * mean - max(mean * (1.0 - mean), 0.0);
    excess = max(excess - 1e-4, 0.0);
    outLength.g = max(max(excess.x, excess.y), max(excess.z, excess.w));

    vec4 history;
    float frames;
    vec4 recent;
    outRecent = mean;
    if (m_HistoryValid && expectedDistance > 0.0
            && readHistory(place, size, expectedDistance, normal, history, frames, recent)) {
        // A large change shows at once, and a small one after a few frames. One frame alone
        // would often look like a small change by chance.
        float sudden = findChange(mean, oldMean, 1.0 / count, excess, SUDDEN_LIMIT);
        float newest = max(max(RECENT, 1.0 / (frames + 1.0)), sudden);
        recent = mix(recent, mean, newest);
        outRecent = recent;
        float stale = max(sudden, findChange(recent, oldMean, newest / (2.0 - newest) / count,
                excess, RECENT_LIMIT));
        vec4 margin = sqrt(max(recent * (1.0 - recent), 0.0) + excess) + 2.0 / (count + 2.0);
        history = clamp(history, recent - margin, recent + margin);
        // What has changed needs new values soon.
        frames = min(frames, m_MaxLength) * (1.0 - stale) + 1.0;
        outLength.r = frames;
        // Few frames are still noisy, so start from the surroundings.
        outSignal = mix(mean, mix(history, current, 1.0 / frames), min(frames / 4.0, 1.0));
    } else {
        outSignal = mean;
        outLength.r = 1.0;
    }
}
