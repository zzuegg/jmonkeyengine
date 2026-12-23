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

import com.jme3.anim.MorphControl;
import com.jme3.anim.SkinningControl;
import com.jme3.animation.SkeletonControl;
import com.jme3.material.Material;
import com.jme3.math.Matrix4f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.control.Control;
import com.jme3.scene.instancing.InstancedGeometry;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Notices which objects that cast shadows have changed, so that shadow maps are only
 * rendered again when that is needed.
 */
final class CasterHistory {

    /** What an object looked like when it was last seen. */
    static final class Entry {
        private final Matrix4f transform = new Matrix4f();
        private Mesh mesh;
        private Material material;
        private int lod;
        private long data;
        private long seen;
        /** For how many frames it has been the same. */
        int stillFrames;
        /** Different for each object and each of its states. */
        long state;
    }

    private final Map<Geometry, Entry> entries = new IdentityHashMap<>();
    private final int keptFrames;
    private long nextState = 1;
    private long frame;

    /**
     * @param keptFrames after how many frames without {@link #update} an object is forgotten
     */
    CasterHistory(int keptFrames) {
        this.keptFrames = keptFrames;
    }

    void beginFrame() {
        frame++;
    }

    void endFrame() {
        entries.values().removeIf(entry -> frame - entry.seen >= keptFrames);
    }

    /**
     * Makes all objects count as changed.
     */
    void clear() {
        entries.clear();
    }

    /**
     * Compares an object with what it was before. Can be called several times in a frame.
     *
     * @return what is known about the object, or null if it can change without notice
     */
    Entry update(Geometry geometry) {
        Entry entry = entries.get(geometry);
        if (entry != null && entry.seen == frame) {
            return entry;
        }
        if (!canBeStill(geometry)) {
            return null;
        }
        if (entry == null) {
            entry = new Entry();
            entries.put(geometry, entry);
        }
        Matrix4f transform = geometry.getWorldMatrix();
        long data = getDataState(geometry.getMesh());
        if (entry.mesh != geometry.getMesh() || entry.material != geometry.getMaterial()
                || entry.lod != geometry.getLodLevel() || !entry.transform.equals(transform)
                || entry.data != data) {
            entry.mesh = geometry.getMesh();
            entry.material = geometry.getMaterial();
            entry.lod = geometry.getLodLevel();
            entry.data = data;
            entry.transform.set(transform);
            entry.stillFrames = 0;
            entry.state = nextState++;
        } else {
            entry.stillFrames++;
        }
        entry.seen = frame;
        return entry;
    }

    /** Returns a state that no object has had before. */
    long createState() {
        return nextState++;
    }

    /** Spreads the bits, so that sums of different sets of states differ. */
    static long scramble(long value) {
        value = (value ^ value >>> 30) * 0xbf58476d1ce4e5b9L;
        value = (value ^ value >>> 27) * 0x94d049bb133111ebL;
        return value ^ value >>> 31;
    }

    /**
     * The controls that deform a mesh wait until a view shows it. This also runs them for
     * models outside of the view.
     */
    static void updateDeformation(Geometry geometry, RenderManager renderManager, ViewPort viewPort) {
        for (Spatial s = geometry; s != null; s = s.getParent()) {
            for (int i = 0; i < s.getNumControls(); i++) {
                Control control = s.getControl(i);
                if (control instanceof SkinningControl || control instanceof MorphControl
                        || control instanceof SkeletonControl) {
                    control.render(renderManager, viewPort);
                }
            }
        }
    }

    /** Objects that are moved by their shader have a technique that tells how. */
    private static boolean canBeStill(Geometry geometry) {
        Mesh mesh = geometry.getMesh();
        if (geometry instanceof InstancedGeometry || mesh.isAnimated() || mesh.hasMorphTargets()
                || geometry.getWorldMatParamOverrides().size() > 0 || geometry.getMaterial() != null
                && geometry.getMaterial().getMaterialDef().getTechniqueDefs(MotionVectors.TECHNIQUE) != null) {
            return false;
        }
        VertexBuffer position = mesh.getBuffer(VertexBuffer.Type.Position);
        return position != null && position.getUsage() != VertexBuffer.Usage.Stream;
    }

    /**
     * Returns a number that is different after the data of a mesh was changed. It does not
     * matter when the data is uploaded, because another view can do that first, and data that
     * no shader needs waits forever.
     */
    private static long getDataState(Mesh mesh) {
        long state = 0;
        for (VertexBuffer buffer : mesh.getBufferList().getArray()) {
            state += scramble((long) System.identityHashCode(buffer) << 32 | buffer.getUpdateCount() & 0xffffffffL);
        }
        return state;
    }
}
