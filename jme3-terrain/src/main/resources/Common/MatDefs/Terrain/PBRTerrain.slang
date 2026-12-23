import Common.ShaderLib.World;
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.Lights;
import Common.ShaderLib.PbrLighting;
import Common.ShaderLib.TextureCoord;
import Common.ShaderLib.Fog;
import Common.ShaderLib.GBuffer;
import Common.MatDefs.Light.PbrGBuffer;
import Common.MatDefs.Terrain.PbrTerrainMaterial;

uniform float4 m_FogColor;
uniform float2 m_LinearFog;
uniform float m_ExpFog;
uniform float m_ExpSqFog;
uniform int m_DebugValuesMode;
#ifdef EXCLUDED_DECAL_LAYERS
uniform int m_ExcludedDecalLayers;
#endif

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
    float2 inTexCoord;
#ifdef USE_VERTEX_COLORS_AS_SUN_EXPOSURE
    float4 inColor;
#endif
};

struct Varyings {
    float3 position;
    float3 normal;
    float2 texCoord;
    float3 localPosition;
#ifdef USE_VERTEX_COLORS_AS_SUN_EXPOSURE
    float sunExposure;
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
    transform.deform(position, normal);

    VertexOutput output;
    output.position = transform.toClip(position);
    output.varyings.position = transform.toWorld(position);
    output.varyings.normal = transform.normalToWorld(normal);
    output.varyings.texCoord = transform.getTexCoord(position, input.inTexCoord);
    output.varyings.localPosition = transform.toObject(position);
#if defined(HIDE_TILING) && !defined(STREAMING_TERRAIN)
    // The patches of a TerrainQuad each begin at 0, but the pattern must
    // continue across them.
    output.varyings.localPosition.xz += transform.toWorld(0).xz
            / length(mul(g_WorldMatrix, float4(1, 0, 0, 0)).xyz);
#endif
#ifdef USE_VERTEX_COLORS_AS_SUN_EXPOSURE
    output.varyings.sunExposure = input.inColor.r;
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
    point.texCoord = TextureCoord(input.texCoord);
    point.localPosition = input.localPosition;
#ifdef USE_VERTEX_COLORS_AS_SUN_EXPOSURE
    point.sunExposure = input.sunExposure;
#endif
    return point;
}

[shader("fragment")]
float4 fragmentMain(Varyings input) : SV_Target {
    PbrSurface surface;
    float alpha;
    if (!evaluateSurface(getSurfaceInput(input), surface, alpha)) {
        discard;
    }
    float4 color = float4(shade(surface), alpha);
#ifdef USE_FOG
    float fogDistance = distance(g_CameraPosition, input.position);
    // Other passes fade to black, as the first one draws the fog.
    float4 fogColor = g_IsFirstLightPass ? m_FogColor : float4(0, 0, 0, m_FogColor.a);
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
#ifdef DEBUG_VALUES_MODE
    color = float4(debugColor(surface, alpha, color.rgb),
            m_DebugValuesMode >= 0 ? 1.0 : color.a);
#endif
    return color;
}

// Fills the G-buffer for deferred lighting.
[shader("fragment")]
GBufferOutput gBufferMain(Varyings input, float4 pixel : SV_Position) {
    PbrSurface surface;
    float alpha;
    if (!evaluateSurface(getSurfaceInput(input), surface, alpha)) {
        discard;
    }
    GBufferSurface result = toGBuffer(surface);
#ifdef EXCLUDED_DECAL_LAYERS
    result.excludedDecalLayers = m_ExcludedDecalLayers;
#endif
    return packGBuffer(result, pixel.xy);
}

// Draws which layers of decals the terrain does not receive, see DecalLayers.
[shader("fragment")]
float4 decalMaskMain(Varyings input) : SV_Target {
    if (isHole(TextureCoord(input.texCoord))) {
        discard;
    }
#ifdef EXCLUDED_DECAL_LAYERS
    return m_ExcludedDecalLayers / 255.0;
#else
    return 0;
#endif
}
