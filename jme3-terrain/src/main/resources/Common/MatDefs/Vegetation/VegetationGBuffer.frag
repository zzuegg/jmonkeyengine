#define CUSTOM_FRAGMENT_OUTPUTS
#define GBUFFER_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

// Writes plants into the G-buffer. Lights are applied later.
#ifndef NB_PROBES
    #define NB_PROBES 0
#endif
#define ENABLE_PBRLightingUtils_getWorldPosition 1
#define ENABLE_PBRLightingUtils_getWorldNormal 1
#define ENABLE_PBRLightingUtils_getWorldTangent 1
#define ENABLE_PBRLightingUtils_getTexCoord 1
#define ENABLE_PBRLightingUtils_readPBRSurface 1
#define ENABLE_PBRLightingUtils_computeDirectLight 1
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"
#import "Common/MatDefs/Vegetation/VegetationCoverage.glsllib"
#import "Common/ShaderLib/PBRGBuffer.glsllib"

uniform vec3 g_CameraPosition;
uniform mat4 g_ViewMatrix;
#ifndef IMPOSTOR
    uniform mat4 g_ViewProjectionMatrix;
#endif
#import "Common/ShaderLib/ViewDirection.glsllib"
#import "Common/MatDefs/Vegetation/VegetationSurface.glsllib"

#ifdef TRANSLUCENCY
    uniform vec4 m_Translucency;
#endif

void main() {
    float translucency;
    PBRSurface surface = Vegetation_readSurface(translucency);
    GBufferSurface result = PBRGBuffer_fromSurface(surface);
    #ifdef VEGETATION_COVERED
        GBuffer_setDiffuseAndSpecular(result, surface.diffuseColor, surface.fZero * VEGETATION_REFLECTANCE);
    #endif
    #ifdef TRANSLUCENCY
        // Leaves that glow are drawn forward, but probes for bounced light see them here.
        if (result.emission == vec3(0.0)) {
            GBuffer_setLeaf(result, m_Translucency.rgb * translucency);
        }
    #endif
    GBuffer_write(result);
}
