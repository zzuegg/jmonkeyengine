#import "ShaderLib/SceneSurfaceOutput.glsllib"
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "ShaderLib/SceneSurface.glsllib"

uniform sampler2D m_Noise;
uniform vec3 m_SunDirection;
uniform vec4 m_SunColor;
uniform vec4 m_FogColor;
uniform float m_FogDensity;
uniform vec3 g_CameraPosition;
uniform float g_Time;

varying vec3 position;
varying float depth;

#ifdef SCENE_SURFACE
    // Lava lights up what is close to it much more than its colour in the picture tells, which has to stay low
    #define LIGHT 4.0
#else
    #define LIGHT 1.0
#endif

// The colour of hot rock, from dull red to yellow. Kept below the brightness at which tone mapping bleaches colours.
vec3 glow(float heat) {
    vec3 c = mix(vec3(0.10, 0.004, 0.0), vec3(0.62, 0.045, 0.004), smoothstep(0.05, 0.42, heat));
    c = mix(c, vec3(1.15, 0.24, 0.012), smoothstep(0.38, 0.66, heat));
    return mix(c, vec3(1.6, 0.74, 0.10), smoothstep(0.66, 0.95, heat)) * LIGHT;
}

void main() {
    vec2 p = position.xz;
    float distance = length(g_CameraPosition - position);
    vec2 drift = vec2(g_Time * 0.021, g_Time * 0.013);
    // Two layers that wander in different ways, so that the lava seems to churn.
    vec4 broad = texture2D(m_Noise, p * 0.013 + drift * 0.3);
    vec2 bend = (broad.gb - 0.5) * 0.12;
    vec4 a = texture2D(m_Noise, p * 0.034 + bend + drift);
    vec4 b = texture2D(m_Noise, p * 0.083 - bend * 1.7 - drift * 1.6);
    vec2 plateUv = p * 0.045 + bend * 0.6 + drift * 0.25;
    vec4 plate = texture2D(m_Noise, plateUv);

    float hot = 0.16 + 0.55 * a.g * broad.g + 0.50 * b.g * broad.b + 0.16 * (b.a - 0.5);
    // Bright seams where the churning lava tears open.
    hot += 0.40 * (1.0 - smoothstep(0.05, 0.40, a.r)) * smoothstep(0.25, 0.7, broad.b);
    float shore = (1.0 - smoothstep(0.0, 0.10, depth)) * (0.75 + 0.25 * sin(g_Time * 1.3 + a.g * 9.0));
    hot += 0.32 * shore;

    // Plates come together in some places and leave others open.
    float open = mix(0.92, 0.25, smoothstep(0.42, 0.66, broad.b + 0.25 * (a.b - 0.5))) + shore * 0.4;
    float width = max(0.08, fwidth(plate.r) * 1.5);
    float solid = smoothstep(open - width, open + width, plate.r + 0.12 * (b.a - 0.5));
    float rim = (1.0 - smoothstep(open, open + 0.32, plate.r)) * solid;

    float e = 0.004;
    float hx = texture2D(m_Noise, plateUv + vec2(e, 0.0)).r - plate.r;
    float hz = texture2D(m_Noise, plateUv + vec2(0.0, e)).r - plate.r;
    vec3 n = normalize(vec3(-hx * 2.2, 1.0, -hz * 2.2));
    float sun = max(dot(n, m_SunDirection), 0.0);
    vec3 rock = mix(vec3(0.030, 0.025, 0.028), vec3(0.085, 0.068, 0.066), a.a * 0.6 + 0.4 * plate.r);
    vec3 crust = rock * (m_SunColor.rgb * sun + vec3(0.45, 0.34, 0.34));
    crust += glow(0.5 * rim + 0.14) * rim * rim;

    vec3 color = mix(glow(hot), crust, solid);
    // Haze over hot lava glows as well.
    float fog = 1.0 - exp(-distance * distance * m_FogDensity * m_FogDensity);
    color = mix(color, m_FogColor.rgb, fog * 0.85);
    SceneSurface_writeGlow(color, vec3(0.0, 1.0, 0.0));
}
