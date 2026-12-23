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
package com.jme3.terrain.streaming;

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.FastMath;
import java.io.IOException;
import java.util.Arrays;

/**
 * Cuts many height maps that lie next to each other into tiles. They are loaded through the asset
 * manager, and only a few of them are in memory at the same time. So this is the way to turn large
 * worlds from other tools into a folder of tiles:
 * <pre>
 * ImageGrid images = new ImageGrid("HeightMaps/island_x%d_y%d.png", 16, 16);
 * TerrainTileSource source = new ImageGridTileSource(assetManager, images, 128, 0f, 900f);
 * AssetTileSource.save(source, new File("assets/Terrains/Island"), 0.02f);
 * </pre>
 *
 * <p>A {@link StreamingTerrain} can also use it directly, which is meant for trying out images:
 * for the coarse levels of detail, all of them are read once when it starts. Those levels need
 * 0.7 bytes of memory for each pixel.
 *
 * <p>One pixel is one unit wide. The images can have 8 or 16 bits per channel, and their red
 * channel counts. Files that end with .raw or .r16 must hold 16-bit heights in little-endian order.
 * Where an image is missing, and around the images if they don't fill a square with a power of two
 * on each side, the ground has the lowest height. The center of all images is the local origin.
 */
public class ImageGridTileSource implements TerrainTileSource {

    private static final int[] LOWEST = {0};

    private AssetManager assetManager;
    private ImageGrid images;
    private int tileSize;
    private float minHeight;
    private float maxHeight;

    private ImageGridReader reader;
    private SamplePyramid pyramid;
    private int worldSize;
    private int numLevels;

    /**
     * For serialization only. Do not use.
     */
    protected ImageGridTileSource() {
    }

    /**
     * Creates a source for some images.
     *
     * @param assetManager for loading the images
     * @param images the images (alias created). At least one of them must exist.
     * @param tileSize the number of cells along the edge of a tile (a power of two)
     * @param minHeight the height of black pixels, in local units
     * @param maxHeight the height of white pixels, in local units
     */
    public ImageGridTileSource(AssetManager assetManager, ImageGrid images, int tileSize,
            float minHeight, float maxHeight) {
        if (tileSize < 2 || !FastMath.isPowerOfTwo(tileSize)) {
            throw new IllegalArgumentException("The tile size must be a power of two: " + tileSize);
        }
        if (!(maxHeight >= minHeight)) {
            throw new IllegalArgumentException("The highest point must not be below the lowest one.");
        }
        this.assetManager = assetManager;
        this.images = images;
        this.tileSize = tileSize;
        this.minHeight = minHeight;
        this.maxHeight = maxHeight;
        initialize();
    }

    private void initialize() {
        reader = new ImageGridReader(assetManager, images, 1);
        reader.setTileSize(tileSize);
        worldSize = getWorldSize(images, reader.getStep(), tileSize);
        numLevels = Integer.numberOfTrailingZeros(worldSize / tileSize);
        pyramid = new SamplePyramid(worldSize, numLevels, 1, this::readRow);
    }

    private static int getWorldSize(ImageGrid images, int cellsPerImage, int tileSize) {
        long cells = (long) cellsPerImage * Math.max(images.getNumColumns(), images.getNumRows());
        long result = 2L * tileSize;
        while (result < cells) {
            result *= 2;
        }
        if (result > 1 << 20) {
            throw new IllegalArgumentException("The terrain is too large: " + cells + " cells.");
        }
        return (int) result;
    }

    private void readRow(int z, int startX, int count, int[] store) throws IOException {
        int width = images.getNumColumns() * reader.getStep();
        int height = images.getNumRows() * reader.getStep();
        int y = z - (worldSize - height) / 2;
        int x = startX - (worldSize - width) / 2;
        // The last pixel is repeated once, at the end of the last cell.
        int first = ImageGridReader.clamp(x, 0, width + 1);
        int end = ImageGridReader.clamp(x + count, first, width + 1);
        Arrays.fill(store, 0, count, 0);
        if (y >= 0 && y <= height && first < end) {
            int[] pixels = new int[end - first];
            reader.readRow(y, first, pixels.length, LOWEST, pixels);
            System.arraycopy(pixels, 0, store, first - x, pixels.length);
        }
    }

    /**
     * Returns the images.
     *
     * @return the pre-existing instance (not null)
     */
    public ImageGrid getImages() {
        return images;
    }

    /**
     * Returns how many cells of the terrain an image covers along each edge.
     */
    int getCellsPerImage() {
        return reader.getStep();
    }

    AssetManager getAssetManager() {
        return assetManager;
    }

    @Override
    public int getTileSize() {
        return tileSize;
    }

    @Override
    public int getNumLevels() {
        return numLevels;
    }

    @Override
    public int getWorldSize() {
        return worldSize;
    }

    @Override
    public float getMaxHeight() {
        return maxHeight;
    }

    @Override
    public boolean loadTile(int level, int x, int z, float[] heights) throws IOException {
        int size = worldSize >> level;
        int startX = x * tileSize + size / 2;
        int startZ = z * tileSize + size / 2;
        if (startX < 0 || startZ < 0 || startX >= size || startZ >= size) {
            return false;
        }
        int stride = tileSize + 3;
        int[] samples = new int[stride * stride];
        pyramid.read(level, startX - 1, startZ - 1, stride, samples);
        float scale = (maxHeight - minHeight) / 65535f;
        for (int i = 0; i < samples.length; i++) {
            heights[i] = Math.min(minHeight + scale * samples[i], maxHeight);
        }
        return true;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(images, "images", null);
        capsule.write(tileSize, "tileSize", 0);
        capsule.write(minHeight, "minHeight", 0f);
        capsule.write(maxHeight, "maxHeight", 0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        assetManager = im.getAssetManager();
        images = (ImageGrid) capsule.readSavable("images", null);
        tileSize = capsule.readInt("tileSize", 0);
        minHeight = capsule.readFloat("minHeight", 0f);
        maxHeight = capsule.readFloat("maxHeight", 0f);
        initialize();
    }
}
