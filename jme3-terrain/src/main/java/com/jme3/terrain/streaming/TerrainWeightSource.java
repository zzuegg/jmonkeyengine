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

import com.jme3.export.Savable;
import java.io.IOException;

/**
 * Supplies how strong each texture layer of a {@link StreamingTerrain} is, as a pyramid of tiles
 * that match those of its {@link TerrainTileSource}. This replaces the alpha maps of the
 * material, which would have to be in memory as a whole.
 *
 * <p>Tiles are loaded from several background threads at once, so implementations must be safe
 * for concurrent use.
 *
 * @see StreamingTerrain#setWeightSource(TerrainWeightSource)
 */
public interface TerrainWeightSource extends Savable {

    /**
     * Returns the number of cells along the edge of a tile. It must be the same as for the
     * heights.
     *
     * @return a power of two
     */
    public int getTileSize();

    /**
     * Returns the number of alpha maps. Each has four channels, so it holds the strength of four
     * layers.
     *
     * @return the number of maps, from 1 to 3
     */
    public int getNumMaps();

    /**
     * Returns how much finer than the heights the maps are.
     *
     * @return the number of samples along the edge of a cell (a power of two, such as 1)
     */
    public int getSamplesPerCell();

    /**
     * Loads one tile of all maps. With <i>size</i> = tileSize * samplesPerCell and
     * <i>stride</i> = size + 3, the strength of layer <i>4 * map + channel</i> at sample (x, z)
     * is
     * <code>weights[4 * ((map * stride + z + 1) * stride + x + 1) + channel]</code>, an unsigned
     * byte. X and z range from -1 to size + 1. Samples 0 and <i>size</i> lie on the edges of the
     * tile, so neighboring tiles must agree on them.
     *
     * @param level the level of detail, 0 being the finest
     * @param x the X coordinate of the tile
     * @param z the Z coordinate of the tile
     * @param weights storage for numMaps * stride<sup>2</sup> * 4 bytes (modified)
     * @return true if the tile was loaded, or false if there is no such tile, in which case
     *     the terrain interpolates the next coarser level
     * @throws IOException if the tile exists but can't be read
     */
    public boolean loadWeights(int level, int x, int z, byte[] weights) throws IOException;
}
