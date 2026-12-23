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
import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.bounding.BoundingVolume;
import com.jme3.material.Material;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.SunShadows;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.OpaqueComparator;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.control.Control;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.util.SafeArrayList;
import com.jme3.util.TempVars;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Finds the objects that cast shadows into each cascade of {@link CascadedSunShadows}, and
 * which of them do not change.
 */
final class ShadowCasters {

    /** How many frames an object must stay the same to count as static. */
    static final int STILL_FRAMES = 20;

    /** What an object looked like in the previous frame. */
    private static final class History {
        final Matrix4f transform = new Matrix4f();
        Mesh mesh;
        Material material;
        int lod;
        int stillFrames;
        /** Different for each object and each of its states. */
        long state;
        long seen;
    }

    /** Objects that move, or all objects if none are cached. */
    final GeometryList[] moving = new GeometryList[SunShadows.MAX_CASCADES];
    final GeometryList[] still = new GeometryList[SunShadows.MAX_CASCADES];
    /** Changes when a different set of static objects is in a cascade. */
    final long[] stillState = new long[SunShadows.MAX_CASCADES];
    /** The depth of the object closest to the sun. */
    double nearest;

    private final Map<Geometry, History> histories = new IdentityHashMap<>();
    private long nextState = 1;
    private long frame;
    private ShadowCascades cascades;
    private boolean findStill;
    private RenderManager renderManager;
    private ViewPort viewPort;
    // The bounds of the object that is being looked at, in the space of the light.
    private double x;
    private double y;
    private double z;
    private double extentX;
    private double extentY;
    private double extentZ;

    ShadowCasters() {
        for (int i = 0; i < moving.length; i++) {
            moving[i] = new GeometryList(new OpaqueComparator());
            still[i] = new GeometryList(new OpaqueComparator());
        }
    }

    /**
     * Collects the objects of a view port.
     *
     * @param findStill true to separate objects that do not change
     */
    void update(ViewPort viewPort, RenderManager renderManager, ShadowCascades cascades, boolean findStill) {
        this.viewPort = viewPort;
        this.renderManager = renderManager;
        this.cascades = cascades;
        this.findStill = findStill;
        clear();
        nearest = Double.POSITIVE_INFINITY;
        frame++;
        List<Spatial> scenes = viewPort.getScenes();
        for (int i = 0; i < scenes.size(); i++) {
            collect(scenes.get(i));
        }
        if (!findStill) {
            histories.clear();
        } else {
            Iterator<History> iterator = histories.values().iterator();
            while (iterator.hasNext()) {
                if (iterator.next().seen != frame) {
                    iterator.remove();
                }
            }
        }
        this.viewPort = null;
    }

    /**
     * Lets go of the objects of the last frame.
     */
    void clear() {
        for (int i = 0; i < moving.length; i++) {
            moving[i].clear();
            still[i].clear();
            stillState[i] = 0;
        }
    }

    /**
     * Makes all objects count as changed.
     */
    void forgetHistory() {
        histories.clear();
    }

    private void collect(Spatial spatial) {
        BoundingVolume bound = spatial.getWorldBound();
        if (bound == null || spatial.getCullHint() == Spatial.CullHint.Always) {
            return;
        }
        boolean bounded = measure(bound);
        // The largest cascade contains the others.
        if (bounded && !touches(cascades.count - 1)) {
            return;
        }
        if (spatial instanceof Node) {
            SafeArrayList<Spatial> children = (SafeArrayList<Spatial>) ((Node) spatial).getChildren();
            for (Spatial child : children.getArray()) {
                collect(child);
            }
        } else if (spatial instanceof Geometry) {
            Geometry geometry = (Geometry) spatial;
            ShadowMode mode = geometry.getShadowMode();
            if ((mode == ShadowMode.Cast || mode == ShadowMode.CastAndReceive) && !geometry.isGrouped()) {
                add(geometry, bounded);
            }
        }
    }

    private void add(Geometry geometry, boolean bounded) {
        boolean used = false;
        History history = null;
        for (int i = 0; i < cascades.count; i++) {
            // Something smaller than half a texel only causes flicker.
            if (bounded && (!touches(i) || Math.max(extentX, extentY) < cascades.texelSize[i] * 0.25)) {
                continue;
            }
            if (!used) {
                used = true;
                updateDeformation(geometry, renderManager, viewPort);
                if (findStill) {
                    history = updateHistory(geometry);
                }
                if (bounded) {
                    nearest = Math.min(nearest, z - extentZ);
                }
            }
            if (history != null && history.stillFrames >= STILL_FRAMES) {
                still[i].add(geometry);
                stillState[i] += scramble(history.state);
            } else {
                moving[i].add(geometry);
            }
        }
    }

    /** Spreads the bits, so that sums of different sets differ. */
    private static long scramble(long value) {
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

    private History updateHistory(Geometry geometry) {
        if (!canBeStill(geometry)) {
            return null;
        }
        History history = histories.get(geometry);
        if (history == null) {
            history = new History();
            histories.put(geometry, history);
        }
        Matrix4f transform = geometry.getWorldMatrix();
        if (history.seen != frame - 1 || history.mesh != geometry.getMesh()
                || history.material != geometry.getMaterial() || history.lod != geometry.getLodLevel()
                || !history.transform.equals(transform) || hasNewData(geometry.getMesh())) {
            history.mesh = geometry.getMesh();
            history.material = geometry.getMaterial();
            history.lod = geometry.getLodLevel();
            history.transform.set(transform);
            history.stillFrames = 0;
            history.state = nextState++;
        } else {
            history.stillFrames++;
        }
        history.seen = frame;
        return history;
    }

    private static boolean canBeStill(Geometry geometry) {
        Mesh mesh = geometry.getMesh();
        if (geometry instanceof InstancedGeometry || mesh.isAnimated() || mesh.hasMorphTargets()
                || geometry.getWorldMatParamOverrides().size() > 0) {
            return false;
        }
        VertexBuffer position = mesh.getBuffer(VertexBuffer.Type.Position);
        return position != null && position.getUsage() != VertexBuffer.Usage.Stream;
    }

    private static boolean hasNewData(Mesh mesh) {
        for (VertexBuffer buffer : mesh.getBufferList().getArray()) {
            if (buffer.isUpdateNeeded()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Computes bounds in the space of the light.
     *
     * @return false if the volume has no useful bounds
     */
    private boolean measure(BoundingVolume bound) {
        Vector3f center = bound.getCenter();
        x = ShadowCascades.dot(cascades.right, center.x, center.y, center.z);
        y = ShadowCascades.dot(cascades.up, center.x, center.y, center.z);
        z = ShadowCascades.dot(cascades.direction, center.x, center.y, center.z);
        if (bound instanceof BoundingBox) {
            BoundingBox box = (BoundingBox) bound;
            TempVars vars = TempVars.get();
            Vector3f extent = box.getExtent(vars.vect1);
            extentX = project(cascades.right, extent);
            extentY = project(cascades.up, extent);
            extentZ = project(cascades.direction, extent);
            vars.release();
        } else if (bound instanceof BoundingSphere) {
            extentX = ((BoundingSphere) bound).getRadius();
            extentY = extentX;
            extentZ = extentX;
        } else {
            return false;
        }
        double sum = x + y + z + extentX + extentY + extentZ;
        return !Double.isNaN(sum) && !Double.isInfinite(sum);
    }

    private static double project(Vector3f axis, Vector3f extent) {
        return Math.abs(axis.x) * extent.x + Math.abs(axis.y) * extent.y + Math.abs(axis.z) * extent.z;
    }

    /**
     * Tests whether the measured bounds can cast a shadow into a cascade.
     */
    private boolean touches(int cascade) {
        double half = cascades.halfSize[cascade];
        return Math.abs(x - cascades.centerX[cascade]) - extentX < half
                && Math.abs(y - cascades.centerY[cascade]) - extentY < half
                && z - extentZ < cascades.farDepth;
    }
}
