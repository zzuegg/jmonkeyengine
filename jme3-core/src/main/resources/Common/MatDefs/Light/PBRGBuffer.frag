#define CUSTOM_FRAGMENT_OUTPUTS
#define GBUFFER_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

// Lights are applied later.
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

uniform vec3 g_CameraPosition;
uniform mat4 g_ViewMatrix;
uniform mat4 g_ViewProjectionMatrix;
#import "Common/ShaderLib/ViewDirection.glsllib"
#import "Common/ShaderLib/PBRGBuffer.glsllib"

void main() {
    vec3 viewDirection = ViewDirection_get(PBRLightingUtils_getWorldPosition(), g_CameraPosition,
            g_ViewMatrix, g_ViewProjectionMatrix);
    PBRSurface surface = PBRLightingUtils_createPBRSurface(viewDirection);
    PBRLightingUtils_readPBRSurface(surface);
    PBRLightingUtils_calculatePreLightingValues(surface);

    GBufferSurface result = PBRGBuffer_fromSurface(surface);
    #ifdef SPECGLOSSPIPELINE
        GBuffer_setDiffuseAndSpecular(result, surface.diffuseColor, surface.fZero);
    #endif
    GBuffer_write(result);
}
