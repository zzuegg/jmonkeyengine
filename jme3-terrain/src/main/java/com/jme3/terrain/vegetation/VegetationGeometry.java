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
package com.jme3.terrain.vegetation;

import com.jme3.bounding.BoundingBox;
import com.jme3.material.Material;
import com.jme3.renderer.Camera;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedGeometry;

/**
 * Draws one mesh for all plants of a {@link VegetationCell}, or for the first ones of them. The
 * matrices never change, so they are copied to the GPU only once.
 */
final class VegetationGeometry extends InstancedGeometry {

    private int numShown;

    /**
     * @param instances the matrices in world space (alias created)
     * @param bounds the bounds of all plants in world space (alias created)
     */
    VegetationGeometry(String name, Mesh mesh, Material material, VertexBuffer instances,
            BoundingBox bounds) {
        super(name);
        setMesh(mesh);
        setMaterial(material);
        setQueueBucket(Bucket.Opaque);
        setTransformUserInstanceData(instances);
        // The matrices are in world space, wherever the vegetation is attached.
        setIgnoreTransform(true);
        this.worldBound = bounds;
    }

    /**
     * Sets how many of the plants are drawn.
     */
    void setNumShown(int numShown) {
        this.numShown = numShown;
    }

    @Override
    public int getNumVisibleInstances() {
        return numShown;
    }

    /**
     * Returns this geometry for all plants. They have none of their own, but techniques such as
     * {@link com.jme3.renderer.framegraph.technique.MotionVectors} ask for them to find out what
     * has moved. Plants stay where they are.
     */
    @Override
    public Geometry getVisibleInstance(int index) {
        return this;
    }

    @Override
    public void updateInstances(Camera cam) {
        // The instances are fixed.
    }

    @Override
    protected void updateWorldBound() {
        refreshFlags &= ~RF_BOUND;
    }

    @Override
    public boolean checkCulling(Camera cam) {
        return numShown > 0 && super.checkCulling(cam);
    }
}
