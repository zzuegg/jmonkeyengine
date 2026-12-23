/**
 * Particles of a ParticleEmitter, as triangles or with POINT_SPRITE as points.
 * There is a fragment shader for each technique of Particle.j3md.
 */
import Common.ShaderLib.World;
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.FogGrid;

#if defined(USE_TEXTURE) || defined(HAS_GLOWMAP)
#define USE_TEXCOORD
#endif

static const float SIZE_MULTIPLIER = 4;

uniform float m_Quadratic;
uniform float m_Softness;
uniform float4 m_GlowColor;
Sampler2D m_Texture;
Sampler2D m_GlowMap;
#ifdef RESOLVE_DEPTH_MS
Sampler2DMS m_DepthTexture;
#else
Sampler2D m_DepthTexture;
#endif

struct VertexInput {
    float3 inPosition;
    float4 inColor;
#ifdef USE_TEXCOORD
    float4 inTexCoord;
#endif
#ifdef POINT_SPRITE
    float inSize;
#endif
};

struct Varyings {
    float4 color;
    float4 clipPosition;
#ifdef USE_TEXCOORD
    float4 texCoord;
#endif

#ifdef USE_TEXCOORD
    /**
     * @param pointCoord the place on a point, from 0 to 1
     */
    float2 getTexCoord(float2 pointCoord) {
#ifdef POINT_SPRITE
#ifdef JME_VULKAN
        // Images are stored bottom row first, as in OpenGL, which turns point sprites over.
        pointCoord.y = 1 - pointCoord.y;
#endif
        // The corners of the image that the particle shows.
        return lerp(texCoord.xy, texCoord.zw, pointCoord);
#else
        return texCoord.xy;
#endif
    }
#endif
};

struct VertexOutput {
    float4 position : SV_Position;
#ifdef POINT_SPRITE
    float pointSize : SV_PointSize;
#endif
    Varyings varyings;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    VertexOutput output;
    output.position = transform.toClip(input.inPosition);
    output.varyings.clipPosition = output.position;
    output.varyings.color = input.inColor;
#ifdef USE_TEXCOORD
    output.varyings.texCoord = input.inTexCoord;
#endif
#ifdef POINT_SPRITE
    float cameraDistance = distance(g_CameraPosition, transform.toWorld(input.inPosition));
    float size = input.inSize * SIZE_MULTIPLIER * m_Quadratic / cameraDistance;
    output.pointSize = max(1, size);
    // Points can't be smaller than a pixel, so they fade.
    output.varyings.color.a *= min(size, 1);
#endif
    return output;
}

float4 getColor(Varyings input, float2 pointCoord) {
    if (input.color.a <= 0.01) {
        discard;
    }
#ifdef USE_TEXTURE
    return m_Texture.Sample(input.getTexCoord(pointCoord)) * input.color;
#else
    return input.color;
#endif
}

[shader("fragment")]
float4 fragmentMain(Varyings input, float2 pointCoord : SV_PointCoord
#ifdef FOG_GRID
        , float4 pixel : SV_Position
#endif
        ) : SV_Target {
    float4 color = getColor(input, pointCoord);
#ifdef FOG_GRID
    // Particles are soft and overlap a lot, so the faster way is good enough.
    color = applyFogGrid(color, pixel.xyz, true, false);
#endif
    return color;
}

/**
 * Fades particles out where they are close to the scene behind them.
 */
[shader("fragment")]
float4 softMain(Varyings input, float2 pointCoord : SV_PointCoord) : SV_Target {
    float4 color = getColor(input, pointCoord);

    float2 texCoord = input.clipPosition.xy / input.clipPosition.w * 0.5 + 0.5;
#ifdef RESOLVE_DEPTH_MS
    int width;
    int height;
    int sampleCount;
    m_DepthTexture.GetDimensions(width, height, sampleCount);
    float depth = m_DepthTexture.Load(int2(texCoord * float2(width, height)), 0).r;
#else
    float depth = m_DepthTexture.Sample(texCoord).r;
#endif
    float behind = (depth * 2 - 1) * input.clipPosition.w - input.clipPosition.z;
    if (behind <= 0) {
        discard;
    }
    color.a *= saturate(behind * m_Softness);
    return color;
}

[shader("fragment")]
float4 glowMain(Varyings input, float2 pointCoord : SV_PointCoord) : SV_Target {
    if (input.color.a <= 0.01) {
        discard;
    }
#if defined(HAS_GLOWMAP) || defined(HAS_GLOWCOLOR)
    float4 glow = input.color;
#ifdef HAS_GLOWMAP
    glow *= m_GlowMap.Sample(input.getTexCoord(pointCoord));
#endif
#ifdef HAS_GLOWCOLOR
    glow *= m_GlowColor;
#endif
    return glow;
#else
    return 0;
#endif
}
