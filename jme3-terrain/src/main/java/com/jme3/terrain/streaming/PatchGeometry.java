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

import com.jme3.bounding.BoundingBox;
import com.jme3.collision.Collidable;
import com.jme3.collision.CollisionResults;
import com.jme3.material.MatParamOverride;
import com.jme3.math.Vector4f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.shader.VarType;

/**
 * One visible square of a {@link StreamingTerrain}. All patches share a flat mesh, which the
 * vertex shader displaces.
 */
final class PatchGeometry extends Geometry {

    final int level;
    /** The position, in units of the patch width. */
    int patchX;
    int patchZ;
    Tile tile;
    /** The last update in which the patch was selected. */
    long lastUsed;
    /** Position relative to the render origin (x, y), width of a cell (z) and patch size (w). */
    private final Vector4f patchParam = new Vector4f();
    /** Location of the first sample in the height atlas, for this level and the next. */
    private final Vector4f atlasParam = new Vector4f();
    /** Location of the first sample in the atlases of the alpha maps, in the same way. */
    private final Vector4f weightAtlasParam = new Vector4f();
    private final BoundingBox localBound = new BoundingBox();

    /**
     * @param morphOverride tells the shader at which distance this level morphs
     */
    PatchGeometry(Mesh mesh, int level, MatParamOverride morphOverride) {
        super("Terrain patch", mesh);
        this.level = level;
        addMatParamOverride(morphOverride);
        addMatParamOverride(new MatParamOverride(VarType.Vector4, "TerrainPatch", patchParam));
        addMatParamOverride(new MatParamOverride(VarType.Vector4, "TerrainAtlas", atlasParam));
        addMatParamOverride(
                new MatParamOverride(VarType.Vector4, "TerrainWeightAtlas", weightAtlasParam));
    }

    void setPatchParam(float x, float z, float cellWidth, float patchSize) {
        patchParam.set(x, z, cellWidth, patchSize);
    }

    void setAtlasParam(float x, float z, float coarseX, float coarseZ) {
        atlasParam.set(x, z, coarseX, coarseZ);
    }

    void setWeightAtlasParam(float x, float z, float coarseX, float coarseZ) {
        weightAtlasParam.set(x, z, coarseX, coarseZ);
    }

    /**
     * Sets the bounds relative to the parent.
     */
    void setLocalBound(float minX, float minY, float minZ, float width, float maxY) {
        float halfWidth = width / 2f;
        float halfHeight = (maxY - minY) / 2f;
        float centerX = minX + halfWidth;
        float centerY = minY + halfHeight;
        float centerZ = minZ + halfWidth;
        if (centerX != localBound.getCenter().x || centerY != localBound.getCenter().y
                || centerZ != localBound.getCenter().z || halfWidth != localBound.getXExtent()
                || halfHeight != localBound.getYExtent()) {
            localBound.getCenter().set(centerX, centerY, centerZ);
            localBound.setXExtent(halfWidth);
            localBound.setYExtent(halfHeight);
            localBound.setZExtent(halfWidth);
            setBoundRefresh();
        }
    }

    BoundingBox getLocalBound() {
        return localBound;
    }

    @Override
    protected void updateWorldBound() {
        super.updateWorldBound();
        worldBound = localBound.transform(worldTransform, worldBound);
    }

    @Override
    public int collideWith(Collidable other, CollisionResults results) {
        // The mesh is flat. The terrain checks the actual heights.
        return 0;
    }
}
