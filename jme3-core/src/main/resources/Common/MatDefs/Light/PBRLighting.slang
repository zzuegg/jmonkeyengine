import Common.ShaderLib.World;
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.Lights;
import Common.ShaderLib.PbrLighting;
import Common.ShaderLib.TextureCoord;
import Common.ShaderLib.Fog;
import Common.ShaderLib.FogGrid;
import Common.ShaderLib.GBuffer;
import Common.MatDefs.Light.PbrMaterial;
import Common.MatDefs.Light.PbrGBuffer;

// PbrMaterial.slang and PBRLighting.slang have the same condition.
#if defined(TWO_SIDED) || defined(TRANSMISSION) || defined(DIFFUSE_TRANSMISSION)
#define HAS_TWO_SIDES
#endif

uniform float4 m_BaseColor;
uniform float4 m_FogColor;
uniform float2 m_LinearFog;
uniform float m_ExpFog;
uniform float m_ExpSqFog;
uniform int m_DebugValuesMode;
uniform int m_ExcludedDecalLayers;

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
    float4 inTangent;
    float2 inTexCoord;
#if defined(SEPARATE_TEXCOORD) || defined(TEXTURE_TRANSFORMS)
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
#if defined(SEPARATE_TEXCOORD) || defined(TEXTURE_TRANSFORMS)
    float2 texCoord2;
#endif
    float4 color;
#ifdef USE_VERTEX_COLORS_AS_SUN_INTENSITY
    float sunIntensity;
#endif
#ifdef TRANSMISSION
    float scale;
#endif
#ifdef HAS_TWO_SIDES
    // 1 if a negative scale turns the order of the vertices around
    nointerpolation int isMirrored;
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
    output.varyings.tangent = float4(transform.tangentToWorld(tangent), input.inTangent.w);
    output.varyings.texCoord = input.inTexCoord;
#if defined(SEPARATE_TEXCOORD) || defined(TEXTURE_TRANSFORMS)
    output.varyings.texCoord2 = input.inTexCoord2;
#endif
    output.varyings.color = m_BaseColor;
#ifdef VERTEX_COLOR
    output.varyings.color *= input.inColor;
#endif
#ifdef USE_VERTEX_COLORS_AS_SUN_INTENSITY
    output.varyings.sunIntensity = input.inColor.r;
#endif
#ifdef HAS_TWO_SIDES
    output.varyings.isMirrored = transform.isMirrored() ? 1 : 0;
#endif
#ifdef TRANSMISSION
    float3 origin = transform.toWorld(float3(0.0));
    float3 axisX = transform.toWorld(float3(1.0, 0.0, 0.0)) - origin;
    float3 axisY = transform.toWorld(float3(0.0, 1.0, 0.0)) - origin;
    float3 axisZ = transform.toWorld(float3(0.0, 0.0, 1.0)) - origin;
    output.varyings.scale = length(axisX + axisY + axisZ) / sqrt(3.0);
#endif
    return output;
}

float3 debugColor(PbrSurface surface, float alpha, float3 color) {
    switch (m_DebugValuesMode) {
        case 0: return surface.albedo;
        case 1: return surface.normal;
        case 2: return surface.roughness;
        case 3: return surface.metallic;
        case 4: return surface.occlusion;
        case 5: return surface.emission;
        case 6: return surface.sunExposure;
        case 7: return alpha;
        case 8: return surface.geometryNormal;
        default: return color;
    }
}

SurfaceInput getSurfaceInput(Varyings input) {
    SurfaceInput point;
    point.position = input.position;
    point.normal = input.normal;
    point.tangent = input.tangent;
    point.texCoord = TextureCoord(input.texCoord);
#if defined(SEPARATE_TEXCOORD) || defined(TEXTURE_TRANSFORMS)
    point.texCoord2 = TextureCoord(input.texCoord2);
#endif
    point.color = input.color;
#ifdef USE_VERTEX_COLORS_AS_SUN_INTENSITY
    point.sunIntensity = input.sunIntensity;
#endif
#ifdef TRANSMISSION
    point.scale = input.scale;
#endif
    return point;
}

[shader("fragment")]
float4 fragmentMain(Varyings input
#ifdef HAS_TWO_SIDES
        , bool isFrontFace : SV_IsFrontFace
#endif
#ifdef FOG_GRID
        , float4 pixel : SV_Position
#endif
        ) : SV_Target {
    SurfaceInput point = getSurfaceInput(input);
#ifdef HAS_TWO_SIDES
    point.isFrontFace = isFrontFace != (input.isMirrored != 0);
#endif

    PbrSurface surface;
    float alpha;
    if (!evaluateSurface(point, surface, alpha)) {
        discard;
    }
    LightFromBehind behind;
    float4 color = float4(shade(surface, behind), alpha);
#ifdef TRANSMISSION
    // Glass uses the blend mode PremultAlpha, so that its reflections stay
    // bright where it is clear. Blending can't color what is behind. The blend
    // mode of the other passes multiplies with alpha.
    if (g_IsFirstLightPass) {
        color = float4(color.rgb * alpha, alpha * (1.0 - dot(behind.transmittance, 1.0 / 3.0)));
    }
#endif
#ifdef USE_FOG
    float fogDistance = distance(g_CameraPosition, input.position);
    // Other passes fade to black, as the first one draws the fog.
    float4 fogColor = g_IsFirstLightPass ? m_FogColor : float4(0, 0, 0, m_FogColor.a);
#ifdef TRANSMISSION
    // What is behind the glass has its own fog.
    fogColor = float4(fogColor.rgb * color.a, color.a);
#endif
#ifdef FOG_LINEAR
    color = fogLinear(color, fogColor, m_LinearFog.x, m_LinearFog.y, fogDistance);
#endif
#ifdef FOG_EXP
    color = fogExponential(color, fogColor, m_ExpFog, fogDistance);
#endif
#ifdef FOG_EXPSQ
    color = fogExponentialSquared(color, fogColor, m_ExpSqFog, fogDistance);
#endif
#endif
#ifdef TRANSMISSION
    if (behind.isKnown) {
        color = float4(color.rgb + behind.light * alpha, alpha);
    }
#endif
#ifdef FOG_GRID
    color = applyFogGrid(color, pixel.xyz, g_IsFirstLightPass, true);
#endif
#ifdef DEBUG_VALUES_MODE
    color = float4(debugColor(surface, alpha, color.rgb),
            m_DebugValuesMode >= 0 ? 1.0 : color.a);
#endif
    return color;
}

// Fills the G-buffer for deferred lighting.
[shader("fragment")]
GBufferOutput gBufferMain(Varyings input, float4 pixel : SV_Position
#ifdef HAS_TWO_SIDES
        , bool isFrontFace : SV_IsFrontFace
#endif
        ) {
    SurfaceInput point = getSurfaceInput(input);
#ifdef HAS_TWO_SIDES
    point.isFrontFace = isFrontFace != (input.isMirrored != 0);
#endif
    PbrSurface surface;
    float alpha;
    if (!evaluateSurface(point, surface, alpha)) {
        discard;
    }
    GBufferSurface result = toGBuffer(surface);
#ifdef EXCLUDED_DECAL_LAYERS
    result.excludedDecalLayers = m_ExcludedDecalLayers;
#endif
    return packGBuffer(result, pixel.xy);
}
