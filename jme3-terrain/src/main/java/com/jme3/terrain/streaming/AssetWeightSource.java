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

import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.binary.BinaryExporter;
import java.io.File;
import java.io.IOException;

/**
 * Loads tiles of alpha maps through the asset manager, from a folder that was written by
 * {@link #save(TerrainWeightSource, TerrainTileSource, File)}. It can be the same folder as that
 * of an {@link AssetTileSource}. Tiles may be left out where the next coarser level is detailed
 * enough.
 */
public class AssetWeightSource implements TerrainWeightSource {

    private static final String INFO_FILE = "weights.j3o";

    private AssetManager assetManager;
    private String folder;
    private int tileSize;
    private int numMaps;
    private int samplesPerCell;

    /**
     * For serialization only. Do not use.
     */
    protected AssetWeightSource() {
    }

    /**
     * Opens a folder of tiles.
     *
     * @param assetManager the asset manager to load with
     * @param folder the asset path of the folder, such as "Terrains/Island"
     */
    public AssetWeightSource(AssetManager assetManager, String folder) {
        this.assetManager = assetManager;
        this.folder = folder.endsWith("/") ? folder.substring(0, folder.length() - 1) : folder;

        AssetWeightSource info = assetManager.loadAsset(
                new AssetKey<AssetWeightSource>(this.folder + "/" + INFO_FILE));
        this.tileSize = info.tileSize;
        this.numMaps = info.numMaps;
        this.samplesPerCell = info.samplesPerCell;
    }

    /**
     * Writes all tiles of a bounded terrain to a folder, from where they can be loaded with
     * {@link #AssetWeightSource(AssetManager, String)}.
     *
     * @param source the source to save
     * @param heights the heights of the same terrain, which tell its size
     * @param folder the folder to write to. It is created if needed.
     * @throws IOException if a tile can't be loaded or written
     */
    public static void save(TerrainWeightSource source, TerrainTileSource heights, File folder)
            throws IOException {
        if (heights.getWorldSize() <= 0) {
            throw new IllegalArgumentException("A terrain without bounds can't be saved.");
        }
        AssetWeightSource info = new AssetWeightSource();
        info.tileSize = source.getTileSize();
        info.numMaps = source.getNumMaps();
        info.samplesPerCell = source.getSamplesPerCell();

        BinaryExporter exporter = BinaryExporter.getInstance();
        byte[] weights = new byte[Tile.getNumWeights(source)];
        for (int level = 0; level < heights.getNumLevels(); level++) {
            int end = heights.getWorldSize() / 2 / (info.tileSize << level);
            for (int z = -end; z < end; z++) {
                for (int x = -end; x < end; x++) {
                    if (source.loadWeights(level, x, z, weights)) {
                        exporter.save(new TerrainWeightTile(weights),
                                new File(folder, getFileName(level, x, z)));
                    }
                }
            }
        }
        exporter.save(info, new File(folder, INFO_FILE));
    }

    private static String getFileName(int level, int x, int z) {
        return level + "/weights_" + x + "_" + z + ".j3o";
    }

    @Override
    public int getTileSize() {
        return tileSize;
    }

    @Override
    public int getNumMaps() {
        return numMaps;
    }

    @Override
    public int getSamplesPerCell() {
        return samplesPerCell;
    }

    @Override
    public boolean loadWeights(int level, int x, int z, byte[] weights) throws IOException {
        TerrainWeightTile tile;
        try {
            tile = assetManager.loadAsset(new AssetTileSource.TileAssetKey<TerrainWeightTile>(
                    folder + "/" + getFileName(level, x, z)));
        } catch (AssetNotFoundException exception) {
            return false;
        }
        tile.getWeights(weights);
        return true;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(folder, "folder", null);
        capsule.write(tileSize, "tileSize", 0);
        capsule.write(numMaps, "numMaps", 1);
        capsule.write(samplesPerCell, "samplesPerCell", 1);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        assetManager = im.getAssetManager();
        folder = capsule.readString("folder", null);
        tileSize = capsule.readInt("tileSize", 0);
        numMaps = capsule.readInt("numMaps", 1);
        samplesPerCell = capsule.readInt("samplesPerCell", 1);
    }
}
