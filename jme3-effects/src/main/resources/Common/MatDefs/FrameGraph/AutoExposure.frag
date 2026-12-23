#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Metering;
uniform sampler2D m_Previous;
uniform bool m_PreviousValid;
uniform vec2 m_Range;
uniform vec2 m_Limits;
uniform vec2 m_Adaptation;
uniform float m_Strength;
uniform float m_CenterWeight;

const int BINS = 64;
const float DARKEST = -17.0;
const float BRIGHTEST = 16.0;
// The brightness that becomes middle gray, in stops: log2(0.18)
const float MIDDLE_GRAY = -2.473931;

// Runs for a single pixel, so it can afford to look at the whole metering picture.
void main() {
    float weights[BINS];
    float sums[BINS];
    for (int i = 0; i < BINS; i++) {
        weights[i] = 0.0;
        sums[i] = 0.0;
    }
    ivec2 size = textureSize(m_Metering, 0);
    float total = 0.0;
    for (int y = 0; y < size.y; y++) {
        for (int x = 0; x < size.x; x++) {
            vec2 texel = texelFetch(m_Metering, ivec2(x, y), 0).rg;
            vec2 fromCenter = (vec2(x, y) + 0.5) / vec2(size) * 2.0 - 1.0;
            float weight = texel.g * mix(1.0, exp(-3.0 * dot(fromCenter, fromCenter)), m_CenterWeight);
            float position = (texel.r - DARKEST) / (BRIGHTEST - DARKEST);
            int bin = int(clamp(position, 0.0, 0.9999) * float(BINS));
            weights[bin] += weight;
            sums[bin] += weight * texel.r;
            total += weight;
        }
    }

    vec4 previous = texelFetch(m_Previous, ivec2(0), 0);
    // The third value tells whether there was anything to measure yet.
    bool known = m_PreviousValid && previous.b > 0.5;
    float exposure = known ? previous.g : clamp(0.0, m_Limits.x, m_Limits.y);
    if (total > 0.0) {
        // The mean brightness without the darkest and the brightest parts.
        float low = total * m_Range.x;
        float high = total * m_Range.y;
        float start = 0.0;
        float sum = 0.0;
        float count = 0.0;
        for (int i = 0; i < BINS; i++) {
            float end = start + weights[i];
            float used = max(0.0, min(end, high) - max(start, low));
            if (used > 0.0) {
                sum += sums[i] / weights[i] * used;
                count += used;
            }
            start = end;
        }
        float brightness = count > 0.0 ? sum / count : MIDDLE_GRAY;
        float wanted = clamp((MIDDLE_GRAY - brightness) * m_Strength, m_Limits.x, m_Limits.y);
        if (known) {
            exposure += (wanted - exposure) * (wanted < exposure ? m_Adaptation.x : m_Adaptation.y);
        } else {
            exposure = wanted;
        }
        known = true;
    }
    gl_FragColor = vec4(exp2(exposure), exposure, known ? 1.0 : 0.0, 1.0);
}
