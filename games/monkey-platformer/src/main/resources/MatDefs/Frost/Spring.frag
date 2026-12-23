#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_Noise;
uniform vec4 m_Area;
uniform vec4 m_Deep;
uniform vec4 m_Shallow;
uniform vec4 m_Sky;
uniform vec3 m_SunDirection;
uniform vec4 m_SunColor;
uniform vec3 g_CameraPosition;
uniform float g_Time;
varying vec3 wPosition;

vec4 waves(vec2 p){
    vec4 a = texture2D(m_Noise, p * 0.055 + vec2(g_Time * 0.010, g_Time * 0.017));
    vec4 b = texture2D(m_Noise, p * 0.13 + vec2(-g_Time * 0.031, g_Time * 0.012) + a.gb * 0.06);
    vec4 c = texture2D(m_Noise, p * 0.31 + vec2(g_Time * 0.043, -g_Time * 0.052));
    return vec4(a.g * 0.5 + b.g * 0.35 + c.g * 0.15, a.b, b.r, c.a);
}

void main(){
    vec2 p = wPosition.xz;
    vec3 toCamera = g_CameraPosition - wPosition;
    float distance = length(toCamera);
    vec3 v = toCamera / distance;
    vec4 w = waves(p);
    const float E = 0.12;
    float dx = waves(p + vec2(E, 0.0)).x - w.x;
    float dz = waves(p + vec2(0.0, E)).x - w.x;
    float calm = 1.0 / (1.0 + distance * 0.035);
    vec3 n = normalize(vec3(-dx * 2.4 * calm, 1.0, -dz * 2.4 * calm));

    vec2 q = abs(p - m_Area.xy) / m_Area.zw;
    #ifdef ROUND
        float rim = (1.0 - length(q)) * min(m_Area.z, m_Area.w);
    #else
        float rim = min((1.0 - q.x) * m_Area.z, (1.0 - q.y) * m_Area.w);
    #endif
    float shallow = smoothstep(3.6 + 2.0 * w.y, 0.2, rim);

    float fresnel = 0.03 + 0.97 * pow(1.0 - max(dot(n, v), 0.0), 5.0);
    vec3 water = mix(m_Deep.rgb, m_Shallow.rgb, clamp(0.75 * shallow + 0.45 * w.x * w.y, 0.0, 1.0));
    // Where it simmers, strings of small bubbles rise to the surface
    float simmer = smoothstep(0.55, 0.85, w.y + 0.35 * (w.x - 0.5));
    float foam = simmer * smoothstep(0.45, 0.8, w.w) * 0.35 + 0.30 * smoothstep(0.55, 0.05, rim + 0.6 * (w.x - 0.5));
    water = mix(water, vec3(0.75, 0.88, 0.90), clamp(foam, 0.0, 1.0));
    vec3 s = -normalize(m_SunDirection);
    float glint = pow(max(dot(n, normalize(s + v)), 0.0), 260.0) * 1.2 * calm;
    vec3 color = mix(water, m_Sky.rgb, fresnel) + m_SunColor.rgb * glint;
    float alpha = mix(0.93, 0.55, shallow * 0.8);
    gl_FragColor = vec4(color, clamp(alpha + fresnel * 0.4 + foam, 0.0, 0.9));
}
