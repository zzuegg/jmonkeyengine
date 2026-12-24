#import "Common/ShaderLib/GLSLCompat.glsllib"

uniform vec3 m_SunDirection;   // the way the light travels
uniform vec4 m_SunColor;
uniform float m_SunDisc;
uniform float m_Brightness;
uniform vec4 m_Zenith;
uniform vec4 m_Horizon;
uniform vec4 m_Sea;
uniform vec4 m_CloudLight;
uniform vec4 m_CloudShade;
uniform sampler2D m_CloudNoise;
uniform float m_Coverage;
uniform float m_CloudSpeed;
uniform float g_Time;

varying vec3 direction;

float cloudDensity(vec2 p, float lod){
    vec2 drift = vec2(g_Time * m_CloudSpeed, g_Time * m_CloudSpeed * 0.35);
    float cover = textureLod(m_CloudNoise, p * 0.11 + drift * 0.6, lod).b;
    float billow = textureLod(m_CloudNoise, p * 0.31 + drift, lod).r;
    float detail = textureLod(m_CloudNoise, p * 1.13 + drift * 1.6, lod).g;
    float d = cover * 0.62 + billow * 0.42 + (detail - 0.5) * 0.11;
    return d - (1.0 - m_Coverage);
}

// The light around the sun, without the disc.
vec3 glowAround(float toSun){
    return m_SunColor.rgb * (0.06 * pow(toSun, 6.0) + 0.32 * pow(toSun, 90.0));
}

#ifdef MIRRORED
// Waves lean towards the sun and away from it, so the light reaches far up and down but hardly to the sides.
float pathOfLight(vec3 d, vec3 sun){
    vec2 ahead = sun.xz / max(length(sun.xz), 0.001);
    float across = (d.x * ahead.y - d.z * ahead.x) / 0.035;
    float along = (d.y - sun.y) / 0.11;
    return exp(-across * across - along * along) * step(0.0, dot(d.xz, ahead)) * smoothstep(-0.02, 0.03, sun.y);
}
#endif

void main(){
    vec3 d = normalize(direction);
    vec3 sun = -normalize(m_SunDirection);
    float up = max(d.y, 0.0);
    float toSun = max(dot(d, sun), 0.0);

    vec3 sky = mix(m_Horizon.rgb, m_Zenith.rgb, 1.0 - pow(1.0 - up, 3.2));
    sky += glowAround(toSun);

    // Clouds lie on a slightly curved layer, so they stay round towards the horizon.
    float horizon = d.y + 0.10;
    vec2 p = d.xz / max(horizon, 0.02);
    float footprint = 0.45 / max(horizon, 0.05);
    float lod = clamp(log2(footprint * 0.35), 0.0, 5.0);
    float density = cloudDensity(p, lod);
    float mask = smoothstep(0.0, 0.24, density) * smoothstep(0.015, 0.10, d.y);
    if(mask > 0.001){
        vec2 toward = (sun.xz / (sun.y + 0.10) - p);
        toward = normalize(toward) * 0.16;
        float shade = 0.0;
        for(int i = 1; i <= 3; i++){
            shade += max(cloudDensity(p + toward * float(i), lod + 0.5), 0.0);
        }
        float light = exp(-shade * 2.4);
        float body = smoothstep(0.0, 0.45, density);
        vec3 bright = m_CloudLight.rgb;
        vec3 dark = mix(m_Horizon.rgb, m_CloudShade.rgb, 0.65);
        vec3 cloud = mix(dark, bright, light * (1.0 - 0.25 * body));
        cloud += m_SunColor.rgb * pow(toSun, 12.0) * (1.0 - body) * 0.5;
        float haze = smoothstep(0.02, 0.30, d.y);
        cloud = mix(m_Horizon.rgb * 1.04, cloud, 0.35 + 0.65 * haze);
        sky = mix(sky, cloud, mask * (0.72 + 0.28 * haze));
    }
#ifdef MIRRORED
    // Mixed and not added, because the mirror picture can't hold more than white and would shift the color.
    float glow = max(max(m_SunColor.r, m_SunColor.g), max(m_SunColor.b, 0.0001));
    float path = pathOfLight(d, sun) * (1.0 - mask * 0.95) * glow * min(m_SunDisc, 1.0);
    sky = mix(sky, mix(m_SunColor.rgb / glow, vec3(1.0), 0.3), path * 0.9);
#else
    float disc = smoothstep(0.99965, 0.99985, dot(d, sun)) * (1.0 - mask * 0.95);
    sky += m_SunColor.rgb * disc * m_SunDisc;
#endif

    // The water ends a little below the horizon. What is left mirrors the light above it, or it would be a dull line.
    vec3 above = m_Horizon.rgb + glowAround(max(dot(vec3(d.x, -d.y, d.z), sun), 0.0));
    vec3 sea = mix(above, m_Sea.rgb, smoothstep(0.0, 0.12, -d.y));
#ifndef MIRRORED
    sea += m_SunColor.rgb * disc * m_SunDisc; // so that a rising sun comes out of the water and not out of the air above it
#endif
    gl_FragColor = vec4((d.y < 0.0 ? sea : sky) * m_Brightness, 1.0);
}
