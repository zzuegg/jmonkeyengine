/**
 * The layers of terrain materials: how strong each one is, and where it reads
 * its textures.
 *
 * Defines: ALPHAMAP, ALPHAMAP_1, ALPHAMAP_2, STREAMING_WEIGHTS, and those of HideTiling.slang.
 */
module TerrainLayers;

import Common.ShaderLib.HideTiling;
import Common.ShaderLib.TextureCoord;
import Common.ShaderLib.TriPlanar;
#ifdef STREAMING_WEIGHTS
import Common.MatDefs.Terrain.StreamingTerrain;
#endif

// Each channel holds the strength of a layer.
Sampler2D m_AlphaMap;
Sampler2D m_AlphaMap_1;
Sampler2D m_AlphaMap_2;

/**
 * Where a layer reads its textures.
 */
public struct LayerCoord {
    TextureCoord fromAbove;
    TriPlanarCoord fromSides;
    bool isTriPlanar;
    float visibility;

    /**
     * @param fromAbove the coordinates of the terrain
     * @param fromSides the coordinates to use if isTriPlanar is true
     * @param scale how often textures repeat
     * @param visibility see {@link sampleGround}
     */
    public __init(TextureCoord fromAbove, TriPlanarCoord fromSides, bool isTriPlanar, float scale,
            float visibility) {
        this.fromAbove = fromAbove.scale(scale);
        this.fromSides = fromSides.scale(scale);
        this.isTriPlanar = isTriPlanar;
        this.visibility = visibility;
    }

    public float4 sample(Sampler2D map) {
        if (isTriPlanar) {
            return fromSides.sample(map, visibility);
        }
        return sampleGround(map, fromAbove, visibility);
    }

    public float4 sample(Sampler2DArray maps, int index) {
        if (isTriPlanar) {
            return fromSides.sample(maps, index, visibility);
        }
        return sampleGround(maps, index, fromAbove, visibility);
    }
}

float4 readWeights(Sampler2D map, TextureCoord texCoord) {
#ifdef STREAMING_WEIGHTS
    return readTerrainWeights(map, texCoord.uv);
#else
    return texCoord.sample(map);
#endif
}

/**
 * How strong each layer is. Without alpha maps, there is only the first one.
 */
public struct LayerWeights {
    float4 weights[3];

    /**
     * @param texCoord the coordinates of the alpha maps
     */
    public __init(TextureCoord texCoord) {
        weights[0] = float4(1, 0, 0, 0);
        weights[1] = 0;
        weights[2] = 0;
#ifdef ALPHAMAP
        weights[0] = saturate(readWeights(m_AlphaMap, texCoord));
#endif
#ifdef ALPHAMAP_1
        weights[1] = saturate(readWeights(m_AlphaMap_1, texCoord));
#endif
#ifdef ALPHAMAP_2
        weights[2] = saturate(readWeights(m_AlphaMap_2, texCoord));
#endif
    }

    public float get(constexpr int layer) {
        return weights[layer / 4][layer % 4];
    }
}
