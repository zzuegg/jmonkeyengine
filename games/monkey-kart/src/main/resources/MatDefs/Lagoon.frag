#import "Common/ShaderLib/GLSLCompat.glsllib"
#ifdef SUN_SHADOWS
    #import "Common/ShaderLib/SunShadows.glsllib"
#endif

uniform sampler2D m_Ripples;
uniform sampler2D m_SkyMap;
uniform vec3 m_SunDirection;
uniform vec4 m_SunColor;
uniform vec4 m_ShallowColor;
uniform vec4 m_DeepColor;
uniform vec4 m_FogColor;
uniform float m_FogDensity;
uniform vec3 g_CameraPosition;
uniform float g_Time;

#ifdef FROZEN
    uniform sampler2D m_IceMap;
#endif

varying vec3 position;
varying float depth;

vec2 ripple(vec2 uv) {
    return texture2D(m_Ripples, uv).xy * 2.0 - 1.0;
}

void main() {
    vec2 p = position.xz;
    vec3 toCamera = g_CameraPosition - position;
    float distance = length(toCamera);
    vec3 view = toCamera / distance;

    vec2 slope = ripple(p * 0.045 + vec2(g_Time * 0.010, g_Time * 0.007))
            + ripple(p.yx * 0.11 - vec2(g_Time * 0.021, -g_Time * 0.013)) * 0.8
            + ripple(p * 0.31 + vec2(-g_Time * 0.05, g_Time * 0.04)) * 0.5;
    float calm = 1.0 / (1.0 + distance * 0.012);
    vec3 normal = normalize(vec3(slope.x * 0.16 * calm, 1.0, slope.y * 0.16 * calm));

    #ifdef FROZEN
        vec4 ice = texture2D(m_IceMap, p * 0.035);
        vec4 wide = texture2D(m_IceMap, p.yx * 0.0091 + 0.3);
        normal = normalize(vec3(slope.x * 0.012, 1.0, slope.y * 0.012));
    #endif

    float facing = max(dot(normal, view), 0.0);
    float fresnel = 0.02 + 0.98 * pow(1.0 - facing, 5.0);
    vec3 mirrored = reflect(-view, normal);
    mirrored.y = abs(mirrored.y);
    vec2 uv = vec2((atan(mirrored.z, mirrored.x) + 3.14159265) / 6.2831853,
            acos(clamp(mirrored.y, 0.0, 1.0)) / 3.14159265);
    vec3 sky = textureLod(m_SkyMap, uv, 0.0).rgb;

    float d = clamp(depth, 0.0, 1.0);
    vec3 body = mix(m_ShallowColor.rgb, m_DeepColor.rgb, 1.0 - exp(-d * 4.5));
    // Light that shines through the crests.
    body *= 0.85 + 0.6 * clamp(slope.x * m_SunDirection.x + slope.y * m_SunDirection.z, -0.5, 0.8);

    #ifdef FROZEN
        // Clear dark ice with white cracks, and snow that the wind has left in patches and at the shore.
        body = mix(m_DeepColor.rgb, m_ShallowColor.rgb, clamp(ice.r * 0.75 + wide.r * 0.5 - 0.1, 0.0, 1.0));
        float drift = smoothstep(0.50, 0.68, wide.a * 0.75 + ice.a * 0.35 + smoothstep(0.10, 0.0, d) * 0.6);
        fresnel *= 1.0 - drift;
    #endif

    vec3 halfway = normalize(m_SunDirection + view);
    // Far ripples are smaller than a pixel: a wider, dimmer highlight stands in for them.
    float sharpness = mix(900.0, 120.0, smoothstep(10.0, 200.0, distance));
    float glint = pow(max(dot(normal, halfway), 0.0), sharpness) * sharpness * 0.012;

    float sunlight = 1.0;
    #ifdef SUN_SHADOWS
        sunlight = SunShadows_getLight(position - m_SunShadowData[9].xyz, vec3(0.0, 1.0, 0.0), 0.0);
        glint *= sunlight;
    #endif
    // Shade keeps the light of the sky.
    float shade = mix(0.4, 1.0, sunlight);
    body *= shade;

    vec3 color = mix(body, sky, fresnel) + m_SunColor.rgb * min(glint, 12.0);

    #ifdef FROZEN
        color = mix(color, vec3(0.74, 0.80, 0.90) * mix(0.45, 1.0, sunlight), drift);
    #endif

    // Foam rolls in where the water is shallow.
    float noise = ripple(p * 0.13 + slope * 0.02).x * 0.5 + 0.5;
    float wave = sin(depth * 95.0 + g_Time * 1.1 + noise * 5.0) * 0.5 + 0.5;
    float foam = smoothstep(0.055, 0.0, depth) * smoothstep(0.35, 0.9, wave * 0.6 + noise * 0.6);
    #ifndef FROZEN
        color = mix(color, vec3(0.95) * shade, foam * 0.85);
    #endif

    float fog = 1.0 - exp(-distance * distance * m_FogDensity * m_FogDensity);
    color = mix(color, m_FogColor.rgb, fog);
    float alpha = max(smoothstep(0.0, 0.16, depth) * 0.55 + 0.40 + fresnel, foam);
    #ifdef FROZEN
        alpha = 1.0;
    #endif
    alpha *= smoothstep(-0.004, 0.012, depth);
    gl_FragColor = vec4(color, clamp(alpha, 0.0, 1.0));
}
