#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 m_BackColor;
uniform vec4 m_ArrowColor;
uniform float m_Glow;
uniform float g_Time;

varying vec2 texCoord;

void main() {
    float across = abs(texCoord.x - 0.5) * 2.0;
    float v = texCoord.y * 3.0 + across * 0.55;
    float t = fract(v - g_Time * 1.6);
    float w = fwidth(v) * 1.2;
    float arrow = smoothstep(0.10 - w, 0.10 + w, t) * (1.0 - smoothstep(0.52 - w, 0.52 + w, t));
    arrow *= 1.0 - smoothstep(0.80, 0.84, across);
    float edge = smoothstep(0.88, 0.92, across);
    vec3 color = mix(m_BackColor.rgb, m_ArrowColor.rgb * m_Glow, max(arrow, edge * 0.8));
    float fade = 1.0 - smoothstep(0.97, 1.0, across);
    gl_FragColor = vec4(color, fade);
}
