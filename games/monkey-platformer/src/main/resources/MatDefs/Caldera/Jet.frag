#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Noise;
uniform vec4 m_Color;
uniform vec4 m_Foot;
uniform float m_Strength;
uniform float m_Speed;
uniform float g_Time;
varying vec2 at;
varying vec2 facing;

void main(){
    float t = g_Time * m_Speed;
    float a = texture2D(m_Noise, vec2(at.x * 2.0, at.y * 0.35 - t * 0.35)).g;
    float b = texture2D(m_Noise, vec2(at.x * 3.0 + 0.4, at.y * 0.6 - t * 0.75)).g;
    float body = smoothstep(0.18, 0.75, a * 0.6 + b * 0.6);
    float rim = smoothstep(0.05, 0.85, abs(facing.x) / max(facing.y, 0.001));       // soft sides
    float ends = smoothstep(0.0, 0.06, at.y) * smoothstep(1.0, 0.45, at.y + 0.25 * (a - 0.5));
    vec3 color = mix(m_Foot.rgb, m_Color.rgb, smoothstep(0.0, 0.55, at.y)) * (0.65 + 0.6 * b);
    gl_FragColor = vec4(color, clamp(body * rim * ends * m_Strength, 0.0, 1.0));
}
