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

uniform sampler2D m_GrassColor;
uniform sampler2D m_GrassSurface;
uniform sampler2D m_SandColor;
uniform sampler2D m_SandSurface;
uniform sampler2D m_DirtColor;
uniform sampler2D m_DirtSurface;
uniform sampler2D m_RockColor;
uniform sampler2D m_RockSurface;
uniform vec4 m_Tiling;
uniform float m_WetHeight;

varying vec4 weights;

// Hides the repetition of a layer by fading to a larger copy of it with distance.
NatureLayer readGround(sampler2D colorMap, sampler2D surfaceMap, vec3 p, vec3 n, float scale, float far){
    NatureLayer near = Nature_readTop(colorMap, surfaceMap, p, n, scale);
    NatureLayer wide = Nature_readTop(colorMap, surfaceMap, p.zyx * vec3(1.0, 1.0, -1.0) + 3.7, n, scale * 0.23);
    return Nature_mix(near, wide, 0.25 + 0.45 * far);
}

#ifdef GLOW_BELOW
    uniform vec4 m_GlowBelow;
    uniform vec2 m_GlowHeight;
#endif

void main(){
    vec3 p = PBRLightingUtils_getWorldPosition();
    vec3 n = PBRLightingUtils_getWorldNormal();
    vec3 toCamera = g_CameraPosition - p;
    float distance = length(toCamera);
    float far = smoothstep(8.0, 60.0, distance);

    NatureLayer rock = Nature_readTriplanar(m_RockColor, m_RockSurface, p, n, m_Tiling.w);
    NatureLayer rockWide = Nature_readTriplanar(m_RockColor, m_RockSurface, p + 5.3, n, m_Tiling.w * 0.21);
    rock = Nature_mix(rock, rockWide, 0.35 + 0.25 * far);
    NatureLayer grass = readGround(m_GrassColor, m_GrassSurface, p, n, m_Tiling.x, far);
    NatureLayer sand = readGround(m_SandColor, m_SandSurface, p, n, m_Tiling.y, far);
    NatureLayer dirt = readGround(m_DirtColor, m_DirtSurface, p, n, m_Tiling.z, far);

    // Large soft variation in brightness and hue.
    float macro = texture2D(m_DirtColor, p.xz * 0.021).a * 0.6 + texture2D(m_SandColor, p.zx * 0.009).a * 0.4;
    grass.color.rgb *= mix(vec3(0.80, 0.86, 0.72), vec3(1.16, 1.10, 0.92), smoothstep(0.2, 0.7, macro));
    rock.color.rgb *= mix(vec3(0.90, 0.92, 0.98), vec3(1.14, 1.05, 0.92), smoothstep(0.2, 0.75, macro));

    // Slopes above about 45 degrees are rock. The heights of the layers give the borders their detail.
    float flatness = smoothstep(0.60, 0.76, n.y + (rock.color.a - 0.5) * 0.16);
    vec4 w = vec4(weights.rgb * flatness, 0.0);
    w.w = max(1.0 - w.x - w.y - w.z, 0.0);
    vec4 h = w * (0.6 + vec4(grass.color.a, sand.color.a * 0.6 + 0.2, dirt.color.a, rock.color.a));
    h = max(h - (max(max(h.x, h.y), max(h.z, h.w)) - 0.32), 0.0);
    h /= h.x + h.y + h.z + h.w;

    NatureLayer l;
    l.color = grass.color * h.x + sand.color * h.y + dirt.color * h.z + rock.color * h.w;
    l.normal = normalize(grass.normal * h.x + sand.normal * h.y + dirt.normal * h.z + rock.normal * h.w);
    l.roughness = dot(h, vec4(grass.roughness, sand.roughness, dirt.roughness, rock.roughness));
    l.ao = dot(h, vec4(grass.ao, sand.ao, dirt.ao, rock.ao));

    float wet = 1.0 - smoothstep(m_WetHeight * 0.35, m_WetHeight, p.y + macro * 0.35 - 0.15);

    PBRSurface surface = PBRLightingUtils_createPBRSurface(toCamera / distance);
    surface.albedo = l.color.rgb * (1.0 - 0.42 * wet);
    surface.normal = normalize(mix(l.normal, n, 0.35 * far));
    surface.roughness = clamp(l.roughness * (1.0 - 0.55 * wet * (h.y + h.w * 0.6)), 0.08, 1.0);
    surface.metallic = 0.0;
    surface.ao = vec3(l.ao * max(weights.a, 0.10));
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
    surface.directLightContribution *= Nature_sunVisibility(weights.a) * mix(1.0, l.ao, 0.45);
    PBRLightingUtils_computeProbesContribution(surface);

    vec3 ambient = local;
    if(g_IsFirstLightPass){
        ambient += surface.envLightContribution;
        #ifdef GLOW_BELOW
            // Walls and undersides see the lava, the ground next to it only its shine in the air
            float seen = clamp(0.62 - 0.55 * surface.normal.y, 0.0, 1.0);
            ambient += surface.albedo * m_GlowBelow.rgb * seen * surface.ao * exp(-max(p.y - m_GlowHeight.x, 0.0) / m_GlowHeight.y);
        #endif
    }
    gl_FragColor.rgb = surface.directLightContribution + ambient;
    gl_FragColor.a = AmbientShare_encode(ambient, surface.directLightContribution);
}
