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
package com.jme3.navigation;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import java.io.IOException;

/**
 * Who a navigation mesh is for, and how exact it is. Characters of very different size need a
 * navigation mesh each.
 */
public class NavMeshSettings implements Savable, Cloneable {

    private float agentRadius = 0.4f;
    private float agentHeight = 1.8f;
    private float maxClimb = 0.4f;
    private float maxSlope = 45f;
    private float cellSize = 0f;
    private float cellHeight = 0f;
    private int tileCells = 64;
    private float minRegionSize = 1f;
    private int maxTiles = 8192;

    /**
     * Creates settings for a human in a world with meters as units.
     */
    public NavMeshSettings() {
    }

    /**
     * Creates settings for a character.
     *
     * @param agentRadius how far the character keeps from walls, usually half of its width (&gt;0)
     * @param agentHeight how high the character is (&gt;0)
     */
    public NavMeshSettings(float agentRadius, float agentHeight) {
        setAgentRadius(agentRadius);
        setAgentHeight(agentHeight);
        maxClimb = Math.min(agentHeight * 0.25f, agentRadius);
    }

    private static float checkPositive(float value, String name) {
        if (!(value > 0f) || Float.isInfinite(value)) {
            throw new IllegalArgumentException("The " + name + " must be greater than 0");
        }
        return value;
    }

    /**
     * Sets how far the character keeps from walls and edges.
     *
     * @param agentRadius the radius in world units (&gt;0, default=0.4)
     */
    public final void setAgentRadius(float agentRadius) {
        this.agentRadius = checkPositive(agentRadius, "radius");
    }

    /**
     * Returns how far the character keeps from walls and edges.
     *
     * @return the radius in world units
     */
    public float getAgentRadius() {
        return agentRadius;
    }

    /**
     * Sets the height that a passage must have.
     *
     * @param agentHeight the height in world units (&gt;0, default=1.8)
     */
    public final void setAgentHeight(float agentHeight) {
        this.agentHeight = checkPositive(agentHeight, "height");
    }

    /**
     * Returns the height that a passage must have.
     *
     * @return the height in world units
     */
    public float getAgentHeight() {
        return agentHeight;
    }

    /**
     * Sets the highest step that the character can take, for example of stairs.
     *
     * @param maxClimb the height in world units (&ge;0, default=0.4)
     */
    public void setMaxClimb(float maxClimb) {
        if (!(maxClimb >= 0f)) {
            throw new IllegalArgumentException("The step must not be negative");
        }
        this.maxClimb = maxClimb;
    }

    /**
     * Returns the highest step that the character can take.
     *
     * @return the height in world units
     */
    public float getMaxClimb() {
        return maxClimb;
    }

    /**
     * Sets the steepest slope that the character can walk on.
     *
     * @param degrees the angle to the horizontal in degrees (&ge;0, &lt;90, default=45)
     */
    public void setMaxSlope(float degrees) {
        if (!(degrees >= 0f && degrees < 90f)) {
            throw new IllegalArgumentException("The slope must be between 0 and 90 degrees");
        }
        this.maxSlope = degrees;
    }

    /**
     * Returns the steepest slope that the character can walk on.
     *
     * @return the angle to the horizontal in degrees
     */
    public float getMaxSlope() {
        return maxSlope;
    }

    /**
     * Sets how exact the navigation mesh is. The world is divided into cells of this width.
     * Half the size takes about 4 times as long to build.
     *
     * @param cellSize the width in world units, or 0 for half the radius of the character
     *     (default=0)
     */
    public void setCellSize(float cellSize) {
        this.cellSize = cellSize == 0f ? 0f : checkPositive(cellSize, "cell size");
    }

    /**
     * Returns how exact the navigation mesh is.
     *
     * @return the width of a cell in world units
     */
    public float getCellSize() {
        return cellSize > 0f ? cellSize : agentRadius / 2f;
    }

    /**
     * Sets how exact heights are, in steps of this size.
     *
     * @param cellHeight the height in world units, or 0 for half the size of a cell (default=0)
     */
    public void setCellHeight(float cellHeight) {
        this.cellHeight = cellHeight == 0f ? 0f : checkPositive(cellHeight, "cell height");
    }

    /**
     * Returns how exact heights are.
     *
     * @return the height of a cell in world units
     */
    public float getCellHeight() {
        return cellHeight > 0f ? cellHeight : getCellSize() / 2f;
    }

    /**
     * Sets the number of cells along the edge of a tile. The navigation mesh is made of square
     * tiles, and a change to the world rebuilds the tiles that it touches. Small tiles are rebuilt
     * faster, large tiles need fewer steps to find a long path.
     *
     * @param tileCells the number of cells (&ge;16, &le;1024, default=64)
     */
    public void setTileCells(int tileCells) {
        if (tileCells < 16 || tileCells > 1024) {
            throw new IllegalArgumentException("A tile must have between 16 and 1024 cells");
        }
        this.tileCells = tileCells;
    }

    /**
     * Returns the number of cells along the edge of a tile.
     *
     * @return the number of cells
     */
    public int getTileCells() {
        return tileCells;
    }

    /**
     * Returns the length of the edge of a tile.
     *
     * @return the length in world units
     */
    public float getTileSize() {
        return tileCells * getCellSize();
    }

    /**
     * Sets the size of the smallest places to keep. Smaller ones that aren't connected to
     * anything are left out, for example the top of a post.
     *
     * @param minRegionSize the length of the edge of a square in world units (&ge;0, default=1)
     */
    public void setMinRegionSize(float minRegionSize) {
        if (!(minRegionSize >= 0f)) {
            throw new IllegalArgumentException("The size must not be negative");
        }
        this.minRegionSize = minRegionSize;
    }

    /**
     * Returns the size of the smallest places to keep.
     *
     * @return the length of the edge of a square in world units
     */
    public float getMinRegionSize() {
        return minRegionSize;
    }

    /**
     * Sets how many tiles and links the navigation mesh can have at the same time. {@link NavMeshBuilder}
     * raises it by itself if its world is larger.
     *
     * @param maxTiles the number of tiles (&gt;0, default=8192)
     */
    public void setMaxTiles(int maxTiles) {
        if (maxTiles < 1 || maxTiles > 1 << 22) {
            throw new IllegalArgumentException("The number of tiles must be between 1 and 2^22");
        }
        this.maxTiles = maxTiles;
    }

    /**
     * Returns how many tiles the navigation mesh can have at the same time.
     *
     * @return the number of tiles
     */
    public int getMaxTiles() {
        return maxTiles;
    }

    @Override
    public NavMeshSettings clone() {
        try {
            return (NavMeshSettings) super.clone();
        } catch (CloneNotSupportedException exception) {
            throw new AssertionError(exception);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule out = ex.getCapsule(this);
        out.write(agentRadius, "agentRadius", 0.4f);
        out.write(agentHeight, "agentHeight", 1.8f);
        out.write(maxClimb, "maxClimb", 0.4f);
        out.write(maxSlope, "maxSlope", 45f);
        out.write(cellSize, "cellSize", 0f);
        out.write(cellHeight, "cellHeight", 0f);
        out.write(tileCells, "tileCells", 64);
        out.write(minRegionSize, "minRegionSize", 1f);
        out.write(maxTiles, "maxTiles", 8192);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule in = im.getCapsule(this);
        agentRadius = in.readFloat("agentRadius", 0.4f);
        agentHeight = in.readFloat("agentHeight", 1.8f);
        maxClimb = in.readFloat("maxClimb", 0.4f);
        maxSlope = in.readFloat("maxSlope", 45f);
        cellSize = in.readFloat("cellSize", 0f);
        cellHeight = in.readFloat("cellHeight", 0f);
        tileCells = in.readInt("tileCells", 64);
        minRegionSize = in.readFloat("minRegionSize", 1f);
        maxTiles = in.readInt("maxTiles", 8192);
    }
}
