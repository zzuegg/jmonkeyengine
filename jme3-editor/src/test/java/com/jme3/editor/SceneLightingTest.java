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
import com.jme3.asset.plugins.FileLocator;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.CloudsTechnique;
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.FlatMirror;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.HeightFog;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.PlanarReflections;
import com.jme3.post.technique.RayTracedAmbientOcclusion;
import com.jme3.post.technique.ScreenSpaceReflections;
import com.jme3.post.technique.TechniqueCatalog;
import com.jme3.post.technique.VolumetricLight;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.control.BillboardControl;
import com.jme3.scene.shape.Quad;
import com.jme3.system.JmeSystem;
import com.jme3.system.NullRenderer;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Checks that the lighting settings of a scene only change when the user changes them. */
public class SceneLightingTest {

    @TempDir
    static Path folder;
    private static AssetManager assetManager;

    private SceneDocument document;
    private SceneLook look;
    private Node root;

    @BeforeAll
    static void createAssetManager() {
        assetManager = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        assetManager.registerLocator(folder.toString(), FileLocator.class);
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
    void everyChoiceIsFoundSavedAndUndone() throws Exception {
        TechniqueStages stages = new TechniqueStages();
        FrameGraph graph = look.create();
        document.setLighting(graph);
        Quality[] qualities = Quality.values();
        int count = 0;
        for (RenderSlot slot : stages.getCatalog().getSlots()) {
            for (TechniqueCatalog.Choice choice : stages.getCatalog().getChoices(slot)) {
                TechniqueChoices before = new TechniqueChoices(graph);
                stages.use(graph, slot, choice);
                RenderTechnique now = stages.getMain(new TechniqueChoices(graph), slot);
                assertSame(choice, stages.find(slot, now), choice.toString());
                now.setQuality(qualities[count++ % qualities.length]);
                graph.setQuality(qualities[count % qualities.length]);
                for (TechniqueStages.Value value : TechniqueStages.getValues(now)) {
                    float old = value.get();
                    value.set(Double.MAX_VALUE);
                    value.set(-Double.MAX_VALUE);
                    value.set(old);
                    assertEquals(old, value.get(), 1e-6f, choice + " " + value.getName());
                }
                // Undo and redo
                TechniqueChoices after = new TechniqueChoices(graph);
                before.restore();
                assertTrue(before.isSame(new TechniqueChoices(graph)), choice.toString());
                after.restore();
                look.release();
                SceneFiles files = new SceneFiles(assetManager);
                files.save(root, folder.resolve("Stage.j3o"), List.of());
                FrameGraph read = SceneDocument.lightingOf(files.open("Stage.j3o").scene);
                RenderTechnique same = stages.getMain(new TechniqueChoices(read), slot);
                assertSame(choice, stages.find(slot, same), choice.toString());
                assertEquals(now.getQuality(), same.getQuality());
                assertTrue(same.hasOwnQuality());
                assertEquals(graph.getQuality(), read.getQuality());
                assetManager.clearCache();
            }
        }
        assertTrue(count > 35);
    }

    @Test
    void theNextTechniqueKeepsTheValues() {
        TechniqueStages stages = new TechniqueStages();
        FrameGraph graph = look.create();
        TechniqueCatalog catalog = stages.getCatalog();
        CloudsTechnique clouds = new CloudsTechnique(new Atmosphere(assetManager));
        graph.addTechnique(RenderSlots.VOLUMETRICS, clouds);
        stages.use(graph, RenderSlots.VOLUMETRICS, catalog.find(RenderSlots.VOLUMETRICS, "Volumetric light"));
        VolumetricLight light = graph.getTechnique(VolumetricLight.class);
        light.setColor(ColorRGBA.Red);
        light.setDensity(0.2f);
        light.setHeightFog(0.3f, 4, 6);
        light.setQuality(Quality.ULTRA);
        stages.use(graph, RenderSlots.VOLUMETRICS, catalog.find(RenderSlots.VOLUMETRICS, "Height fog"));
        assertNull(graph.getTechnique(VolumetricLight.class));
        HeightFog fog = graph.getTechnique(HeightFog.class);
        assertEquals(ColorRGBA.Red, fog.getColor());
        assertEquals(0.2f, fog.getDensity());
        assertEquals(0.3f, fog.getHeightFogDensity());
        assertEquals(4, fog.getHeightFogGround());
        assertEquals(6, fog.getHeightFogFalloff());
        assertEquals(Quality.ULTRA, fog.getQuality());
        stages.use(graph, RenderSlots.VOLUMETRICS, null);
        // They belong to the sky.
        assertEquals(List.of(clouds), new TechniqueChoices(graph).getAllWanted(RenderSlots.VOLUMETRICS));
    }

    @Test
    void rayTracingHasAReplacement() {
        TechniqueStages stages = new TechniqueStages();
        FrameGraph graph = look.create();
        graph.getTechnique(GroundTruthAmbientOcclusion.class).setRadius(3);
        stages.use(graph, RenderSlots.AMBIENT_OCCLUSION,
                stages.getCatalog().find(RenderSlots.AMBIENT_OCCLUSION, "Ray traced"));
        assertEquals(3, graph.getTechnique(RayTracedAmbientOcclusion.class).getRadius());
        assertEquals(3, graph.getTechnique(GroundTruthAmbientOcclusion.class).getRadius());
    }

    @Test
    void whatFillsTheGapsIsNotTheMainTechnique() {
        TechniqueStages stages = new TechniqueStages();
        FrameGraph graph = look.create();
        graph.addTechnique(RenderSlots.REFLECTIONS, new ScreenSpaceReflections());
        PlanarReflections mirrors = new PlanarReflections();
        graph.addTechnique(RenderSlots.REFLECTIONS, mirrors);
        assertSame(mirrors, stages.getMain(new TechniqueChoices(graph), RenderSlots.REFLECTIONS));
        stages.use(graph, RenderSlots.REFLECTIONS, null);
        assertNull(graph.getTechnique(RenderSlots.REFLECTIONS));
    }

    /** Stands for something that a game has made itself. */
    private static final class OwnGlow extends RenderTechnique {
        @Override
        protected void build(FrameGraphBuilder builder) {
        }
    }

    @Test
    void techniquesOfAGameStay() {
        TechniqueStages stages = new TechniqueStages();
        FrameGraph graph = look.create();
        OwnGlow own = new OwnGlow();
        graph.addTechnique(RenderSlots.BLOOM, own);
        stages.use(graph, RenderSlots.BLOOM, stages.getCatalog().find(RenderSlots.BLOOM, "Neon"));
        assertTrue(new TechniqueChoices(graph).getAllWanted(RenderSlots.BLOOM).contains(own));
        stages.use(graph, RenderSlots.BLOOM, null);
        assertEquals(List.of(own), new TechniqueChoices(graph).getAllWanted(RenderSlots.BLOOM));
    }

    @Test
    void theOneThatRunsIsShown() {
        TechniqueStages stages = new TechniqueStages();
        FrameGraph graph = look.create();
        PlanarReflections mirrors = new PlanarReflections();
        mirrors.setEnabled(false);
        graph.addTechnique(RenderSlots.REFLECTIONS, mirrors);
        ScreenSpaceReflections screen = new ScreenSpaceReflections();
        graph.addTechnique(RenderSlots.REFLECTIONS, screen);
        assertSame(screen, stages.getMain(new TechniqueChoices(graph), RenderSlots.REFLECTIONS));
    }

    @Test
    void aMirrorKeepsItsSettings() {
        Geometry floor = new Geometry("Floor", new Quad(1, 1));
        FlatMirror mirror = new FlatMirror();
        mirror.setTolerance(0.2f);
        floor.addControl(mirror);
        floor.addControl(new BillboardControl());
        Mirrors mirrors = new Mirrors();
        mirrors.set(floor, false);
        assertFalse(Mirrors.isMirror(floor));
        mirrors.set(floor, true);
        assertSame(mirror, floor.getControl(0));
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
