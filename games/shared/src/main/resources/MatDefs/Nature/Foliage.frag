#import "Common/ShaderLib/GLSLCompat.glsllib"

#define ENABLE_PBRLightingUtils_getWorldPosition 1
#define ENABLE_PBRLightingUtils_getWorldNormal 1
#define ENABLE_PBRLightingUtils_computeDirectLightContribution 1
#define ENABLE_PBRLightingUtils_computeProbesContribution 1
#define SPECULAR_AA 1
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"
#import "ShaderLib/Nature.glsllib"
#import "ShaderLib/AmbientShare.glsllib"

uniform vec4 g_LightData[NB_LIGHTS];
uniform int g_LightCount;
uniform bool g_IsFirstLightPass;
uniform vec3 g_CameraPosition;

uniform vec4 m_BaseColor;
uniform vec4 m_TipColor;
uniform vec4 m_Transmission;
uniform float m_Veins;
uniform float m_Roughness;
uniform float m_TintVariation;

varying vec2 uv;
varying vec4 shade;

void main(){
    vec3 p = PBRLightingUtils_getWorldPosition();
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

    vec3 through = vec3(0.0);
    vec3 local = vec3(0.0);  // point and spot lights, which the sun's shadows leave alone
    for(int i = 0; i < NB_LIGHTS; i += 3){
        if(i >= g_LightCount * 3) break;
        vec3 before = surface.directLightContribution;
        PBRLightingUtils_computeDirectLightContribution(g_LightData[i], g_LightData[i+1], g_LightData[i+2], surface);
        if(g_LightData[i].w > 0.5){
            local += surface.directLightContribution - before;
            surface.directLightContribution = before;
        }
        if(g_LightData[i].w < 0.5){
            vec3 l = -normalize(g_LightData[i+1].xyz);
            float back = clamp(dot(-n, l) * 0.7 + 0.3, 0.0, 1.0);
            float glow = pow(clamp(dot(v, -normalize(l + n * 0.3)), 0.0, 1.0), 4.0);
            through += g_LightData[i].rgb * (back * 0.30 + glow * 0.45);
        }
    }
    surface.directLightContribution += through * m_Transmission.rgb * albedo * (1.0 + 0.3 * vein);
    surface.directLightContribution *= mix(0.45, 1.0, shade.a);
    PBRLightingUtils_computeProbesContribution(surface);

    vec3 ambient = local;
    if(g_IsFirstLightPass){
        ambient += surface.envLightContribution;
    }
    gl_FragColor.rgb = surface.directLightContribution + ambient;
    gl_FragColor.a = AmbientShare_encode(ambient, surface.directLightContribution);
}
