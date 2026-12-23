#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform sampler2D m_SkyMap;
uniform sampler2D m_CloudNoise;
uniform vec3 m_SunDirection;
uniform vec4 m_SunColor;
uniform float m_SunBrightness;
uniform float m_CloudCover;
uniform float m_CloudSpeed;
uniform float m_Brightness;
uniform float m_Rain;
uniform float g_Time;

varying vec3 direction;

float cloud(vec2 p, float lod) {
    float large = textureLod(m_CloudNoise, p * 0.035, lod).r;
    float detail = textureLod(m_CloudNoise, p * 0.16 + large * 0.05, lod).g;
    float billow = textureLod(m_CloudNoise, p * 0.09, lod).b;
    float cover = m_CloudCover + 0.3 * m_Rain;
    float d = large * 0.72 + detail * 0.20 + billow * 0.16;
    return smoothstep(1.0 - cover, 1.28 - cover, d);
}

void main() {
    vec3 dir = normalize(direction);
    // The panorama's first row is the zenith.
    vec2 uv = vec2((atan(dir.z, dir.x) + 3.14159265) / 6.2831853, acos(clamp(dir.y, -1.0, 1.0)) / 3.14159265);
    // The gradient at the seam would pick the smallest mipmap.
    vec3 color = textureLod(m_SkyMap, uv, 0.0).rgb;

    float toSun = max(dot(dir, m_SunDirection), 0.0);
    if (dir.y > 0.005) {
        // Clouds on a curved layer.
        float distance = 1.0 / (dir.y + 0.09);
        vec2 p = dir.xz * distance * 6.0 + vec2(g_Time * 0.05, g_Time * 0.02) * m_CloudSpeed;
        float lod = clamp(log2(distance * 0.45), 0.0, 6.0);
        float density = cloud(p, lod);
        if (density > 0.001) {
            // Thickness towards the sun darkens the far side.
            vec2 step = m_SunDirection.xz / (m_SunDirection.y + 0.3) * 0.55;
            float shade = cloud(p + step, lod + 1.0) * 0.6 + cloud(p + step * 2.4, lod + 1.5) * 0.4;
            float light = exp(-1.5 * shade * density);
            float silver = pow(toSun, 12.0) * (1.0 - density) * 1.2;
            vec3 shadow = textureLod(m_SkyMap, vec2(uv.x, 0.12), 3.0).rgb * 0.9 + vec3(0.18);
            vec3 lit = m_SunColor.rgb * 1.75;
            vec3 cloudColor = mix(shadow, lit, light) + m_SunColor.rgb * silver;
            float fade = smoothstep(0.02, 0.20, dir.y);
            color = mix(color, cloudColor, density * 0.95 * fade);
            toSun *= 1.0 - density * 0.02 * fade;
        }
    }
    float disc = smoothstep(0.99985, 0.99993, toSun);
    float glow = pow(toSun, 900.0) * 1.4 + pow(toSun, 60.0) * 0.22;
    color += m_SunColor.rgb * (disc * m_SunBrightness + glow);
    // Rain clouds are gray, and hide the sun.
    float gray = dot(min(color, vec3(1.5)), vec3(0.3, 0.55, 0.15));
    color = mix(color, vec3(0.62, 0.7, 0.8) * (0.14 + 0.36 * gray), 0.9 * m_Rain);
    gl_FragColor = vec4(color * m_Brightness, 1.0);
}
