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
#import "Common/MatDefs/Vegetation/VegetationSurface.glsllib"

#ifdef TRANSLUCENCY
    #import "Common/ShaderLib/LeafLight.glsllib"
    uniform vec4 m_Translucency;
#endif

#ifdef USE_FOG
    #import "Common/ShaderLib/MaterialFog.glsllib"
#endif

void main() {
    float translucency;
    PBRSurface surface = Vegetation_readSurface(translucency);
    surface.fZero *= VEGETATION_REFLECTANCE;
    surface.specularColor *= VEGETATION_REFLECTANCE;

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
            vec3 through = surface.diffuseColor * light.color.rgb * (light.fallOff
                    * LeafLight_getTransmitted(surface.normal, light.dir, surface.viewDir));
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
