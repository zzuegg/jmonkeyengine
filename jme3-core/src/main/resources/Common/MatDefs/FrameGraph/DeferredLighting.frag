#ifdef AMBIENT_SPECULAR
    #define CUSTOM_FRAGMENT_OUTPUTS
#endif
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#define CLUSTERED_LIGHTS
#import "Common/ShaderLib/ClusteredLights.glsllib"
#import "Common/ShaderLib/AreaLights.glsllib"
#import "Common/ShaderLib/DepthSurface.glsllib"
#ifdef LAMP_SHADOWS
    #import "Common/ShaderLib/LampShadows.glsllib"
    // The normal of the mesh, and how far the position can be wrong.
    vec3 meshNormal;
    float positionError;
#endif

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
#import "Common/ShaderLib/Lighting.glsllib"
#import "Common/ShaderLib/BlinnPhongLighting.glsllib"

uniform sampler2D m_GBufferColor;
uniform sampler2D m_Normals;
uniform sampler2D m_GBufferMaterial;
uniform sampler2D m_GBufferEmissive;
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

in vec2 texCoord;

#ifdef LAMP_VISIBILITY
    uniform sampler2D m_LampVisibility;
    /** Whether the light that was read last is one of those that the texture is for. */
    bool isLamp;
    // The light of these, as if nothing was in its way.
    vec3 lampDiffuse = vec3(0.0);
    vec3 lampSpecular = vec3(0.0);

    /** Returns the light of all lamps that arrives. */
    vec3 getLampLight() {
        vec4 visibility = clamp(texture2D(m_LampVisibility, texCoord), 0.0, 1.0);
        return lampDiffuse * visibility.rgb + lampSpecular * visibility.a;
    }
#endif

uniform mat3 m_ViewToWorld;
uniform vec3 g_CameraPosition;

#ifdef AMBIENT_SPECULAR
    layout(location = 0) out vec4 outColor;
    /** With the distance from the camera plane in alpha. */
    layout(location = 1) out vec4 outAmbientSpecular;
#endif

/** Reads a light, dimmed by its shadow on a surface with this normal at wPosition. */
void readLight(int index, vec3 normal, out vec4 light0, out vec4 light1, out vec4 light2) {
    int shadowMap;
    ClusteredLights_read(index, light0, light1, light2, shadowMap);
    // Tens hold the channel of the shadow mask plus one, the rest is the type.
    float shadowChannel = floor(light0.w * 0.1);
    light0.w -= shadowChannel * 10.0;
    #ifdef LAMP_VISIBILITY
        isLamp = shadowChannel == 0.0 && light0.w > 0.5;
    #endif
    #ifdef SHADOW_MASK
        if (shadowChannel > 0.0) {
            light0.rgb *= shadowMask[int(shadowChannel) - 1];
        }
    #endif
    #ifdef LAMP_SHADOWS
        if (shadowMap > 0) {
            vec3 fromLight = wPosition - light1.xyz;
            // The light does not reach surfaces that are turned away or too far.
            light0.rgb *= dot(fromLight, normal) >= 0.0 || length(fromLight) * light1.w >= 1.0 ? 0.0
                    : LampShadows_getLight(shadowMap, fromLight, meshNormal, positionError);
        }
    #endif
}

/** The light model of the Lighting material, see SPLighting.frag. */
vec3 computePhong(GBufferSurface surface, vec3 position, vec3 fromCamera, vec3 viewDirection, ClusterRange lights) {
    vec3 color = vec3(0.0);
    float occlusion = surface.occlusion;
    #ifdef AMBIENT_OCCLUSION
        occlusion *= texture2D(m_AmbientOcclusion, texCoord).r;
    #endif
    #ifdef USE_AMBIENT_LIGHT
        color = surface.baseColor * g_AmbientLightColor.rgb * occlusion;
    #endif
    #ifdef GLOBAL_ILLUMINATION
        vec4 bounced = GlobalIllumination_sampleRelative(fromCamera, surface.normal, viewDirection);
        // The ambient light stands for the light that the grid knows better.
        color = mix(color, bounced.rgb * surface.baseColor * occlusion, bounced.a);
    #endif
    float shininess = GBuffer_getShininess(surface);
    for (int i = 0; i < lights.count; i++) {
        #ifdef AREA_LIGHTS
            AreaLight area;
            if (AreaLights_read(ClusteredLights_getIndex(lights, i), area)) {
                vec3 areaDiffuse;
                vec3 areaSpecular;
                AreaLights_shade(area, position, surface.normal, viewDirection, surface.baseColor,
                        surface.emission, 0.0, surface.roughness, areaDiffuse, areaSpecular);
                #ifdef LAMP_VISIBILITY
                    lampDiffuse += areaDiffuse;
                    lampSpecular += areaSpecular;
                #else
                    color += areaDiffuse + areaSpecular;
                #endif
                continue;
            }
        #endif
        vec4 light0;
        vec4 light1;
        vec4 light2;
        readLight(ClusteredLights_getIndex(lights, i), surface.normal, light0, light1, light2);
        vec4 lightDirection;
        vec3 toLight;
        lightComputeDir(position, light0.w, light1, lightDirection, toLight);
        if (light0.w > 1.0) {
            lightDirection.w *= computeSpotFalloff(light2, toLight);
        }
        // Without a shininess, the specular color is black.
        vec2 light = computeLighting(surface.normal, viewDirection, lightDirection.xyz, lightDirection.w,
                max(shininess, 1.0001));
        #ifdef LAMP_VISIBILITY
            if (isLamp) {
                lampDiffuse += light0.rgb * surface.baseColor * light.x;
                lampSpecular += light0.rgb * surface.emission * light.y;
                continue;
            }
        #endif
        color += light0.rgb * (surface.baseColor * light.x + surface.emission * light.y);
    }
    #ifdef LAMP_VISIBILITY
        color += getLampLight();
    #endif
    return color;
}

void main() {
    float depth = texture2D(m_Depth, texCoord).r;
    vec4 material = texture2D(m_GBufferMaterial, texCoord);
    if (DepthSurface_isBackground(depth) || material.w == 0.0) {
        // Nothing was drawn here.
        discard;
    }
    GBufferSurface data = GBuffer_unpack(texture2D(m_GBufferColor, texCoord),
            texture2D(m_Normals, texCoord).rg, material, texture2D(m_GBufferEmissive, texCoord).rgb);

    // Relative to the camera, to stay precise far from the origin of the world.
    vec3 view = DepthSurface_getViewPosition(texCoord, depth);
    vec3 fromCamera = m_ViewToWorld * view;
    // All lines of sight are parallel with a parallel projection.
    vec3 toCamera = g_ProjectionMatrix[2][3] == 0.0 ? m_ViewToWorld * vec3(0.0, 0.0, 1.0) : -fromCamera;

    #ifdef SHADOW_MASK
        shadowMask = texture2D(m_ShadowMask, texCoord);
    #endif
    #ifdef LAMP_SHADOWS
        ivec2 pixel = ivec2(gl_FragCoord.xy);
        vec3 right = DepthSurface_getViewPosition(texCoord + vec2(1.0, 0.0) / vec2(textureSize(m_Depth, 0)), depth);
        meshNormal = DepthSurface_getNormal(pixel, depth, view, length(right - view), m_ViewToWorld,
                data.normal, positionError);
    #endif
    ClusterRange lights = ClusteredLights_find(view);
    wPosition = g_CameraPosition + fromCamera;
    if (data.shadingModel == GBUFFER_MODEL_PHONG) {
        vec4 phong = vec4(computePhong(data, wPosition, fromCamera, normalize(toCamera), lights), 1.0);
        #ifdef AMBIENT_SPECULAR
            // It doesn't reflect the surroundings.
            outColor = phong;
            outAmbientSpecular = vec4(0.0);
        #else
            gl_FragColor = phong;
        #endif
        return;
    }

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
    #endif
    surface.NdotV = clamp(abs(dot(surface.normal, surface.viewDir)), 0.001, 1.0);
    surface.diffuseColor = data.baseColor * (1.0 - data.metallic);
    surface.fZero = mix(vec3(data.reflectance), data.baseColor, data.metallic);
    surface.specularColor = surface.fZero;

    for (int i = 0; i < lights.count; i++) {
        vec4 light0;
        vec4 light1;
        vec4 light2;
        #ifdef AREA_LIGHTS
            AreaLight area;
            if (AreaLights_read(ClusteredLights_getIndex(lights, i), area)) {
                vec3 areaDiffuse;
                vec3 areaSpecular;
                AreaLights_shade(area, wPosition, surface.normal, surface.viewDir, surface.diffuseColor,
                        surface.fZero, 1.0, surface.roughness, areaDiffuse, areaSpecular);
                #ifdef LAMP_VISIBILITY
                    lampDiffuse += areaDiffuse;
                    lampSpecular += areaSpecular;
                #else
                    surface.directLightContribution += areaDiffuse + areaSpecular;
                #endif
                continue;
            }
        #endif
        readLight(ClusteredLights_getIndex(lights, i), surface.normal, light0, light1, light2);
        #ifdef LAMP_VISIBILITY
            if (isLamp) {
                Light lamp = PBRLightingUtils_newLight(vec4(light0.rgb, 1.0), light1.xyz, light0.w, light1.w, light2.w,
                        light2.xyz);
                PBRLightingUtils_computeLightInWorldSpace(surface.position, surface.normal, surface.viewDir, lamp);
                vec3 directDiffuse;
                vec3 directSpecular;
                float hdotv;
                PBRLightingUtils_computeDirectLight(lamp, surface, directDiffuse, directSpecular, hdotv);
                lampDiffuse += surface.diffuseColor * directDiffuse * lamp.fallOff;
                lampSpecular += directSpecular * lamp.fallOff;
                continue;
            }
        #endif
        PBRLightingUtils_computeDirectLightContribution(light0, light1, light2, surface);
    }
    #ifdef LAMP_VISIBILITY
        surface.directLightContribution += getLampLight();
    #endif

    #ifdef GLOBAL_ILLUMINATION
        vec4 bounced = GlobalIllumination_sampleRelative(fromCamera, surface.normal, surface.viewDir);
        vec3 bouncedLight = bounced.rgb * bounced.a * surface.diffuseColor * surface.ao;
        // Light probes only light what the grid does not know, and keep their reflections.
        surface.diffuseColor *= 1.0 - bounced.a;
    #endif
    PBRLightingUtils_computeProbesContribution(surface);
    #ifdef GLOBAL_ILLUMINATION
        float probeShare = 1.0;
        #if NB_PROBES >= 1
            // Where less light arrives than at the light probe, there is less to reflect too.
            vec3 probeLight = sphericalHarmonics(surface.normal, g_ShCoeffs);
            #ifdef USE_AMBIENT_LIGHT
                probeLight *= g_AmbientLightColor.rgb;
            #endif
            const vec3 LUMINANCE = vec3(0.2126, 0.7152, 0.0722);
            float share = dot(bounced.rgb, LUMINANCE) / max(dot(probeLight, LUMINANCE), 1e-4);
            probeShare = mix(1.0, clamp(share, 0.0, 1.0), bounced.a);
        #endif
        surface.envLightContribution = surface.envLightContribution * probeShare + bouncedLight;
    #endif
    vec4 color = vec4(surface.directLightContribution + surface.envLightContribution + data.emission, 1.0);
    #ifdef AMBIENT_SPECULAR
        outColor = color;
        // The same again without diffuse light.
        surface.diffuseColor = vec3(0.0);
        surface.envLightContribution = vec3(0.0);
        PBRLightingUtils_computeProbesContribution(surface);
        #ifdef GLOBAL_ILLUMINATION
            surface.envLightContribution *= probeShare;
        #endif
        outAmbientSpecular = vec4(surface.envLightContribution, -view.z);
    #else
        gl_FragColor = color;
    #endif
}
