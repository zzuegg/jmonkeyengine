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
package com.jme3.editor;

import com.jme3.decal.Decal;
import com.jme3.post.technique.FlatMirror;
import com.jme3.post.technique.PlanarReflections;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.terrain.Terrain;
import com.jme3.terrain.vegetation.Vegetation;
import java.util.Map;
import java.util.WeakHashMap;

/** Turns flat objects into mirrors. */
final class Mirrors {

    /** Those that were switched off. Undo brings back the same ones, because files can have settings in them. */
    private final Map<Spatial, FlatMirror> removed = new WeakHashMap<>();

    static boolean isPossible(Spatial item) {
        return item instanceof Geometry || item instanceof Node && !(item instanceof Decal
                || item instanceof Terrain || item instanceof Vegetation || item instanceof LightHandle);
    }

    static boolean isMirror(Spatial item) {
        return item.getControl(FlatMirror.class) != null;
    }

    /** Tells whether the lighting settings show mirrors. */
    static boolean isShown(FrameGraph graph) {
        PlanarReflections technique = graph == null ? null : graph.getTechnique(PlanarReflections.class);
        return technique != null && technique.isEnabled();
    }

    void set(Spatial item, boolean mirror) {
        FlatMirror now = item.getControl(FlatMirror.class);
        if (mirror && now == null) {
            FlatMirror before = removed.remove(item);
            item.addControl(before == null ? new FlatMirror() : before);
        } else if (!mirror && now != null) {
            item.removeControl(now);
            removed.put(item, now);
        }
    }

    /** Lets the engine find the mirrors of a scene that is edited, where no controls run. */
    static void update(Spatial scene) {
        scene.depthFirstTraversal(part -> {
            FlatMirror mirror = part.getControl(FlatMirror.class);
            if (mirror != null) {
                mirror.update(0);
            }
        });
    }
}
