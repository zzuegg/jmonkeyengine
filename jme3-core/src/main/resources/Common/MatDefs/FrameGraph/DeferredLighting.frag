#if defined(AMBIENT_SPECULAR) || defined(SUBSURFACE)
    #define CUSTOM_FRAGMENT_OUTPUTS
#endif
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#define CLUSTERED_LIGHTS
#import "Common/ShaderLib/ClusteredLights.glsllib"

#ifndef NB_PROBES
    #define NB_PROBES 0
#endif
// The library expects these from the vertex shader of a mesh.
vec3 wPosition;
vec3 wNormal;
#ifdef BENT_NORMALS
    // The diffuse light of probes comes from where the surface is not occluded.
    vec3 bentNormal;
    #define PROBE_DIFFUSE_NORMAL bentNormal
#elif defined(SUBSURFACE)
    vec3 bentNormal;
    #define PROBE_DIFFUSE_NORMAL bentNormal
#endif
#ifdef SUBSURFACE
    #import "Common/ShaderLib/Subsurface.glsllib"
    // Without the color of the surface, which the light gets when it leaves it.
    vec3 subsurfaceLight = vec3(0.0);
    vec3 transmittance = vec3(0.0);
    #define PBRLightingUtils_onDirectLight(light, surface, diffuse) \
            subsurfaceLight += light.fallOff * (diffuse + transmittance * light.color.rgb \
            * (Subsurface_getLightFromBehind(dot(surface.normal, light.dir)) / PI))
#endif
#define ENABLE_PBRLightingUtils_computeDirectLightContribution 1
#define ENABLE_PBRLightingUtils_computeProbesContribution 1
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"

uniform sampler2D m_GBufferColor;
uniform sampler2D m_Normals;
uniform sampler2D m_GBufferMaterial;
uniform sampler2D m_GBufferEmissive;
uniform sampler2D m_Depth;
#ifdef AMBIENT_OCCLUSION
    uniform sampler2D m_AmbientOcclusion;
#endif
#ifdef BENT_NORMALS
    uniform sampler2D m_BentNormals;
#endif
#ifdef SHADOW_MASK
    uniform sampler2D m_ShadowMask;
    vec4 shadowMask;
#endif

uniform mat4 m_ClipToView;
uniform mat3 m_ViewToWorld;
uniform vec3 g_CameraPosition;

in vec2 texCoord;

#ifdef CUSTOM_FRAGMENT_OUTPUTS
    layout(location = 0) out vec4 outColor;
#endif
#ifdef AMBIENT_SPECULAR
    /** With the distance from the camera plane in alpha. */
    layout(location = 1) out vec4 outAmbientSpecular;
#endif
#ifdef SUBSURFACE
    /** With the distance from the camera plane in alpha. */
    #ifdef AMBIENT_SPECULAR
        layout(location = 2) out vec4 outSubsurfaceLight;
    #else
        layout(location = 1) out vec4 outSubsurfaceLight;
    #endif
#endif

void addLight(int index, inout PBRSurface surface) {
    vec4 light0;
    vec4 light1;
    vec4 light2;
    ClusteredLights_read(index, light0, light1, light2);
    // Tens hold the channel of the shadow mask plus one, the rest is the type.
    float shadowChannel = floor(light0.w * 0.1);
    light0.w -= shadowChannel * 10.0;
    #ifdef SHADOW_MASK
        if (shadowChannel > 0.0) {
            light0.rgb *= shadowMask[int(shadowChannel) - 1];
        }
    #endif
    PBRLightingUtils_computeDirectLightContribution(light0, light1, light2, surface);
}

/** Returns the light of the probes alone. */
vec3 getProbeLight(PBRSurface surface) {
    surface.envLightContribution = vec3(0.0);
    PBRLightingUtils_computeProbesContribution(surface);
    return surface.envLightContribution;
}

void main() {
    float depth = texture2D(m_Depth, texCoord).r;
    vec4 material = texture2D(m_GBufferMaterial, texCoord);
    if (depth == 1.0 || material.w == 0.0) {
        // Nothing was drawn here.
        discard;
    }
    GBufferSurface data = GBuffer_unpack(texture2D(m_GBufferColor, texCoord),
            texture2D(m_Normals, texCoord).rg, material, texture2D(m_GBufferEmissive, texCoord).rgb);

    // Relative to the camera, to stay precise far from the origin of the world.
    vec4 view = m_ClipToView * vec4(vec3(texCoord, depth) * 2.0 - 1.0, 1.0);
    view.xyz /= view.w;
    vec3 fromCamera = m_ViewToWorld * view.xyz;
    // All lines of sight are parallel with a parallel projection.
    vec3 toCamera = m_ClipToView[2][3] == 0.0 ? m_ViewToWorld * vec3(0.0, 0.0, 1.0) : -fromCamera;

    wPosition = g_CameraPosition + fromCamera;
    wNormal = data.normal;
    PBRSurface surface = PBRLightingUtils_createPBRSurface(normalize(toCamera));
    surface.albedo = data.baseColor;
    surface.metallic = data.metallic;
    surface.roughness = clamp(data.roughness, 1e-2, 1.0);
    surface.ao = vec3(data.occlusion);
    #ifdef AMBIENT_OCCLUSION
        surface.ao *= texture2D(m_AmbientOcclusion, texCoord).r;
    #endif
    #ifdef BENT_NORMALS
        bentNormal = GBuffer_unpackNormal(texture2D(m_BentNormals, texCoord).rg);
    #elif defined(SUBSURFACE)
        bentNormal = data.normal;
    #endif
    surface.NdotV = clamp(abs(dot(surface.normal, surface.viewDir)), 0.001, 1.0);
    surface.diffuseColor = data.baseColor * (1.0 - data.metallic);
    surface.fZero = mix(vec3(data.reflectance), data.baseColor, data.metallic);
    surface.specularColor = surface.fZero;
    #ifdef SUBSURFACE
        bool scatters = data.subsurface > 0.0;
        if (scatters) {
            // The normal shading is left with the reflections.
            surface.diffuseColor = vec3(0.0);
            if (data.translucency > 0.0) {
                int profile = int(data.subsurfaceProfile + 0.5);
                transmittance = Subsurface_getTransmittance(profile, data.subsurface,
                        Subsurface_getThickness(profile, data.translucency),
                        Subsurface_getThickness(profile, 0.0));
            }
        }
    #endif
    #ifdef SHADOW_MASK
        shadowMask = texture2D(m_ShadowMask, texCoord);
    #endif

    ClusterRange lights = ClusteredLights_find(view.xyz);
    for (int i = 0; i < lights.count; i++) {
        addLight(ClusteredLights_getIndex(lights, i), surface);
    }

    PBRLightingUtils_computeProbesContribution(surface);
    vec4 color = vec4(surface.directLightContribution + surface.envLightContribution + data.emission, 1.0);
    #ifdef SUBSURFACE
        outSubsurfaceLight = vec4(0.0);
        if (scatters) {
            vec3 specular = surface.envLightContribution;
            surface.diffuseColor = vec3(1.0);
            subsurfaceLight += getProbeLight(surface) - specular;
            if (data.translucency > 0.0) {
                bentNormal = -bentNormal;
                subsurfaceLight += transmittance * (getProbeLight(surface) - specular);
                bentNormal = -bentNormal;
            }
            outSubsurfaceLight = vec4(max(subsurfaceLight, 0.0), -view.z);
        }
    #endif
    #ifdef AMBIENT_SPECULAR
        // The same again without diffuse light.
        surface.diffuseColor = vec3(0.0);
        outAmbientSpecular = vec4(getProbeLight(surface), -view.z);
    #endif
    #ifdef CUSTOM_FRAGMENT_OUTPUTS
        outColor = color;
    #else
        gl_FragColor = color;
    #endif
}
