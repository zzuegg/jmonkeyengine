#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 m_Color;
uniform vec4 m_SecondColor;
uniform float m_Stripes;
uniform float m_Strength;
uniform float m_Near;

varying vec2 texCoord;

void main() {
    vec4 color = m_Color;
    if (m_Stripes > 0.0) {
        float u = texCoord.x * m_Stripes;
        float w = fwidth(u) + 0.02;
        float wave = abs(fract(u) - 0.5) * 2.0;
        color = mix(m_Color, m_SecondColor, smoothstep(0.5 - w, 0.5 + w, wave));
    }
    float across = 1.0 - abs(texCoord.y * 2.0 - 1.0);
    color.a *= smoothstep(0.0, 0.45, across) * m_Strength;
    if (m_Near > 0.0) {
        color.a *= smoothstep(0.35 * m_Near, m_Near, 1.0 / gl_FragCoord.w);
    }
    gl_FragColor = color;
}
