#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec4 m_Color;
uniform float m_Travel;
uniform float m_Way;
uniform float m_Strength;
uniform vec3 g_CameraPosition;

varying vec3 position;
varying vec2 at;
varying vec2 line;

// Metres from one streak to the next on the same line
const float APART = 19.0;

void main() {
    float speed = 0.85 + 0.3 * fract(line.x * 7.31);
    float place = (at.x - m_Travel * speed) / APART + line.x;
    float x = fract(place);
    // The bright head flies in front and the tail follows.
    x = m_Way >= 0.0 ? x : 1.0 - x;
    float shape = smoothstep(0.35, 0.96, x) * (1.0 - smoothstep(0.96, 1.0, x));
    float across = 1.0 - abs(at.y * 2.0 - 1.0);
    float far = distance(g_CameraPosition, position);
    float seen = smoothstep(2.5, 7.0, far) * (1.0 - smoothstep(70.0, 130.0, far));
    float alpha = shape * smoothstep(0.0, 0.8, across) * seen * line.y * m_Strength * abs(m_Way);
    gl_FragColor = vec4(m_Color.rgb, clamp(alpha * m_Color.a, 0.0, 1.0));
}
