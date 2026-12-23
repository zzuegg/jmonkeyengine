#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Depth.glsllib"

uniform sampler2D m_Texture;
uniform sampler2D m_Depth;
uniform sampler2D m_Velocity;
uniform sampler2D m_History;        // compressed colors
uniform sampler2D m_HistoryLength;  // the number of frames, and alpha
uniform vec2 m_Jitter;     // how far the scene was moved on the screen, in pixels
uniform vec2 m_Resolution;
uniform float m_MaxLength;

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

// 0.5 makes a Catmull-Rom filter. More keeps moving pictures sharper, but too much makes halos.
const float SHARPNESS = 0.65;

/** A cubic filter with 5 instead of 16 samples. Keeps the history sharp when it moves. */
vec4 sampleHistory(vec2 uv) {
    vec2 position = uv * m_Resolution;
    vec2 center = floor(position - 0.5) + 0.5;
    vec2 f = position - center;
    vec2 w0 = SHARPNESS * f * (-1.0 + f * (2.0 - f));
    vec2 w1 = 1.0 + f * f * (SHARPNESS - 3.0 + (2.0 - SHARPNESS) * f);
    vec2 w2 = f * (SHARPNESS + f * (3.0 - 2.0 * SHARPNESS + (SHARPNESS - 2.0) * f));
    vec2 w3 = SHARPNESS * f * f * (f - 1.0);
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

void main() {
    ivec2 pixel = ivec2(texCoord * m_Resolution);
    ivec2 last = ivec2(m_Resolution) - 1;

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
            vec2 offset = vec2(x, y) - m_Jitter;
            float weight = exp(-5.0 * dot(offset, offset));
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
    vec4 result = current;

    #ifdef HISTORY_VALID
        // The edge of an object moves like the object, not like what is behind it. Within
        // an object its own velocity is the exact one, and even small errors add up.
        vec2 velocity = texelFetch(m_Velocity, pixel, 0).rg;
        vec2 closestVelocity = texelFetch(m_Velocity, closestPixel, 0).rg;
        if (length((closestVelocity - velocity) * m_Resolution) > 0.25) {
            velocity = closestVelocity;
        }
        vec2 uv = texCoord - velocity;
        if (all(greaterThanEqual(uv, vec2(0.0))) && all(lessThanEqual(uv, vec2(1.0)))) {
            vec4 history = sampleHistory(uv);
            history.rgb = toYCoCg(history.rgb);
            vec2 lengthAndAlpha = texture2D(m_HistoryLength, uv).rg;
            // Reading between the pixels blurs a little each time, so movement by a part of
            // a pixel must not add up over many frames.
            vec2 between = fract(velocity * m_Resolution);
            between *= 4.0 * (1.0 - between);
            historyLength = min(lengthAndAlpha.r,
                    mix(m_MaxLength, min(m_MaxLength, 5.0), max(between.x, between.y)));

            // Colors that the neighborhood does not have come from something that is no
            // longer here. Thin lines are missing in some frames because of the jitter,
            // so a picture that stands still is allowed to differ more.
            mean /= 9.0;
            vec3 deviation = sqrt(max(squares / 9.0 - mean * mean, vec3(0.0)));
            float speed = length(velocity * m_Resolution);
            float tolerance = mix(3.0, 1.25, clamp(speed * 4.0, 0.0, 1.0));
            vec3 extent = deviation * tolerance + 1e-4;
            vec3 low = mean - extent;
            vec3 high = mean + extent;
            if (speed > 0.25) {
                low = max(low, smallest - 1e-4);
                high = min(high, largest + 1e-4);
            }
            vec3 middle = (low + high) * 0.5;
            vec3 difference = history.rgb - middle;
            vec3 units = abs(difference / max((high - low) * 0.5, vec3(1e-5)));
            float distance = max(units.x, max(units.y, units.z));
            if (distance > 1.0) {
                vec3 clipped = middle + difference / distance;
                history.a -= luminance(fromYCoCg(clipped - history.rgb));
                history.rgb = clipped;
                historyLength = min(historyLength, m_MaxLength / distance);
            }
            float blend = 1.0 / (historyLength + 1.0);
            result = mix(history, current, blend);
            alpha = mix(lengthAndAlpha.g, alpha, blend);
        }
    #endif

    // The cubic filter overshoots next to very bright pixels.
    vec4 compressed = vec4(max(fromYCoCg(result.rgb), vec3(0.0)), clamp(result.a, smallestScale, largestScale));
    outColor = vec4(min(compressed.rgb / compressed.a, vec3(60000.0)), alpha);
    outHistory = compressed;
    outLength = vec4(historyLength + 1.0, alpha, 0.0, 0.0);
}
