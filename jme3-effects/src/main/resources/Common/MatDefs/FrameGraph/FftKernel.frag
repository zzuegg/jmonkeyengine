#import "Common/ShaderLib/GLSLCompat.glsllib"

// The shape of the glow around a single point of light, centered on the lower left
// corner and wrapped around the edges. Its sum does not matter, see FftMultiply.frag.

uniform vec2 m_TexelSize;
uniform float m_Radius;
uniform float m_CoreSize;
uniform int m_Streaks;
uniform float m_StreakStrength;
uniform float m_Rotation;
varying vec2 texCoord;

const float PI = 3.14159265358979;

float glow(vec2 p) {
    float core = max(m_CoreSize, m_TexelSize.y);
    float r2 = dot(p, p);
    float round = pow(r2 + core * core, -1.5) * core / (2.0 * PI);

    // The light in a streak falls off along it, and is spread over its width across it.
    float width = max(core * 0.35, max(m_TexelSize.x, m_TexelSize.y) * 0.7);
    float streak = 0.0;
    for (int i = 0; i < m_Streaks; i++) {
        float angle = m_Rotation + float(i) * PI / float(m_Streaks);
        vec2 direction = vec2(cos(angle), sin(angle));
        float along = abs(dot(p, direction));
        float across = dot(p, vec2(-direction.y, direction.x));
        streak += exp(-0.5 * across * across / (width * width)) / (width * 2.5066)
                * exp(-along / (m_Radius * 0.25)) / (m_Radius * 0.5);
    }
    if (m_Streaks > 0) {
        streak /= float(m_Streaks);
    }
    float fade = clamp(1.0 - sqrt(r2) / m_Radius, 0.0, 1.0);
    return mix(round, streak, m_StreakStrength) * fade * fade;
}

void main() {
    vec2 size = floor(gl_FragCoord.xy / texCoord + 0.5);
    vec2 offset = gl_FragCoord.xy - 0.5;
    offset -= size * step(size * 0.5, offset);
    vec2 p = offset * m_TexelSize;
    // Diffraction spreads long wavelengths further. Alpha is for the coverage, see
    // FftPad.frag. Two channels are stored as one complex number.
    float green = glow(p);
    gl_FragColor = vec4(glow(p / 1.06), green, glow(p / 0.94), green);
}
