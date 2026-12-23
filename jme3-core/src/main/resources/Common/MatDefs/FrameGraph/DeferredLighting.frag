#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"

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

#ifdef GLOBAL_ILLUMINATION
    #import "Common/ShaderLib/GlobalIllumination.glsllib"
#endif

uniform sampler2D m_LightTexture;
uniform sampler2D m_ClusterTexture;
uniform sampler2D m_LightIndexTexture;
uniform int m_GlobalLightCount;
uniform vec3 m_ClusterCount;
uniform vec2 m_ClusterDepth;

uniform mat4 m_ClipToView;
uniform mat3 m_ViewToWorld;
uniform vec3 g_CameraPosition;

in vec2 texCoord;

// Must match LightClusters.
const int LIGHTS_PER_ROW = 256;
const int INDICES_PER_ROW = 2048;

void addLight(int index, inout PBRSurface surface) {
    ivec2 texel = ivec2((index % LIGHTS_PER_ROW) * 3, index / LIGHTS_PER_ROW);
    vec4 light0 = texelFetch(m_LightTexture, texel, 0);
    vec4 light1 = texelFetch(m_LightTexture, texel + ivec2(1, 0), 0);
    vec4 light2 = texelFetch(m_LightTexture, texel + ivec2(2, 0), 0);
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

    wPosition = g_CameraPosition + fromCamera;
    wNormal = data.normal;
    PBRSurface surface = PBRLightingUtils_createPBRSurface(-normalize(fromCamera));
    surface.albedo = data.baseColor;
    surface.metallic = data.metallic;
    surface.roughness = clamp(data.roughness, 1e-2, 1.0);
    surface.ao = vec3(data.occlusion);
    #ifdef AMBIENT_OCCLUSION
        surface.ao *= texture2D(m_AmbientOcclusion, texCoord).r;
    #endif
    #ifdef BENT_NORMALS
        bentNormal = GBuffer_unpackNormal(texture2D(m_BentNormals, texCoord).rg);
    #endif
    surface.NdotV = clamp(abs(dot(surface.normal, surface.viewDir)), 0.001, 1.0);
    surface.diffuseColor = data.baseColor * (1.0 - data.metallic);
    surface.fZero = mix(vec3(data.reflectance), data.baseColor, data.metallic);
    surface.specularColor = surface.fZero;
    #ifdef SHADOW_MASK
        shadowMask = texture2D(m_ShadowMask, texCoord);
    #endif

    // Lights without a limited range come first.
    for (int i = 0; i < m_GlobalLightCount; i++) {
        addLight(i, surface);
    }
    float distance = -view.z;
    #ifndef LINEAR_CLUSTERS
        distance = log2(max(distance, 1e-6));
    #endif
    ivec3 count = ivec3(m_ClusterCount);
    ivec3 cluster = ivec3(vec3(texCoord * m_ClusterCount.xy,
            max(distance * m_ClusterDepth.x + m_ClusterDepth.y, 0.0)));
    cluster = min(cluster, count - 1);
    vec2 range = texelFetch(m_ClusterTexture, ivec2(cluster.x + cluster.y * count.x, cluster.z), 0).rg;
    int first = int(range.x);
    int end = first + int(range.y);
    for (int i = first; i < end; i++) {
        addLight(int(texelFetch(m_LightIndexTexture, ivec2(i % INDICES_PER_ROW, i / INDICES_PER_ROW), 0).r),
                surface);
    }

    #ifdef GLOBAL_ILLUMINATION
        vec4 bounced = GlobalIllumination_sampleRelative(fromCamera, surface.normal, surface.viewDir);
        vec3 bouncedLight = bounced.rgb * bounced.a * surface.diffuseColor * surface.ao;
        // Light probes only light what the grid does not know, and keep their reflections.
        surface.diffuseColor *= 1.0 - bounced.a;
    #endif
    PBRLightingUtils_computeProbesContribution(surface);
    #ifdef GLOBAL_ILLUMINATION
        #if NB_PROBES >= 1
            // Where less light arrives than at the light probe, there is less to reflect too.
            vec3 probeLight = sphericalHarmonics(surface.normal, g_ShCoeffs);
            #ifdef USE_AMBIENT_LIGHT
                probeLight *= g_AmbientLightColor.rgb;
            #endif
            const vec3 LUMINANCE = vec3(0.2126, 0.7152, 0.0722);
            float share = dot(bounced.rgb, LUMINANCE) / max(dot(probeLight, LUMINANCE), 1e-4);
            surface.envLightContribution *= mix(1.0, clamp(share, 0.0, 1.0), bounced.a);
        #endif
        surface.envLightContribution += bouncedLight;
    #endif
    gl_FragColor = vec4(surface.directLightContribution + surface.envLightContribution + data.emission, 1.0);
}
