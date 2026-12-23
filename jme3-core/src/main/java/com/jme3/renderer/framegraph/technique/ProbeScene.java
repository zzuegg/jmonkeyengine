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
import com.jme3.material.Material;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.util.SafeArrayList;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * All objects that can reflect light, also those outside of the view, and what has changed
 * among them.
 */
final class ProbeScene {

    /** How far an object can move before it is reported, as a part of its radius. */
    private static final float SMALL_STEP = 0.25f;

    /** An opaque object. */
    static final class Item {
        final Geometry geometry;
        final Matrix4f transform = new Matrix4f();
        Mesh mesh;
        Material material;
        /** The world bounds. The extent is infinite if there are none. */
        final Vector3f center = new Vector3f();
        final Vector3f extent = new Vector3f();
        float radius;
        long seen = -1;
        /** Whether the controls that deform the mesh have run in this frame. */
        boolean deformed;
        /** Different for each object and each of its states. */
        long state;
        /** The center when a change was last reported. */
        private final Vector3f reported = new Vector3f();
        private boolean moving;

        Item(Geometry geometry) {
            this.geometry = geometry;
        }
    }

    /** A place where something has moved, appeared or disappeared. */
    static final class Change {
        final Vector3f center;
        final float radius;

        Change(Vector3f center, float radius) {
            this.center = center.clone();
            this.radius = radius;
        }
    }

    final List<Item> items = new ArrayList<>();
    final List<Geometry> sky = new ArrayList<>();
    final List<Change> changes = new ArrayList<>();
    /** Changes whenever an object does. */
    long state;

    private final Map<Geometry, Item> known = new IdentityHashMap<>();
    private long nextState = 1;
    private long frame;

    void update(ViewPort viewPort) {
        items.clear();
        sky.clear();
        changes.clear();
        state = 0;
        frame++;
        List<Spatial> scenes = viewPort.getScenes();
        for (int i = 0; i < scenes.size(); i++) {
            collect(scenes.get(i));
        }
        if (known.size() > items.size()) {
            Iterator<Item> iterator = known.values().iterator();
            while (iterator.hasNext()) {
                Item item = iterator.next();
                if (item.seen != frame) {
                    changes.add(new Change(item.center, item.radius));
                    iterator.remove();
                }
            }
        }
        // Fewer changes of the shader.
        items.sort(Comparator.comparingInt(item -> item.geometry.getMaterial().getSortId()));
    }

    /**
     * Forgets the objects of the last frame.
     */
    void clear() {
        items.clear();
        sky.clear();
        known.clear();
    }

    private void collect(Spatial spatial) {
        if (spatial.getCullHint() == Spatial.CullHint.Always) {
            return;
        }
        if (spatial instanceof Node) {
            SafeArrayList<Spatial> children = (SafeArrayList<Spatial>) ((Node) spatial).getChildren();
            for (Spatial child : children.getArray()) {
                collect(child);
            }
        } else if (spatial instanceof Geometry) {
            Geometry geometry = (Geometry) spatial;
            if (geometry.isGrouped() || geometry.getMaterial() == null || geometry.getMesh() == null) {
                return;
            }
            Bucket bucket = geometry.getQueueBucket();
            if (bucket == Bucket.Sky) {
                sky.add(geometry);
            } else if (bucket == Bucket.Opaque || bucket == Bucket.Inherit) {
                add(geometry);
            }
        }
    }

    private void add(Geometry geometry) {
        Item item = known.get(geometry);
        Matrix4f transform = geometry.getWorldMatrix();
        boolean isNew = item == null;
        if (isNew) {
            item = new Item(geometry);
            known.put(geometry, item);
        }
        if (isNew || item.mesh != geometry.getMesh() || item.material != geometry.getMaterial()
                || !item.transform.equals(transform)) {
            boolean onlyMoved = !isNew && item.mesh == geometry.getMesh() && item.material == geometry.getMaterial();
            item.mesh = geometry.getMesh();
            item.material = geometry.getMaterial();
            item.transform.set(transform);
            item.state = scramble(nextState++);
            measure(item, geometry.getWorldBound());
            // Small steps are collected, so that slow objects do not keep all probes busy.
            item.moving = true;
            if (!onlyMoved || item.center.distance(item.reported) > item.radius * SMALL_STEP) {
                report(item, isNew);
            }
        } else {
            if (item.moving) {
                report(item, false);
            }
            // Instances and animated meshes can change their bounds alone.
            measure(item, geometry.getWorldBound());
        }
        item.seen = frame;
        item.deformed = false;
        state += item.state;
        items.add(item);
    }

    private void report(Item item, boolean isNew) {
        if (!isNew) {
            changes.add(new Change(item.reported, item.radius));
        }
        changes.add(new Change(item.center, item.radius));
        item.reported.set(item.center);
        item.moving = false;
    }

    private static void measure(Item item, BoundingVolume bound) {
        item.center.set(0f, 0f, 0f);
        item.extent.set(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY);
        item.radius = Float.POSITIVE_INFINITY;
        if (bound instanceof BoundingBox) {
            item.center.set(bound.getCenter());
            ((BoundingBox) bound).getExtent(item.extent);
            item.radius = item.extent.length();
        } else if (bound instanceof BoundingSphere) {
            float radius = ((BoundingSphere) bound).getRadius();
            item.center.set(bound.getCenter());
            item.extent.set(radius, radius, radius);
            item.radius = radius;
        }
    }

    /** Spreads the bits, so that sums of different sets differ. */
    private static long scramble(long value) {
        value = (value ^ value >>> 30) * 0xbf58476d1ce4e5b9L;
        value = (value ^ value >>> 27) * 0x94d049bb133111ebL;
        return value ^ value >>> 31;
    }
}
