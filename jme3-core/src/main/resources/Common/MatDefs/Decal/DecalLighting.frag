#define CUSTOM_FRAGMENT_OUTPUTS
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/Decal.glsllib"

#ifndef NB_PROBES
    #define NB_PROBES 0
#endif
// The library expects these from the vertex shader of a mesh.
vec3 wPosition;
vec3 wNormal;
#define ENABLE_PBRLightingUtils_computeDirectLightContribution 1
#define ENABLE_PBRLightingUtils_computeProbesContribution 1
#import "Common/ShaderLib/module/pbrlighting/PBRLightingUtils.glsllib"

uniform sampler2D m_DecalColor;
uniform sampler2D m_DecalNormal;
uniform sampler2D m_DecalMaterial;

uniform vec4 g_LightData[NB_LIGHTS];
uniform int g_LightCount;
uniform bool g_IsFirstLightPass;
uniform vec3 g_CameraPosition;

// Further passes with more lights are multiplied with alpha and added to these.
layout(location = 0) out vec4 outLight;
// The light of a white surface with the bumps of the decals, and without them
layout(location = 1) out vec4 outBumps;

vec3 getDirectionToCamera() {
    // All lines of sight are parallel with a parallel projection.
    return normalize(m_ClipToView[2][3] == 0.0 ? m_ViewToWorld * vec3(0.0, 0.0, 1.0)
            : g_CameraPosition - wPosition);
}

vec3 light(vec3 color, vec3 normal, float roughness, float metallic) {
    PBRSurface surface = PBRLightingUtils_createPBRSurface(getDirectionToCamera());
    surface.albedo = color;
    surface.normal = normal;
    surface.roughness = clamp(roughness, 1e-2, 1.0);
    surface.metallic = metallic;
    surface.NdotV = clamp(abs(dot(normal, surface.viewDir)), 0.001, 1.0);
    surface.diffuseColor = color * (1.0 - metallic);
    surface.fZero = mix(vec3(0.04), color, metallic);
    surface.specularColor = surface.fZero;
    for (int i = 0; i < NB_LIGHTS && i < g_LightCount * 3; i += 3) {
        PBRLightingUtils_computeDirectLightContribution(g_LightData[i], g_LightData[i + 1], g_LightData[i + 2],
                surface);
    }
    vec3 result = surface.directLightContribution;
    if (g_IsFirstLightPass) {
        #if NB_PROBES > 0
            PBRLightingUtils_computeProbesContribution(surface);
            result += surface.envLightContribution;
        #elif defined(USE_AMBIENT_LIGHT)
            result += color * g_AmbientLightColor.rgb;
        #endif
    }
    return result;
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec4 decalColor = texelFetch(m_DecalColor, pixel, 0);
    vec4 decalNormal = texelFetch(m_DecalNormal, pixel, 0);
    if (decalColor.a + decalNormal.a == 0.0) {
        discard;
    }
    vec4 decalMaterial = texelFetch(m_DecalMaterial, pixel, 0);
    DecalSurface surface = Decal_getSurface(pixel, Decal_getDepth(pixel));
    wPosition = g_CameraPosition + surface.position;
    wNormal = surface.normal;
    vec3 normal = normalize(surface.normal * (1.0 - decalNormal.a) + decalNormal.rgb);

    outLight = vec4(0.0, 0.0, 0.0, 1.0);
    if (decalColor.a > 0.0) {
        // Where the decals say nothing about it, the surface is assumed to be rather rough.
        float roughness = 0.8 * (1.0 - decalMaterial.a) + decalMaterial.r;
        outLight.rgb = light(decalColor.rgb / decalColor.a, normal, roughness, decalMaterial.g) * decalColor.a;
    }
    outBumps = vec4(0.0, 0.0, 0.0, 1.0);
    if (decalNormal.a > 0.0 && decalColor.a < 1.0) {
        vec3 luminance = vec3(0.2126, 0.7152, 0.0722);
        outBumps.r = dot(light(vec3(1.0), normal, 1.0, 0.0), luminance);
        outBumps.g = dot(light(vec3(1.0), surface.normal, 1.0, 0.0), luminance);
    }
}
