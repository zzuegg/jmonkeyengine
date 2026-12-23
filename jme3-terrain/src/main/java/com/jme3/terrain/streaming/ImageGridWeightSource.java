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

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.FastMath;
import java.io.IOException;
import java.util.Arrays;

/**
 * Cuts many alpha maps that lie next to each other into tiles. Each covers the same ground as the
 * height map in the same column and row, but can have more or fewer pixels. Save the tiles with
 * {@link AssetWeightSource#save(TerrainWeightSource, TerrainTileSource, java.io.File)}, next to
 * those of the heights.
 *
 * <p>Where an image is missing, only the first layer is painted.
 *
 * @see ImageGridTileSource
 */
public class ImageGridWeightSource implements TerrainWeightSource {

    private static final int[] FIRST_LAYER = {255, 0, 0, 0};
    private static final int[] NO_LAYER = {0, 0, 0, 0};

    private ImageGridTileSource heights;
    private ImageGrid[] maps;

    private ImageGridReader[] readers;
    private SamplePyramid[] pyramids;
    private int samplesPerCell;

    /**
     * For serialization only. Do not use.
     */
    protected ImageGridWeightSource() {
    }

    /**
     * Creates a source for some images.
     *
     * @param heights the heights of the terrain (alias created)
     * @param maps the images for 1 to 3 alpha maps, laid out as for the AlphaMap, AlphaMap_1 and
     *     AlphaMap_2 of a material (alias created). They need as many columns and rows as the
     *     height maps.
     */
    public ImageGridWeightSource(ImageGridTileSource heights, ImageGrid... maps) {
        if (maps.length < 1 || maps.length > 3) {
            throw new IllegalArgumentException(
                    "There must be between 1 and 3 maps, but there are " + maps.length + ".");
        }
        for (ImageGrid map : maps) {
            if (map.getNumColumns() != heights.getImages().getNumColumns()
                    || map.getNumRows() != heights.getImages().getNumRows()) {
                throw new IllegalArgumentException("There must be as many alpha maps as height maps.");
            }
        }
        this.heights = heights;
        this.maps = maps.clone();
        initialize();
    }

    private void initialize() {
        readers = new ImageGridReader[maps.length];
        samplesPerCell = 1;
        for (int i = 0; i < maps.length; i++) {
            readers[i] = new ImageGridReader(heights.getAssetManager(), maps[i], 4);
            readers[i].setTileSize(Math.max(1,
                    heights.getTileSize() * readers[i].getStep() / heights.getCellsPerImage()));
            samplesPerCell = Math.max(samplesPerCell, readers[i].getStep() / heights.getCellsPerImage());
        }
        pyramids = new SamplePyramid[maps.length];
        for (int i = 0; i < maps.length; i++) {
            ImageGridReader reader = readers[i];
            int[] missing = i == 0 ? FIRST_LAYER : NO_LAYER;
            pyramids[i] = new SamplePyramid(heights.getWorldSize() * samplesPerCell, heights.getNumLevels(), 4,
                    (z, startX, count, store) -> readRow(reader, missing, z, startX, count, store));
        }
    }

    /**
     * Moves the samples from the centers of pixels to the corners of cells.
     *
     * @param missing the channels where there is no image
     */
    private void readRow(ImageGridReader reader, int[] missing, int z, int startX, int count, int[] store)
            throws IOException {
        int samplesPerImage = heights.getCellsPerImage() * samplesPerCell;
        int size = heights.getWorldSize() * samplesPerCell;
        int width = reader.getNumColumns() * samplesPerImage;
        int height = reader.getNumRows() * samplesPerImage;
        int sampleX = startX - (size - width) / 2;
        int sampleZ = z - (size - height) / 2;
        int first = ImageGridReader.clamp(sampleX, 0, width + 1);
        int end = ImageGridReader.clamp(sampleX + count, first, width + 1);
        for (int i = 0; i < count; i++) {
            System.arraycopy(missing, 0, store, 4 * i, 4);
        }
        if (sampleZ < 0 || sampleZ > height || first == end) {
            return;
        }

        // Pixels at shared edges are already at the corners.
        float offset = reader.isEdgeShared() ? 0f : 0.5f;
        float scale = reader.getStep() / (float) samplesPerImage;
        int lastX = reader.getNumColumns() * reader.getStep() - (reader.isEdgeShared() ? 0 : 1);
        int lastY = reader.getNumRows() * reader.getStep() - (reader.isEdgeShared() ? 0 : 1);
        float v = FastMath.clamp(sampleZ * scale - offset, 0f, lastY);
        int row = (int) v;
        int firstColumn = (int) FastMath.clamp(first * scale - offset, 0f, lastX);
        int lastColumn = Math.min((int) ((end - 1) * scale - offset) + 1, lastX);
        int numPixels = Math.max(lastColumn - firstColumn + 1, 1);
        int[] pixels0 = new int[4 * numPixels];
        reader.readRow(row, firstColumn, numPixels, missing, pixels0);
        int[] pixels1 = pixels0;
        if (v > row) {
            pixels1 = new int[4 * numPixels];
            reader.readRow(row + 1, firstColumn, numPixels, missing, pixels1);
        }
        for (int x = first; x < end; x++) {
            float u = FastMath.clamp(x * scale - offset, 0f, lastX);
            int column0 = (int) u;
            int column1 = Math.min(column0 + 1, lastX);
            float fu = u - column0;
            int index0 = 4 * (column0 - firstColumn);
            int index1 = 4 * (column1 - firstColumn);
            for (int channel = 0; channel < 4; channel++) {
                float value0 = FastMath.interpolateLinear(fu, pixels0[index0 + channel], pixels0[index1 + channel]);
                float value1 = FastMath.interpolateLinear(fu, pixels1[index0 + channel], pixels1[index1 + channel]);
                store[4 * (x - sampleX) + channel] = Math.round(FastMath.interpolateLinear(v - row, value0, value1));
            }
        }
    }

    @Override
    public int getTileSize() {
        return heights.getTileSize();
    }

    @Override
    public int getNumMaps() {
        return maps.length;
    }

    @Override
    public int getSamplesPerCell() {
        return samplesPerCell;
    }

    @Override
    public boolean loadWeights(int level, int x, int z, byte[] weights) throws IOException {
        if (level >= heights.getNumLevels()) {
            return false;
        }
        int size = (heights.getWorldSize() * samplesPerCell) >> level;
        int tileSamples = heights.getTileSize() * samplesPerCell;
        int startX = x * tileSamples + size / 2;
        int startZ = z * tileSamples + size / 2;
        if (startX < 0 || startZ < 0 || startX >= size || startZ >= size) {
            return false;
        }
        int stride = tileSamples + 3;
        int[] samples = new int[4 * stride * stride];
        for (int map = 0; map < maps.length; map++) {
            pyramids[map].read(level, startX - 1, startZ - 1, stride, samples);
            for (int i = 0; i < samples.length; i++) {
                weights[map * samples.length + i] = (byte) samples[i];
            }
        }
        return true;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(heights, "heights", null);
        capsule.write(maps, "maps", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        heights = (ImageGridTileSource) capsule.readSavable("heights", null);
        Savable[] savedMaps = capsule.readSavableArray("maps", null);
        maps = Arrays.copyOf(savedMaps, savedMaps.length, ImageGrid[].class);
        initialize();
    }
}
