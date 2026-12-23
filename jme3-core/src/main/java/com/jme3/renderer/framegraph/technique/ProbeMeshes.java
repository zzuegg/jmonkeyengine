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

import com.jme3.anim.crowd.CrowdNode;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.scene.Geometry;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.instancing.InstancedNode;
import java.util.ArrayList;
import java.util.List;

/**
 * Brings objects up to date that the camera does not see. The engine only skins such models
 * and collects such instances while they are in view.
 */
final class ProbeMeshes {

    private final List<InstancedGeometry> instanced = new ArrayList<>();

    /**
     * Call it before an object is drawn.
     */
    void prepare(ProbeScene.Item item, PassContext context) {
        if (!item.deformed) {
            CasterHistory.updateDeformation(item.geometry, context.getRenderManager(), context.getViewPort());
            item.deformed = true;
        }
        Geometry geometry = item.geometry;
        if (geometry instanceof InstancedGeometry && !instanced.contains(geometry)
                && (geometry.getParent() instanceof InstancedNode || geometry.getParent() instanceof CrowdNode)) {
            // All of them, for all sides of all probes.
            ((InstancedGeometry) geometry).updateInstances(null);
            instanced.add((InstancedGeometry) geometry);
        }
    }

    /**
     * Prepares the instances for the camera of the view again. Call it at the end of a pass.
     */
    void restore(PassContext context) {
        for (int i = 0; i < instanced.size(); i++) {
            instanced.get(i).updateInstances(context.getViewPort().getCamera());
        }
        instanced.clear();
    }
}
