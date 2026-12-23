#if defined(AMBIENT_SPECULAR) || defined(SUBSURFACE)
    #define CUSTOM_FRAGMENT_OUTPUTS
#endif
#import "Common/ShaderLib/GLSLCompat.glsllib"
#import "Common/ShaderLib/GBuffer.glsllib"
#define CLUSTERED_LIGHTS
#import "Common/ShaderLib/ClusteredLights.glsllib"
#import "Common/ShaderLib/AreaLights.glsllib"
#import "Common/ShaderLib/DepthSurface.glsllib"
// Here, because the first import counts, and those below depend on defines.
#import "Common/ShaderLib/Octahedron.glsllib"
#ifdef LAMP_SHADOWS
    #import "Common/ShaderLib/LampShadows.glsllib"
    #import "Common/ShaderLib/AreaShadows.glsllib"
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
#elif defined(SUBSURFACE)
    vec3 bentNormal;
    #define PROBE_DIFFUSE_NORMAL bentNormal
#endif
#import "Common/ShaderLib/LeafLight.glsllib"
bool isLeaf = false;
// The light that shines through a white leaf.
vec3 leafLight = vec3(0.0);
#define addLeafLight(light, surface) if (isLeaf) { \
        leafLight += light.color.rgb * (light.fallOff \
        * LeafLight_getTransmitted(surface.normal, light.dir, surface.viewDir)); }
#ifdef SUBSURFACE
    #import "Common/ShaderLib/Subsurface.glsllib"
    // Without the color of the surface, which the light gets when it leaves it.
    vec3 subsurfaceLight = vec3(0.0);
    // The part of the light that leaves on the other side. The rest leaves on the lit side.
    vec3 transmittance = vec3(0.0);
    // The way of the light through the object, or 0 if none gets through.
    float wayThrough = 0.0;
    #define PBRLightingUtils_onDirectLight(light, surface, diffuse) \
            addLeafLight(light, surface) \
            subsurfaceLight += light.fallOff * (diffuse * (1.0 - transmittance) + transmittance * light.color.rgb \
            * (Subsurface_getLightFromBehind(dot(surface.normal, light.dir)) / PI))
#else
    #define PBRLightingUtils_onDirectLight(light, surface, diffuse) addLeafLight(light, surface)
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
    #ifdef SUBSURFACE
        /** The part of it that scatters below the surface, without the color of that. */
        vec3 lampSubsurface = vec3(0.0);
    #endif

    /** Returns the light of all lamps that arrives. */
    vec3 getLampLight() {
        vec4 visibility = clamp(texture2D(m_LampVisibility, texCoord), 0.0, 1.0);
        return lampDiffuse * visibility.rgb + lampSpecular * visibility.a;
    }
#endif

#ifdef LOCAL_REFLECTIONS
    #import "Common/ShaderLib/LocalReflections.glsllib"
    // The surface in the space of the camera.
    vec3 viewPosition;
    LocalLight localLight;
#endif

uniform mat3 m_ViewToWorld;
uniform vec3 g_CameraPosition;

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
            #ifdef SUBSURFACE
                if (wayThrough > 0.0 && dot(fromLight, normal) >= 0.0) {
                    // Only shadows on the other side stop light that shines through the object.
                    float distance = length(fromLight);
                    vec3 direction = fromLight / max(distance, 1e-6);
                    if (distance > wayThrough) {
                        light0.rgb *= LampShadows_getLight(shadowMap, direction * (distance - wayThrough),
                                -direction, positionError);
                    }
                    return;
                }
            #endif
            // The light does not reach surfaces that are turned away or too far. Leaves are lit
            // from both sides.
            light0.rgb *= !isLeaf && dot(fromLight, normal) >= 0.0 || length(fromLight) * light1.w >= 1.0 ? 0.0
                    : LampShadows_getLight(shadowMap, fromLight, meshNormal, positionError);
        }
    #endif
}

#ifdef AREA_LIGHTS
    /** Takes away what does not reach wPosition from the light with a size. */
    void addAreaShadow(AreaLight area, vec3 normal, vec3 viewDirection, float roughness, inout vec3 diffuse,
            inout vec3 specular) {
        #ifdef LAMP_SHADOWS
            if (any(greaterThan(diffuse + specular, vec3(0.0)))) {
                vec2 lit = AreaShadows_getLight(area, wPosition, meshNormal, normal, viewDirection, roughness,
                        positionError);
                diffuse *= lit.x;
                specular *= lit.y;
            }
        #endif
    }

    /**
     * Returns how much of a light with a size gets to the other side of a thin object. Only
     * shadows on that side stop it.
     *
     * @param way how thick the object is
     */
    float getAreaShadowBehind(AreaLight area, vec3 normal, float way) {
        #ifdef LAMP_SHADOWS
            return AreaShadows_getLight(area, wPosition - normal * way, -meshNormal, -normal, -normal, 1.0,
                    positionError).x;
        #else
            return 1.0;
        #endif
    }
#endif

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
                    addAreaShadow(area, surface.normal, viewDirection, surface.roughness, areaDiffuse, areaSpecular);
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

#ifdef LOCAL_REFLECTIONS
    /** Finds the light of the rooms, once for everything that needs it. */
    void findLocalLight(PBRSurface surface, float roughness) {
        #ifdef PROBE_DIFFUSE_NORMAL
            vec3 diffuseNormal = PROBE_DIFFUSE_NORMAL;
        #else
            vec3 diffuseNormal = surface.normal;
        #endif
        localLight = LocalReflections_getLight(viewPosition, surface.position, surface.normal, diffuseNormal,
                surface.viewDir, roughness);
    }
#endif

/** Returns the light of the probes alone. */
vec3 getProbeLight(PBRSurface surface) {
    surface.envLightContribution = vec3(0.0);
    #ifdef LOCAL_REFLECTIONS
        // The same as in renderProbe() of PBR.glsllib.
        float occlusion = clamp(surface.ao.r, 0.0, 1.0);
        surface.envLightContribution = localLight.diffuse * surface.diffuseColor * occlusion
                + localLight.specular * integrateBRDFApprox(surface.specularColor, surface.roughness, surface.NdotV)
                * computeSpecularAO(occlusion, surface.roughness, surface.NdotV);
        #ifdef USE_AMBIENT_LIGHT
            surface.envLightContribution *= g_AmbientLightColor.rgb;
        #endif
    #else
        PBRLightingUtils_computeProbesContribution(surface);
    #endif
    return surface.envLightContribution;
}

#ifdef SUBSURFACE
    /**
     * Returns the light that arrives at a white surface from all around.
     *
     * @param specular what the light probes add in reflections
     */
    vec3 getIndirectLight(PBRSurface surface, vec3 specular, vec3 fromCamera, vec3 normal) {
        surface.diffuseColor = vec3(1.0);
        vec3 light = getProbeLight(surface) - specular;
        #ifdef GLOBAL_ILLUMINATION
            vec4 bounced = GlobalIllumination_sampleRelative(fromCamera, normal, surface.viewDir);
            light = light * (1.0 - bounced.a) + bounced.rgb * bounced.a * surface.ao;
        #endif
        return light;
    }
#endif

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
    #ifdef LOCAL_REFLECTIONS
        viewPosition = view;
    #endif
    if (data.shadingModel == GBUFFER_MODEL_PHONG) {
        vec4 phong = vec4(computePhong(data, wPosition, fromCamera, normalize(toCamera), lights), 1.0);
        #ifdef AMBIENT_SPECULAR
            // It doesn't reflect the surroundings.
            outAmbientSpecular = vec4(0.0);
        #endif
        #ifdef SUBSURFACE
            outSubsurfaceLight = vec4(0.0);
        #endif
        #ifdef CUSTOM_FRAGMENT_OUTPUTS
            outColor = phong;
        #else
            gl_FragColor = phong;
        #endif
        return;
    }

    isLeaf = data.shadingModel == GBUFFER_MODEL_LEAF;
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
                float thickness = Subsurface_getThickness(profile, data.translucency);
                // Light in a very thin object leaves half on each side.
                transmittance = 0.5 * Subsurface_getTransmittance(profile, data.subsurface, thickness,
                        Subsurface_getThickness(profile, 0.0));
                #ifdef LAMP_SHADOWS
                    wayThrough = thickness * 1.5 + length(right - view);
                #endif
            }
        }
    #endif

    for (int i = 0; i < lights.count; i++) {
        vec4 light0;
        vec4 light1;
        vec4 light2;
        #ifdef AREA_LIGHTS
            AreaLight area;
            if (AreaLights_read(ClusteredLights_getIndex(lights, i), area)) {
                vec3 areaDiffuse;
                vec3 areaSpecular;
                #ifdef SUBSURFACE
                    if (scatters) {
                        // Without the color of the surface, as for all light that is spread later.
                        AreaLights_shade(area, wPosition, surface.normal, surface.viewDir, vec3(1.0),
                                surface.fZero, 1.0, surface.roughness, areaDiffuse, areaSpecular);
                        areaDiffuse *= 1.0 - transmittance;
                        #ifdef LAMP_VISIBILITY
                            lampSubsurface += areaDiffuse;
                            lampSpecular += areaSpecular;
                        #else
                            addAreaShadow(area, surface.normal, surface.viewDir, surface.roughness, areaDiffuse,
                            areaSpecular);
                            subsurfaceLight += areaDiffuse;
                            surface.directLightContribution += areaSpecular;
                            if (data.translucency > 0.0) {
                                subsurfaceLight += transmittance
                                        * getAreaShadowBehind(area, surface.normal, wayThrough)
                                        * AreaLights_shade(area, wPosition, -surface.normal, surface.viewDir, vec3(1.0), vec3(0.0), 0.0,
                                        surface.roughness);
                            }
                        #endif
                        continue;
                    }
                #endif
                AreaLights_shade(area, wPosition, surface.normal, surface.viewDir, surface.diffuseColor,
                        surface.fZero, 1.0, surface.roughness, areaDiffuse, areaSpecular);
                #ifdef LAMP_VISIBILITY
                    lampDiffuse += areaDiffuse;
                    lampSpecular += areaSpecular;
                #else
                    addAreaShadow(area, surface.normal, surface.viewDir, surface.roughness, areaDiffuse,
                            areaSpecular);
                    surface.directLightContribution += areaDiffuse + areaSpecular;
                    if (isLeaf) {
                        // As much as from a small light right behind the leaf.
                        leafLight += 0.8 * getAreaShadowBehind(area, surface.normal, 0.0)
                                * AreaLights_shade(area, wPosition, -surface.normal, surface.viewDir,
                                vec3(1.0), vec3(0.0), 0.0, surface.roughness);
                    }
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
                // Nobody knows whether light from behind gets here, so it is left out.
                #ifdef SUBSURFACE
                    lampSubsurface += directDiffuse * lamp.fallOff * (1.0 - transmittance);
                #endif
                continue;
            }
        #endif
        PBRLightingUtils_computeDirectLightContribution(light0, light1, light2, surface);
    }
    #ifdef LAMP_VISIBILITY
        surface.directLightContribution += getLampLight();
        #ifdef SUBSURFACE
            subsurfaceLight += lampSubsurface * clamp(texture2D(m_LampVisibility, texCoord).rgb, 0.0, 1.0);
        #endif
    #endif

    #ifdef LOCAL_REFLECTIONS
        // Mirrors are smoother than what the lights can use.
        findLocalLight(surface, data.roughness);
    #endif

    // Before anything changes the diffuse color.
    surface.directLightContribution += surface.diffuseColor * data.transmission * leafLight;

    #ifdef GLOBAL_ILLUMINATION
        vec4 bounced = GlobalIllumination_sampleRelative(fromCamera, surface.normal, surface.viewDir);
        vec3 bouncedLight = bounced.rgb * bounced.a * surface.diffuseColor * surface.ao;
        float probeShare = 1.0;
        #if NB_PROBES >= 1 || defined(LOCAL_REFLECTIONS)
            // Where less light arrives than at the light probe, there is less to reflect too.
            #ifdef LOCAL_REFLECTIONS
                vec3 probeLight = localLight.diffuse;
            #else
                vec3 probeLight = sphericalHarmonics(surface.normal, g_ShCoeffs);
            #endif
            #ifdef USE_AMBIENT_LIGHT
                probeLight *= g_AmbientLightColor.rgb;
            #endif
            const vec3 LUMINANCE = vec3(0.2126, 0.7152, 0.0722);
            float share = dot(bounced.rgb, LUMINANCE) / max(dot(probeLight, LUMINANCE), 1e-4);
            probeShare = mix(1.0, clamp(share, 0.0, 1.0), bounced.a);
        #endif
        // Their diffuse light only comes where the grid knows nothing. The share is for reflections.
        surface.diffuseColor *= (1.0 - bounced.a) / max(probeShare, 1e-4);
    #endif
    surface.envLightContribution = getProbeLight(surface);
    #ifdef GLOBAL_ILLUMINATION
        surface.envLightContribution = surface.envLightContribution * probeShare + bouncedLight;
    #endif
    vec4 color = vec4(surface.directLightContribution + surface.envLightContribution + data.emission, 1.0);
    #ifdef SUBSURFACE
        outSubsurfaceLight = vec4(0.0);
        if (scatters) {
            vec3 specular = getProbeLight(surface);
            subsurfaceLight += (1.0 - transmittance)
                    * getIndirectLight(surface, specular, fromCamera, surface.normal);
            if (data.translucency > 0.0) {
                bentNormal = -bentNormal;
                #ifdef LOCAL_REFLECTIONS
                    findLocalLight(surface, data.roughness);
                #endif
                subsurfaceLight += transmittance
                        * getIndirectLight(surface, specular, fromCamera, -surface.normal);
                bentNormal = -bentNormal;
                #ifdef LOCAL_REFLECTIONS
                    findLocalLight(surface, data.roughness);
                #endif
            }
            outSubsurfaceLight = vec4(max(subsurfaceLight, 0.0), -view.z);
        }
    #endif
    #ifdef AMBIENT_SPECULAR
        // The same again without diffuse light.
        surface.diffuseColor = vec3(0.0);
        vec3 ambientSpecular = getProbeLight(surface);
        #ifdef GLOBAL_ILLUMINATION
            ambientSpecular *= probeShare;
        #endif
        outAmbientSpecular = vec4(ambientSpecular, -view.z);
    #endif
    #ifdef CUSTOM_FRAGMENT_OUTPUTS
        outColor = color;
    #else
        gl_FragColor = color;
    #endif
}
