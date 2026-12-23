#import "ShaderLib/SceneSurfaceOutput.glsllib"
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "ShaderLib/SceneSurface.glsllib"

uniform vec4 m_Color;
uniform vec4 m_Veins;
uniform vec4 m_Tint;
uniform float m_Size;
uniform float m_Speed;
uniform float m_Contrast;
uniform sampler2D m_CloudNoise;
uniform vec3 g_CameraPosition;
uniform float g_Time;

varying vec3 wPosition;
varying vec3 wNormal;

// Thin bright lines where two drifting patterns meet, like light on the ground of a pool.
float veins(vec2 p, float t){
    float a = texture2D(m_CloudNoise, p + vec2(t, 0.4 * t)).r;
    float b = texture2D(m_CloudNoise, p * 1.31 + vec2(0.37 - 0.7 * t, t)).r;
    float d = abs(a - b);
    // wider where a pixel covers more of the pattern, so that the lines calm down into an even glow with distance
    float w = 0.10 + 1.5 * fwidth(d);
    return (1.0 - smoothstep(0.0, w, d)) * clamp(0.16 / w, 0.0, 1.0);
}

void main(){
    vec3 n = normalize(wNormal);
    vec2 p = abs(n.y) > 0.6 ? wPosition.xz : vec2(wPosition.x + wPosition.z, wPosition.y);
    p /= m_Size;
    float t = g_Time * m_Speed;
    float v = veins(p, t);
    float soft = texture2D(m_CloudNoise, p * 0.23 - vec2(t * 0.3)).b;
    vec3 view = normalize(g_CameraPosition - wPosition);
    float rim = pow(1.0 - clamp(abs(dot(view, n)), 0.0, 1.0), 4.0);
    vec3 color = m_Color.rgb * (0.82 + 0.30 * soft);
    color = mix(color, m_Veins.rgb, v * m_Contrast);
    color = mix(color, m_Veins.rgb, rim * 0.35);
    SceneSurface_writeGlow(color * m_Tint.rgb, n);
}
