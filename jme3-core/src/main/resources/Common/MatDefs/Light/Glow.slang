/**
 * Draws the parts of an object that glow, for the bloom filter.
 *
 * Defines: HAS_GLOWMAP and HAS_GLOWCOLOR, or for materials that emit light
 * HAS_EMISSIVEMAP and HAS_EMISSIVECOLOR. The emissive map can have
 * TEXTURE_TRANSFORMS.
 */
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.TextureCoord;

#ifdef HAS_EMISSIVEMAP
#define HAS_GLOWMAP
#define GLOW_MAP m_EmissiveMap
#else
#define GLOW_MAP m_GlowMap
#endif
#ifdef HAS_EMISSIVECOLOR
#define HAS_GLOWCOLOR
#define GLOW_COLOR m_Emissive
#else
#define GLOW_COLOR m_GlowColor
#endif

uniform float4 GLOW_COLOR;
uniform float m_PointSize;
Sampler2D GLOW_MAP;
#if defined(HAS_EMISSIVEMAP) && defined(TEXTURE_TRANSFORMS)
#define HAS_TRANSFORM
uniform float3x3 m_EmissiveMapTransform;
uniform int m_EmissiveMapTexCoord;
#endif

struct VertexInput {
    float3 inPosition;
#ifdef HAS_GLOWMAP
    float2 inTexCoord;
#endif
#ifdef HAS_TRANSFORM
    float2 inTexCoord2;
#endif
};

struct Varyings {
#ifdef HAS_GLOWMAP
    float2 texCoord;
#endif
};

struct VertexOutput {
    float4 position : SV_Position;
#ifdef HAS_POINTSIZE
    float pointSize : SV_PointSize;
#endif
    Varyings varyings;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    VertexOutput output;
    float3 position = input.inPosition;
    transform.deform(position);
    output.position = transform.toClip(position);
#ifdef HAS_POINTSIZE
    output.pointSize = m_PointSize;
#endif
#ifdef HAS_GLOWMAP
    output.varyings.texCoord = transform.getTexCoord(position, input.inTexCoord);
#endif
#ifdef HAS_TRANSFORM
    output.varyings.texCoord = transformTexCoord(
            m_EmissiveMapTexCoord != 0 ? input.inTexCoord2 : input.inTexCoord, m_EmissiveMapTransform);
#endif
    return output;
}

[shader("fragment")]
float4 fragmentMain(Varyings input) : SV_Target {
#if defined(HAS_GLOWMAP) || defined(HAS_GLOWCOLOR)
    float4 color = 1;
#ifdef HAS_GLOWMAP
    color *= GLOW_MAP.Sample(input.texCoord);
#endif
#ifdef HAS_GLOWCOLOR
    color *= GLOW_COLOR;
#endif
    return color;
#else
    return 0;
#endif
}
