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

import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;

/**
 * How the view shows the scene: its lighting, the grid, and light for scenes
 * that have none. None of it becomes a part of the scene.
 */
final class SceneLook {

    private final SceneDocument document;
    private final ViewPort viewPort;
    private final FrameGraph graph;
    private final GridTechnique grid = new GridTechnique();
    private final DirectionalLight studioSun = new DirectionalLight(new Vector3f(0.7f, -1, -0.3f).normalizeLocal(),
            ColorRGBA.White.mult(2.2f));
    private final AmbientLight studioAmbient = new AmbientLight(new ColorRGBA(0.45f, 0.48f, 0.55f, 1));
    private boolean modern = true;
    private boolean studio = true;
    private boolean studioShown;
    private DirectionalLight sun;

    SceneLook(SceneDocument document, ViewPort viewPort, AssetManager assetManager) {
        this.document = document;
        this.viewPort = viewPort;
        studioSun.setName("Studio sun");
        graph = new FrameGraph(assetManager);
        viewPort.setBackgroundColor(new ColorRGBA(0.02f, 0.022f, 0.027f, 1));
        graph.setTechnique(RenderSlots.FINISHING, grid);
        setModern(true);
        viewPort.setPipeline(graph);
    }

    boolean isModern() {
        return modern;
    }

    /** Chooses between all effects of a modern game, and the plain colors of the materials. */
    void setModern(boolean modern) {
        this.modern = modern;
        sun = null;
        if (modern) {
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
            graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, new GroundTruthAmbientOcclusion());
            graph.setTechnique(RenderSlots.BLOOM, new MipBloom());
            graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        } else {
            graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
            graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, null);
            graph.setTechnique(RenderSlots.BLOOM, null);
            graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping(ToneMapping.Curve.CLAMP));
        }
        graph.setTechnique(RenderSlots.SHADOWS, null);
        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
        if (modern) {
            updateShadows(true);
        }
    }

    void setGridShown(boolean shown) {
        grid.setShown(shown);
    }

    /** Chooses whether scenes without lights are lit. */
    void setStudio(boolean on) {
        studio = on;
    }

    /** Tells whether the light in the picture is not a part of the scene. */
    boolean isStudioShown() {
        return studioShown;
    }

    /** Follows the lights of the scene. Call it once a frame. */
    void update() {
        boolean wanted = studio && document.getHandles().isEmpty();
        if (wanted != studioShown) {
            studioShown = wanted;
            for (Light light : new Light[]{studioSun, studioAmbient}) {
                if (wanted) {
                    document.getStage().addLight(light);
                } else {
                    document.getStage().removeLight(light);
                }
            }
        }
        if (modern) {
            updateShadows(false);
        }
    }

    private void updateShadows(boolean always) {
        DirectionalLight now = studioShown ? studioSun : null;
        for (LightHandle handle : document.getHandles()) {
            if (now == null && handle.getLight() instanceof DirectionalLight && handle.getLight().isEnabled()) {
                now = (DirectionalLight) handle.getLight();
            }
        }
        if (now != sun || always) {
            sun = now;
            graph.setTechnique(RenderSlots.SHADOWS, new LampShadows());
            if (sun != null) {
                graph.addTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
            }
        }
    }
}
