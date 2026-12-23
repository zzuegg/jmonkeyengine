/**
 * Terrain without light, whose texture depends on its height. Steep ground has
 * a texture of its own.
 */
import Common.ShaderLib.World;
import Common.ShaderLib.VertexTransform;
import Common.ShaderLib.HideTiling;
import Common.ShaderLib.TextureCoord;
import Common.ShaderLib.TriPlanar;

// A region fades in from the height x to y, and out above. z is how often its
// texture repeats.
#for i=1..5 ($0)
uniform float3 m_region$i;
Sampler2D m_region$iColorMap;
#endfor
Sampler2D m_slopeColorMap;
uniform float m_slopeTileFactor;
uniform float m_terrainSize;

struct VertexInput {
    float3 inPosition;
    float3 inNormal;
};

struct Varyings {
    float3 position;
    float3 normal;
};

struct VertexOutput {
    float4 position : SV_Position;
    Varyings varyings;
};

[shader("vertex")]
VertexOutput vertexMain(VertexInput input, VertexTransform transform) {
    VertexOutput output;
    float3 position = input.inPosition;
    float3 normal = input.inNormal;
    transform.deform(position, normal);
    output.position = transform.toClip(position);
    output.varyings.normal = normal;
    // Relative to the terrain, but with its size in the world.
    output.varyings.position = mul((float3x3) g_WorldMatrix, transform.toObject(position));
#if defined(HIDE_TILING) && !defined(STREAMING_TERRAIN)
    // The patches of a TerrainQuad each begin at 0, but the pattern must
    // continue across them.
    output.varyings.position.xz += transform.toWorld(0).xz;
#endif
    return output;
}

/**
 * Returns the color of a region, times how strong it is at a height.
 */
float4 sampleRegion(Sampler2D map, float3 region, float height, float2 texCoord,
        float visibility) {
    float range = region.y - region.x;
    float weight = max((range - abs(height - region.y)) / range, 0);
    return weight * sampleGround(map, TextureCoord(texCoord * region.z), weight * visibility);
}

[shader("fragment")]
float4 fragmentMain(Varyings input) : SV_Target {
    float3 position = input.position / m_terrainSize;
    float3 weights = TriPlanarCoord(position, input.normal).weights;

    float4 ground = float4(0, 0, 0, 1);
#for i=1..5 ($0)
    ground += sampleRegion(m_region$iColorMap, m_region$i, input.position.y, position.xz,
            weights.y);
#endfor
    float4 slopeX = sampleGround(m_slopeColorMap,
            TextureCoord(position.yz * m_slopeTileFactor), weights.x);
    float4 slopeZ = sampleGround(m_slopeColorMap,
            TextureCoord(position.xy * m_slopeTileFactor), weights.z);
    return weights.y * ground + weights.x * slopeX + weights.z * slopeZ;
}
