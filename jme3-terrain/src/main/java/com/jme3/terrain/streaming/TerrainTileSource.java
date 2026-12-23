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
 * Supplies the heights of a {@link StreamingTerrain} as a pyramid of square tiles.
 *
 * <p>Every tile covers {@link #getTileSize()} cells along each edge. At level 0 a cell is
 * one unit wide, and each following level doubles the width of its cells, so a tile of
 * level <i>n</i> covers the same ground as 2x2 tiles of level <i>n-1</i>. Tile (x, z) of
 * level <i>n</i> starts at the local position (x * tileSize * 2<sup>n</sup>,
 * z * tileSize * 2<sup>n</sup>). Coordinates may be negative.
 *
 * <p>Neighboring tiles must agree on the samples they share, otherwise the terrain cracks
 * along their edges.
 *
 * <p>Tiles are loaded from several background threads at once, so implementations must be
 * safe for concurrent use.
 */
public interface TerrainTileSource extends Savable {

    /**
     * Returns the number of cells along the edge of a tile.
     *
     * @return a power of two
     */
    public int getTileSize();

    /**
     * Returns the number of levels of detail in the pyramid.
     *
     * @return the number of levels (&ge;1)
     */
    public int getNumLevels();

    /**
     * Returns the number of level 0 cells along the edge of the whole terrain. Bounded
     * terrains are centered on the local origin, so they range from -size/2 to size/2.
     *
     * @return the size, or 0 if the terrain has no bounds
     */
    public int getWorldSize();

    /**
     * Returns a height that no sample exceeds. It must stay constant, because the level of
     * detail depends on how far the camera is above it.
     *
     * @return the height in local units
     */
    public float getMaxHeight();

    /**
     * Loads one tile. The heights are stored row by row (x varies fastest) and include a
     * border of one sample on every side, which is needed for smooth normals:
     * <code>heights[(z + 1) * (tileSize + 3) + (x + 1)]</code> is the height of sample
     * (x, z), with x and z between -1 and tileSize + 1.
     *
     * @param level the level of detail, 0 being the finest
     * @param x the X coordinate of the tile
     * @param z the Z coordinate of the tile
     * @param heights storage for the (tileSize + 3)<sup>2</sup> heights (modified)
     * @return true if the tile was loaded, or false if there is no such tile, in which case
     *     the terrain interpolates the next coarser level
     * @throws IOException if the tile exists but can't be read
     */
    public boolean loadTile(int level, int x, int z, float[] heights) throws IOException;
}
