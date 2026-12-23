/**
 * Reads the parameters and textures of the Lighting material, and lights its
 * surfaces. It knows nothing of how the surface was drawn, so shaders that find
 * surfaces in other ways than Lighting.slang can use it too.
 *
 * All positions and directions are relative to the camera, except those of
 * reflections, which are in the world.
 */
module PhongMaterial;

import Common.ShaderLib.World;
import Common.ShaderLib.BlinnPhong;
import Common.ShaderLib.ColorAdjust;
import Common.ShaderLib.AreaLights;
import Common.ShaderLib.AreaShadows;
import Common.ShaderLib.GlobalIllumination;
import Common.ShaderLib.Lights;
import Common.ShaderLib.Parallax;
import Common.ShaderLib.SphereMap;
import Common.ShaderLib.LampShadows;
import Common.ShaderLib.SunShadows;
import Common.ShaderLib.TangentFrame;
import Common.ShaderLib.TextureCoord;

// Lighting.slang has the same conditions for the values that it passes on.
#ifndef VERTEX_LIGHTING
#if defined(NORMALMAP) && defined(NORMALMAP_PARALLAX)
#define HEIGHT_MAP m_NormalMap
#define HEIGHT_CHANNEL 3
#elif defined(PARALLAXMAP)
#define HEIGHT_MAP m_ParallaxMap
#define HEIGHT_CHANNEL 0
#endif
#if defined(NORMALMAP) || defined(HEIGHT_MAP)
#define USE_TANGENTS
#endif
#ifdef USE_REFLECTION
#define USE_ENV_MAP
#endif
#endif

// With one pass for each light, the back of a mesh is lit like the front.
#if defined(SINGLE_PASS_LIGHTING) || defined(VISIBILITY_BUFFER)
#define HAS_BACK_FACES
#endif

#ifndef NORMAL_TYPE
#define NORMAL_TYPE -1.0
#endif

uniform float4 m_Ambient;
uniform float4 m_Diffuse;
uniform float4 m_Specular;
uniform float m_Shininess;
uniform float m_AlphaDiscardThreshold;
uniform float3 m_HSVOffset;
uniform float m_ParallaxHeight;
uniform float3 m_FresnelParams;

Sampler2D m_DiffuseMap;
Sampler2D m_SpecularMap;
Sampler2D m_NormalMap;
Sampler2D m_ParallaxMap;
Sampler2D m_AlphaMap;
Sampler2D m_LightMap;
Sampler2D m_ColorRamp;
#ifdef SPHERE_MAP
Sampler2D m_EnvMap;
#else
SamplerCube m_EnvMap;
#endif

uniform float4 g_AmbientLightColor;

/**
 * A point on a mesh, as interpolated between its vertices. The directions need
 * not have a length of 1.
 */
public struct SurfaceInput {
    public float3 position;
    public TextureCoord texCoord;
#ifdef SEPARATE_TEXCOORD
    /** The coordinates of the light map. */
    public TextureCoord texCoord2;
#endif
#ifdef VERTEX_COLOR
    public float4 color;
#endif
#ifndef VERTEX_LIGHTING
    public float3 normal;
#ifdef HAS_BACK_FACES
    /** False to light the back of the mesh. */
    public bool isFrontFace;
#endif
#endif
#ifdef USE_TANGENTS
    /** The side of the bitangent is in w. */
    public float4 tangent;
#endif
#ifdef USE_ENV_MAP
    /** The result of {@link getReflection}. */
    public float4 reflection;
#ifdef EXPLICIT_GRADIENTS
    /** The change of the reflected direction to the next pixel on the right. */
    public float3 reflectionDx;
    /** The change of the reflected direction to the next pixel above. */
    public float3 reflectionDy;
#endif
#endif
}

/**
 * What the textures and parameters of the material say about a point, before
 * light reaches it. All colors include the colors of the material.
 */
public struct PhongSurface {
    public float3 position;
    /** Has a length of 1, or is 0 if the vertices are lit. */
    public float3 normal;
    /** The normal of the mesh, without the normal map. */
    public float3 geometryNormal;
    public float3 ambient;
    public float3 diffuse;
    public float3 specular;
    /** Scales the highlight and the reflection. */
    public float3 specularMap;
#ifdef USE_ENV_MAP
    public float3 environment;
    public float reflectionStrength;
#endif
}

/**
 * Finds what a point reflects of its environment.
 *
 * @param worldNormal the normal, with a length of 1
 * @return the direction to look up in the environment, and in w how strong the
 *     reflection is
 */
public float4 getReflection(float3 worldPosition, float3 worldNormal) {
    float3 toCamera = getDirectionToCamera(worldPosition);
    float strength = m_FresnelParams.x + m_FresnelParams.y
            * pow(1 + dot(toCamera, worldNormal), m_FresnelParams.z);
    return float4(reflect(toCamera, worldNormal), strength);
}

#ifdef USE_ENV_MAP
float3 sampleEnvironment(SurfaceInput input) {
    float3 direction = input.reflection.xyz;
#ifdef SPHERE_MAP
    float2 uv = getSphereMapCoord(direction);
#ifdef EXPLICIT_GRADIENTS
    return m_EnvMap.SampleGrad(uv, getSphereMapCoord(direction + input.reflectionDx) - uv,
            getSphereMapCoord(direction + input.reflectionDy) - uv).rgb;
#else
    return m_EnvMap.Sample(uv).rgb;
#endif
#elif defined(EXPLICIT_GRADIENTS)
    return m_EnvMap.SampleGrad(direction, input.reflectionDx, input.reflectionDy).rgb;
#else
    return m_EnvMap.Sample(direction).rgb;
#endif
}
#endif

/**
 * Finds the properties of the material at a point.
 *
 * @param surface receives the properties
 * @param alpha receives the opacity
 * @return false if the material leaves out this point
 */
public bool evaluateSurface(SurfaceInput input, out PhongSurface surface, out float alpha) {
    surface = {};
    surface.position = input.position;
    TextureCoord texCoord = input.texCoord;
#ifndef VERTEX_LIGHTING
    float3 normal = normalize(input.normal);
#ifdef USE_TANGENTS
    TangentFrame frame = TangentFrame(normal, input.tangent);
#endif
#ifdef HAS_BACK_FACES
    if (!input.isFrontFace) {
        normal = -normal;
#ifdef USE_TANGENTS
        frame.normal = normal;
#endif
    }
#endif
#ifdef HEIGHT_MAP
    if (frame.isValid) {
        float3 view = frame.toTangent(getViewDirectionToCamera(input.position));
#ifdef STEEP_PARALLAX
        texCoord = steepParallaxOffset(HEIGHT_MAP, HEIGHT_CHANNEL, view, texCoord,
                m_ParallaxHeight);
#else
        texCoord = parallaxOffset(HEIGHT_MAP, HEIGHT_CHANNEL, view, texCoord, m_ParallaxHeight);
#endif
    }
#endif
#ifdef NORMALMAP
    if (frame.isValid) {
        // The type is -1 for DirectX maps, whose green channel points down.
        float3 mapNormal = texCoord.sample(m_NormalMap).xyz * 2 - 1;
        mapNormal.y *= NORMAL_TYPE;
        normal = normalize(frame.fromTangent(mapNormal));
    }
#endif
    surface.normal = normal;
    surface.geometryNormal = normalize(input.normal);
#ifdef HAS_BACK_FACES
    if (!input.isFrontFace) {
        surface.geometryNormal = -surface.geometryNormal;
    }
#endif
#endif

    float4 diffuse = 1;
#ifdef DIFFUSEMAP
    diffuse = texCoord.sample(m_DiffuseMap);
#endif
#ifdef HSV_OFFSET
    diffuse.rgb = offsetHsv(diffuse.rgb, m_HSVOffset);
#endif
#ifdef VERTEX_COLOR
    diffuse *= input.color;
#endif
    alpha = diffuse.a;
#ifdef ALPHAMAP
    alpha *= texCoord.sample(m_AlphaMap).r;
#endif

    surface.specularMap = 1;
#ifdef SPECULARMAP
    surface.specularMap = texCoord.sample(m_SpecularMap).rgb;
#endif
#ifdef LIGHTMAP
#ifdef SEPARATE_TEXCOORD
    float3 lightMap = input.texCoord2.sample(m_LightMap).rgb;
#else
    float3 lightMap = input.texCoord.sample(m_LightMap).rgb;
#endif
    surface.specularMap *= lightMap;
    diffuse.rgb *= lightMap;
#endif
    surface.ambient = diffuse.rgb;
    surface.diffuse = diffuse.rgb;
#ifdef MATERIAL_COLORS
    surface.ambient *= m_Ambient.rgb;
    surface.diffuse *= m_Diffuse.rgb;
    surface.specular = m_Specular.rgb;
    alpha *= m_Diffuse.a;
#endif
#ifdef USE_ENV_MAP
    surface.environment = sampleEnvironment(input);
    surface.reflectionStrength = input.reflection.w;
#endif

    // Last, because neighboring pixels need the texture coordinates of this
    // one to find their mip maps.
#ifdef DISCARD_ALPHA
    return alpha >= m_AlphaDiscardThreshold;
#else
    return true;
#endif
}

/**
 * Computes how strongly the material shines in a light.
 *
 * @param normal the normal, with a length of 1
 * @param lightDirection the direction to the light, with a length of 1
 * @return the diffuse part in x, and the specular part in y
 */
public float2 getLightAmount(float3 position, float3 normal, float3 lightDirection) {
    return getBlinnPhong(normal, getViewDirectionToCamera(position), lightDirection, m_Shininess);
}

/**
 * Computes how much light of a lamp the material reflects at a point.
 *
 * @param normal the normal, with a length of 1
 * @return the diffuse part in x, and the specular part in y
 */
public float2 getLightAmount(float3 position, float3 normal, LightData light) {
    float4 direction = getLightDirection(light.colorAndType.w, light.position, position);
    return getLightAmount(position, normal, direction.xyz)
            * direction.w * getSpotFalloff(light.spot, direction.xyz);
}

/**
 * Returns the part of a light that the shadows of the frame graph leave.
 *
 * @param lightType 0 for directional lights
 * @param lightDirection the direction of a directional light
 */
public float getSunLight(PhongSurface surface, float lightType, float3 lightDirection) {
#ifdef SUN_SHADOWS
    // Vectors times the matrix turn from the view back to the world.
    float3x3 toView = float3x3(g_ViewMatrix);
    if (lightType < 0.5 && isSun(mul(lightDirection, toView))) {
        return getSunLight(mul(surface.position, toView), mul(surface.geometryNormal, toView), 0.0);
    }
#endif
    return 1;
}

/**
 * Returns the color of an amount of light on the color ramp of the material.
 */
public float3 rampLight(float amount) {
#ifdef COLORRAMP
    return m_ColorRamp.SampleLevel(float2(amount, 0), 0).rgb;
#else
    return amount;
#endif
}

/**
 * Returns what the surface reflects of the ambient light, or of bounced light
 * where it is known.
 */
public float3 shadeAmbient(PhongSurface surface) {
    float3 light = g_AmbientLightColor.rgb;
#if defined(GLOBAL_ILLUMINATION) && !defined(VERTEX_LIGHTING)
    if (g_IsFirstLightPass) {
        // The light is in the world, but the surface in the space of the view.
        float3x3 toView = (float3x3) g_ViewMatrix;
        float4 bounced = getBouncedLightRelative(mul(surface.position, toView), mul(surface.normal, toView),
                mul(getViewDirectionToCamera(surface.position), toView));
        light = lerp(light, bounced.rgb, bounced.a);
    }
#endif
    return surface.ambient * light;
}

/**
 * Returns what the surface reflects of one light.
 *
 * @param amount the diffuse and the specular part of the light
 */
public float3 shade(PhongSurface surface, float3 lightColor, float2 amount) {
    float3 diffuse = surface.diffuse * rampLight(amount.x) * lightColor;
#ifndef USE_ENV_MAP
    float3 reflected = surface.specular * rampLight(amount.y) * lightColor;
#elif defined(SINGLE_PASS_LIGHTING)
    float3 reflected = lerp(surface.specular * amount.y, surface.environment,
            surface.reflectionStrength) * lightColor;
#ifdef COLORRAMP
    reflected *= rampLight(1);
#endif
#elif defined(COLORRAMP)
    float3 reflected = lerp(surface.specular * lightColor, surface.environment,
            surface.reflectionStrength) * rampLight(amount.y);
#else
    float3 reflected = lerp(surface.specular * lightColor * amount.y, surface.environment,
            surface.reflectionStrength);
#endif
    return diffuse + reflected * surface.specularMap;
}

#if defined(AREA_LIGHTS) && defined(CLUSTERED_LIGHTS)
/**
 * Returns what the surface reflects of a light with a size, which is in the world.
 */
float3 shade(PhongSurface surface, AreaLight light) {
    AreaLight inWorld = light;
    light.toView(g_ViewMatrix);
    AreaView view = AreaView(light, surface.position);
    if (!any(view.color > 0.0)) {
        return 0.0;
    }
    // The width of the highlight is the same as with physical light models.
    float roughness = pow(2.0 / (max(m_Shininess, 0.0) + 2.0), 0.25);
    float3 toCamera = getViewDirectionToCamera(surface.position);
    // The shadow maps are in the world.
    float3x3 toView = float3x3(g_ViewMatrix);
    float3 origin = float3(g_ViewMatrix[0].w, g_ViewMatrix[1].w, g_ViewMatrix[2].w);
    float2 share;
    float reflection = view.getReflection(surface.normal, toCamera, roughness, share);
    float3 reflected = m_Shininess > 1.0 ? surface.specular * surface.specularMap * share.x : 0.0;
    float2 lit = float2(view.getDiffuse(surface.normal), reflection);
    if (any(lit > 0.0)) {
        lit *= getAreaShadow(inWorld, mul(surface.position - origin, toView), mul(surface.geometryNormal, toView),
                mul(surface.normal, toView), mul(toCamera, toView), roughness, 0.0);
    }
    return view.color * (surface.diffuse * (1.0 - reflected) * lit.x + reflected * lit.y);
}
#endif

/**
 * Returns what the surface reflects of the ambient light and all lights that
 * the light mode SinglePass sends.
 */
public float3 shade(PhongSurface surface) {
    float3 color = shadeAmbient(surface);
    LightRange lights = findViewLights(surface.position);
    for (int i = 0; i < lights.count; i++) {
#if defined(AREA_LIGHTS) && defined(CLUSTERED_LIGHTS)
        AreaLight area;
        if (readAreaLight(lights, i, area)) {
            color += shade(surface, area);
            continue;
        }
#endif
        LightData light = lights.getViewData(i);
        float2 amount = getLightAmount(surface.position, surface.normal, light)
                * getSunLight(surface, light.colorAndType.w, light.position.xyz);
        if (light.shadowMap > 0 && amount.x + amount.y > 0.0) {
            float3x3 toView = float3x3(g_ViewMatrix);
            amount *= getLampLight(light.shadowMap, mul(surface.position - light.position.xyz, toView),
                    mul(surface.geometryNormal, toView), 0.0);
        }
        color += shade(surface, light.colorAndType.rgb, amount);
    }
    return color;
}
