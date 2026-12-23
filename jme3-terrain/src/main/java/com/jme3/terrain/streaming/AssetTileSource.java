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
import com.jme3.asset.cache.AssetCache;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.binary.BinaryExporter;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.stream.IntStream;

/**
 * Loads terrain tiles through the asset manager, from a folder that was written by
 * {@link #save(TerrainTileSource, File, float)}. The folder contains one .j3o file per tile
 * and a <i>terrain.j3o</i> with the settings. Tiles may be left out where the next coarser
 * level is detailed enough, such as on open sea.
 */
public class AssetTileSource implements TerrainTileSource {

    private static final String INFO_FILE = "terrain.j3o";

    private AssetManager assetManager;
    private String folder;
    private int tileSize;
    private int numLevels;
    private int worldSize;
    private float maxHeight;

    /**
     * For serialization only. Do not use.
     */
    protected AssetTileSource() {
    }

    /**
     * Opens a folder of terrain tiles.
     *
     * @param assetManager the asset manager to load with
     * @param folder the asset path of the folder, such as "Terrains/Island"
     */
    public AssetTileSource(AssetManager assetManager, String folder) {
        this.assetManager = assetManager;
        this.folder = folder.endsWith("/") ? folder.substring(0, folder.length() - 1) : folder;

        AssetTileSource info = assetManager.loadAsset(
                new AssetKey<AssetTileSource>(this.folder + "/" + INFO_FILE));
        this.tileSize = info.tileSize;
        this.numLevels = info.numLevels;
        this.worldSize = info.worldSize;
        this.maxHeight = info.maxHeight;
    }

    /**
     * Writes all tiles of a bounded source to a folder, from where they can be loaded with
     * {@link #AssetTileSource(AssetManager, String)}. Uses several threads.
     *
     * @param source the source to save
     * @param folder the folder to write to. It is created if needed.
     * @param precision the step between two stored heights, in local units, such as 0.01
     * @throws IOException if a tile can't be loaded or written
     */
    public static void save(TerrainTileSource source, File folder, float precision)
            throws IOException {
        if (source.getWorldSize() <= 0) {
            throw new IllegalArgumentException("A terrain without bounds can't be saved.");
        }

        AssetTileSource info = new AssetTileSource();
        info.tileSize = source.getTileSize();
        info.numLevels = source.getNumLevels();
        info.worldSize = source.getWorldSize();
        // Rounding may raise a height by half a step.
        info.maxHeight = source.getMaxHeight() + precision;

        for (int level = 0; level < info.numLevels; level++) {
            int currentLevel = level;
            forEachTile(source, level, (x, z) -> {
                float[] heights = new float[(info.tileSize + 3) * (info.tileSize + 3)];
                if (source.loadTile(currentLevel, x, z, heights)) {
                    BinaryExporter.getInstance().save(new TerrainTile(heights, info.tileSize, precision),
                            new File(folder, getFileName(currentLevel, x, z)));
                }
            });
        }
        BinaryExporter.getInstance().save(info, new File(folder, INFO_FILE));
    }

    interface TileAction {
        void run(int x, int z) throws IOException;
    }

    /**
     * Visits all tiles of a level with several threads. It goes from row to row, so that sources only
     * need the files of a few rows at the same time.
     */
    static void forEachTile(TerrainTileSource source, int level, TileAction action) throws IOException {
        int end = source.getWorldSize() / 2 / (source.getTileSize() << level);
        // Alone, because some sources prepare a whole level when it is used for the first time.
        action.run(-end, -end);
        for (int z = -end; z < end; z++) {
            int row = z;
            forEach(row == -end ? 1 - end : -end, end, x -> action.run(x, row));
        }
    }

    interface IndexAction {
        void run(int index) throws IOException;
    }

    /**
     * Runs an action for all numbers in a range, with several threads.
     */
    static void forEach(int start, int end, IndexAction action) throws IOException {
        // Asset locators search with it, but the threads of the pool have another one.
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        try {
            IntStream.range(start, end).parallel().forEach(i -> {
                Thread thread = Thread.currentThread();
                ClassLoader previous = thread.getContextClassLoader();
                thread.setContextClassLoader(classLoader);
                try {
                    action.run(i);
                } catch (IOException exception) {
                    throw new UncheckedIOException(exception);
                } finally {
                    thread.setContextClassLoader(previous);
                }
            });
        } catch (UncheckedIOException exception) {
            throw exception.getCause();
        }
    }

    private static String getFileName(int level, int x, int z) {
        return level + "/" + x + "_" + z + ".j3o";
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
        TerrainTile tile;
        try {
            tile = assetManager.loadAsset(new TileAssetKey<TerrainTile>(folder + "/" + getFileName(level, x, z)));
        } catch (AssetNotFoundException exception) {
            return false;
        }
        if (tile.getTileSize() != tileSize) {
            throw new IOException("Expected a tile size of " + tileSize + ", but found "
                    + tile.getTileSize());
        }
        tile.getHeights(heights);
        return true;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(folder, "folder", null);
        capsule.write(tileSize, "tileSize", 0);
        capsule.write(numLevels, "numLevels", 0);
        capsule.write(worldSize, "worldSize", 0);
        capsule.write(maxHeight, "maxHeight", 0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        assetManager = im.getAssetManager();
        folder = capsule.readString("folder", null);
        tileSize = capsule.readInt("tileSize", 0);
        numLevels = capsule.readInt("numLevels", 0);
        worldSize = capsule.readInt("worldSize", 0);
        maxHeight = capsule.readFloat("maxHeight", 0f);
    }

    /**
     * Keeps tiles out of the asset cache, since the terrain manages its own.
     */
    static class TileAssetKey<T> extends AssetKey<T> {

        TileAssetKey(String name) {
            super(name);
        }

        @Override
        public Class<? extends AssetCache> getCacheType() {
            return null;
        }
    }
}
