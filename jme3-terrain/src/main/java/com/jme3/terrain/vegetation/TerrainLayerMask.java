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
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.terrain.Terrain;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.terrain.streaming.TerrainWeightSource;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ImageRaster;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Lets plants grow where a texture layer of a {@link StreamingTerrain} is strong, such as grass
 * where the ground is painted green. Unlike an {@link ImageMask}, it loads only what is needed,
 * from the terrain's {@link TerrainWeightSource}.
 *
 * <p>For a {@link TerrainQuad}, it reads the alpha maps of the material, and always the newest
 * ones. After painting them, call {@link Vegetation#refresh(float, float, float, float)}.
 */
public class TerrainLayerMask implements VegetationMask, Savable {

    private static final Logger logger = Logger.getLogger(TerrainLayerMask.class.getName());
    /** In bytes */
    private static final int MAX_CACHE_SIZE = 32 << 20;

    private Terrain terrain;
    private int layer;
    private volatile VegetationMask reader;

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
     * Creates a mask that reads the alpha maps of a material, such as PBRTerrain, TerrainLighting
     * or Terrain. Layers that the material doesn't have are empty.
     *
     * @param terrain the terrain (alias created)
     * @param layer the index of the layer: 0 to 3 for the channels of the first alpha map, 4 to
     *     7 for those of the second one, and so on
     */
    public TerrainLayerMask(TerrainQuad terrain, int layer) {
        if (layer < 0) {
            throw new IllegalArgumentException("There is no layer " + layer + ".");
        }
        this.terrain = terrain;
        this.layer = layer;
    }

    /**
     * Returns the terrain whose layer it reads.
     *
     * @return the terrain
     */
    public Terrain getTerrain() {
        return terrain;
    }

    /**
     * Returns the layer.
     *
     * @return the index of the layer
     */
    public int getLayer() {
        return layer;
    }

    private static VegetationMask createReader(Terrain terrain, int layer) {
        return terrain instanceof StreamingTerrain ? new Reader((StreamingTerrain) terrain, layer)
                : new QuadReader((TerrainQuad) terrain, layer);
    }

    /**
     * Reads the place of the terrain. Other threads must not do this, since it can change the
     * scene graph.
     */
    void prepare() {
        reader = createReader(terrain, layer);
    }

    /**
     * Returns a mask for the same layer of another terrain, or this one if it stays the same.
     */
    TerrainLayerMask replaceTerrain(UnaryOperator<Terrain> replacement) {
        Terrain other = replacement.apply(terrain);
        if (other == terrain) {
            return this;
        }
        TerrainLayerMask result = new TerrainLayerMask();
        result.terrain = other;
        result.layer = layer;
        return result;
    }

    /**
     * {@inheritDoc}
     *
     * @throws UncheckedIOException if a tile of the terrain can't be read
     */
    @Override
    public float getDensity(float x, float z) {
        VegetationMask current = reader;
        if (current == null) {
            // used without a Vegetation node
            current = createReader(terrain, layer);
            reader = current;
        }
        return current.getDensity(x, z);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write((Savable) terrain, "terrain", null);
        capsule.write(layer, "layer", 0);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        terrain = (Terrain) capsule.readSavable("terrain", null);
        layer = capsule.readInt("layer", 0);
    }

    /**
     * Reads the alpha map of a material. Its first row is at the largest Z.
     */
    private static class QuadReader implements VegetationMask {

        private final Vector3f translation;
        private final float sizeX;
        private final float sizeZ;
        /** The alpha map, or null if the layer is the same everywhere */
        private Image image;
        /** The pixels, if they have one byte for each channel */
        private ByteBuffer bytes;
        /** Reads all other formats */
        private ImageRaster raster;
        private final int channel;
        private float everywhere;

        QuadReader(TerrainQuad terrain, int layer) {
            translation = terrain.getWorldTranslation().clone();
            int cells = terrain.getTotalSize() - 1;
            sizeX = cells * terrain.getWorldScale().x;
            sizeZ = cells * terrain.getWorldScale().z;
            channel = layer % 4;

            Material material = terrain.getMaterial();
            Object map = null;
            boolean exists = false;
            if (material != null) {
                String suffix = layer < 4 ? "" : "_" + layer / 4;
                map = material.getParamValue("AlphaMap" + suffix);
                if (map == null && layer < 4) {
                    map = material.getParamValue("Alpha");
                }
                exists = hasPicture(material, layer);
            }
            // Without a map, a material shows only its first layer.
            everywhere = exists && map == null && layer == 0 ? 1f : 0f;
            if (exists && map instanceof Texture && ((Texture) map).getImage() != null) {
                image = ((Texture) map).getImage();
                try {
                    if (image.getData().isEmpty() || image.getData(0) == null) {
                        throw new UnsupportedOperationException("It is only on the graphics card.");
                    }
                    if (image.getFormat() == Image.Format.RGBA8) {
                        bytes = image.getData(0);
                    } else {
                        raster = ImageRaster.create(image, 0, 0, false);
                    }
                } catch (UnsupportedOperationException exception) {
                    logger.log(Level.WARNING, "Plants can't read the alpha map of "
                            + terrain.getName() + ", so they grow everywhere.", exception);
                    image = null;
                    everywhere = 1f;
                }
            }
        }

        /**
         * Returns whether the material shows a layer. The definitions name their textures
         * differently.
         */
        private static boolean hasPicture(Material material, int layer) {
            String[] names = {"AlbedoMap_" + layer,
                layer == 0 ? "DiffuseMap" : "DiffuseMap_" + layer, "Tex" + (layer + 1)};
            for (String name : names) {
                if (material.getMaterialDef().getMaterialParam(name) != null) {
                    return material.getParamValue(name) != null;
                }
            }
            return true;
        }

        @Override
        public float getDensity(float worldX, float worldZ) {
            float u = (worldX - translation.x) / sizeX + 0.5f;
            float v = 0.5f - (worldZ - translation.z) / sizeZ;
            if (!(u >= 0f && u <= 1f && v >= 0f && v <= 1f)) {
                return 0f;
            }
            if (image == null) {
                return everywhere;
            }
            float imageX = u * image.getWidth() - 0.5f;
            float imageY = v * image.getHeight() - 0.5f;
            int column = (int) Math.floor(imageX);
            int row = (int) Math.floor(imageY);
            float bottom = FastMath.interpolateLinear(imageX - column,
                    getValue(column, row), getValue(column + 1, row));
            float top = FastMath.interpolateLinear(imageX - column,
                    getValue(column, row + 1), getValue(column + 1, row + 1));
            return FastMath.interpolateLinear(imageY - row, bottom, top);
        }

        private float getValue(int column, int row) {
            int x = Math.max(0, Math.min(column, image.getWidth() - 1));
            int y = Math.max(0, Math.min(row, image.getHeight() - 1));
            if (bytes != null) {
                return (bytes.get(4 * (y * image.getWidth() + x) + channel) & 0xFF) / 255f;
            }
            // A raster keeps the pixel that it reads, so only one thread may use it.
            synchronized (raster) {
                ColorRGBA color = raster.getPixel(x, y);
                return channel == 0 ? color.r : channel == 1 ? color.g : channel == 2 ? color.b
                        : color.a;
            }
        }
    }

    private static class Reader implements VegetationMask {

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

        @Override
        public float getDensity(float worldX, float worldZ) {
            try {
                return read(worldX, worldZ);
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }

        private float read(float worldX, float worldZ) throws IOException {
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
