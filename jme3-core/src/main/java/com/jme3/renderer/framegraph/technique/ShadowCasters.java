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

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.bounding.BoundingVolume;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.SunShadows;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.OpaqueComparator;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.util.SafeArrayList;
import com.jme3.util.TempVars;
import java.util.List;

/**
 * Finds the objects that cast shadows into each cascade of {@link CascadedSunShadows}, and
 * which of them do not change.
 */
final class ShadowCasters {

    /** How many frames an object must stay the same to count as static. */
    static final int STILL_FRAMES = 20;

    /** Objects that move, or all objects if none are cached. */
    final GeometryList[] moving = new GeometryList[SunShadows.MAX_CASCADES];
    final GeometryList[] still = new GeometryList[SunShadows.MAX_CASCADES];
    /** Changes when a different set of static objects is in a cascade. */
    final long[] stillState = new long[SunShadows.MAX_CASCADES];
    /** The depth of the object closest to the sun. */
    double nearest;

    private final CasterHistory history = new CasterHistory(1);
    private ShadowCascades cascades;
    private boolean findStill;
    /** Receives all objects too, or null. */
    private SunShadowTiles tiles;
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
     * @param tiles receives all objects too, or null
     */
    void update(ViewPort viewPort, RenderManager renderManager, ShadowCascades cascades, boolean findStill,
            SunShadowTiles tiles) {
        this.tiles = tiles;
        this.viewPort = viewPort;
        this.renderManager = renderManager;
        this.cascades = cascades;
        this.findStill = findStill;
        clear();
        nearest = Double.POSITIVE_INFINITY;
        history.beginFrame();
        List<Spatial> scenes = viewPort.getScenes();
        for (int i = 0; i < scenes.size(); i++) {
            collect(scenes.get(i));
        }
        if (findStill || tiles != null) {
            history.endFrame();
        } else {
            history.clear();
        }
        this.viewPort = null;
        this.tiles = null;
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
        history.clear();
    }

    private void collect(Spatial spatial) {
        BoundingVolume bound = spatial.getWorldBound();
        if (bound == null || spatial.getCullHint() == Spatial.CullHint.Always) {
            return;
        }
        boolean bounded = measure(bound);
        boolean inReach = tiles != null && (!bounded || tiles.isInReach(x, y, z, extentX, extentY, extentZ));
        // The largest cascade contains the others.
        if (bounded && !inReach && !touches(cascades.count - 1)) {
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
                add(geometry, bounded, inReach);
            }
        }
    }

    private void add(Geometry geometry, boolean bounded, boolean inReach) {
        boolean used = false;
        CasterHistory.Entry entry = null;
        if (inReach) {
            used = true;
            entry = observe(geometry);
            tiles.addCaster(geometry, x, y, bounded ? z - extentZ : Double.POSITIVE_INFINITY,
                    bounded ? extentX : Double.POSITIVE_INFINITY, bounded ? extentY : Double.POSITIVE_INFINITY,
                    entry == null ? history.createState() : entry.state);
        }
        for (int i = 0; i < cascades.count; i++) {
            // Something smaller than half a texel only causes flicker.
            if (bounded && !(touches(i) && Math.max(extentX, extentY) >= cascades.texelSize[i] * 0.25)) {
                continue;
            }
            if (!used) {
                used = true;
                entry = observe(geometry);
            }
            if (bounded) {
                nearest = Math.min(nearest, z - extentZ);
            }
            if (findStill && entry != null && entry.stillFrames >= STILL_FRAMES) {
                still[i].add(geometry);
                stillState[i] += CasterHistory.scramble(entry.state);
            } else {
                moving[i].add(geometry);
            }
        }
    }

    /** Returns what is known about an object, or null if it can change without notice. */
    private CasterHistory.Entry observe(Geometry geometry) {
        CasterHistory.updateDeformation(geometry, renderManager, viewPort);
        return findStill || tiles != null ? history.update(geometry) : null;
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
