import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.ColorAdjust;
import Common.ShaderLib.FogGrid;

uniform float4 m_Color;
uniform float3 m_HSVOffset;
uniform float m_AlphaDiscardThreshold;
uniform float m_DesaturationValue;
uniform float m_PointSize;
Sampler2D m_ColorMap;
Sampler2D m_LightMap;

struct VertexInput {
    float3 inPosition;
#if defined(HAS_COLORMAP) || defined(HAS_LIGHTMAP)
    float2 inTexCoord;
#endif
#ifdef SEPARATE_TEXCOORD
    float2 inTexCoord2;
#endif
#ifdef HAS_VERTEXCOLOR
    float4 inColor;
#endif
};

struct Varyings {
#if defined(HAS_COLORMAP) || defined(HAS_LIGHTMAP)
    float2 texCoord;
#endif
#ifdef SEPARATE_TEXCOORD
    float2 texCoord2;
#endif
#ifdef HAS_VERTEXCOLOR
    float4 color;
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
#if defined(HAS_COLORMAP) || defined(HAS_LIGHTMAP)
    output.varyings.texCoord = input.inTexCoord;
#endif
#ifdef SEPARATE_TEXCOORD
    output.varyings.texCoord2 = input.inTexCoord2;
#endif
#ifdef HAS_VERTEXCOLOR
    output.varyings.color = input.inColor;
#endif
    return output;
}

[shader("fragment")]
float4 fragmentMain(Varyings input
#ifdef FOG_GRID
        , float4 pixel : SV_Position
#endif
        ) : SV_Target {
    float4 color = 1;
#ifdef HAS_COLORMAP
    color *= m_ColorMap.Sample(input.texCoord);
#endif
#ifdef HAS_VERTEXCOLOR
    color *= input.color;
#endif
#ifdef HAS_COLOR
    color *= m_Color;
#endif
#ifdef HAS_LIGHTMAP
#ifdef SEPARATE_TEXCOORD
    color.rgb *= m_LightMap.Sample(input.texCoord2).rgb;
#else
    color.rgb *= m_LightMap.Sample(input.texCoord).rgb;
#endif
#endif
#ifdef DISCARD_ALPHA
    if (color.a < m_AlphaDiscardThreshold) {
        discard;
    }
#endif
#ifdef HSV_OFFSET
    color.rgb = offsetHsv(color.rgb, m_HSVOffset);
#endif
#ifdef DESATURATION
    color.rgb = desaturate(color.rgb, m_DesaturationValue);
#endif
#ifdef FOG_GRID
    color = applyFogGrid(color, pixel.xyz, true, true);
#endif
    return color;
}
