#import "Common/ShaderLib/GLSLCompat.glsllib"

// Averages the 16 different values in each square of 4x4 pixels. This leaves no pattern where the
// distance is about the same.

uniform sampler2D m_Texture;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 last = textureSize(m_Texture, 0) - 1;
    float distance = texelFetch(m_Texture, pixel, 0).g;
    vec2 sum = vec2(0.0);
    for (int y = -2; y <= 2; y++) {
        for (int x = -2; x <= 2; x++) {
            vec2 value = texelFetch(m_Texture, clamp(pixel + ivec2(x, y), ivec2(0), last), 0).rg;
            // Both ends count half, so that each of the 16 has the same weight.
            float weight = (abs(x) == 2 ? 0.5 : 1.0) * (abs(y) == 2 ? 0.5 : 1.0);
            float difference = abs(value.g - distance) / distance;
            weight *= max(1.0 - 5.0 * max(difference - 0.02 * float(max(abs(x), abs(y))), 0.0), 0.0);
            sum += vec2(value.r, 1.0) * weight;
        }
    }
    gl_FragColor = vec4(sum.x / sum.y, distance, 0.0, 1.0);
}
