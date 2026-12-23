#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Noise;
uniform vec4 m_Color;
uniform vec4 m_FogColor;
uniform float m_FogDensity;
uniform float m_Density;
uniform vec2 m_Wind;
uniform float m_Size;
uniform vec3 g_CameraPosition;
uniform float g_Time;

varying vec3 place;

void main() {
    vec2 uv = (place.xz + m_Wind * g_Time) / m_Size + place.y * 0.137;
    vec2 other = (place.xz - m_Wind.yx * g_Time * 0.7) / (m_Size * 0.37) + place.y * 0.071;
    float cover = texture2D(m_Noise, uv).r * 0.65 + texture2D(m_Noise, other).r * 0.35;
    vec3 way = place - g_CameraPosition;
    float far = length(way);
    // Seen from the side a layer would be a line, so it fades there and close to the eye.
    float slope = abs(way.y) / max(far, 0.01);
    float alpha = m_Density * smoothstep(0.30, 0.70, cover) * smoothstep(0.0, 0.10, slope) * smoothstep(3.0, 18.0, far);
    float fog = 1.0 - exp(-m_FogDensity * m_FogDensity * far * far);
    gl_FragColor = vec4(mix(m_Color.rgb, m_FogColor.rgb, fog), alpha);
}
