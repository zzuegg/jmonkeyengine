#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/MatDefs/FrameGraph/Occlusion.glsllib"
#ifdef BENT_NORMALS
    #import "Common/MatDefs/FrameGraph/OcclusionNormal.glsllib"
#else
    uniform sampler2D m_Depth;
#endif

// Brings occlusion to the full resolution and combines it with earlier frames.

uniform sampler2D m_Texture;
uniform sampler2D m_Distance;
uniform float m_Intensity;
#ifdef BENT_NORMALS
    uniform mat3 m_ViewToWorld;
#endif
#ifdef HISTORY
    // Occlusion, distance (see storedDistance(), or -1 for the background), how many frames are in it,
    // and the occlusion of only the last few frames.
    uniform sampler2D m_History;
    uniform float m_MaxFrames;
    uniform mat4 m_ViewToPreviousView;
    uniform vec4 m_PreviousViewScaleOffset;
    #ifdef BENT_HISTORY
        uniform sampler2D m_BentNormalHistory;
    #endif
    uniform sampler2D m_Velocity;
#endif

// How far earlier frames can be from the last few, relative to how much the surroundings of the pixel vary.
const float CLAMP_DEVIATIONS = 1.0;
const float CLAMP_MIN = 0.01;
// The part of the newest frame in the occlusion of the last few frames.
const float RECENT = 0.45;
// Earlier bent normals count less from the first angle on, and not at all from the second.
const float BENT_MAX_COSINE = 0.98;
const float BENT_MIN_COSINE = 0.85;
const float BENT_NEWEST = 0.2;

layout(location = 0) out vec4 outOcclusion;
#ifdef BENT_NORMALS
    layout(location = 1) out vec4 outBentNormal;
#endif

/** The change of the depth buffer to the next pixel of the same surface. */
float slope(ivec2 pixel, ivec2 direction, ivec2 last, float depth) {
    float a = depth - texelFetch(m_Depth, max(pixel - direction, ivec2(0)), 0).r;
    float b = texelFetch(m_Depth, min(pixel + direction, last), 0).r - depth;
    if (any(lessThan(pixel - direction, ivec2(0)))) {
        return b;
    }
    if (any(greaterThan(pixel + direction, last))) {
        return a;
    }
    return abs(a) < abs(b) ? a : b;
}

#ifdef ORTHOGRAPHIC
    /** Distances repeat in the history after this, see storedDistance(). */
    float period() {
        // Rarely changes while the radius does.
        return exp2(ceil(log2(8.0 * m_Radius)));
    }
#endif

/**
 * Returns a distance as it is kept in the history, which has half precision. That is too
 * little for a parallel projection, where it can be large everywhere, so only the
 * remainder is kept. The rare surface that then looks like another one is caught by the
 * comparison with the last few frames.
 */
float storedDistance(float distance) {
    #ifdef ORTHOGRAPHIC
        return fract(distance / period());
    #else
        return min(distance, 65000.0);
    #endif
}

/** Returns the difference of two stored distances. */
float storedDifference(float a, float b) {
    #ifdef ORTHOGRAPHIC
        float difference = abs(a - b);
        return min(difference, 1.0 - difference) * period();
    #else
        return abs(a - b);
    #endif
}

void main() {
    ivec2 size = textureSize(m_Depth, 0);
    ivec2 smallSize = textureSize(m_Texture, 0);
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec2 texel = 1.0 / vec2(size);
    vec2 uv = (vec2(pixel) + 0.5) * texel;
    float depth = texelFetch(m_Depth, pixel, 0).r;
    float distance = Occlusion_distance(depth, uv);
    if (distance == 0.0) {
        outOcclusion = vec4(1.0, -1.0, 0.0, 1.0);
        #ifdef BENT_NORMALS
            outBentNormal = vec4(0.0);
        #endif
        return;
    }
    vec2 slopes = vec2(slope(pixel, ivec2(1, 0), size - 1, depth), slope(pixel, ivec2(0, 1), size - 1, depth));
    float tolerance = Occlusion_tolerance(distance);

    ivec2 nearest = ivec2(floor((vec2(pixel) - m_TexelOffset) * 0.5 + 0.5));
    float weights = 0.0;
    float sum = 0.0;
    float squares = 0.0;
    vec3 direction = vec3(0.0, 0.0, 1e-9);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 small = clamp(nearest + ivec2(x, y), ivec2(0), smallSize - 1);
            vec4 value = texelFetch(m_Texture, small, 0);
            float smallDistance = texelFetch(m_Distance, small, 0).r;
            if (smallDistance == 0.0) {
                continue;
            }
            ivec2 source = Occlusion_source(small, size);
            vec2 offset = vec2(source - pixel);
            float expected = Occlusion_surfaceDistance(depth + dot(slopes, offset), uv + offset * texel);
            float weight = Occlusion_depthWeight(smallDistance - expected, tolerance)
                    * exp(-0.35 * dot(offset, offset)) + 1e-12;
            weights += weight;
            sum += value.r * weight;
            squares += value.r * value.r * weight;
            direction += value.gba * weight;
        }
    }
    float occlusion = 1.0;
    float deviation = 0.0;
    if (weights > 0.0) {
        occlusion = sum / weights;
        deviation = sqrt(max(squares / weights - occlusion * occlusion, 0.0));
    }
    // The slope of the power, so that the deviation still fits.
    deviation *= m_Intensity * pow(max(occlusion, 1e-3), m_Intensity - 1.0);
    occlusion = pow(occlusion, m_Intensity);
    #ifdef BENT_NORMALS
        fullSize = size;
        vec3 normal = Occlusion_normal(pixel, Occlusion_position(uv, distance));
        // Nothing can be seen from below a surface.
        direction.z = max(direction.z, 1e-9);
        vec3 bent = m_ViewToWorld * (Occlusion_basis(normal) * normalize(direction));
    #endif
    float frames = 1.0;
    float recent = occlusion;

    #ifdef HISTORY
        vec4 previous = m_ViewToPreviousView * vec4(Occlusion_position(uv, distance), 1.0);
        float previousDistance = -previous.z;
        #ifndef ORTHOGRAPHIC
            previous.xy /= max(previousDistance, 1e-6);
        #endif
        // Where the camera alone would have moved this, and where it really was.
        vec2 cameraUv = (previous.xy - m_PreviousViewScaleOffset.zw) / m_PreviousViewScaleOffset.xy;
        vec2 previousUv = uv - texelFetch(m_Velocity, pixel, 0).rg;
        #ifdef ORTHOGRAPHIC
            float allowed = 0.02 * m_Radius + m_DepthError;
        #else
            float allowed = 0.02 * m_Radius + 0.003 * distance;
        #endif
        // Neighbors on a steep surface are at other distances.
        allowed += 1.5 * abs(Occlusion_surfaceDistance(depth - abs(slopes.x) - abs(slopes.y), uv) - distance);
        // An object that moves across the image can also move towards the camera.
        vec2 moved = abs((previousUv - cameraUv) * m_PreviousViewScaleOffset.xy);
        #ifndef ORTHOGRAPHIC
            moved *= distance;
        #endif
        allowed += moved.x + moved.y;

        if (previousDistance > 0.0 && all(greaterThanEqual(previousUv, vec2(0.0)))
                && all(lessThanEqual(previousUv, vec2(1.0)))) {
            vec2 corner = previousUv * vec2(size) - 0.5;
            ivec2 first = ivec2(floor(corner));
            vec2 part = corner - vec2(first);
            float expected = storedDistance(previousDistance);
            float historyWeights = 0.0;
            vec4 history = vec4(0.0);
            #ifdef BENT_HISTORY
                vec3 historyBent = vec3(0.0);
            #endif
            for (int i = 0; i < 4; i++) {
                ivec2 offset = ivec2(i & 1, i >> 1);
                ivec2 other = clamp(first + offset, ivec2(0), size - 1);
                vec4 value = texelFetch(m_History, other, 0);
                float weight = (offset.x == 1 ? part.x : 1.0 - part.x) * (offset.y == 1 ? part.y : 1.0 - part.y);
                if (weight == 0.0 || value.g < 0.0 || storedDifference(value.g, expected) > allowed) {
                    continue; // background or another surface
                }
                historyWeights += weight;
                history += value * weight;
                #ifdef BENT_HISTORY
                    historyBent += GBuffer_unpackNormal(texelFetch(m_BentNormalHistory, other, 0).rg) * weight;
                #endif
            }
            if (historyWeights > 0.02) {
                history /= historyWeights;
                // Whatever does not fit to the last few frames comes from objects that have moved.
                // A single frame has too much noise to tell, especially at thin objects.
                recent = mix(history.a, occlusion, max(RECENT, 1.0 / (history.b + 1.0)));
                float range = CLAMP_DEVIATIONS * deviation + CLAMP_MIN;
                float limited = clamp(history.r, recent - range, recent + range);
                float wrong = abs(limited - history.r);
                frames = min(history.b * clamp(1.0 - wrong * 8.0, 0.0, 1.0) + 1.0, m_MaxFrames);
                occlusion = mix(limited, occlusion, 1.0 / frames);
                #ifdef BENT_HISTORY
                    // Objects that move or rotate change the direction even where the occlusion stays.
                    historyBent = normalize(historyBent + bent * 1e-3);
                    float agreement = smoothstep(BENT_MIN_COSINE, BENT_MAX_COSINE, dot(historyBent, bent));
                    bent = mix(bent, historyBent, agreement * (1.0 - max(1.0 / frames, BENT_NEWEST)));
                #endif
            }
        }
    #endif

    outOcclusion = vec4(Occlusion_round(occlusion), storedDistance(distance), frames, Occlusion_round(recent));
    // Broken values would stay in the history and spread from there.
    if (any(isnan(outOcclusion))) {
        outOcclusion = vec4(1.0, storedDistance(distance), 1.0, 1.0);
    }
    #ifdef BENT_NORMALS
        if (!(dot(bent, bent) > 0.0)) {
            bent = m_ViewToWorld * normal;
        }
        outBentNormal = vec4(GBuffer_packNormal(normalize(bent)), 0.0, 1.0);
    #endif
}
