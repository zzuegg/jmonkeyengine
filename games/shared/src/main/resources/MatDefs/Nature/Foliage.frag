#import "ShaderLib/SceneSurfaceOutput.glsllib"
#import "Common/ShaderLib/GLSLCompat.glsllib"

#define ENABLE_PBRLightingUtils_getWorldPosition 1
#define ENABLE_PBRLightingUtils_getWorldNormal 1
#define ENABLE_PBRLightingUtils_computeDirectLightContribution 1
#define ENABLE_PBRLightingUtils_computeProbesContribution 1
#define SPECULAR_AA 1
#import "ShaderLib/SceneShadow.glsllib"
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"
#import "ShaderLib/SceneLight.glsllib"
#import "ShaderLib/Nature.glsllib"

uniform vec3 g_CameraPosition;

uniform vec4 m_BaseColor;
uniform vec4 m_TipColor;
uniform vec4 m_Transmission;
uniform float m_Veins;
uniform float m_Roughness;
uniform float m_TintVariation;

#ifdef NEAR_FADE
    uniform vec2 m_NearFade;
#endif

varying vec2 uv;
varying vec4 shade;

void main(){
    vec3 p = PBRLightingUtils_getWorldPosition();
    #if defined(NEAR_FADE) && !defined(SCENE_SURFACE)
        // A camera inside a crown looks through it. The pattern stays the same on the screen, so it does not flicker.
        float whole = smoothstep(m_NearFade.x, m_NearFade.y, distance(g_CameraPosition, p));
        if(whole < fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(0.06711056, 0.00583715))))) discard;
    #endif
    vec3 n = PBRLightingUtils_getWorldNormal();
    vec3 v = normalize(g_CameraPosition - p);
    if(!gl_FrontFacing) n = -n;

    vec3 albedo = mix(m_BaseColor.rgb, m_TipColor.rgb, smoothstep(0.0, 1.0, uv.y));
    // A mid rib and side veins, faded out before they get thinner than a pixel.
    float side = abs(uv.x * 2.0 - 1.0);
    float ribWidth = fwidth(side);
    float rib = (1.0 - smoothstep(0.05, 0.12 + ribWidth, side)) * clamp(1.0 - ribWidth * 2.0, 0.0, 1.0);
    float phase = (uv.y * 2.0 - side * 0.7) * 9.0;
    float vein = smoothstep(0.75, 1.0, abs(fract(phase) * 2.0 - 1.0)) * clamp(1.0 - fwidth(phase) * 3.0, 0.0, 1.0);
    albedo *= 1.0 + m_Veins * (0.7 * rib + 0.22 * vein);
    float tint = (shade.b - 0.5) * 2.0 * m_TintVariation;
    albedo *= 1.0 + tint * vec3(1.0, 0.7, 0.2);

    PBRSurface surface = PBRLightingUtils_createPBRSurface(v);
    surface.albedo = albedo;
    surface.normal = n;
    surface.geometryNormal = n;
    surface.roughness = m_Roughness;
    surface.metallic = 0.0;
    surface.ao = vec3(shade.a);
    PBRLightingUtils_calculatePreLightingValues(surface);

    #ifdef SCENE_SURFACE
        SceneSurface_write(surface, vec3(0.0));
    #else
        vec3 lamps = SceneLight_add(surface);
        vec3 through = vec3(0.0);
        for(int i = 0; i < NB_LIGHTS; i += 3){
            if(i >= g_LightCount * 3) break;
            if(g_LightData[i].w < 0.5){
                vec3 l = -normalize(g_LightData[i+1].xyz);
                float back = clamp(dot(-n, l) * 0.7 + 0.3, 0.0, 1.0);
                float glow = pow(clamp(dot(v, -normalize(l + n * 0.3)), 0.0, 1.0), 4.0);
                through += g_LightData[i].rgb * (back * 0.30 + glow * 0.45);
            }
        }
        surface.directLightContribution += through * m_Transmission.rgb * albedo * (1.0 + 0.3 * vein);
        surface.directLightContribution *= mix(0.45, 1.0, shade.a);
        vec3 sky = SceneLight_getSky(surface);
        gl_FragColor = SceneLight_finish(surface.directLightContribution, sky, lamps);
    #endif
}
