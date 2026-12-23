#extension GL_EXT_texture_array : enable
#define CUSTOM_FRAGMENT_OUTPUTS
#define GBUFFER_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

// Writes the surface of terrain into the G-buffer. Lights are applied later.
#ifndef NB_PROBES
    #define NB_PROBES 0
#endif
#define ENABLE_PBRLightingUtils_getWorldPosition 1
#define ENABLE_PBRLightingUtils_getLocalPosition 1
#define ENABLE_PBRLightingUtils_getWorldNormal 1
#define ENABLE_PBRLightingUtils_getTexCoord 1
#define ENABLE_PBRLightingUtils_computeDirectLight 1
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"
#import "Common/MatDefs/Terrain/Modular/PBRTerrainSurface.glsllib"
#import "Common/ShaderLib/PBRGBuffer.glsllib"

uniform vec3 g_CameraPosition;
uniform mat4 g_ViewMatrix;
uniform mat4 g_ViewProjectionMatrix;
#import "Common/ShaderLib/ViewDirection.glsllib"

void main() {
    vec3 viewDirection = ViewDirection_get(PBRLightingUtils_getWorldPosition(), g_CameraPosition,
            g_ViewMatrix, g_ViewProjectionMatrix);
    PBRSurface surface = PBRLightingUtils_createPBRSurface(viewDirection);
    PBRTerrainSurface_read(surface);
    PBRLightingUtils_calculatePreLightingValues(surface);
    GBuffer_write(PBRGBuffer_fromSurface(surface));
}
