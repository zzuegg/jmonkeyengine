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

import com.jme3.bounding.BoundingBox;
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.light.LightProbe;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.util.TempVars;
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
    private static final int MAX_PROBES = 3;
    private static final Comparator<Decal> DRAW_ORDER = (a, b) -> {
        int result = Integer.compare(a.getSortOrder(), b.getSortOrder());
        if (result == 0) {
            // Not by what is visible, which would swap overlapping decals as the camera moves.
            result = a.materialOrder.compareTo(b.materialOrder);
        }
        return result != 0 ? result : Long.compare(a.sequence, b.sequence);
    };

    private final List<Decal> decals = new ArrayList<>();
    private final List<Geometry> excluded = new ArrayList<>();
    private final Set<Light> lights = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<LightProbe> probes = new ArrayList<>();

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

    /** Call before the scene is culled. */
    void begin() {
        clear();
        collecting = true;
    }

    private void clear() {
        decals.clear();
        excluded.clear();
        lights.clear();
        probes.clear();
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

    /**
     * Collects the lights that light the decals. All decals are lit together, so this has the
     * lights of all of them. Shaders use up to three light probes. If there are more, these are
     * the ones that reach the most decals.
     */
    void getLights(LightList result) {
        result.clear();
        lights.clear();
        probes.clear();
        LightList previous = null;
        for (int i = 0; i < decals.size(); i++) {
            LightList list = decals.get(i).getWorldLightList();
            if (previous != null && isSame(previous, list)) {
                continue;
            }
            previous = list;
            for (int k = 0; k < list.size(); k++) {
                Light light = list.get(k);
                if (!light.isEnabled() || !lights.add(light)) {
                    continue;
                }
                if (!(light instanceof LightProbe)) {
                    result.add(light);
                } else if (((LightProbe) light).isReady()) {
                    probes.add((LightProbe) light);
                }
            }
        }
        if (probes.size() > MAX_PROBES) {
            Map<LightProbe, Integer> reached = new IdentityHashMap<>();
            for (LightProbe probe : probes) {
                reached.put(probe, countReached(probe));
            }
            probes.sort((a, b) -> Integer.compare(reached.get(b), reached.get(a)));
        }
        for (int i = 0; i < probes.size() && i < MAX_PROBES; i++) {
            result.add(probes.get(i));
        }
    }

    private int countReached(LightProbe probe) {
        int count = 0;
        TempVars vars = TempVars.get();
        try {
            for (int i = 0; i < decals.size(); i++) {
                if (probe.intersectsBox((BoundingBox) decals.get(i).getWorldBound(), vars)) {
                    count++;
                }
            }
        } finally {
            vars.release();
        }
        return count;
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
