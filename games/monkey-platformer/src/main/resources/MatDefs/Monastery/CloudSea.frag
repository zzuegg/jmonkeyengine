#import "ShaderLib/SceneSurfaceOutput.glsllib"
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "MatDefs/Monastery/CloudSea.glsllib"
#import "ShaderLib/SceneSurface.glsllib"
#ifdef SUN_SHADOWS
    #import "Common/ShaderLib/SunShadows.glsllib"
#endif

uniform vec3 g_CameraPosition;
uniform vec4 m_Light;
uniform vec4 m_Shade;
uniform vec4 m_Horizon;
uniform vec3 m_SunDirection;
uniform vec2 m_Fade;

varying vec3 wPosition;

// How much of the light a shadow takes away
#define DEEPEST_SHADOW 0.156

void main(){
    vec2 p = wPosition.xz;
    vec3 way = wPosition - g_CameraPosition;
    float far = length(way);
    way /= far;

    // detail that a pixel can't show is left out before it can flicker
    float pixel = max(length(dFdx(p)), length(dFdy(p)));
    float lod = max(log2(pixel * 512.0 / 118.0), 1.0);
    float e = max(0.7, pixel * 1.5);
    float here = CloudSea_height(p, lod);
    float dx = CloudSea_height(p + vec2(e, 0.0), lod) - here;
    float dz = CloudSea_height(p + vec2(0.0, e), lod) - here;
    vec2 drift = vec2(0.0034, 0.0019) * g_Time * m_Speed;
    float puff = textureLod(m_CloudNoise, p / 37.0 + drift, max(log2(pixel * 512.0 / 37.0), 1.0)).r;
    vec3 n = normalize(vec3(-dx * m_Height * 1.5 / e, 1.0, -dz * m_Height * 1.5 / e));

    vec3 sun = -normalize(m_SunDirection);
    float lit = clamp(dot(n, sun) * 0.62 + 0.38, 0.0, 1.0);
    float tall = clamp(here * 0.85 + puff * 0.30, 0.0, 1.0);
    vec3 color = mix(m_Shade.rgb, m_Light.rgb, clamp(lit * lit * (0.10 + 1.35 * tall), 0.0, 1.0));
    // light that comes through the crests on the side of the sun
    float toSun = clamp(dot(way, sun), 0.0, 1.0);
    color += m_Horizon.rgb * 0.35 * pow(toSun, 5.0) * smoothstep(0.45, 0.9, tall);

    // the haze hides the far end, and low angles sooner than steep ones
    float haze = smoothstep(m_Fade.x, m_Fade.y, far);
    haze = max(haze, 1.0 - exp(-far * 0.0024));
    color = mix(color, m_Horizon.rgb, haze);
    // Islands throw soft shadows on the sea, and far ones none, because their shadows would have edges as hard as on
    // stone.
    float open = smoothstep(25.0, 95.0, far);
    #ifdef SUN_SHADOWS
        if(open < 1.0){
            float sunlight = SunShadows_getLight(wPosition - m_SunShadowData[9].xyz, vec3(0.0, 1.0, 0.0), 0.0);
            color *= 1.0 - DEEPEST_SHADOW * (1.0 - open) * (1.0 - sunlight);
        }
        SceneSurface_writeGlow(color, vec3(0.0, 1.0, 0.0));
    #elif defined(SCENE_SURFACE)
        SceneSurface_writeGlow(color, vec3(0.0, 1.0, 0.0));
    #else
        // The shadow filter reads the alpha: 0.9 is light from everywhere only.
        gl_FragColor = vec4(color, 0.9 * (1.0 - DEEPEST_SHADOW * (1.0 - open)));
    #endif
}
