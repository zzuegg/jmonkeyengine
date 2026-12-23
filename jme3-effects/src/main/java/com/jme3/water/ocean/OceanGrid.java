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
package com.jme3.water.ocean;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Format;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;

/**
 * Covers the sea around an eye point with square tiles that grow with the
 * distance. All tiles share one mesh and are drawn in a single instanced call.
 * <p>
 * Tile corners lie on a fixed raster in the world, so the vertices do not swim
 * when the eye moves. A tile of size s is used up to the distance
 * DETAIL_RANGE * s. The vertex shader merges its vertices into the raster of
 * the next larger tiles before that distance, which leaves neither cracks nor
 * sudden changes. This needs a DETAIL_RANGE of at least 5.
 */
final class OceanGrid {

    static final float DETAIL_RANGE = 5f;
    private static final int MAX_TILES = 2048;
    private static final int FLOATS_PER_TILE = 4;

    private final Mesh mesh = new Mesh();
    private final VertexBuffer tileBuffer = new VertexBuffer(Type.InstanceData);
    private final FloatBuffer tiles = BufferUtils.createFloatBuffer(MAX_TILES * FLOATS_PER_TILE);
    private final BoundingBox bounds = new BoundingBox();
    private final Vector3f boundsCenter = new Vector3f();
    private final float smallestTile;

    private Camera camera;
    private double originX;
    private double originZ;
    private float seaLevel;
    private float waveReach;
    private double eyeX;
    private double eyeZ;
    private double eyeHeight;

    /**
     * @param quads the number of quads along each side of a tile (a power of two)
     * @param smallestTile the size of the tiles near the eye (in world units)
     */
    OceanGrid(int quads, float smallestTile) {
        this.smallestTile = smallestTile;
        int side = quads + 1;
        FloatBuffer positions = BufferUtils.createFloatBuffer(side * side * 3);
        for (int z = 0; z < side; z++) {
            for (int x = 0; x < side; x++) {
                positions.put((float) x / quads).put(0f).put((float) z / quads);
            }
        }
        int[] indices = new int[quads * quads * 6];
        int i = 0;
        for (int z = 0; z < quads; z++) {
            for (int x = 0; x < quads; x++) {
                int corner = z * side + x;
                indices[i++] = corner;
                indices[i++] = corner + side;
                indices[i++] = corner + side + 1;
                indices[i++] = corner;
                indices[i++] = corner + side + 1;
                indices[i++] = corner + 1;
            }
        }
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.setBuffer(Type.Index, 3, BufferUtils.createIntBuffer(indices));
        tileBuffer.setInstanceSpan(1);
        tileBuffer.setupData(Usage.Stream, FLOATS_PER_TILE, Format.Float, tiles);
        mesh.setBuffer(tileBuffer);
    }

    Mesh getMesh() {
        return mesh;
    }

    /**
     * Chooses the tiles for a view.
     *
     * @param newCamera the view (not null)
     * @param newOriginX the X coordinate that tile positions are relative to
     * @param newOriginZ the Z coordinate that tile positions are relative to
     * @param newSeaLevel the height of the surface without waves
     * @param newWaveReach the largest distance that waves move the surface
     * @param extent how far the grid must reach
     * @return the number of tiles
     */
    int update(Camera newCamera, double newOriginX, double newOriginZ, float newSeaLevel,
            float newWaveReach, float extent) {
        camera = newCamera;
        originX = newOriginX;
        originZ = newOriginZ;
        seaLevel = newSeaLevel;
        waveReach = newWaveReach;
        Vector3f eye = camera.getLocation();
        eyeX = eye.x;
        eyeZ = eye.z;
        eyeHeight = eye.y - seaLevel;

        double size = smallestTile;
        while (size * DETAIL_RANGE * 0.5 < extent) {
            size *= 2.0;
        }
        tiles.clear();
        long firstX = (long) Math.floor((eyeX - extent) / size);
        long lastX = (long) Math.floor((eyeX + extent) / size);
        long firstZ = (long) Math.floor((eyeZ - extent) / size);
        long lastZ = (long) Math.floor((eyeZ + extent) / size);
        for (long z = firstZ; z <= lastZ; z++) {
            for (long x = firstX; x <= lastX; x++) {
                select(x * size, z * size, size);
            }
        }
        tiles.flip();
        int count = tiles.limit() / FLOATS_PER_TILE;
        tileBuffer.updateData(tiles);
        mesh.updateCounts();
        return count;
    }

    private void select(double x, double z, double size) {
        if (!isVisible(x, z, size)) {
            return;
        }
        double half = 0.5 * size;
        if (size > smallestTile && distanceSquared(x, z, size) < square(DETAIL_RANGE * half)) {
            select(x, z, half);
            select(x + half, z, half);
            select(x, z + half, half);
            select(x + half, z + half, half);
        } else if (tiles.remaining() >= FLOATS_PER_TILE) {
            tiles.put((float) (x - originX)).put((float) (z - originZ)).put((float) size).put(0f);
        }
    }

    private static double square(double x) {
        return x * x;
    }

    /**
     * Returns the squared distance from the eye to the nearest point of a tile.
     */
    private double distanceSquared(double x, double z, double size) {
        double dx = Math.max(0.0, Math.max(x - eyeX, eyeX - x - size));
        double dz = Math.max(0.0, Math.max(z - eyeZ, eyeZ - z - size));
        return dx * dx + dz * dz + eyeHeight * eyeHeight;
    }

    private boolean isVisible(double x, double z, double size) {
        float halfExtent = (float) (0.5 * size) + waveReach;
        boundsCenter.set((float) (x + 0.5 * size), seaLevel, (float) (z + 0.5 * size));
        bounds.setCenter(boundsCenter);
        bounds.setXExtent(halfExtent);
        bounds.setYExtent(waveReach);
        bounds.setZExtent(halfExtent);
        bounds.setCheckPlane(0);
        camera.setPlaneState(0);
        return camera.contains(bounds) != Camera.FrustumIntersect.Outside;
    }
}
