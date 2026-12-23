/**
 * Blinn-Phong lighting. All positions and directions are relative to the
 * camera.
 *
 * With SINGLE_PASS_LIGHTING, each pixel sums up all lights. Otherwise there is
 * a pass for each light, which finds the light at the vertices.
 */
import Common.ShaderLib.World;
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.BlinnPhong;
import Common.ShaderLib.ColorAdjust;
import Common.ShaderLib.Fog;
import Common.ShaderLib.Lights;
import Common.ShaderLib.Parallax;
import Common.ShaderLib.SphereMap;
import Common.ShaderLib.TangentFrame;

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
uniform float4 m_FogColor;
uniform float2 m_LinearFog;
uniform float m_ExpFog;
uniform float m_ExpSqFog;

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
#ifndef SINGLE_PASS_LIGHTING
// See MultiPassLightingLogic. The position is in the world, but the direction
// of a spotlight is relative to the camera.
uniform float4 g_LightColor;
uniform float4 g_LightPosition;
uniform float4 g_LightDirection;
#endif

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
    float2 inTexCoord;
#ifdef USE_TANGENTS
    float4 inTangent;
#endif
#ifdef SEPARATE_TEXCOORD
    float2 inTexCoord2;
#endif
#ifdef VERTEX_COLOR
    float4 inColor;
#endif
};

struct Varyings {
    float3 position;
    float2 texCoord;
#ifdef SEPARATE_TEXCOORD
    float2 texCoord2;
#endif
#ifdef VERTEX_COLOR
    float4 color;
#endif
#ifdef VERTEX_LIGHTING
#ifdef SINGLE_PASS_LIGHTING
    float3 diffuseLight;
    float3 specularLight;
#else
    float2 lightAmount;
#endif
#else
    float3 normal;
#ifdef USE_TANGENTS
    float4 tangent;
#endif
#ifndef SINGLE_PASS_LIGHTING
    float4 lightDirection; // and the part of the light that arrives
    float3 toLight;
#endif
#ifdef USE_ENV_MAP
    float4 reflection; // the direction, and how strong the reflection is
#endif
#endif
};

struct VertexOutput {
    float4 position : SV_Position;
    Varyings varyings;
};

float4 getMaterialDiffuse() {
#ifdef MATERIAL_COLORS
    return m_Diffuse;
#else
    return 1;
#endif
}

float3 getMaterialAmbient() {
#ifdef MATERIAL_COLORS
    return m_Ambient.rgb;
#else
    return 1;
#endif
}

float3 getMaterialSpecular() {
#ifdef MATERIAL_COLORS
    return m_Specular.rgb;
#else
    return 0;
#endif
}

#ifndef SINGLE_PASS_LIGHTING
/**
 * Returns the position of the light of this pass, or the direction of a
 * directional light.
 */
float4 getPassLight() {
    float w = g_LightColor.w > 0 ? 1 : 0;
    return float4(mul(g_ViewMatrix, float4(g_LightPosition.xyz, w)).xyz, g_LightPosition.w);
}
#endif

/**
 * Finds the reflected direction at a vertex, in the world.
 */
float4 getReflection(float3 worldPosition, float3 worldNormal) {
    float3 toCamera = normalize(g_CameraPosition - worldPosition);
    float strength = m_FresnelParams.x + m_FresnelParams.y
            * pow(1 + dot(toCamera, worldNormal), m_FresnelParams.z);
    return float4(reflect(toCamera, worldNormal), strength);
}

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    VertexOutput output;
    float3 position = input.inPosition;
    float3 modelNormal = input.inNormal;
#ifdef USE_TANGENTS
    float3 tangent = input.inTangent.xyz;
    transform.deform(position, modelNormal, tangent);
    output.varyings.tangent = float4(transform.normalToView(tangent), input.inTangent.w);
#else
    transform.deform(position, modelNormal);
#endif
    output.position = transform.toClip(position);
    float3 viewPosition = transform.toView(position);
    float3 normal = normalize(transform.normalToView(modelNormal));

    output.varyings.position = viewPosition;
    output.varyings.texCoord = input.inTexCoord;
#ifdef SEPARATE_TEXCOORD
    output.varyings.texCoord2 = input.inTexCoord2;
#endif
#ifdef VERTEX_COLOR
    output.varyings.color = input.inColor;
#endif

#ifdef VERTEX_LIGHTING
    float3 viewDirection = normalize(-viewPosition);
#ifdef SINGLE_PASS_LIGHTING
    output.varyings.diffuseLight = 0;
    output.varyings.specularLight = 0;
    for (int i = 0; i < getLightCount(); i++) {
        LightData light = getLightData(i);
        float4 direction = getLightDirection(light.colorAndType.w, light.position, viewPosition);
        float2 amount = getBlinnPhong(normal, viewDirection, direction.xyz, m_Shininess)
                * direction.w * getSpotFalloff(light.spot, direction.xyz);
#ifdef COLORRAMP
        output.varyings.diffuseLight += light.colorAndType.rgb
                * m_ColorRamp.SampleLevel(float2(amount.x, 0), 0).rgb;
        output.varyings.specularLight += light.colorAndType.rgb
                * m_ColorRamp.SampleLevel(float2(amount.y, 0), 0).rgb;
#else
        output.varyings.diffuseLight += light.colorAndType.rgb * amount.x;
        output.varyings.specularLight += light.colorAndType.rgb * amount.y;
#endif
    }
#else
    float4 direction = getLightDirection(g_LightColor.w, getPassLight(), viewPosition);
    output.varyings.lightAmount
            = getBlinnPhong(normal, viewDirection, direction.xyz, m_Shininess)
            * direction.w * getSpotFalloff(g_LightDirection, direction.xyz);
#endif
#else
    output.varyings.normal = normal;
#ifndef SINGLE_PASS_LIGHTING
    float4 light = getPassLight();
    output.varyings.lightDirection = getLightDirection(g_LightColor.w, light, viewPosition);
    output.varyings.toLight = light.xyz - viewPosition;
#endif
#ifdef USE_ENV_MAP
    output.varyings.reflection = getReflection(transform.toWorld(position),
            normalize(transform.normalToWorld(modelNormal)));
#endif
#endif
    return output;
}

/**
 * What the textures and parameters of the material say about a point, before
 * light reaches it. All colors include the colors of the material.
 */
struct PhongSurface {
    float3 ambient;
    float3 diffuse;
    float3 specular;
    float3 specularMap;
    float alpha;
    float3 normal;
#ifdef USE_ENV_MAP
    float3 environment;
    float reflectionStrength;
#endif
}

#ifdef USE_ENV_MAP
float3 sampleEnvironment(float3 direction) {
#ifdef SPHERE_MAP
    return m_EnvMap.Sample(getSphereMapCoord(direction)).rgb;
#else
    return m_EnvMap.Sample(direction).rgb;
#endif
}
#endif

/**
 * Reads the textures and parameters of the material.
 *
 * @return false if the material is cut out at this point
 */
bool evaluateSurface(Varyings input, bool isFrontFace, out PhongSurface surface) {
    surface = {};
    float2 texCoord = input.texCoord;
#ifndef VERTEX_LIGHTING
    float3 normal = normalize(input.normal);
#ifdef USE_TANGENTS
    TangentFrame frame = TangentFrame(normal, input.tangent);
#endif
#ifdef SINGLE_PASS_LIGHTING
    if (!isFrontFace) {
        normal = -normal;
#ifdef USE_TANGENTS
        frame.normal = normal;
#endif
    }
#endif
#ifdef HEIGHT_MAP
    if (frame.isValid) {
        float3 view = frame.toTangent(normalize(-input.position));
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
        float3 mapNormal = m_NormalMap.Sample(texCoord).xyz * 2 - 1;
        mapNormal.y *= NORMAL_TYPE;
        normal = normalize(frame.fromTangent(mapNormal));
    }
#endif
    surface.normal = normal;
#endif

    float4 diffuse = 1;
#ifdef DIFFUSEMAP
    diffuse = m_DiffuseMap.Sample(texCoord);
#endif
#ifdef HSV_OFFSET
    diffuse.rgb = offsetHsv(diffuse.rgb, m_HSVOffset);
#endif
#ifdef VERTEX_COLOR
    diffuse *= input.color;
#endif
    surface.alpha = diffuse.a * getMaterialDiffuse().a;
#ifdef ALPHAMAP
    surface.alpha *= m_AlphaMap.Sample(texCoord).r;
#endif
#ifdef DISCARD_ALPHA
    if (surface.alpha < m_AlphaDiscardThreshold) {
        return false;
    }
#endif

    surface.specularMap = 1;
#ifdef SPECULARMAP
    surface.specularMap = m_SpecularMap.Sample(texCoord).rgb;
#endif
#ifdef LIGHTMAP
#ifdef SEPARATE_TEXCOORD
    float3 lightMap = m_LightMap.Sample(input.texCoord2).rgb;
#else
    float3 lightMap = m_LightMap.Sample(input.texCoord).rgb;
#endif
    surface.specularMap *= lightMap;
    diffuse.rgb *= lightMap;
#endif
    surface.ambient = diffuse.rgb * getMaterialAmbient();
    surface.diffuse = diffuse.rgb * getMaterialDiffuse().rgb;
    surface.specular = getMaterialSpecular();
#ifdef USE_ENV_MAP
    surface.environment = sampleEnvironment(input.reflection.xyz);
    surface.reflectionStrength = input.reflection.w;
#endif
    return true;
}

/**
 * Returns what the surface reflects of one light.
 *
 * @param amount the diffuse and the specular part of the light
 */
float3 shade(PhongSurface surface, float3 lightColor, float2 amount) {
#ifdef COLORRAMP
    float3 diffuseLight = m_ColorRamp.SampleLevel(float2(amount.x, 0), 0).rgb;
    float3 specularLight = m_ColorRamp.SampleLevel(float2(amount.y, 0), 0).rgb;
#else
    float3 diffuseLight = amount.x;
    float3 specularLight = amount.y;
#endif
    float3 result = surface.diffuse * diffuseLight * lightColor;
#ifdef USE_ENV_MAP
#ifdef SINGLE_PASS_LIGHTING
    float3 reflected = lerp(surface.specular * amount.y, surface.environment,
            surface.reflectionStrength) * lightColor;
#ifdef COLORRAMP
    reflected *= m_ColorRamp.SampleLevel(float2(1, 0), 0).rgb;
#endif
#else
#ifdef COLORRAMP
    float3 reflected = lerp(surface.specular * lightColor, surface.environment,
            surface.reflectionStrength) * specularLight;
#else
    float3 reflected = lerp(surface.specular * lightColor * specularLight, surface.environment,
            surface.reflectionStrength);
#endif
#endif
    return result + reflected * surface.specularMap;
#else
    return result + surface.specular * surface.specularMap * specularLight * lightColor;
#endif
}

/**
 * Returns the light that a surface sends to the camera.
 */
float3 lightSurface(Varyings input, PhongSurface surface) {
    float3 color = surface.ambient * g_AmbientLightColor.rgb;
#if defined(SINGLE_PASS_LIGHTING) && defined(VERTEX_LIGHTING)
    color += surface.diffuse * input.diffuseLight
            + surface.specular * surface.specularMap * input.specularLight;
#elif defined(SINGLE_PASS_LIGHTING)
    float3 viewDirection = normalize(-input.position);
    for (int i = 0; i < getLightCount(); i++) {
        LightData light = getLightData(i);
        float4 direction = getLightDirection(light.colorAndType.w, light.position,
                input.position);
        float2 amount = getBlinnPhong(surface.normal, viewDirection, direction.xyz, m_Shininess)
                * direction.w * getSpotFalloff(light.spot, direction.xyz);
        color += shade(surface, light.colorAndType.rgb, amount);
    }
#else
#ifdef VERTEX_LIGHTING
    float2 amount = input.lightAmount;
#else
    float spotFalloff = getSpotFalloff(g_LightDirection, input.toLight);
    if (spotFalloff <= 0) {
        return color;
    }
    float2 amount = getBlinnPhong(surface.normal, normalize(-input.position),
            normalize(input.lightDirection.xyz), m_Shininess)
            * input.lightDirection.w * spotFalloff;
#endif
#ifdef COLORRAMP
    color *= m_ColorRamp.SampleLevel(float2(amount.x, 0), 0).rgb;
#endif
    color += shade(surface, g_LightColor.rgb, amount);
#endif
    return color;
}

float3 applyFog(float3 color, float distance) {
    float4 result = float4(color, 1);
#ifdef USE_FOG
#ifdef FOG_LINEAR
    result = fogLinear(result, m_FogColor, m_LinearFog.x, m_LinearFog.y, distance);
#endif
#ifdef FOG_EXP
    result = fogExponential(result, m_FogColor, m_ExpFog, distance);
#endif
#ifdef FOG_EXPSQ
    result = fogExponentialSquared(result, m_FogColor, m_ExpSqFog, distance);
#endif
#endif
    return result.rgb;
}

[shader("fragment")]
float4 fragmentMain(Varyings input, bool isFrontFace : SV_IsFrontFace) : SV_Target {
    PhongSurface surface;
    if (!evaluateSurface(input, isFrontFace, surface)) {
        discard;
    }
    float3 color = lightSurface(input, surface);
    return float4(applyFog(color, length(input.position)), surface.alpha);
}
