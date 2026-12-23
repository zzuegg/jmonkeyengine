#import "ShaderLib/SceneSurfaceOutput.glsllib"
#import "Common/ShaderLib/GLSLCompat.glsllib"

#define ENABLE_PBRLightingUtils_getWorldPosition 1
#define ENABLE_PBRLightingUtils_getWorldNormal 1
#define ENABLE_PBRLightingUtils_computeDirectLightContribution 1
#define ENABLE_PBRLightingUtils_computeProbesContribution 1
#import "ShaderLib/SceneShadow.glsllib"
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"
#import "ShaderLib/SceneLight.glsllib"

uniform vec3 g_CameraPosition;
uniform float g_Time;

uniform vec4 m_ShallowColor;
uniform vec4 m_FoamColor;
uniform sampler2D m_CloudNoise;
uniform float m_Speed;
uniform float m_Width;

varying vec2 uv;
varying vec4 shade;

float water(vec2 p, float t){
    // Long streaks that stretch where the water falls. Every strand is shifted by its own amount, or the
    // clumps in the noise would line up across the fall like the steps of a ladder.
    float stretch = mix(1.0, 0.22, shade.r);
    float strand = texture2D(m_CloudNoise, vec2(p.x * 0.17, 0.37)).r + 0.5 * texture2D(m_CloudNoise, vec2(p.x * 0.61, 0.81)).g;
    p.y += strand * 9.0 * shade.r;
    float a = texture2D(m_CloudNoise, vec2(p.x * 0.31, (p.y - t) * 0.22 * stretch)).r;
    float b = texture2D(m_CloudNoise, vec2(p.x * 0.73 + 0.4, (p.y - t * 1.35) * 0.31 * stretch)).g;
    return a * 0.6 + b * 0.4;
}

void main(){
    vec3 p = PBRLightingUtils_getWorldPosition();
    vec3 n = PBRLightingUtils_getWorldNormal();
    vec3 v = normalize(g_CameraPosition - p);
    if(dot(n, v) < 0.0) n = -n;

    vec2 q = vec2(uv.x * m_Width, uv.y);
    float t = g_Time * m_Speed;
    float w = water(q, t);
    float e = 0.12;
    vec2 slope = vec2(water(q + vec2(e, 0.0), t) - w, water(q + vec2(0.0, e), t) - w) / e;
    vec3 side = normalize(cross(vec3(0.0, 1.0, 0.001), n) + vec3(0.0001, 0.0, 0.0));
    n = normalize(n - (side * slope.x + cross(n, side) * slope.y) * 0.35);

    float bank = min(uv.x, 1.0 - uv.x) * m_Width;
    if(bank + (w - 0.5) * 0.35 < 0.10 * shade.r) discard;
    float foam = smoothstep(0.70 - 0.58 * shade.r, 0.90 - 0.20 * shade.r, w + 0.22 * (1.0 - smoothstep(0.0, 0.5, bank)));

    PBRSurface surface = PBRLightingUtils_createPBRSurface(v);
    surface.albedo = mix(m_ShallowColor.rgb, m_FoamColor.rgb, foam);
    surface.normal = n;
    surface.roughness = mix(0.12, 0.75, foam);
    surface.metallic = 0.0;
    PBRLightingUtils_calculatePreLightingValues(surface);
    #ifdef SCENE_SURFACE
        SceneSurface_write(surface, vec3(0.0));
    #else
        vec3 lamps = SceneLight_add(surface);
        vec3 sky = SceneLight_getSky(surface);
        gl_FragColor = SceneLight_finish(surface.directLightContribution, sky, lamps);
    #endif
}
