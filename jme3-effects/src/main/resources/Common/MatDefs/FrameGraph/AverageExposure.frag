#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Metering;
uniform sampler2D m_Previous;
uniform bool m_PreviousValid;
uniform vec2 m_Limits;
uniform vec2 m_Adaptation;
uniform float m_Strength;

// The brightness that becomes middle gray, in stops: log2(0.18)
const float MIDDLE_GRAY = -2.473931;
// Half floats hold multiples of this exactly, up to 16 stops.
const float STEP = 0.0078125;

// Runs for a single pixel.
void main() {
    ivec2 size = textureSize(m_Metering, 0);
    float sum = 0.0;
    float total = 0.0;
    for (int y = 0; y < size.y; y++) {
        for (int x = 0; x < size.x; x++) {
            vec2 texel = texelFetch(m_Metering, ivec2(x, y), 0).rg;
            sum += texel.r * texel.g;
            total += texel.g;
        }
    }
    vec4 previous = texelFetch(m_Previous, ivec2(0), 0);
    // The third value tells whether there was anything to measure yet.
    bool known = m_PreviousValid && previous.b > 0.5;
    // The steps at high frame rates are too small for half floats, so the rest is kept in alpha.
    float exposure = known ? previous.g + previous.a : clamp(0.0, m_Limits.x, m_Limits.y);
    if (total > 0.0) {
        float wanted = clamp((MIDDLE_GRAY - sum / total) * m_Strength, m_Limits.x, m_Limits.y);
        if (known) {
            float way = wanted - exposure;
            exposure += way * (way < 0.0 ? m_Adaptation.x : m_Adaptation.y);
        } else {
            exposure = wanted;
        }
        known = true;
    }
    float rounded = floor(exposure / STEP + 0.5) * STEP;
    gl_FragColor = vec4(exp2(exposure), rounded, known ? 1.0 : 0.0, exposure - rounded);
}
