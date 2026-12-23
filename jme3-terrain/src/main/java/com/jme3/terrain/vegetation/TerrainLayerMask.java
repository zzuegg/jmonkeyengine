/*
 * Copyright (c) 2009-2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.terrain.vegetation;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.terrain.streaming.TerrainWeightSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.UnaryOperator;

/**
 * Lets plants grow where a texture layer of a {@link StreamingTerrain} is strong, such as grass
 * where the ground is painted green. Unlike an {@link ImageMask}, it loads only what is needed,
 * from the terrain's {@link TerrainWeightSource}.
 */
public class TerrainLayerMask implements VegetationMask, Savable {

    /** In bytes */
    private static final int MAX_CACHE_SIZE = 32 << 20;

    private StreamingTerrain terrain;
    private int layer;
    private volatile Reader reader;

    /**
     * For serialization only. Do not use.
     */
    protected TerrainLayerMask() {
    }

    /**
     * Creates a mask.
     *
     * @param terrain the terrain, with a weight source (alias created). It must not get
     *     another weight source once the mask is in use.
     * @param layer the index of the layer: 0 to 3 for the channels of the first alpha map, 4 to
     *     7 for those of the second one, and so on
     */
    public TerrainLayerMask(StreamingTerrain terrain, int layer) {
        TerrainWeightSource source = terrain.getWeightSource();
        if (source == null) {
            throw new IllegalArgumentException("The terrain has no weight source.");
        }
        if (layer < 0 || layer >= 4 * source.getNumMaps()) {
            throw new IllegalArgumentException("There is no layer " + layer + ".");
        }
        this.terrain = terrain;
        this.layer = layer;
    }

    /**
     * Reads the place of the terrain. Other threads must not do this, since it can change the
     * scene graph.
     */
    void prepare() {
        reader = new Reader(terrain, layer);
    }

    /**
     * Returns a mask for the same layer of another terrain, or this one if it stays the same.
     */
    TerrainLayerMask replaceTerrain(UnaryOperator<StreamingTerrain> replacement) {
        StreamingTerrain other = replacement.apply(terrain);
        return other == terrain ? this : new TerrainLayerMask(other, layer);
    }

    /**
     * {@inheritDoc}
     *
     * @throws UncheckedIOException if a tile of the terrain can't be read
     */
    @Override
    public float getDensity(float x, float z) {
        Reader current = reader;
        if (current == null) {
            // used without a Vegetation node
            current = new Reader(terrain, layer);
            reader = current;
        }
        try {
            return current.read(x, z);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(terrain, "terrain", null);
        capsule.write(layer, "layer", 0);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        terrain = (StreamingTerrain) capsule.readSavable("terrain", null);
        layer = capsule.readInt("layer", 0);
    }

    private static class Reader {

        private final Vector3f translation;
        private final Vector3f scale;
        private final int samplesPerCell;
        private final int tileSamples;
        private final int halfSize;
        /** For each sample of a tile, the strength of the layer */
        private final TerrainTileCache<byte[]> cache;

        Reader(StreamingTerrain terrain, int layer) {
            TerrainWeightSource source = terrain.getWeightSource();
            translation = terrain.getWorldTranslation().clone();
            scale = terrain.getWorldScale().clone();
            samplesPerCell = source.getSamplesPerCell();
            tileSamples = source.getTileSize() * samplesPerCell;
            halfSize = terrain.getTileSource().getWorldSize() / 2 * samplesPerCell;
            int tileLength = (tileSamples + 3) * (tileSamples + 3);
            // One row of plants can cover many small tiles, which the next row needs again.
            int maxTiles = Math.max(16, Math.min(MAX_CACHE_SIZE / tileLength, 4096));
            cache = new TerrainTileCache<>(maxTiles, (x, z) -> {
                byte[] weights = terrain.loadWeights(0, x, z);
                byte[] result = new byte[tileLength];
                int offset = layer / 4 * 4 * tileLength + layer % 4;
                for (int i = 0; i < tileLength; i++) {
                    result[i] = weights[offset + 4 * i];
                }
                return result;
            });
        }

        float read(float worldX, float worldZ) throws IOException {
            double x = ((double) worldX - translation.x) / scale.x * samplesPerCell;
            double z = ((double) worldZ - translation.z) / scale.z * samplesPerCell;
            if (halfSize > 0 && !(Math.abs(x) <= halfSize && Math.abs(z) <= halfSize)) {
                return 0f;
            }
            int column = (int) Math.floor(x);
            int row = (int) Math.floor(z);
            if (halfSize > 0) {
                // The far edge of a bounded terrain belongs to its last cell.
                column = Math.min(column, halfSize - 1);
                row = Math.min(row, halfSize - 1);
            }
            int tileX = Math.floorDiv(column, tileSamples);
            int tileZ = Math.floorDiv(row, tileSamples);
            byte[] weights = cache.get(tileX, tileZ);

            int stride = tileSamples + 3;
            int first = (row - tileZ * tileSamples + 1) * stride + column - tileX * tileSamples + 1;
            int below = first + stride;
            float fx = (float) (x - column);
            float value0 = FastMath.interpolateLinear(
                    fx, weights[first] & 0xFF, weights[first + 1] & 0xFF);
            float value1 = FastMath.interpolateLinear(
                    fx, weights[below] & 0xFF, weights[below + 1] & 0xFF);
            return FastMath.interpolateLinear((float) (z - row), value0, value1) / 255f;
        }
    }
}
