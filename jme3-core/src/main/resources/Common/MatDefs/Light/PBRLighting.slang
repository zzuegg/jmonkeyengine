import Common.ShaderLib.World;
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.PbrLighting;
import Common.ShaderLib.ColorAdjust;
import Common.ShaderLib.Fog;
import Common.ShaderLib.Parallax;

#if defined(NORMALMAP) && defined(NORMALMAP_PARALLAX)
#define HEIGHT_MAP m_NormalMap
#define HEIGHT_CHANNEL 3
#elif defined(PARALLAXMAP)
#define HEIGHT_MAP m_ParallaxMap
#define HEIGHT_CHANNEL 0
#endif

uniform float4 m_BaseColor;
uniform float m_AlphaDiscardThreshold;
uniform float3 m_HSVOffset;
uniform float m_Metallic;
uniform float m_Roughness;
uniform float4 m_Specular;
uniform float m_Glossiness;
uniform float m_NormalScale;
uniform float m_ParallaxHeight;
uniform float m_AoStrength;
uniform float4 m_Emissive;
uniform float m_EmissivePower;
uniform float m_EmissiveIntensity;
uniform float m_StaticSunIntensity;
uniform float4 m_FogColor;
uniform float2 m_LinearFog;
uniform float m_ExpFog;
uniform float m_ExpSqFog;
uniform int m_DebugValuesMode;

Sampler2D m_BaseColorMap;
Sampler2D m_MetallicMap;
Sampler2D m_RoughnessMap;
Sampler2D m_MetallicRoughnessMap;
Sampler2D m_SpecularMap;
Sampler2D m_GlossinessMap;
Sampler2D m_SpecularGlossinessMap;
Sampler2D m_NormalMap;
Sampler2D m_ParallaxMap;
Sampler2D m_LightMap;
Sampler2D m_EmissiveMap;
Sampler2D m_SunLightExposureMap;

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
    float4 inTangent;
    float2 inTexCoord;
#ifdef SEPARATE_TEXCOORD
    float2 inTexCoord2;
#endif
#if defined(VERTEX_COLOR) || defined(USE_VERTEX_COLORS_AS_SUN_INTENSITY)
    float4 inColor;
#endif
};

struct Varyings {
    float3 position;
    float3 normal;
    float4 tangent;
    float2 texCoord;
#ifdef SEPARATE_TEXCOORD
    float2 texCoord2;
#endif
    float4 color;
#ifdef USE_VERTEX_COLORS_AS_SUN_INTENSITY
    float sunIntensity;
#endif
};

struct VertexOutput {
    float4 position : SV_Position;
    Varyings varyings;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    float3 position = input.inPosition;
    float3 normal = input.inNormal;
    float3 tangent = input.inTangent.xyz;
    transform.deform(position, normal, tangent);

    VertexOutput output;
    output.position = transform.toClip(position);
    output.varyings.position = transform.toWorld(position);
    output.varyings.normal = transform.normalToWorld(normal);
    output.varyings.tangent = float4(transform.normalToWorld(tangent), input.inTangent.w);
    output.varyings.texCoord = input.inTexCoord;
#ifdef SEPARATE_TEXCOORD
    output.varyings.texCoord2 = input.inTexCoord2;
#endif
    output.varyings.color = m_BaseColor;
#ifdef VERTEX_COLOR
    output.varyings.color *= input.inColor;
#endif
#ifdef USE_VERTEX_COLORS_AS_SUN_INTENSITY
    output.varyings.sunIntensity = input.inColor.r;
#endif
    return output;
}

/**
 * The directions of a normal map, in world space.
 */
struct TangentFrame {
    float3 tangent;
    float3 bitangent;
    float3 normal;
    /** False if the mesh has no usable tangents. */
    bool isValid;

    __init(float3 normal, float4 meshTangent) {
        this.normal = normal;
        float3 direction = meshTangent.xyz - normal * dot(meshTangent.xyz, normal);
        float lengthSquared = dot(direction, direction);
        isValid = lengthSquared > 1e-8;
        tangent = isValid ? direction * rsqrt(lengthSquared) : 0.0;
        bitangent = cross(normal, tangent) * meshTangent.w;
    }

    float3 toWorld(float3 v) {
        return tangent * v.x + bitangent * v.y + normal * v.z;
    }

    float3 toTangent(float3 v) {
        return float3(dot(tangent, v), dot(bitangent, v), dot(normal, v));
    }
}

float2 getSurfaceTexCoord(Varyings input, TangentFrame frame, float3 viewDirection) {
#ifdef HEIGHT_MAP
    if (frame.isValid) {
        float3 view = frame.toTangent(viewDirection);
#ifdef STEEP_PARALLAX
        return steepParallaxOffset(HEIGHT_MAP, HEIGHT_CHANNEL, view, input.texCoord,
                m_ParallaxHeight);
#else
        return parallaxOffset(HEIGHT_MAP, HEIGHT_CHANNEL, view, input.texCoord, m_ParallaxHeight);
#endif
    }
#endif
    return input.texCoord;
}

float4 getBaseColor(Varyings input, float2 texCoord) {
    float4 color = input.color;
#ifdef BASECOLORMAP
    color *= m_BaseColorMap.Sample(texCoord);
#endif
#ifdef DISCARD_ALPHA
    if (color.a < m_AlphaDiscardThreshold) {
        discard;
    }
#endif
#ifdef HSV_OFFSET
    color.rgb = offsetHsv(color.rgb, m_HSVOffset);
#endif
    return color;
}

float3 getNormal(TangentFrame frame, float2 texCoord) {
#ifdef NORMALMAP
    if (frame.isValid) {
        // The type is -1 for DirectX maps, whose green channel points down.
        float3 normal = m_NormalMap.Sample(texCoord).xyz * 2.0 - 1.0;
        normal.y *= NORMAL_TYPE;
#ifdef NORMALSCALE
        normal.xy *= m_NormalScale;
#endif
        return normalize(frame.toWorld(normalize(normal)));
    }
#endif
    return frame.normal;
}

float getSunExposure(Varyings input, float2 texCoord) {
    float exposure = 1.0;
#ifdef EXPOSUREMAP
    exposure *= m_SunLightExposureMap.Sample(texCoord).r;
#endif
#ifdef STATIC_SUN_INTENSITY
    exposure *= m_StaticSunIntensity;
#endif
#ifdef USE_VERTEX_COLORS_AS_SUN_INTENSITY
    exposure *= input.sunIntensity;
#endif
    return exposure;
}

float3 getEmission(float2 texCoord) {
#if defined(EMISSIVE) || defined(EMISSIVEMAP)
    float4 emissive = 1.0;
#ifdef EMISSIVEMAP
    emissive *= m_EmissiveMap.Sample(texCoord);
#endif
#ifdef EMISSIVE
    emissive *= m_Emissive;
#endif
    return emissive.rgb * pow(emissive.a, m_EmissivePower) * m_EmissiveIntensity;
#else
    return 0.0;
#endif
}

float3 debugColor(PbrSurface surface, float4 baseColor, float3 color) {
    switch (m_DebugValuesMode) {
        case 0: return baseColor.rgb;
        case 1: return surface.normal;
        case 2: return surface.roughness;
        case 3: return surface.metallic;
        case 4: return surface.occlusion;
        case 5: return surface.emission;
        case 6: return surface.sunExposure;
        case 7: return baseColor.a;
        case 8: return surface.geometryNormal;
        default: return color;
    }
}

[shader("fragment")]
float4 fragmentMain(Varyings input) : SV_Target {
    PbrSurface surface = PbrSurface(input.position, input.normal, g_CameraPosition);
    TangentFrame frame = TangentFrame(surface.geometryNormal, input.tangent);
    float2 texCoord = getSurfaceTexCoord(input, frame, surface.viewDirection);
    float4 baseColor = getBaseColor(input, texCoord);
    surface.normal = getNormal(frame, texCoord);
    surface.sunExposure = getSunExposure(input, texCoord);
    surface.emission = getEmission(texCoord);

    float metallic = max(m_Metallic, 0.0);
    surface.roughness = max(m_Roughness, 1e-4);
#ifdef USE_PACKED_MR
    // red: occlusion, green: roughness, blue: metallic
    float3 packedValues = m_MetallicRoughnessMap.Sample(texCoord).rgb;
    surface.roughness *= packedValues.g;
    metallic *= packedValues.b;
#else
#ifdef ROUGHNESSMAP
    surface.roughness *= m_RoughnessMap.Sample(texCoord).r;
#endif
#ifdef METALLICMAP
    metallic *= m_MetallicMap.Sample(texCoord).r;
#endif
#endif
    surface.albedo = baseColor.rgb;
    surface.metallic = saturate(metallic);

#ifdef SPECGLOSSPIPELINE
    float3 specular = m_Specular.rgb;
    float glossiness = m_Glossiness;
#ifdef USE_PACKED_SG
    float4 specularGlossiness = m_SpecularGlossinessMap.Sample(texCoord);
    specular *= specularGlossiness.rgb;
    glossiness *= specularGlossiness.a;
#else
#ifdef SPECULARMAP
    specular *= m_SpecularMap.Sample(texCoord).rgb;
#endif
#ifdef GLOSSINESSMAP
    glossiness *= m_GlossinessMap.Sample(texCoord).r;
#endif
#endif
    // What is reflected at the surface does not reach the diffuse layer.
    surface.albedo *= 1.0 - saturate(max(max(specular.r, specular.g), specular.b));
    surface.metallic = 0.0;
    surface.dielectricSpecular = specular;
    surface.roughness = 1.0 - glossiness;
#endif
    surface.roughness = clamp(surface.roughness, 1e-4, 1.0);

#ifdef LIGHTMAP
#ifdef SEPARATE_TEXCOORD
    float3 lightMap = m_LightMap.Sample(input.texCoord2).rgb;
#else
    float3 lightMap = m_LightMap.Sample(input.texCoord).rgb;
#endif
#ifdef AO_MAP
    surface.occlusion = lightMap.r;
#else
    surface.bakedLight = lightMap;
#endif
#endif
#if defined(AO_PACKED_IN_MR_MAP) && defined(USE_PACKED_MR)
    surface.occlusion = packedValues.r;
#endif
#ifdef AO_STRENGTH
    surface.occlusion = saturate(1.0 + m_AoStrength * (surface.occlusion - 1.0));
#endif

    float4 color = float4(shade(surface), baseColor.a);
#ifdef USE_FOG
    float fogDistance = distance(g_CameraPosition, input.position);
#ifdef FOG_LINEAR
    color = fogLinear(color, m_FogColor, m_LinearFog.x, m_LinearFog.y, fogDistance);
#endif
#ifdef FOG_EXP
    color = fogExponential(color, m_FogColor, m_ExpFog, fogDistance);
#endif
#ifdef FOG_EXPSQ
    color = fogExponentialSquared(color, m_FogColor, m_ExpSqFog, fogDistance);
#endif
#endif
#ifdef DEBUG_VALUES_MODE
    color = float4(debugColor(surface, baseColor, color.rgb),
            m_DebugValuesMode >= 0 ? 1.0 : color.a);
#endif
    return color;
}
