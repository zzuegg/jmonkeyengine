#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"

uniform sampler2D m_Texture;
uniform sampler2D m_Depth;
uniform sampler2D m_Velocity;
uniform sampler2D m_History;        // compressed colors
uniform sampler2D m_HistoryLength;  // the number of frames, alpha, thin line, own speed in pixels
uniform vec2 m_Jitter;     // how far the scene was moved on the screen, in pixels
uniform vec2 m_Resolution; // of the result
#ifdef UPSCALING
    // Each frame then only has samples for some of the pixels.
    uniform vec2 m_SceneResolution;
    uniform float m_LineFade;
    #define SCENE_RESOLUTION m_SceneResolution
#else
    #define SCENE_RESOLUTION m_Resolution
#endif
uniform float m_MaxLength;
// The camera of this frame and the one before, as in CameraMotion.frag
uniform mat4 m_SceneProjection;
uniform mat4 m_ViewToClip;
uniform mat4 m_ViewToPreviousClip;
uniform vec4 m_PreviousClipOffset;
#ifdef CHANGES
    uniform sampler2D m_Changes;
#endif

in vec2 texCoord;

layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outHistory;
layout(location = 2) out vec4 outLength;

float luminance(vec3 color) {
    return dot(color, vec3(0.2126, 0.7152, 0.0722));
}

// Very bright pixels would dominate the averages, so these work with compressed colors.
// The last component is what the color was multiplied by. It equals one minus the
// luminance of the result, but stays precise for bright colors.
vec4 compress(vec3 color) {
    color = min(max(color, vec3(0.0)), vec3(60000.0));
    float scale = 1.0 / (1.0 + luminance(color));
    return vec4(color * scale, scale);
}

vec3 toYCoCg(vec3 c) {
    return vec3(dot(c, vec3(0.25, 0.5, 0.25)), dot(c, vec3(0.5, 0.0, -0.5)), dot(c, vec3(-0.25, 0.5, -0.25)));
}

vec3 fromYCoCg(vec3 c) {
    return vec3(c.x + c.y - c.z, c.x + c.z, c.x - c.y - c.z);
}

// What is added to a Catmull-Rom filter. It keeps moving pictures sharper, but too much makes halos.
// It must not move the picture, because that would add up over all frames.
const float SHARPNESS = 0.075;

// The length of the history while the picture moves by a part of a pixel: the more it blurs in
// each frame, the fewer frames, but never less than the shortest. Short is sharp, long is calm.
// With the larger history of quality 3, a short one is calm too.
#if QUALITY >= 3
    const float SHORTEST_HISTORY = 2.5;
    const float SHORTEST_WHEN_FAST = 2.5;
    const float BLUR_LIMIT = 0.3;
#elif QUALITY == 2 && defined(UPSCALING)
    const float SHORTEST_HISTORY = 3.5;
    const float SHORTEST_WHEN_FAST = 3.5;
    const float BLUR_LIMIT = 0.45;
#elif QUALITY == 2
    const float SHORTEST_HISTORY = 6.0;
    const float SHORTEST_WHEN_FAST = 3.5;
    const float BLUR_LIMIT = 0.6;
#endif

/** A cubic filter with 5 instead of 16 samples. Keeps the history sharp when it moves. */
vec4 sampleHistory(vec2 uv) {
    vec2 position = uv * m_Resolution;
    vec2 center = floor(position - 0.5) + 0.5;
    vec2 f = position - center;
    vec2 sharper = SHARPNESS * f * (1.0 - f);
    vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f)) - sharper;
    vec2 w1 = 1.0 + f * f * (1.5 * f - 2.5) + sharper;
    vec2 w2 = f * (0.5 + f * (2.0 - 1.5 * f)) + sharper;
    vec2 w3 = f * f * (0.5 * f - 0.5) - sharper;
    vec2 w12 = w1 + w2;
    vec2 t0 = (center - 1.0) / m_Resolution;
    vec2 t3 = (center + 2.0) / m_Resolution;
    vec2 t12 = (center + w2 / w12) / m_Resolution;
    vec4 sum = texture2D(m_History, vec2(t12.x, t0.y)) * (w12.x * w0.y)
            + texture2D(m_History, vec2(t0.x, t12.y)) * (w0.x * w12.y)
            + texture2D(m_History, t12) * (w12.x * w12.y)
            + texture2D(m_History, vec2(t3.x, t12.y)) * (w3.x * w12.y)
            + texture2D(m_History, vec2(t12.x, t3.y)) * (w12.x * w3.y);
    float weight = w12.x * w0.y + w0.x * w12.y + w12.x * w12.y + w3.x * w12.y + w12.x * w3.y;
    return sum / weight;
}

/** Returns how far something that stands still has moved on the screen. */
vec2 getCameraMotion(ivec2 pixel) {
    float depth = texelFetch(m_Depth, pixel, 0).r;
    vec2 place = (vec2(pixel) + 0.5) / SCENE_RESOLUTION;
    vec4 view = vec4(Depth_toViewPosition(depth, place, m_SceneProjection), 1.0);
    vec4 now = m_ViewToClip * view;
    vec4 before = m_ViewToPreviousClip * view;
    if (!Depth_isBackground(depth)) {
        before += m_PreviousClipOffset;
    }
    return 0.5 * (before.w > 1e-6 ? now.xy / now.w - before.xy / before.w : vec2(4.0));
}

/**
 * Tests whether something else was here in the last frame, because it moved differently. The
 * movement of the camera does not count, so that it can start, stop and shake.
 */
bool isNewHere(vec2 uv, float ownSpeed) {
    vec2 position = uv * m_Resolution - 0.5;
    vec2 corner = floor(position);
    vec2 part = position - corner;
    for (int i = 0; i < 4; i++) {
        ivec2 side = ivec2(i & 1, i >> 1);
        vec2 weight = mix(1.0 - part, part, vec2(side));
        ivec2 p = clamp(ivec2(corner) + side, ivec2(0), ivec2(m_Resolution) - 1);
        float before = texelFetch(m_HistoryLength, p, 0).a;
        // The edges of an object lie next to pixels that did not move.
        if (weight.x * weight.y > 0.1 && abs(before - ownSpeed) <= 0.5 + 0.25 * max(before, ownSpeed)) {
            return false;
        }
    }
    return true;
}

// How far a picture that stands still may differ from the neighborhood, as a part of its range.
#ifdef UPSCALING
    const float BEYOND = 2.0;
#else
    const float BEYOND = 0.3;
#endif
#if QUALITY == 0 && !defined(UPSCALING)
    const int PLACES = 4;
    // Without the corners
    const float NEIGHBORS = 5.0;
#else
    const int PLACES = 8;
    const float NEIGHBORS = 9.0;
#endif

/**
 * Returns 1 if the light has changed since the last frame, and 0 if not. Then most places around
 * here got brighter, or most got darker. Things that move or flicker don't do that.
 */
float getLightChange() {
    float sum = 0.0;
    for (int i = 0; i < PLACES; i++) {
        float angle = 2.4 * float(i);
        vec2 side = vec2(cos(angle), sin(angle)) * (4.0 + float(i));
        vec2 place = clamp(texCoord + side / m_Resolution, vec2(0.0), vec2(0.99999));
        float now = luminance(max(texelFetch(m_Texture, ivec2(place * SCENE_RESOLUTION), 0).rgb, vec3(0.0)));
        vec4 history = texelFetch(m_History, ivec2(place * m_Resolution), 0);
        float before = luminance(history.rgb) / max(history.a, 1e-6);
        float change = (now - before) / max(max(now, before), 1e-4);
        if (!isnan(change)) {
            sum += sign(change) * smoothstep(0.005, 0.02, abs(change));
        }
    }
    return smoothstep(0.55, 0.8, abs(sum) / float(PLACES));
}

#ifdef UPSCALING
    const float LINE_RISE = 0.35;
    const float LINE_KNOWN = 0.5;

    float brightness(ivec2 pixel, ivec2 last) {
        return 1.0 - compress(texelFetch(m_Texture, clamp(pixel, ivec2(0), last), 0).rgb).a;
    }

    /**
     * Whether there is a line as thin as one pixel here. Not all frames have samples of it. Lines
     * that move in front of something else don't count, because they would leave a trail.
     */
    bool isThinLine(ivec2 pixel, ivec2 last) {
        float center = brightness(pixel, last);
        vec2 velocity = texelFetch(m_Velocity, pixel, 0).rg;
        ivec2 steps[4] = ivec2[4](ivec2(1, 0), ivec2(0, 1), ivec2(1, 1), ivec2(1, -1));
        for (int i = 0; i < 4; i++) {
            float a = brightness(pixel + steps[i], last) - center;
            float b = brightness(pixel - steps[i], last) - center;
            if (min(abs(a), abs(b)) > 0.05 && a * b > 0.0 && abs(a - b) < 0.5 * min(abs(a), abs(b))) {
                vec2 besideA = texelFetch(m_Velocity, clamp(pixel + steps[i], ivec2(0), last), 0).rg - velocity;
                vec2 besideB = texelFetch(m_Velocity, clamp(pixel - steps[i], ivec2(0), last), 0).rg - velocity;
                return max(length(besideA * m_Resolution), length(besideB * m_Resolution)) < 0.5;
            }
        }
        return false;
    }
#endif

void main() {
    ivec2 last = ivec2(SCENE_RESOLUTION) - 1;
    #ifdef UPSCALING
        // The pixel with the closest sample
        vec2 place = texCoord * m_SceneResolution + m_Jitter;
        ivec2 pixel = clamp(ivec2(floor(place)), ivec2(0), last);
        vec2 toSample = vec2(pixel) + 0.5 - place;
        vec2 ratio = m_Resolution / m_SceneResolution;
        vec4 closeSum = vec4(0.0);
        float closeWeights = 0.0;
    #else
        ivec2 pixel = ivec2(texCoord * m_Resolution);
        vec2 toSample = -m_Jitter;
    #endif

    vec4 sum = vec4(0.0);
    float alpha = 0.0;
    float weights = 0.0;
    vec3 mean = vec3(0.0);
    vec3 squares = vec3(0.0);
    vec3 smallest = vec3(1e10);
    vec3 largest = vec3(-1e10);
    float smallestScale = 1.0;
    float largestScale = 0.0;
    float closest = texelFetch(m_Depth, clamp(pixel - 1, ivec2(0), last), 0).r;
    ivec2 closestPixel = clamp(pixel - 1, ivec2(0), last);
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            #if QUALITY == 0 && !defined(UPSCALING)
                if (x != 0 && y != 0) {
                    continue;
                }
            #endif
            ivec2 p = clamp(pixel + ivec2(x, y), ivec2(0), last);
            vec4 texel = texelFetch(m_Texture, p, 0);
            if (any(isnan(texel))) {
                // Would stay in the history forever.
                texel = vec4(0.0, 0.0, 0.0, 1.0);
            }
            vec4 compressed = compress(texel.rgb);
            vec3 color = toYCoCg(compressed.rgb);
            smallestScale = min(smallestScale, compressed.a);
            largestScale = max(largestScale, compressed.a);
            // The center of the pixel is between the samples because of the jitter.
            vec2 offset = vec2(x, y) + toSample;
            #ifdef UPSCALING
                float weight = exp(-2.0 * dot(offset, offset));
                offset *= ratio;
                float closeWeight = exp(-5.0 * dot(offset, offset));
                closeSum += vec4(color, compressed.a) * closeWeight;
                closeWeights += closeWeight;
            #else
                float weight = exp(-5.0 * dot(offset, offset));
            #endif
            sum += vec4(color, compressed.a) * weight;
            alpha += texel.a * weight;
            weights += weight;
            mean += color;
            squares += color * color;
            smallest = min(smallest, color);
            largest = max(largest, color);
            float depth = texelFetch(m_Depth, p, 0).r;
            if (Depth_isNearer(depth, closest)) {
                closest = depth;
                closestPixel = p;
            }
        }
    }
    vec4 current = sum / weights;
    alpha /= weights;
    float historyLength = 0.0;
    // Rises to 1 in the frames that see a thin line, and falls in the others
    float line = 0.0;
    #ifdef UPSCALING
        bool lineVisible = isThinLine(pixel, last);
        if (lineVisible) {
            line = LINE_RISE;
        }
    #endif
    float amount = 1.0;
    vec4 result = current;

    // The edge of an object moves like the object, not like what is behind it. Within
    // an object its own velocity is the exact one, and even small errors add up.
    vec2 velocity = texelFetch(m_Velocity, pixel, 0).rg;
    vec2 closestVelocity = texelFetch(m_Velocity, closestPixel, 0).rg;
    ivec2 moving = pixel;
    if (length((closestVelocity - velocity) * SCENE_RESOLUTION) > 0.04) {
        velocity = closestVelocity;
        moving = closestPixel;
    }
    float speed = length(velocity * m_Resolution);
    float ownSpeed = min(length((velocity - getCameraMotion(moving)) * m_Resolution), 1000.0);

    #ifdef HISTORY_VALID
        vec2 uv = texCoord - velocity;
        if (all(greaterThanEqual(uv, vec2(0.0))) && all(lessThanEqual(uv, vec2(1.0)))) {
            vec4 history = sampleHistory(uv);
            history.rgb = toYCoCg(history.rgb);
            vec4 oldLength = texture2D(m_HistoryLength, uv);
            vec2 lengthAndAlpha = oldLength.rg;
            // Reading between the pixels blurs a little each time, so movement by a part of
            // a pixel must not add up over many frames.
            vec2 between = fract(velocity * m_Resolution);
            between *= 4.0 * (1.0 - between);
            float blur = max(between.x, between.y);
            #if QUALITY >= 2
                float shortest = mix(SHORTEST_HISTORY, SHORTEST_WHEN_FAST,
                        clamp(speed - 0.5, 0.0, 1.0));
                historyLength = min(m_MaxLength, max(shortest, BLUR_LIMIT / max(blur, 1e-4)));
            #else
                historyLength = mix(m_MaxLength, min(m_MaxLength, 5.0), blur);
            #endif
            historyLength = min(historyLength, lengthAndAlpha.r);

            #ifdef CHANGES
                float kept = 1.0 - texelFetch(m_Changes, pixel, 0).a;
                historyLength *= kept;
                oldLength.b *= kept;
            #endif

            // Colors that the neighborhood does not have come from something that is no
            // longer here. Thin lines are missing in some frames because of the jitter,
            // so a picture that stands still is allowed to differ more.
            mean /= NEIGHBORS;
            vec3 deviation = sqrt(max(squares / NEIGHBORS - mean * mean, vec3(0.0)));
            bool isNew = isNewHere(uv, ownSpeed);
            float tolerance = mix(3.0, 1.25, clamp(speed * 4.0, 0.0, 1.0));
            vec3 extent = deviation * tolerance + 1e-4;
            vec3 low = mean - extent;
            vec3 high = mean + extent;
            float changed = 1.0;
            if (speed > 0.25 || isNew) {
                low = max(low, smallest - 1e-4);
                high = min(high, largest + 1e-4);
            } else {
                // At the edge between two areas, this is much brighter than both of them, which
                // would leave a line while it gets dark.
                changed = getLightChange();
                vec3 beyond = mix(BEYOND * (largest - smallest), vec3(0.0), changed) + 1e-4;
                low = max(low, smallest - beyond);
                high = min(high, largest + beyond);
            }
            vec3 middle = (low + high) * 0.5;
            vec3 difference = history.rgb - middle;
            vec3 units = abs(difference / max((high - low) * 0.5, vec3(1e-5)));
            float distance = max(units.x, max(units.y, units.z));
            #ifdef UPSCALING
                if (speed < 0.25 && !isNew) {
                    line = clamp(oldLength.b + line - m_LineFade, 0.0, 1.0);
                    // Sparks and rain are seen only once at the same place, and must not stay.
                    if (!lineVisible && line > LINE_KNOWN && changed < 0.5) {
                        distance = 0.0;
                        smallestScale = min(smallestScale, history.a);
                        largestScale = max(largestScale, history.a);
                    }
                }
            #endif
            if (distance > 1.0) {
                vec3 clipped = middle + difference / distance;
                history.a -= luminance(fromYCoCg(clipped - history.rgb));
                history.rgb = clipped;
                historyLength = min(historyLength, isNew ? m_MaxLength * max(2.0 - distance, 0.0) : m_MaxLength / distance);
            }
            #ifdef UPSCALING
                // Samples far from this pixel are only good until there are better ones.
                // While the picture moves, there is no time to wait for them.
                float known = clamp(historyLength * 2.0, 0.0, 1.0) * (1.0 - 0.8 * smoothstep(0.1, 1.0, speed));
                amount = mix(1.0, clamp(closeWeights, 0.0, 1.0), known);
                current = mix(current, closeSum / max(closeWeights, 1e-6), known * clamp(closeWeights * 50.0, 0.0, 1.0));
            #endif
            float blend = amount / (historyLength + amount);
            result = mix(history, current, blend);
            alpha = mix(lengthAndAlpha.g, alpha, blend);
        }
    #endif

    // The cubic filter overshoots next to very bright pixels.
    vec4 compressed = vec4(max(fromYCoCg(result.rgb), vec3(0.0)), clamp(result.a, smallestScale, largestScale));
    outColor = vec4(min(compressed.rgb / compressed.a, vec3(60000.0)), alpha);
    outHistory = compressed;
    outLength = vec4(historyLength + amount, alpha, line, ownSpeed);
}
