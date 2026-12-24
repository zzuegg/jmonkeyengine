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
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.RayTracedAmbientOcclusion;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.scene.Node;
import com.jme3.system.JmeSystem;
import com.jme3.system.NullRenderer;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks that the lighting settings of a scene only change when the user changes them. */
public class SceneLightingTest {

    private static AssetManager assetManager;

    private SceneDocument document;
    private SceneLook look;
    private Node root;

    @BeforeAll
    static void createAssetManager() {
        assetManager = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
    }

    @BeforeEach
    void setUp() {
        root = new Node("Scene");
        document = new SceneDocument();
        document.open(root, null, List.of(), null);
        look = new SceneLook(document, new ViewPort("View", new Camera(8, 8)), new RenderManager(new NullRenderer()),
                assetManager, LightProbe::new, sky -> new LightProbe());
    }

    private DirectionalLight addSun(String name) {
        DirectionalLight sun = new DirectionalLight(new Vector3f(1, -1, 0).normalizeLocal());
        sun.setName(name);
        root.addLight(sun);
        document.update();
        return sun;
    }

    private void frame() {
        look.update();
    }

    @Test
    void undoBringsBackFallbacksOrderAndValues() {
        FrameGraph graph = new FrameGraph(assetManager);
        DeferredLighting deferred = new DeferredLighting();
        graph.setTechnique(RenderSlots.LIGHTING, deferred, new ForwardPlusLighting());
        graph.addTechnique(RenderSlots.AMBIENT_OCCLUSION, new RayTracedAmbientOcclusion(),
                new GroundTruthAmbientOcclusion());
        CascadedSunShadows sun = new CascadedSunShadows(new DirectionalLight());
        graph.addTechnique(RenderSlots.SHADOWS, sun);
        graph.addTechnique(RenderSlots.SHADOWS, new LampShadows());
        MipBloom bloom = new MipBloom();
        bloom.setIntensity(0.3f);
        bloom.setEnabled(false);
        graph.setTechnique(RenderSlots.BLOOM, bloom);

        TechniqueChoices before = new TechniqueChoices(graph);
        graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
        graph.removeTechnique(graph.getTechnique(GroundTruthAmbientOcclusion.class));
        graph.removeTechnique(sun);
        bloom.setEnabled(true);
        assertFalse(before.isSame(new TechniqueChoices(graph)));
        before.restore();
        assertTrue(before.isSame(new TechniqueChoices(graph)));
        assertSame(deferred, before.getWanted(RenderSlots.LIGHTING));
        assertNotNull(graph.getTechnique(ForwardPlusLighting.class));
        assertNotNull(graph.getTechnique(RayTracedAmbientOcclusion.class));
        assertFalse(bloom.isEnabled());
        assertEquals(0.3f, bloom.getIntensity());
    }

    @Test
    void theChosenSunStaysChosen() {
        addSun("fill");
        DirectionalLight sun = addSun("sun");
        FrameGraph graph = look.create();
        CascadedSunShadows shadows = graph.getTechnique(CascadedSunShadows.class);
        shadows.setLight(sun);
        document.setLighting(graph);
        frame();
        assertSame(sun, shadows.getLight());
        sun.setEnabled(false);
        frame();
        look.release();
        assertSame(sun, shadows.getLight());
        assertNull(graph.getTechnique(GridTechnique.class));
    }

    @Test
    void theStudioLightIsNotSaved() {
        FrameGraph graph = look.create();
        CascadedSunShadows shadows = graph.getTechnique(CascadedSunShadows.class);
        DirectionalLight placeholder = shadows.getLight();
        document.setLighting(graph);
        frame();
        assertEquals("Studio sun", shadows.getLight().getName());
        look.release();
        assertSame(placeholder, shadows.getLight());
        // As soon as there is a sun, the shadows belong to it.
        frame();
        DirectionalLight sun = addSun("sun");
        frame();
        assertSame(sun, shadows.getLight());
        look.release();
        assertSame(sun, shadows.getLight());
    }

    @Test
    void aSunThatAGameAddsLaterIsKept() {
        addSun("fill");
        DirectionalLight ofGame = new DirectionalLight();
        FrameGraph graph = look.create();
        CascadedSunShadows shadows = graph.getTechnique(CascadedSunShadows.class);
        shadows.setLight(ofGame);
        document.setLighting(graph);
        frame();
        assertEquals("fill", shadows.getLight().getName());
        look.release();
        assertSame(ofGame, shadows.getLight());
    }
}
