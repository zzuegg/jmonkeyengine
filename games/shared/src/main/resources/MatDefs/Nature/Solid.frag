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
uniform float m_Roughness;
uniform float m_Metallic;
uniform float m_TintVariation;
uniform float m_SunVisibility;
varying vec4 shade;

#ifdef SECOND_COLOR
    uniform vec4 m_SecondColor;
#endif
#ifdef EMISSIVE_COLOR
    uniform vec4 m_Emissive;
    #ifdef EMISSIVE_RIM
        uniform float m_EmissiveRim;
    #endif
#endif
#ifdef TEXTURED
    uniform sampler2D m_ColorMap;
    uniform sampler2D m_SurfaceMap;
    uniform float m_Tiling;
    #ifndef TRIPLANAR
        varying vec2 uv;
        varying vec4 wTan;
    #endif
#endif
#ifdef TOP_LAYER
    uniform sampler2D m_TopColor;
    uniform sampler2D m_TopSurface;
    uniform float m_TopTiling;
    uniform float m_TopAbove;
#endif

#ifdef GLOW_BELOW
    uniform vec4 m_GlowBelow;
    uniform vec2 m_GlowHeight;
#endif

void main(){
    vec3 p = PBRLightingUtils_getWorldPosition();
    vec3 n = PBRLightingUtils_getWorldNormal();

    NatureLayer l;
    #ifdef TEXTURED
        #ifdef TRIPLANAR
            l = Nature_readTriplanar(m_ColorMap, m_SurfaceMap, p, n, m_Tiling);
        #else
            l = Nature_read(m_ColorMap, m_SurfaceMap, uv * m_Tiling);
            vec3 t = normalize(wTan.xyz - n * dot(wTan.xyz, n));
            l.normal = normalize(mat3(t, cross(n, t) * wTan.w, n) * l.normal);
        #endif
    #else
        l.color = vec4(1.0);
        l.normal = n;
        l.roughness = 1.0;
        l.ao = 1.0;
    #endif
    vec3 base = m_BaseColor.rgb;
    #ifdef SECOND_COLOR
        base = mix(base, m_SecondColor.rgb, shade.g);
    #endif
    l.color.rgb *= base * (1.0 + (shade.b - 0.5) * 2.0 * m_TintVariation);
    l.roughness *= m_Roughness;
    #ifdef TOP_LAYER
        NatureLayer top = Nature_readTop(m_TopColor, m_TopSurface, p, n, m_TopTiling);
        float cover = smoothstep(0.42, 0.62, shade.g + (top.color.a - l.color.a) * 0.35) * smoothstep(m_TopAbove, m_TopAbove + 1.0, p.y);
        l = Nature_mix(l, top, cover);
        l.normal = normalize(l.normal);
    #endif

    PBRSurface surface = PBRLightingUtils_createPBRSurface(normalize(g_CameraPosition - p));
    surface.albedo = l.color.rgb;
    surface.normal = l.normal;
    surface.roughness = clamp(l.roughness, 0.05, 1.0);
    surface.metallic = m_Metallic;
    surface.ao = vec3(l.ao * shade.r);
    PBRLightingUtils_calculatePreLightingValues(surface);

    vec3 local = vec3(0.0);  // point and spot lights, which the sun's shadows leave alone
    for(int i = 0; i < NB_LIGHTS; i += 3){
        if(i >= g_LightCount * 3) break;
        vec3 before = surface.directLightContribution;
        PBRLightingUtils_computeDirectLightContribution(g_LightData[i], g_LightData[i+1], g_LightData[i+2], surface);
        if(g_LightData[i].w > 0.5){
            local += surface.directLightContribution - before;
            surface.directLightContribution = before;
        }
    }
    surface.directLightContribution *= m_SunVisibility * mix(1.0, l.ao, 0.45);
    PBRLightingUtils_computeProbesContribution(surface);

    vec3 ambient = local;
    if(g_IsFirstLightPass){
        ambient += surface.envLightContribution;
        #ifdef GLOW_BELOW
            // Walls and undersides see the lava, the ground next to it only its shine in the air
            float seen = clamp(0.62 - 0.55 * surface.normal.y, 0.0, 1.0);
            ambient += surface.albedo * m_GlowBelow.rgb * seen * surface.ao * exp(-max(p.y - m_GlowHeight.x, 0.0) / m_GlowHeight.y);
        #endif
        #ifdef EMISSIVE_COLOR
            vec3 glow = m_Emissive.rgb * m_Emissive.a;
            #ifdef EMISSIVE_RIM
                float facing = clamp(dot(surface.normal, normalize(g_CameraPosition - p)), 0.0, 1.0);
                glow *= mix(1.0, facing * facing, m_EmissiveRim);
            #endif
            ambient += glow;
        #endif
    }
    gl_FragColor.rgb = surface.directLightContribution + ambient;
    gl_FragColor.a = AmbientShare_encode(ambient, surface.directLightContribution);
}
