#import "Common/ShaderLib/GLSLCompat.glsllib"

#define ENABLE_PBRLightingUtils_getWorldPosition 1
#define ENABLE_PBRLightingUtils_getWorldNormal 1
#define ENABLE_PBRLightingUtils_computeDirectLightContribution 1
#define ENABLE_PBRLightingUtils_computeProbesContribution 1
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"
#import "ShaderLib/AmbientShare.glsllib"

uniform vec4 g_LightData[NB_LIGHTS];
uniform int g_LightCount;
uniform bool g_IsFirstLightPass;
uniform vec3 g_CameraPosition;

uniform vec4 m_BaseColor;
uniform vec4 m_Lining;
uniform float m_Softness;
varying float open;

#ifdef EMISSIVE_COLOR
    uniform vec4 m_Emissive;
#endif

void main(){
    vec3 p = PBRLightingUtils_getWorldPosition();
    vec3 n = normalize(PBRLightingUtils_getWorldNormal());
    vec3 v = normalize(g_CameraPosition - p);
    float facing = clamp(dot(n, v), 0.0, 1.0);

    PBRSurface surface = PBRLightingUtils_createPBRSurface(v);
    surface.albedo = m_BaseColor.rgb;
    surface.normal = n;
    surface.geometryNormal = n;
    surface.roughness = 1.0;
    surface.metallic = 0.0;
    surface.ao = vec3(open);
    PBRLightingUtils_calculatePreLightingValues(surface);

    vec3 sun = vec3(0.0);
    vec3 local = vec3(0.0);
    for(int i = 0; i < NB_LIGHTS; i += 3){
        if(i >= g_LightCount * 3) break;
        if(g_LightData[i].w < 0.5){
            vec3 l = -normalize(g_LightData[i+1].xyz);
            float wrap = clamp(dot(n, l) * 0.62 + 0.38, 0.0, 1.0);
            float through = pow(clamp(dot(v, -l), 0.0, 1.0), 3.0) * (1.0 - facing);
            sun += g_LightData[i].rgb * 0.318 * (surface.albedo * wrap * wrap * mix(0.5, 1.0, open) + m_Lining.rgb * through * 1.2);
        }
    }
    PBRLightingUtils_computeProbesContribution(surface);
    if(g_IsFirstLightPass){
        // the light inside a cloud is even, so its dark side never gets as dark as stone
        local += surface.envLightContribution * 1.15 + surface.albedo * 0.06;
        #ifdef EMISSIVE_COLOR
            local += m_Emissive.rgb * m_Emissive.a;
        #endif
    }
    gl_FragColor.rgb = sun + local;
    gl_FragColor.a = smoothstep(0.02, m_Softness, facing);
}
