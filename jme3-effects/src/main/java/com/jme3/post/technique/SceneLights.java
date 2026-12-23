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
package com.jme3.post.technique;

import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Finds the lights of a scene, also those of nodes without visible objects.
 * <p>
 * The scene graph doesn't tell when a light is added somewhere. So this looks at the whole
 * scene again and again. In large scenes one round takes some frames, and a new light can
 * be found that much later. Known lights are up to date in every frame.
 */
final class SceneLights {

    /** How many objects are visited per frame. */
    private static final int OBJECTS_PER_FRAME = 4096;

    /** The objects that have lights of their own. */
    private final List<Spatial> owners = new ArrayList<>();
    private final Set<Spatial> known = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Light> found = Collections.newSetFromMap(new IdentityHashMap<>());
    /** What is still to be visited in this round. */
    private final ArrayDeque<Spatial> open = new ArrayDeque<>();

    /**
     * Finds the lights that are enabled. Lights of objects that are always culled are off.
     *
     * @param scenes the roots of the scene (not null)
     * @param result where to add the lights, each one once (not null)
     */
    void collect(List<Spatial> scenes, List<Light> result) {
        // One round at most, however small the scene is.
        if (open.isEmpty()) {
            open.addAll(scenes);
        }
        for (int i = 0; i < OBJECTS_PER_FRAME && !open.isEmpty(); i++) {
            Spatial spatial = open.pop();
            if (spatial.getLocalLightList().size() > 0 && known.add(spatial)) {
                owners.add(spatial);
            }
            if (spatial instanceof Node) {
                List<Spatial> children = ((Node) spatial).getChildren();
                for (int k = 0; k < children.size(); k++) {
                    open.push(children.get(k));
                }
            }
        }

        found.clear();
        for (int k = 0; k < owners.size(); k++) {
            Spatial owner = owners.get(k);
            if (owner.getLocalLightList().size() == 0 || !isInScene(owner, scenes)) {
                known.remove(owner);
                owners.remove(k--);
                continue;
            }
            if (owner.getCullHint() == CullHint.Always) {
                continue;
            }
            LightList list = owner.getLocalLightList();
            for (int i = 0; i < list.size(); i++) {
                Light light = list.get(i);
                if (light.isEnabled() && found.add(light)) {
                    result.add(light);
                }
            }
        }
    }

    private static boolean isInScene(Spatial spatial, List<Spatial> scenes) {
        Spatial root = spatial;
        while (root != null && !scenes.contains(root)) {
            root = root.getParent();
        }
        return root != null;
    }
}
