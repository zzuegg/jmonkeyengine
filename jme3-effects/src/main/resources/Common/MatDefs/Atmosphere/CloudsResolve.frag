#ifdef GL_ES
precision highp float;
precision highp int;
precision highp sampler2D;
#endif

// Joins the noisy clouds of this frame with those of the previous ones.
uniform sampler2D m_CurrentColor;
uniform sampler2D m_CurrentDistance;
uniform sampler2D m_HistoryColor;
uniform sampler2D m_HistoryDistance;
uniform vec3 m_RayCorner;
uniform vec3 m_RayRight;
uniform vec3 m_RayUp;
// From a position relative to the camera to the previous frame's clip space, in kilometers
uniform mat4 m_Reprojection;
uniform vec2 m_TargetSize;
// Weight of this frame once enough frames have been joined, or 1 to start again
uniform float m_Blend;

in vec2 texCoord;
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outDistance;

// Catmull-Rom filter with five samples (Jimenez 2016), which keeps the history sharp
vec4 sampleHistory(vec2 uv) {
    vec2 position = uv * m_TargetSize;
    vec2 center = floor(position - 0.5) + 0.5;
    vec2 f = position - center;
    vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f));
    vec2 w1 = 1.0 + f * f * (-2.5 + 1.5 * f);
    vec2 w2 = f * (0.5 + f * (2.0 - 1.5 * f));
    vec2 w3 = f * f * (-0.5 + 0.5 * f);
    vec2 w12 = w1 + w2;
    vec2 tc0 = (center - 1.0) / m_TargetSize;
    vec2 tc3 = (center + 2.0) / m_TargetSize;
    vec2 tc12 = (center + w2 / w12) / m_TargetSize;
    vec4 sum = texture(m_HistoryColor, vec2(tc12.x, tc0.y)) * (w12.x * w0.y)
            + texture(m_HistoryColor, vec2(tc0.x, tc12.y)) * (w0.x * w12.y)
            + texture(m_HistoryColor, tc12) * (w12.x * w12.y)
            + texture(m_HistoryColor, vec2(tc3.x, tc12.y)) * (w3.x * w12.y)
            + texture(m_HistoryColor, vec2(tc12.x, tc3.y)) * (w12.x * w3.y);
    float weight = w12.x * w0.y + w0.x * w12.y + w12.x * w12.y + w3.x * w12.y + w12.x * w3.y;
    return max(sum / weight, 0.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 last = ivec2(m_TargetSize) - 1;
    vec4 current = texelFetch(m_CurrentColor, pixel, 0);
    vec4 distances = texelFetch(m_CurrentDistance, pixel, 0);

    vec4 mean = vec4(0.0);
    vec4 squares = vec4(0.0);
    float nearest = 1.0e4;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            ivec2 neighbor = clamp(pixel + ivec2(x, y), ivec2(0), last);
            vec4 color = texelFetch(m_CurrentColor, neighbor, 0);
            mean += color;
            squares += color * color;
            vec4 cloud = texelFetch(m_CurrentDistance, neighbor, 0);
            if (cloud.z > 0.01) {
                nearest = min(nearest, cloud.y / cloud.z);
            }
        }
    }
    mean /= 9.0;
    vec4 deviation = sqrt(max(squares / 9.0 - mean * mean, 0.0));

    vec3 direction = normalize(m_RayCorner + texCoord.x * m_RayRight + texCoord.y * m_RayUp);
    vec4 clip = m_Reprojection * vec4(direction * nearest, 1.0);
    vec2 previous = clip.xy / clip.w * 0.5 + 0.5;
    if (m_Blend >= 1.0 || clip.w <= 0.0 || any(lessThan(previous, vec2(0.0))) || any(greaterThan(previous, vec2(1.0)))) {
        // Without a history, the neighbors are the best way to hide the noise.
        outColor = mean;
        outDistance = vec4(distances.xyz, 1.0);
        return;
    }
    vec4 range = 1.5 * deviation + 0.002;
    vec4 history = clamp(sampleHistory(previous), mean - range, mean + range);
    vec4 historyDistance = texture(m_HistoryDistance, previous);
    // Pixels that came into view recently settle faster, because their first frames count equally.
    float frames = min(historyDistance.w + 1.0, 64.0);
    float blend = max(m_Blend, 1.0 / frames);
    outColor = mix(history, current, blend);
    outDistance = vec4(mix(historyDistance.xyz, distances.xyz, blend), frames);
}
