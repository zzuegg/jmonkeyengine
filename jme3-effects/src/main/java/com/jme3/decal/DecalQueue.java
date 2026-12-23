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
package com.jme3.decal;

import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.material.Material;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The decals that a view port sees in the current frame. Decals add themselves while the
 * scene is culled.
 */
final class DecalQueue {

    private static final Map<ViewPort, DecalQueue> QUEUES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Material, Long> MATERIAL_IDS = new WeakHashMap<>();
    private static long nextMaterialId;
    private static final Comparator<Decal> DRAW_ORDER = (a, b) -> {
        int result = Integer.compare(a.getSortOrder(), b.getSortOrder());
        if (result == 0) {
            // Not by what is visible, which would swap overlapping decals as the camera moves.
            result = Long.compare(a.materialId, b.materialId);
        }
        return result != 0 ? result : Long.compare(a.sequence, b.sequence);
    };

    private final List<Decal> decals = new ArrayList<>();
    private final List<Geometry> excluded = new ArrayList<>();
    private final Set<Light> lights = Collections.newSetFromMap(new IdentityHashMap<>());

    /** False while the effect is disabled. The scene is still drawn then, but nothing empties the queue. */
    private boolean collecting;

    private DecalQueue() {
    }

    /** Starts to collect the decals of a view port. */
    static DecalQueue open(ViewPort viewPort) {
        DecalQueue queue = new DecalQueue();
        QUEUES.put(viewPort, queue);
        return queue;
    }

    /** Stops to collect, unless another effect has taken over the view port. */
    void close(ViewPort viewPort) {
        QUEUES.remove(viewPort, this);
        clear();
        collecting = false;
    }

    /** Returns the queue of a view port, or null if nothing draws its decals. */
    static DecalQueue find(ViewPort viewPort) {
        return QUEUES.get(viewPort);
    }

    /** Returns a number that belongs to a material as long as it exists. */
    static long getId(Material material) {
        synchronized (MATERIAL_IDS) {
            Long id = MATERIAL_IDS.get(material);
            if (id == null) {
                id = nextMaterialId++;
                MATERIAL_IDS.put(material, id);
            }
            return id;
        }
    }

    /** Call before the scene is culled. */
    void begin() {
        clear();
        collecting = true;
    }

    private void clear() {
        decals.clear();
        excluded.clear();
        lights.clear();
    }

    void add(Decal decal) {
        if (collecting) {
            decals.add(decal);
        }
    }

    /** Call after the scene was culled. */
    void finish(RenderQueue queue) {
        collecting = false;
        decals.sort(DRAW_ORDER);
        excluded.clear();
        if (decals.isEmpty()) {
            return;
        }
        GeometryList opaque = queue.getList(Bucket.Opaque);
        for (int i = 0; i < opaque.size(); i++) {
            Geometry geometry = opaque.get(i);
            if (DecalLayers.getExcluded(geometry) != 0) {
                excluded.add(geometry);
            }
        }
    }

    /** Returns the decals in the order in which they cover each other. */
    List<Decal> getDecals() {
        return decals;
    }

    /** Returns the visible opaque objects that do not receive all layers. */
    List<Geometry> getExcluded() {
        return excluded;
    }

    /** Collects the lights that light the decals. */
    void getLights(LightList result) {
        result.clear();
        lights.clear();
        LightList previous = null;
        for (int i = 0; i < decals.size(); i++) {
            LightList list = decals.get(i).getWorldLightList();
            if (previous != null && isSame(previous, list)) {
                continue;
            }
            previous = list;
            for (int k = 0; k < list.size(); k++) {
                Light light = list.get(k);
                if (light.isEnabled() && lights.add(light)) {
                    result.add(light);
                }
            }
        }
    }

    private static boolean isSame(LightList a, LightList b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i) != b.get(i)) {
                return false;
            }
        }
        return true;
    }
}
