#import "ShaderLib/SceneSurfaceOutput.glsllib"
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "ShaderLib/SceneSurface.glsllib"

uniform sampler2D m_Noise;
uniform float m_Crust;
uniform float m_Heat;
uniform vec3 m_SunDirection;
uniform vec4 m_SunColor;
uniform vec3 g_CameraPosition;
uniform float g_Time;
varying vec3 wPosition;

#ifdef SCENE_SURFACE
    // Lava lights up what is close to it much more than its color in the picture tells, which has to stay low
    #define LIGHT 4.0
#else
    #define LIGHT 1.0
#endif

// The color of hot rock, from dull red to nearly white.
// Kept below the brightness at which tone mapping bleaches colors.
vec3 glow(float heat){
    vec3 c = mix(vec3(0.10, 0.004, 0.0), vec3(0.62, 0.045, 0.004), smoothstep(0.05, 0.42, heat));
    c = mix(c, vec3(1.15, 0.24, 0.012), smoothstep(0.38, 0.66, heat));
    return mix(c, vec3(1.7, 0.80, 0.12), smoothstep(0.66, 0.95, heat)) * LIGHT;
}

void main(){
    #ifdef FALLING
        vec2 p = vec2(wPosition.x + wPosition.z, wPosition.y * 0.30 + g_Time * 0.9);
        float slow = texture2D(m_Noise, p * vec2(0.09, 0.05)).g;
        float fast = texture2D(m_Noise, p * vec2(0.23, 0.11) + vec2(0.0, g_Time * 0.12)).g;
        float heat = 0.26 + 0.85 * slow * fast + 0.30 * (fast - 0.5);
        SceneSurface_writeGlow(glow(heat) * m_Heat, g_CameraPosition - wPosition);
    #else
    vec2 p = wPosition.xz;
    vec2 drift = vec2(g_Time * 0.021, g_Time * 0.013);
    // Two layers that wander in different ways, so that the lava seems to churn
    vec4 broad = texture2D(m_Noise, p * 0.021 + drift * 0.5);
    vec2 bend = (broad.gb - 0.5) * 0.10;
    vec4 a = texture2D(m_Noise, p * 0.047 + bend + drift);
    vec4 b = texture2D(m_Noise, p * 0.11 - bend * 1.7 - drift * 1.6);
    // Plates that swim on it while it is hot, and close up to a crust
    vec4 plate = texture2D(m_Noise, p * 0.062 + bend * 0.5);

    float hot = 0.10 + 0.55 * a.g * broad.g + 0.45 * b.g * broad.b + 0.16 * (b.a - 0.5);
    // Bright seams where the churning lava tears open
    hot += 0.42 * smoothstep(0.34, 0.05, a.r) * smoothstep(0.25, 0.7, broad.b);
    float open = mix(0.80, 0.035, smoothstep(0.0, 1.0, m_Crust));       // width of the cracks
    float width = max(0.06, fwidth(plate.r) * 1.5);
    float solid = smoothstep(open - width, open + width, plate.r + 0.10 * (b.a - 0.5));
    float rim = smoothstep(open + 0.30, open, plate.r) * solid;          // plates are still hot at their edges

    // The slope of the plates, from the texture itself
    float e = 0.004;
    vec2 uv = p * 0.062 + bend * 0.5;
    float hx = texture2D(m_Noise, uv + vec2(e, 0.0)).r - plate.r;
    float hz = texture2D(m_Noise, uv + vec2(0.0, e)).r - plate.r;
    vec3 n = normalize(vec3(-hx * 2.2, 1.0, -hz * 2.2));
    float sun = max(dot(n, -normalize(m_SunDirection)), 0.0);
    vec3 rock = mix(vec3(0.030, 0.026, 0.031), vec3(0.085, 0.072, 0.075), a.a * 0.6 + 0.4 * plate.r);
    vec3 crust = rock * (m_SunColor.rgb * sun + vec3(0.42, 0.38, 0.50));
    crust += glow(0.45 * rim + 0.12) * rim * rim * (1.15 - m_Crust);

    vec3 color = mix(glow(hot) * m_Heat, crust, solid);
    // What is left of the heat in the cracks of a full crust
    SceneSurface_writeGlow(color, vec3(0.0, 1.0, 0.0));
    #endif
}
