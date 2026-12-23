#ifndef CLUSTERED_LIGHTS
    // The clusters know which light probes are around a point.
    #undef LOCAL_REFLECTIONS
#endif
#import "Common/ShaderLib/GLSLCompat.glsllib"

// enable apis and import PBRLightingUtils
#define ENABLE_PBRLightingUtils_getWorldPosition 1
//#define ENABLE_PBRLightingUtils_getLocalPosition 1
#define ENABLE_PBRLightingUtils_getWorldNormal 1
#define ENABLE_PBRLightingUtils_getWorldTangent 1
#define ENABLE_PBRLightingUtils_getTexCoord 1
#define ENABLE_PBRLightingUtils_readPBRSurface 1
#define ENABLE_PBRLightingUtils_computeDirectLightContribution 1
#define ENABLE_PBRLightingUtils_computeProbesContribution 1

#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"

#ifdef DEBUG_VALUES_MODE
    uniform int m_DebugValuesMode;
#endif

uniform vec4 g_LightData[NB_LIGHTS];
uniform int g_LightCount;
uniform bool g_IsFirstLightPass;
uniform vec3 g_CameraPosition;
uniform mat4 g_ViewMatrix;
uniform mat4 g_ViewProjectionMatrix;
#import "Common/ShaderLib/ViewDirection.glsllib"

#ifdef CLUSTERED_LIGHTS
    #import "Common/ShaderLib/ClusteredLights.glsllib"
    #ifdef AREA_LIGHTS
        #import "Common/ShaderLib/AreaLights.glsllib"
    #endif
    #ifdef LAMP_SHADOWS
        #import "Common/ShaderLib/LampShadows.glsllib"
        #import "Common/ShaderLib/AreaShadows.glsllib"
    #endif
#endif

#if defined(GLOBAL_ILLUMINATION) || defined(LOCAL_REFLECTIONS)
    // Only the first import counts, and those below depend on more defines.
    #import "Common/ShaderLib/Octahedron.glsllib"
#endif

#ifdef LOCAL_REFLECTIONS
    #import "Common/ShaderLib/module/pbrlighting/LocalProbeLight.glsllib"
#endif

#ifdef GLOBAL_ILLUMINATION
    #import "Common/ShaderLib/module/pbrlighting/BouncedLight.glsllib"
#endif

#ifdef FOG_GRID
    #import "Common/ShaderLib/FogGrid.glsllib"
#endif

#ifdef USE_FOG
    #import "Common/ShaderLib/MaterialFog.glsllib"
#endif

void main(){
    vec3 wpos = PBRLightingUtils_getWorldPosition();
    vec3 worldViewDir = ViewDirection_get(wpos, g_CameraPosition, g_ViewMatrix, g_ViewProjectionMatrix);
    
    // Create a blank PBRSurface.
    PBRSurface surface = PBRLightingUtils_createPBRSurface(worldViewDir);
    
    // Read surface data from standard PBR matParams. (note: matParams are declared in 'PBRLighting.j3md' and initialized as uniforms in 'PBRLightingUtils.glsllib')
    PBRLightingUtils_readPBRSurface(surface);          

    //Calculate necessary variables from pbr surface prior to applying lighting. Ensure all texture/param reading and blending occurrs prior to this being called!
    PBRLightingUtils_calculatePreLightingValues(surface);
    
    // Calculate direct lights
    for(int i = 0;i < NB_LIGHTS; i+=3){
        #if (defined(GL_ES) && __VERSION__ >= 300) || (!defined(GL_ES) && __VERSION__ >= 150)
        if(i >= g_LightCount * 3){
            break;
        }
        #endif
        vec4 lightData0 = g_LightData[i];
        vec4 lightData1 = g_LightData[i+1];
        vec4 lightData2 = g_LightData[i+2];    
        PBRLightingUtils_computeDirectLightContribution(
          lightData0, lightData1, lightData2, 
          surface
        );
    }
    #ifdef CLUSTERED_LIGHTS
        if (g_IsFirstLightPass) {
            ClusterRange lights = ClusteredLights_find((g_ViewMatrix * vec4(wpos, 1.0)).xyz);
            for (int i = 0; i < lights.count; i++) {
                vec4 lightData0;
                vec4 lightData1;
                vec4 lightData2;
                int shadowMap;
                ClusteredLights_read(ClusteredLights_getIndex(lights, i), lightData0, lightData1, lightData2,
                        shadowMap);
                #ifdef AREA_LIGHTS
                    AreaLight area;
                    if (AreaLights_read(ClusteredLights_getIndex(lights, i), area)) {
                        float areaRoughness = PBRLightingUtils_getFilteredRoughness(surface);
                        vec3 areaDiffuse;
                        vec3 areaSpecular;
                        AreaLights_shade(area, wpos, surface.normal, surface.viewDir, surface.diffuseColor,
                                surface.fZero, 1.0, areaRoughness, areaDiffuse, areaSpecular);
                        #ifdef LAMP_SHADOWS
                            if (any(greaterThan(areaDiffuse + areaSpecular, vec3(0.0)))) {
                                vec2 lit = AreaShadows_getLight(area, wpos, surface.geometryNormal, surface.normal,
                                        surface.viewDir, areaRoughness, 0.0);
                                areaDiffuse *= lit.x;
                                areaSpecular *= lit.y;
                            }
                        #endif
                        surface.directLightContribution += areaDiffuse + areaSpecular;
                        continue;
                    }
                #endif
                #ifdef LAMP_SHADOWS
                    vec3 fromLight = wpos - lightData1.xyz;
                    if (shadowMap > 0) {
                        if (dot(fromLight, surface.normal) >= 0.0 || length(fromLight) * lightData1.w >= 1.0) {
                            continue;
                        }
                        lightData0.rgb *= LampShadows_getLight(shadowMap, fromLight, surface.geometryNormal, 0.0);
                    }
                #endif
                PBRLightingUtils_computeDirectLightContribution(lightData0, lightData1, lightData2, surface);
            }
        }
    #endif

    // Calculate env probes
    #ifdef LOCAL_REFLECTIONS
        if (g_IsFirstLightPass) {
            LocalProbeLight_find((g_ViewMatrix * vec4(wpos, 1.0)).xyz, surface, surface.roughness);
        }
    #endif
    #ifdef GLOBAL_ILLUMINATION
        if (g_IsFirstLightPass) {
            BouncedLight_computeContribution(surface);
        }
    #else
        PBRLightingUtils_computeProbesContribution(surface);
    #endif

    // Put it all together
    gl_FragColor.rgb = surface.directLightContribution;
    // Additional passes accumulate only their batch of direct lights.
    if (g_IsFirstLightPass) {
        gl_FragColor.rgb += surface.bakedLightContribution;
        gl_FragColor.rgb += surface.envLightContribution;
        gl_FragColor.rgb += surface.emission;
    }
    gl_FragColor.a = surface.alpha;    

    #ifdef USE_FOG
        gl_FragColor = MaterialFog_calculateFogColor(vec4(gl_FragColor), g_IsFirstLightPass);
    #endif

    #ifdef TRANSMISSION
        // These shaders draw glass without transmission, but it uses the blend mode PremultAlpha.
        // The blend mode of the other passes multiplies with alpha.
        if (g_IsFirstLightPass) {
            gl_FragColor.rgb *= gl_FragColor.a;
        }
    #endif

    #ifdef FOG_GRID
        gl_FragColor = FogGrid_apply(vec4(gl_FragColor), g_IsFirstLightPass, true);
    #endif
    
   //outputs the final value of the selected layer as a color for debug purposes. 
    #ifdef DEBUG_VALUES_MODE
        gl_FragColor = PBRLightingUtils_getColorOutputForDebugMode(m_DebugValuesMode, vec4(gl_FragColor.rgba), surface);
    #endif   
}
