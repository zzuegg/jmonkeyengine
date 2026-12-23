/*
 * Copyright (c) 2026 jMonkeyEngine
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
package com.jme3.renderer.framegraph.technique;

import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.texture.Image.Format;

/**
 * Light probes whose surroundings a {@link ProbeSource} has to look at in a frame.
 * <p>
 * Each probe has a tile of {@value #TILE_SIZE} x {@value #TILE_SIZE} texels, one for each
 * direction. {@code Common/ShaderLib/Octahedron.glsllib} converts between the two. The tiles
 * are in the same place in four textures:
 * <ol>
 * <li>{@link Format#RGBA8}: the square root of the base color. Also for metals, whose
 * reflections count as diffuse light here. Alpha is not used.</li>
 * <li>{@link Format#RG16F}: the normal in world space, packed as in GBuffer.glsllib.</li>
 * <li>{@link Format#RGB111110F}: light that the surface emits itself.</li>
 * <li>{@link Format#R16F}: the distance. Negative if it is the back of the surface,
 * {@value #NOTHING} if there is nothing closer than {@link #getMaxDistance()}.</li>
 * </ol>
 */
public final class ProbeBatch {

    /** The width and height of the tile of a probe. */
    public static final int TILE_SIZE = 16;
    /** The distance where there is no surface. */
    public static final float NOTHING = 60000f;

    final int[] tiles;
    private final Vector3f[] positions;
    private final float[] details;
    private FrameTexture[] targets;
    private final int columns;
    private float maxDistance;
    private int size;

    ProbeBatch(int capacity, int columns) {
        this.columns = columns;
        tiles = new int[capacity];
        positions = new Vector3f[capacity];
        details = new float[capacity];
        for (int i = 0; i < capacity; i++) {
            positions[i] = new Vector3f();
        }
    }

    void setTargets(FrameTexture... targets) {
        this.targets = targets;
    }

    void clear(float maxDistance) {
        this.maxDistance = maxDistance;
        size = 0;
    }

    /**
     * @param detail how large the triangles of simplified objects may be, 0 for no simplification
     */
    void add(int tile, double x, double y, double z, double detail) {
        tiles[size] = tile;
        details[size] = (float) detail;
        positions[size].set((float) x, (float) y, (float) z);
        size++;
    }

    float getDetail(int index) {
        return details[index];
    }

    boolean contains(int tile) {
        for (int i = 0; i < size; i++) {
            if (tiles[i] == tile) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns how many probes a frame can have at most.
     *
     * @return the number of probes
     */
    public int getCapacity() {
        return tiles.length;
    }

    /**
     * Returns the number of probes in this frame.
     *
     * @return the number of probes, which can be 0
     */
    public int size() {
        return size;
    }

    /**
     * Returns where a probe is.
     *
     * @param index the index in this batch
     * @return the pre-existing position in the world (not null)
     */
    public Vector3f getPosition(int index) {
        return positions[index];
    }

    /**
     * Returns the left edge of the tile of a probe.
     *
     * @param index the index in this batch
     * @return the distance from the left of the targets in texels
     */
    public int getX(int index) {
        return tiles[index] % columns * TILE_SIZE;
    }

    /**
     * Returns the lower edge of the tile of a probe.
     *
     * @param index the index in this batch
     * @return the distance from the bottom of the targets in texels
     */
    public int getY(int index) {
        return tiles[index] / columns * TILE_SIZE;
    }

    /**
     * Returns the farthest that surfaces have to be found.
     *
     * @return the distance in world units
     */
    public float getMaxDistance() {
        return maxDistance;
    }

    /**
     * Returns the textures to write to. They keep the tiles of all other probes, so use
     * {@link com.jme3.renderer.framegraph.FramePass#modify(FrameTexture)}.
     *
     * @return color, normal, emission and distance
     */
    public FrameTexture[] getTargets() {
        return targets.clone();
    }

    /**
     * Leaves the last probes for later frames, if there is no time for all of them.
     *
     * @param size the number of probes that are done, at most {@link #size()}
     */
    public void limit(int size) {
        if (size < 0 || size > this.size) {
            throw new IllegalArgumentException("size must be 0 to " + this.size + ": " + size);
        }
        this.size = size;
    }
}
