#import "Common/ShaderLib/GLSLCompat.glsllib"

#define ENABLE_PBRLightingUtils_getWorldPosition 1
#define ENABLE_PBRLightingUtils_getWorldNormal 1
#define ENABLE_PBRLightingUtils_getWorldTangent 1
#define ENABLE_PBRLightingUtils_getTexCoord 1
#define ENABLE_PBRLightingUtils_readPBRSurface 1
#define ENABLE_PBRLightingUtils_computeDirectLightContribution 1
#define ENABLE_PBRLightingUtils_computeProbesContribution 1
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"
#import "Common/MatDefs/Vegetation/VegetationCoverage.glsllib"

uniform vec4 g_LightData[NB_LIGHTS];
uniform int g_LightCount;
uniform bool g_IsFirstLightPass;
uniform vec3 g_CameraPosition;
uniform mat4 g_ViewMatrix;
#ifndef IMPOSTOR
    uniform mat4 g_ViewProjectionMatrix;
#endif
#import "Common/ShaderLib/ViewDirection.glsllib"

#ifdef TRANSLUCENCY
    uniform vec4 m_Translucency;

    /** The light that reaches the camera through a leaf. */
    vec3 getTransmittedLight(PBRSurface surface, Light light) {
        float behind = clamp(0.2 - 0.8 * dot(surface.normal, light.dir), 0.0, 1.0);
        // Leaves glow the most when they are in front of the light.
        float glow = pow(clamp(-dot(surface.viewDir, light.dir), 0.0, 1.0), 6.0);
        return surface.diffuseColor * light.color.rgb
                * (light.fallOff * (0.8 * behind + 0.5 * glow) / PI);
    }
#endif

#ifdef USE_FOG
    #import "Common/ShaderLib/MaterialFog.glsllib"
#endif

void main() {
    Vegetation_applyFade();
    vec3 position = wPosition;
    #ifdef IMPOSTOR
        ImpostorSample impostor = Impostor_read();
        position = Impostor_getPosition(impostor);
        gl_FragDepth = Impostor_getDepth(position);
    #endif
    #ifdef VEGETATION_HAS_ALPHA
        float alpha = texture2D(m_BaseColorMap, texCoord).a;
        if (Vegetation_sharpenAlpha(alpha, texCoord, vec2(textureSize(m_BaseColorMap, 0)))
                < m_AlphaDiscardThreshold) {
            discard;
        }
    #endif

    PBRSurface surface = PBRLightingUtils_createPBRSurface(ViewDirection_get(position,
            g_CameraPosition, g_ViewMatrix, g_ViewProjectionMatrix));
    PBRLightingUtils_readPBRSurface(surface);
    float translucency = 1.0;
    #ifdef IMPOSTOR
        surface.position = position;
        surface.albedo = impostor.color * Color.rgb;
        surface.normal = impostor.normal;
        surface.geometryNormal = impostor.normal;
        translucency = impostor.translucency;
    #elif !defined(BLADES) && !defined(FIXED_NORMALS)
        if (Vegetation_isBackSide(surface.geometryNormal, surface.viewDir)) {
            surface.normal = -surface.normal;
            surface.geometryNormal = -surface.geometryNormal;
        }
    #endif
    surface.alpha = 1.0;
    PBRLightingUtils_calculatePreLightingValues(surface);
    #if defined(VEGETATION_HAS_ALPHA) || defined(BLADES) || defined(IMPOSTOR)
        // Leaves cover each other from most of the reflected sky and sun.
        surface.fZero *= 0.4;
    #endif

    #ifdef SUN_SHADOWS
        // Shadows need to know how the surface lies. The normals of leaves and grass only say how
        // they are lit.
        vec3 geometryNormal = surface.geometryNormal;
        #if !defined(IMPOSTOR) && (defined(BLADES) || defined(FIXED_NORMALS))
            vec3 shape = cross(dFdx(wPosition), dFdy(wPosition));
            float area = length(shape);
            surface.geometryNormal = area > 0.0 ? shape / area : geometryNormal;
        #endif
    #endif
    vec3 transmitted = vec3(0.0);
    for (int i = 0; i < NB_LIGHTS; i += 3) {
        if (i >= g_LightCount * 3) {
            break;
        }
        vec4 lightData0 = g_LightData[i];
        vec4 lightData1 = g_LightData[i + 1];
        vec4 lightData2 = g_LightData[i + 2];
        PBRLightingUtils_computeDirectLightContribution(lightData0, lightData1, lightData2, surface);
        #ifdef TRANSLUCENCY
            Light light = PBRLightingUtils_newLight(vec4(lightData0.rgb, 1.0), lightData1.xyz,
                    lightData0.w, lightData1.w, lightData2.w, lightData2.xyz);
            PBRLightingUtils_computeLightInWorldSpace(
                    surface.position, surface.normal, surface.viewDir, light);
            vec3 through = getTransmittedLight(surface, light);
            #ifdef SUN_SHADOWS
                through *= SunShadows_getLight(lightData0.w, lightData1.xyz, surface.position,
                        surface.geometryNormal);
            #endif
            transmitted += through;
        #endif
    }
    #ifdef SUN_SHADOWS
        surface.geometryNormal = geometryNormal;
    #endif
    PBRLightingUtils_computeProbesContribution(surface);

    gl_FragColor.rgb = surface.directLightContribution;
    #ifdef TRANSLUCENCY
        gl_FragColor.rgb += transmitted * m_Translucency.rgb * translucency;
    #endif
    if (g_IsFirstLightPass) {
        gl_FragColor.rgb += surface.bakedLightContribution;
        gl_FragColor.rgb += surface.envLightContribution;
        gl_FragColor.rgb += surface.emission;
    }
    gl_FragColor.a = surface.alpha;

    #ifdef USE_FOG
        gl_FragColor = MaterialFog_calculateFogColor(vec4(gl_FragColor));
    #endif
}
