/**
 * Texture lookups that hide how often a texture repeats, with HIDE_TILING.
 *
 * The ground is covered with triangles, and each of their corners shows the
 * texture with an offset of its own. The three are blended, mostly near the
 * edges, so that contrast is kept. Normal maps need no special treatment,
 * because the texture is never rotated. The pattern repeats only after 128
 * textures, so texture coordinates must continue where one mesh meets the next.
 *
 * Based on "Practical Real-Time Hex-Tiling" by Morten S. Mikkelsen, JCGT 2022.
 */
module HideTiling;

import Common.ShaderLib.TextureCoord;

#ifdef HIDE_TILING
// Triangles per repetition of the texture. This and the angles of the triangles
// are chosen so that nothing changes when texture coordinates are shifted by
// 128, which endless terrain relies on.
static const float DENSITY = 2;
static const float PERIOD = 128;

// Below this visibility, nothing is read.
static const float MIN_VISIBILITY = 0.001;

/**
 * Returns the same on every GPU, since the numbers are small.
 */
float2 hashCorner(float2 corner) {
    float2 p = corner - PERIOD * floor(corner / PERIOD);
    float3 p3 = frac(p.xyx * float3(0.1031, 0.1030, 0.0973));
    p3 += dot(p3, p3.yzx + 33.33);
    return frac((p3.xx + p3.yz) * p3.zy);
}

struct Tiling {
    float3 weights;
    float2 offsets[3];

    __init(float2 texCoord) {
        float2 grid = texCoord * DENSITY;
        grid.x -= 0.5 * grid.y;
        float2 cell = floor(grid);
        float2 inCell = grid - cell;

        // Both triangles of a cell share the corners (1, 0) and (0, 1).
        bool isUpper = inCell.x + inCell.y >= 1;
        weights = isUpper
                ? float3(inCell.x + inCell.y - 1, 1 - inCell.y, 1 - inCell.x)
                : float3(1 - inCell.x - inCell.y, inCell.x, inCell.y);

        // Keep the blended area small, and drop what can't be seen without a
        // visible edge.
        weights *= weights;
        weights *= weights * weights;
        weights /= weights.x + weights.y + weights.z;
        weights = max(weights - 0.01, 0);
        weights /= weights.x + weights.y + weights.z;

        offsets[0] = hashCorner(cell + (isUpper ? 1 : 0));
        offsets[1] = hashCorner(cell + float2(1, 0));
        offsets[2] = hashCorner(cell + float2(0, 1));
    }
}
#endif

/**
 * Reads a texture that covers the ground.
 *
 * @param visibility how much of the result can be seen, 0 to 1. It is 0 if that
 *     is next to nothing.
 */
public float4 sampleGround(Sampler2D map, TextureCoord texCoord, float visibility) {
#ifdef HIDE_TILING
    // The offsets jump between triangles, so the GPU can't choose the mipmap
    // by itself.
    float2 dx = texCoord.getDx();
    float2 dy = texCoord.getDy();
    float4 result = 0;
    if (visibility >= MIN_VISIBILITY) {
        Tiling tiling = Tiling(texCoord.uv);
        for (int i = 0; i < 3; i++) {
            if (tiling.weights[i] > 0) {
                result += tiling.weights[i]
                        * map.SampleGrad(texCoord.uv + tiling.offsets[i], dx, dy);
            }
        }
    }
    return result;
#else
    return texCoord.sample(map);
#endif
}

/**
 * Reads one layer of an array of textures that cover the ground.
 */
public float4 sampleGround(Sampler2DArray maps, int layer, TextureCoord texCoord,
        float visibility) {
#ifdef HIDE_TILING
    float2 dx = texCoord.getDx();
    float2 dy = texCoord.getDy();
    float4 result = 0;
    if (visibility >= MIN_VISIBILITY) {
        Tiling tiling = Tiling(texCoord.uv);
        for (int i = 0; i < 3; i++) {
            if (tiling.weights[i] > 0) {
                result += tiling.weights[i] * maps.SampleGrad(
                        float3(texCoord.uv + tiling.offsets[i], layer), dx, dy);
            }
        }
    }
    return result;
#else
    return texCoord.sample(maps, layer);
#endif
}
