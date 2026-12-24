/*
 * Averages noisy reflections over the last frames. What is seen in a mirror doesn't move like the
 * mirror, but like something behind it, so the history is looked up there.
 */

#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

/** Colors from 0 to 1, see compress(), and the distance of what is reflected. */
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
uniform sampler2D m_Velocity;
uniform mat4 g_ProjectionMatrix;
uniform mat4 g_ViewMatrix;
uniform vec3 g_CameraPosition;
uniform mat4 m_InverseViewProjection;
uniform mat4 m_PreviousViewProjection;
uniform mat4 m_PreviousInverseViewProjection;
uniform vec3 m_PreviousLocation;
uniform vec3 m_PreviousForward;
uniform bool m_HistoryValid;
/** Shift of the previous picture minus that of this one. */
uniform vec2 m_JitterChange;

#ifndef RADIUS
    #define RADIUS 3
#endif
const int WIDTH = 2 * RADIUS + 1;
/** By how many standard deviations the surroundings may change before the history is dropped. */
const float NOISE_LIMIT = 1.5;

/** Keeps single very bright samples from standing out. */
vec3 compress(vec3 color) {
    color = max(color, 0.0);
    return color / (1.0 + max(max(color.r, color.g), color.b));
}

/** Returns the point that a value of the depth buffer stands for. */
vec3 getSurfacePosition(vec2 place, float depth) {
    return Depth_toViewPosition(depth, place, g_ProjectionMatrix) * mat3(g_ViewMatrix) + g_CameraPosition;
}

/** Returns a point between the near plane (0) and the far plane (1). */
vec3 getWorldPosition(mat4 inverseViewProjection, vec2 place, float depth) {
    vec4 world = inverseViewProjection * vec4(vec3(place, depth) * 2.0 - 1.0, 1.0);
    return world.xyz / world.w;
}

vec2 projectBefore(vec3 position) {
    vec4 clip = m_PreviousViewProjection * vec4(position, 1.0);
    return clip.w > 0.0 ? clip.xy / clip.w * 0.5 + 0.5 : vec2(-1.0);
}

/** Returns how much the surface is bent, positive for bulges, as 1 / radius. */
float getCurvature(ivec2 pixel, ivec2 size, vec3 normal, vec3 position, float distance) {
    float result = 0.0;
    for (int axis = 0; axis < 2; axis++) {
        ivec2 offset = axis == 0 ? ivec2(1, 0) : ivec2(0, 1);
        float sum = 0.0;
        float count = 0.0;
        for (int side = -1; side <= 1; side += 2) {
            ivec2 q = pixel + side * offset;
            if (any(lessThan(q, ivec2(0))) || any(greaterThanEqual(q, size))) {
                continue;
            }
            vec4 surface = texelFetch(m_Surface, q, 0);
            if (surface.x <= 0.0 || abs(surface.x - distance) > 0.03 * distance) {
                continue;
            }
            vec3 other = getSurfacePosition((vec2(q) + 0.5) / vec2(size), texelFetch(m_Depth, q, 0).r);
            vec3 way = other - position;
            sum += dot(GBuffer_unpackNormal(surface.yz) - normal, way) / max(dot(way, way), 1e-12);
            count += 1.0;
        }
        result += count > 0.0 ? 0.5 * sum / count : 0.0;
    }
    return result;
}

/** See Denoise/Temporal.frag. */
vec4 readSharp(vec2 place, vec2 size) {
    vec2 corner = place * size - 0.5;
    vec2 base = floor(corner);
    vec2 f = corner - base;
    vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f));
    vec2 w1 = 1.0 + f * f * (-2.5 + 1.5 * f);
    vec2 w2 = f * (0.5 + f * (2.0 - 1.5 * f));
    vec2 w3 = f * f * (-0.5 + 0.5 * f);
    vec2 w12 = w1 + w2;
    vec2 p0 = (base - 0.5) / size;
    vec2 p12 = (base + 0.5 + w2 / w12) / size;
    vec2 p3 = (base + 2.5) / size;
    vec4 sum = textureLod(m_PreviousSignal, p12, 0.0) * (w12.x * w12.y);
    sum += textureLod(m_PreviousSignal, vec2(p0.x, p12.y), 0.0) * (w0.x * w12.y);
    sum += textureLod(m_PreviousSignal, vec2(p3.x, p12.y), 0.0) * (w3.x * w12.y);
    sum += textureLod(m_PreviousSignal, vec2(p12.x, p0.y), 0.0) * (w12.x * w0.y);
    sum += textureLod(m_PreviousSignal, vec2(p12.x, p3.y), 0.0) * (w12.x * w3.y);
    return max(sum / (w12.x * w12.y + (w0.x + w3.x) * w12.y + w12.x * (w0.y + w3.y)), 0.0);
}

/** Reads the history between four pixels, leaving out those that show another surface. */
bool readHistory(vec2 place, ivec2 size, vec3 position, vec4 surface, vec3 normal, out vec4 signal,
        out float frames) {
    vec2 corner = place * vec2(size) - 0.5;
    ivec2 base = ivec2(floor(corner));
    vec2 blend = corner - vec2(base);
    signal = vec4(0.0);
    frames = 0.0;
    float sum = 0.0;
    vec3 start = getWorldPosition(m_PreviousInverseViewProjection, place, 0.0);
    vec3 way = getWorldPosition(m_PreviousInverseViewProjection, place, 0.5) - start;
    float startDistance = dot(start - m_PreviousLocation, m_PreviousForward);
    float wayDistance = dot(way, m_PreviousForward);
    for (int i = 0; i < 4; i++) {
        ivec2 offset = ivec2(i & 1, i >> 1);
        ivec2 q = base + offset;
        if (any(lessThan(q, ivec2(0))) || any(greaterThanEqual(q, size))) {
            continue;
        }
        vec4 other = texelFetch(m_PreviousSurface, q, 0);
        // The history can come from another place on the same flat surface.
        vec3 otherPosition = start + way * ((other.x - startDistance) / wayDistance);
        if (other.x <= 0.0 || abs(dot(otherPosition - position, normal)) > 0.015 * surface.x + 0.01
                || dot(GBuffer_unpackNormal(other.yz), normal) < 0.9 || abs(other.w - surface.w) > 0.15) {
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
    vec4 surface = texelFetch(m_Surface, pixel, 0);
    outSignal = vec4(0.0);
    outLength = vec4(0.0);
    if (surface.x <= 0.0) {
        return;
    }
    vec4 current = texelFetch(m_Signal, pixel, 0);
    current.rgb = compress(current.rgb);
    vec3 normal = GBuffer_unpackNormal(surface.yz);
    float roughness = surface.w;
    float alpha = roughness * roughness;

    // What the surroundings look like now.
    vec3 mean = vec3(0.0);
    vec3 squares = vec3(0.0);
    float inverseDistance = 0.0;
    float count = 0.0;
    // One bit for each pixel that shows the same surface
    uint same[WIDTH];
    for (int y = -RADIUS; y <= RADIUS; y++) {
        uint row = 0u;
        for (int x = -RADIUS; x <= RADIUS; x++) {
            ivec2 q = clamp(pixel + ivec2(x, y), ivec2(0), size - 1);
            vec4 other = texelFetch(m_Surface, q, 0);
            if (abs(other.x - surface.x) < 0.03 * surface.x && dot(GBuffer_unpackNormal(other.yz), normal) > 0.9
                    && abs(other.w - roughness) < 0.1) {
                vec4 signal = texelFetch(m_Signal, q, 0);
                vec3 color = compress(signal.rgb);
                mean += color;
                squares += color * color;
                inverseDistance += 1.0 / max(signal.a, 1e-3);
                count += 1.0;
                row |= 1u << uint(x + RADIUS);
            }
        }
        same[y + RADIUS] = row;
    }
    mean /= count; // the pixel itself always counts
    vec3 variance = max(squares / count - mean * mean, 0.0);
    // Rough surfaces hit something else with each ray, but move as if it was one thing.
    float hitDistance = mix(current.a, count / inverseDistance, smoothstep(0.05, 0.2, roughness));

    vec3 position = getSurfacePosition(texCoord, texelFetch(m_Depth, pixel, 0).r);
    // How the surface has moved, apart from the camera.
    vec2 motion = texCoord - texelFetch(m_Velocity, pixel, 0).rg + m_JitterChange - projectBefore(position);
    // Bulging mirrors make everything smaller and bring it closer.
    float curvature = getCurvature(pixel, size, normal, position, surface.x);
    float imageDistance = hitDistance / max(1.0 + 2.0 * curvature * hitDistance, 0.05);
    float smoothness = 1.0 - alpha;
    imageDistance *= smoothness * (sqrt(smoothness) + alpha);
    vec3 view = normalize(getWorldPosition(m_InverseViewProjection, texCoord, 0.5)
            - getWorldPosition(m_InverseViewProjection, texCoord, 0.0));
    vec2 place = projectBefore(position + view * imageDistance) + motion;

    vec4 history;
    float frames;
    if (m_HistoryValid && all(greaterThan(place, vec2(0.0))) && all(lessThan(place, vec2(1.0)))
            && readHistory(place, size, position, surface, normal, history, frames)) {
        vec3 oldMean = vec3(0.0);
        for (int y = -RADIUS; y <= RADIUS; y++) {
            uint row = same[y + RADIUS];
            for (int x = -RADIUS; x <= RADIUS; x++) {
                if ((row & (1u << uint(x + RADIUS))) != 0u) {
                    ivec2 q = clamp(pixel + ivec2(x, y), ivec2(0), size - 1);
                    oldMean += textureLod(m_PreviousSignal, place + vec2(q - pixel) / vec2(size), 0.0).rgb;
                }
            }
        }
        oldMean /= count;
        vec3 noise = sqrt((variance + 0.002 / count) / count);
        vec3 excess = clamp(abs(mean - oldMean) / (NOISE_LIMIT * noise + 0.01) - 1.0, 0.0, 1.0);
        float stale = max(max(excess.r, excess.g), excess.b);
        vec3 margin = 2.0 * sqrt(variance) + 0.02;
        history.rgb = clamp(history.rgb, mean - margin, mean + margin);
        float maxLength = mix(7.0, 31.0, smoothstep(0.0, 0.3, roughness));
        frames = min(frames, maxLength) * (1.0 - stale) + 1.0;
        outLength = vec4(frames);
        outSignal = mix(history, current, 1.0 / frames);
    } else {
        outSignal = current;
        outLength = vec4(1.0);
    }
    if (outLength.r < 4.0) {
        // Few frames are still noisy, so rough surfaces start from the surroundings.
        float smoothing = (1.0 - outLength.r / 4.0) * smoothstep(0.05, 0.25, roughness);
        outSignal.rgb = mix(outSignal.rgb, mean, smoothing);
    }
}
