#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

// Brings the light to the full resolution and combines it with earlier frames, in the same
// way as OcclusionResolve.frag.

// The visible part in red, the light in the others.
uniform sampler2D m_Texture;
uniform sampler2D m_Distance;
uniform sampler2D m_Depth;
uniform sampler2D m_Normals;
uniform float m_Intensity;
#import "Common/MatDefs/FrameGraph/OcclusionHistory.glsllib"
#ifdef HISTORY
    // The same as what is written here.
    uniform sampler2D m_History;
    uniform sampler2D m_HistoryInfo;
    uniform sampler2D m_Velocity;
    uniform float m_MaxFrames;
#endif

// How far the light of earlier frames can be from that of the last few, relative to how much
// these vary.
const float CLAMP_DEVIATIONS = 1.0;
// The part of the newest frame in the last few frames.
const float RECENT = 0.3;
// The most that noise varies relative to the brightness. Everything above is a change.
const float MAX_NOISE = 0.2;

/** The light, and in alpha how much of the surroundings is visible. */
layout(location = 0) out vec4 outLight;
/**
 * The distance or -1, how many frames are in it, and for the last few frames the mean of the
 * brightness and how much it varied.
 */
layout(location = 1) out vec4 outInfo;

float brightness(vec3 color) {
    return dot(color, vec3(0.2126, 0.7152, 0.0722));
}

void main() {
    ivec2 size = textureSize(m_Depth, 0);
    ivec2 smallSize = textureSize(m_Texture, 0);
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec2 texel = 1.0 / vec2(size);
    vec2 uv = (vec2(pixel) + 0.5) * texel;
    float depth = texelFetch(m_Depth, pixel, 0).r;
    float distance = Occlusion_distance(depth, uv);
    outLight = vec4(0.0, 0.0, 0.0, 1.0);
    outInfo = vec4(-1.0, 0.0, 0.0, 0.0);
    if (distance == 0.0) {
        return;
    }
    vec2 slopes = vec2(Occlusion_slope(m_Depth, pixel, ivec2(1, 0), size - 1, depth),
            Occlusion_slope(m_Depth, pixel, ivec2(0, 1), size - 1, depth));
    float tolerance = Occlusion_tolerance(distance);

    ivec2 nearest = ivec2(floor((vec2(pixel) - m_TexelOffset) * 0.5 + 0.5));
    vec3 normal = GBuffer_unpackNormal(texelFetch(m_Normals, pixel, 0).rg);
    float weights = 0.0;
    vec4 sum = vec4(0.0);
    float squares = 0.0;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 small = clamp(nearest + ivec2(x, y), ivec2(0), smallSize - 1);
            float smallDistance = texelFetch(m_Distance, small, 0).r;
            if (smallDistance == 0.0) {
                continue;
            }
            vec4 value = texelFetch(m_Texture, small, 0).gbar;
            ivec2 source = Occlusion_source(small, size);
            vec2 offset = vec2(source - pixel);
            float expected = Occlusion_surfaceDistance(depth + dot(slopes, offset), uv + offset * texel);
            float weight = Occlusion_depthWeight(smallDistance - expected, tolerance)
                    * exp(-0.35 * dot(offset, offset))
                    * Occlusion_normalWeight(normal, GBuffer_unpackNormal(texelFetch(m_Normals, source, 0).rg)) + 1e-12;
            weights += weight;
            sum += value * weight;
            squares += value.a * value.a * weight;
        }
    }
    vec4 light = outLight;
    float deviation = 0.0;
    if (weights > 0.0) {
        light = sum / weights;
        deviation = sqrt(max(squares / weights - light.a * light.a, 0.0));
        light.rgb *= m_Intensity;
    }
    float recent = brightness(light.rgb);
    float variation = recent;
    float frames = 1.0;

    #ifdef HISTORY
        // Neighbors on a steep surface are at other distances.
        float steepness = abs(Occlusion_surfaceDistance(depth - abs(slopes.x) - abs(slopes.y), uv) - distance);
        vec2 previousUv;
        float expected;
        float allowed;
        if (Occlusion_findPrevious(uv, distance, texelFetch(m_Velocity, pixel, 0).rg, steepness, previousUv,
                expected, allowed)) {
            vec2 corner = previousUv * vec2(size) - 0.5;
            ivec2 first = ivec2(floor(corner));
            vec2 fraction = corner - vec2(first);
            float historyWeights = 0.0;
            vec4 history = vec4(0.0);
            vec3 info = vec3(0.0);
            for (int i = 0; i < 4; i++) {
                ivec2 offset = ivec2(i & 1, i >> 1);
                ivec2 other = clamp(first + offset, ivec2(0), size - 1);
                vec4 value = texelFetch(m_HistoryInfo, other, 0);
                float weight = (offset.x == 1 ? fraction.x : 1.0 - fraction.x)
                        * (offset.y == 1 ? fraction.y : 1.0 - fraction.y);
                if (weight == 0.0 || value.r < 0.0 || Occlusion_storedDifference(value.r, expected) > allowed) {
                    continue; // background or another surface
                }
                historyWeights += weight;
                history += texelFetch(m_History, other, 0) * weight;
                info += value.gba * weight;
            }
            if (historyWeights > 0.02) {
                history /= historyWeights;
                info /= historyWeights;
                float change = recent - info.g;
                // Changes that are much larger than the noise until now are no noise.
                float noise = info.b + 0.1 * max(recent, info.g) + 1e-4;
                float part = mix(RECENT, 0.7, smoothstep(2.0, 5.0, abs(change) / noise));
                recent = info.g + change * part;
                variation = sqrt((1.0 - RECENT) * (info.b * info.b + RECENT * change * change));
                // Whatever does not fit to the last few frames comes from lights or objects
                // that have changed.
                float range = CLAMP_DEVIATIONS * min(variation, MAX_NOISE * recent) + 0.03 * recent + 1e-4;
                float old = brightness(history.rgb);
                float limited = clamp(old, recent - range, recent + range);
                float visible = clamp(history.a, light.a - 2.0 * deviation - 0.08, light.a + 2.0 * deviation + 0.08);
                float wrong = max(abs(limited - old) / (max(old, recent) + 1e-4) * 3.0, abs(visible - history.a) * 8.0);
                history = vec4(old > 1e-6 ? history.rgb * (limited / old) : vec3(limited), visible);
                frames = min(info.r * clamp(1.0 - wrong, 0.0, 1.0) + 1.0, m_MaxFrames);
                light = mix(history, light, 1.0 / frames);
            }
        }
    #endif

    light = clamp(light, vec4(0.0), vec4(60000.0, 60000.0, 60000.0, 1.0));
    // Broken values would stay in the history and spread from there.
    if (!any(isnan(light)) && !isnan(variation)) {
        outLight = light;
        outInfo = vec4(Occlusion_storedDistance(distance), frames, min(recent, 60000.0),
                min(variation, 60000.0));
    }
}
