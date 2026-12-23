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
#ifdef SUBSURFACE
    uniform float m_Subsurface;
    uniform float m_SubsurfaceTranslucency;
    uniform int m_SubsurfaceProfile;
    #ifdef SUBSURFACE_MAP
        uniform sampler2D m_SubsurfaceMap;
    #endif
#endif
#ifdef EXCLUDED_DECAL_LAYERS
    uniform int m_ExcludedDecalLayers;
#endif

void main() {
    vec3 viewDirection = ViewDirection_get(PBRLightingUtils_getWorldPosition(), g_CameraPosition,
            g_ViewMatrix, g_ViewProjectionMatrix);
    PBRSurface surface = PBRLightingUtils_createPBRSurface(viewDirection);
    PBRLightingUtils_readPBRSurface(surface);
    PBRLightingUtils_calculatePreLightingValues(surface);

    GBufferSurface result = GBuffer_newSurface(surface.normal);
    #ifdef SPECGLOSSPIPELINE
        GBuffer_setDiffuseAndSpecular(result, surface.diffuseColor, surface.fZero);
    #else
        result.baseColor = surface.albedo;
        result.metallic = surface.metallic;
    #endif
    result.occlusion = surface.ao.r;
    result.emission = surface.emission + surface.bakedLightContribution;

    float alpha = surface.roughness * surface.roughness;
    #ifdef SPECULAR_AA
        #ifdef SPECULAR_AA_SCREEN_SPACE_VARIANCE
            float sigma = m_SpecularAASigma;
        #else
            float sigma = 1.0;
        #endif
        #ifdef SPECULAR_AA_THRESHOLD
            float kappa = m_SpecularAAKappa;
        #else
            float kappa = 0.18;
        #endif
        alpha = Specular_Anti_Aliasing(surface.normal, surface.normal, alpha, sigma, kappa);
    #endif
    result.roughness = sqrt(clamp(alpha, 0.0, 1.0));
    #ifdef EXCLUDED_DECAL_LAYERS
        result.excludedDecalLayers = float(m_ExcludedDecalLayers);
    #endif
    #ifdef SUBSURFACE
        // Light does not enter metal.
        result.subsurface = clamp(m_Subsurface, 0.0, 1.0) * (1.0 - clamp(result.metallic, 0.0, 1.0));
        result.translucency = clamp(m_SubsurfaceTranslucency, 0.0, 1.0);
        result.subsurfaceProfile = float(m_SubsurfaceProfile);
        #ifdef SUBSURFACE_MAP
            vec2 subsurface = texture2D(m_SubsurfaceMap, newTexCoord).rg;
            result.subsurface *= subsurface.r;
            result.translucency *= subsurface.g;
        #endif
    #endif
    GBuffer_write(result);
}
