#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Noise;
uniform vec4 m_Color;
uniform vec4 m_Foot;
uniform float m_Glow;
uniform float m_Strength;
uniform float m_Speed;
uniform float g_Time;

varying vec2 at;
varying vec2 facing;

void main() {
    float t = g_Time * m_Speed;
    float a = texture2D(m_Noise, vec2(at.x * 2.0, at.y * 0.9 - t * 0.35)).g;
    float b = texture2D(m_Noise, vec2(at.x * 3.0 + 0.4, at.y * 1.7 - t * 0.75)).g;
    float body = smoothstep(0.18, 0.72, a * 0.6 + b * 0.6);
    // Soft sides
    float rim = smoothstep(0.05, 0.85, abs(facing.x) / max(facing.y, 0.001));
    float ends = smoothstep(0.0, 0.05, at.y) * (1.0 - smoothstep(0.45, 1.0, at.y + 0.3 * (a - 0.5)));
    vec3 color = mix(m_Foot.rgb, m_Color.rgb, smoothstep(0.0, max(0.02, m_Glow), at.y + 0.25 * (0.5 - b)));
    // Whoever drives through it still sees the road.
    float seen = smoothstep(2.0, 11.0, 1.0 / gl_FragCoord.w);
    gl_FragColor = vec4(color * (0.6 + 0.7 * b), clamp(seen * body * rim * ends * m_Strength, 0.0, 0.92));
}
