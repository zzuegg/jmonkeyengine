/**
 * The vertices of com.jme3.terrain.streaming.StreamingTerrain. Its mesh is a
 * flat grid, and its heights come from a texture that contains the tiles around
 * the camera.
 *
 * VertexTransform calls this if STREAMING_TERRAIN is defined. Keep it in sync
 * with StreamingTerrain.glsllib.
 */
module StreamingTerrain;

/** Heights with full precision, one tile next to the other. */
Sampler2D m_TerrainHeights;
/**
 * The position of the patch (xy), the distance between its vertices (z), and
 * the cells along its edge (w).
 */
uniform float4 m_TerrainPatch;
/**
 * The texel of the first vertex at this level of detail (xy) and at the next
 * coarser one (zw).
 */
uniform float4 m_TerrainAtlas;
/**
 * The distance at which the morph to the next coarser level begins (x), and
 * 1 / its length (y).
 */
uniform float4 m_TerrainMorph;
/**
 * The position of the camera (xy), its altitude above the highest mountain (z),
 * and the distance at which an endless terrain ends, or 0 (w).
 */
uniform float4 m_TerrainCenter;
/** The scale (x) and offset (yz) of texture coordinates. */
uniform float4 m_TerrainTexCoord;
#ifdef STREAMING_WEIGHTS
/**
 * The texel of the first vertex of the patch in the alpha maps, at this level
 * of detail (xy) and at the next coarser one (zw).
 */
uniform float4 m_TerrainWeightAtlas;
/** 1 / the size of the alpha maps (xy), and their texels per cell (z). */
uniform float4 m_TerrainWeightSize;
#endif
/** What to add to vertex positions to get positions relative to the terrain. */
uniform float4 m_TerrainOrigin;

float getHeight(int2 texel) {
    return m_TerrainHeights.Load(int3(texel, 0)).r;
}

float2 getSlope(int2 texel, float cellWidth) {
    return float2(getHeight(texel + int2(1, 0)) - getHeight(texel - int2(1, 0)),
            getHeight(texel + int2(0, 1)) - getHeight(texel - int2(0, 1))) / (2 * cellWidth);
}

float getDistance(float2 position) {
    return length(float3(position - m_TerrainCenter.xy, m_TerrainCenter.z));
}

/**
 * Returns how far a vertex has turned into a vertex of the next coarser level.
 * Patches on both sides of an edge must agree on this, so it depends only on
 * the position.
 */
float getMorph(float2 position) {
    return saturate((getDistance(position) - m_TerrainMorph.x) * m_TerrainMorph.y);
}

/**
 * Returns how much is left of the shape of the ground near the end of an
 * endless terrain.
 */
float getRim(float2 position) {
    if (m_TerrainCenter.w == 0) {
        return 1;
    }
    return 1 - smoothstep(0.85, 1, getDistance(position) / m_TerrainCenter.w);
}

/**
 * The two texels of the next coarser level whose average is the height of its
 * surface at a vertex. They are the same for a vertex that also exists there.
 */
struct CoarseTexels {
    int2 a;
    int2 b;

    __init(int2 vertex) {
        a = int2(m_TerrainAtlas.zw) + (vertex >> 1);
        b = a + (vertex & 1);
    }
}

/**
 * @param gridVertex the x and z coordinates of the mesh
 */
public float3 getTerrainPosition(float2 gridVertex) {
    int2 vertex = int2(gridVertex);
    float2 position = m_TerrainPatch.xy + gridVertex * m_TerrainPatch.z;
    float height = getHeight(int2(m_TerrainAtlas.xy) + vertex);

    float morph = getMorph(position);
    if (morph > 0) {
        CoarseTexels texels = CoarseTexels(vertex);
        float heightA = getHeight(texels.a);
        int size = int(m_TerrainPatch.w);
        if (morph == 1 && (any(vertex == 0) || any(vertex == size))) {
            // The neighbor may be coarser and lack this vertex, so merge it with
            // one that exists. Otherwise pixels could shine through where
            // rounding differs.
            position -= float2(vertex & 1) * m_TerrainPatch.z;
            height = heightA;
        } else {
            float coarseHeight = 0.5 * (heightA + getHeight(texels.b));
            // Not lerp(), which may be inexact at 1.
            height = height * (1 - morph) + coarseHeight * morph;
        }
    }

    // An endless terrain levels off and ends on a circle. Otherwise, whole
    // patches would appear at once when the camera moves.
    float rim = getRim(position);
    if (rim < 1) {
        height *= rim;
        float2 fromCenter = position - m_TerrainCenter.xy;
        float radius = sqrt(max(m_TerrainCenter.w * m_TerrainCenter.w
                - m_TerrainCenter.z * m_TerrainCenter.z, 0));
        position = m_TerrainCenter.xy + fromCenter * min(1, radius / max(length(fromCenter), 1));
    }
    return float3(position.x, height, position.y);
}

public float3 getTerrainNormal(float2 gridVertex) {
    int2 vertex = int2(gridVertex);
    float2 slope = getSlope(int2(m_TerrainAtlas.xy) + vertex, m_TerrainPatch.z);

    float2 position = m_TerrainPatch.xy + gridVertex * m_TerrainPatch.z;
    float morph = getMorph(position);
    if (morph > 0) {
        CoarseTexels texels = CoarseTexels(vertex);
        float cellWidth = 2 * m_TerrainPatch.z;
        float2 coarseSlope = 0.5 * (getSlope(texels.a, cellWidth)
                + getSlope(texels.b, cellWidth));
        slope = lerp(slope, coarseSlope, morph);
    }
    slope *= getRim(position);
    return normalize(float3(-slope.x, 1, -slope.y));
}

/**
 * Returns the texture coordinates at a result of {@link getTerrainPosition}.
 * The V axis is flipped, as for other terrain.
 */
public float2 getTerrainTexCoord(float3 position) {
    return m_TerrainTexCoord.yz + float2(position.x, -position.z) * m_TerrainTexCoord.x;
}

/**
 * Converts a vertex position to one relative to the terrain, for textures that
 * are projected.
 */
public float3 getTerrainLocalPosition(float3 position) {
    return position + m_TerrainOrigin.xyz;
}

#ifdef STREAMING_WEIGHTS
/**
 * Reads an alpha map that is streamed in tiles like the heights. Keep it in
 * sync with TerrainWeights.glsllib.
 *
 * @param texCoord the texture coordinates of the terrain, without any scale
 */
public float4 readTerrainWeights(Sampler2D map, float2 texCoord) {
    float2 position = float2(texCoord.x - m_TerrainTexCoord.y, m_TerrainTexCoord.z - texCoord.y)
            / m_TerrainTexCoord.x;
    // Rounding must not reach into the next tile.
    float2 cell = clamp((position - m_TerrainPatch.xy) / m_TerrainPatch.z, 0, m_TerrainPatch.w)
            * m_TerrainWeightSize.z;
    float4 fine = map.SampleLevel(
            (m_TerrainWeightAtlas.xy + cell + 0.5) * m_TerrainWeightSize.xy, 0);
    float4 coarse = map.SampleLevel(
            (m_TerrainWeightAtlas.zw + 0.5 * cell + 0.5) * m_TerrainWeightSize.xy, 0);
    return lerp(fine, coarse, getMorph(position));
}
#endif
