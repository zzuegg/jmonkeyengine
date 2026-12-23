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
package org.jmonkeyengine.screenshottests.framegraph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.visibility.VisibilityBuffer;
import com.jme3.renderer.visibility.VisibilityCounters;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.system.NanoTimer;
import com.jme3.terrain.vegetation.GrassTuft;
import com.jme3.terrain.vegetation.ImpostorBaker;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.terrain.vegetation.VegetationGround;
import com.jme3.terrain.vegetation.VegetationType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Plants must look the same with VisibilityBuffer as with GBufferGeometry, while they move in the
 * wind and the camera flies over them. There are no reference images.
 */
@Tag("integration")
class TestVisibilityPlants {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    private static final int FRAMES = 12;

    private enum Mode { DEFAULT, MESH_SHADERS, REVERSED_DEPTH }

    /** Every frame takes the same time, so that two runs show the same. */
    private static final class SteadyTimer extends NanoTimer {
        @Override
        public float getTimePerFrame() {
            return 1f / 30f;
        }
    }

    private static void lookAround(SimpleApplication app, int frame) {
        float angle = frame * 0.05f;
        app.getCamera().setLocation(new Vector3f(9f * FastMath.sin(angle), 1.7f + 0.1f * frame,
                9f * FastMath.cos(angle)));
        app.getCamera().lookAt(new Vector3f(0f, 0.8f, 0f), Vector3f.UNIT_Y);
    }

    private static Vegetation createPlants(SimpleApplication app) {
        AssetManager assets = app.getAssetManager();
        // hills, with a gap in the middle
        Vegetation vegetation = new Vegetation("Plants", assets, new VegetationGround() {
            @Override
            public float getSampleDistance() {
                return 0.5f;
            }

            @Override
            public Reader createReader() {
                return (x, z) -> Math.abs(x) > 0.5f && Math.abs(x) < 25f && Math.abs(z) < 25f
                        ? 0.4f * FastMath.sin(0.4f * (float) x) : Float.NaN;
            }
        });

        Geometry leaf = TestDeferredLighting.pbr(assets, new Geometry("Leaf", new Quad(0.9f, 0.9f)),
                ColorRGBA.White, 0f, 0.6f);
        leaf.getMaterial().setTexture("BaseColorMap", assets.loadTexture("Interface/Logo/Monkey.png"));
        leaf.getMaterial().setFloat("AlphaDiscardThreshold", 0.5f);
        leaf.rotate(-0.3f, 0f, 0f);
        VegetationType bushes = new VegetationType("Bushes");
        bushes.addModel(leaf, 30f);
        bushes.setDensity(0.4f);
        bushes.setTranslucency(new ColorRGBA(0.8f, 1f, 0.35f, 1f));
        vegetation.addType(bushes);

        // The levels fade into each other at 8, 18 and 30 units.
        VegetationType grass = new VegetationType("Grass");
        grass.addModel(new GrassTuft().create(assets, 3), 8f);
        grass.addModel(new GrassTuft().create(assets, 1), 30f);
        grass.setDensity(8f);
        grass.setColorVariation(0.3f);
        grass.setTranslucency(new ColorRGBA(0.5f, 0.6f, 0.2f, 1f));
        vegetation.addType(grass);

        Spatial tree = assets.loadModel("Models/Tree/Tree.mesh.j3o");
        tree.setLocalScale(0.7f);
        VegetationType trees = new VegetationType("Trees");
        trees.addModel(tree, 18f);
        trees.setImpostor(new ImpostorBaker(assets).bake(app.getRenderManager(), tree), 40f);
        trees.setDensity(0.03f);
        vegetation.addType(trees);

        // solid, with two levels that differ
        Geometry thin = TestDeferredLighting.pbr(assets, new Geometry("Rock", new Box(0.2f, 0.4f, 0.2f)),
                ColorRGBA.Orange, 0.2f, 0.5f);
        Geometry rock = TestDeferredLighting.pbr(assets, new Geometry("Rock", new Box(0.3f, 0.3f, 0.3f)),
                ColorRGBA.Brown, 0.2f, 0.5f);
        VegetationType rocks = new VegetationType("Rocks");
        rocks.addModel(rock, 9f);
        rocks.addModel(thin, 30f);
        rocks.setDensity(0.3f);
        rocks.setWindResponse(0f, 0f, 0f);
        vegetation.addType(rocks);

        vegetation.setWind(1f, 0.3f, 1.5f);
        vegetation.setCamera(app.getCamera());
        vegetation.setExecutor(Runnable::run);
        vegetation.setFadeTime(0f);
        app.getRootNode().attachChild(vegetation);
        app.getRootNode().updateGeometricState();
        vegetation.updateLogicalState(0f);
        vegetation.loadNow();
        TestDeferredLighting.smoothHighlights(vegetation, false);
        return vegetation;
    }

    private static List<HdrRenderer.Frame> render(RenderTechnique technique, boolean reversedDepth,
            VisibilityCounters counters) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < FRAMES + 1; i++) {
            int frame = i;
            steps.add(app -> {
                lookAround(app, frame);
                if (frame == FRAMES && counters != null) {
                    ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.FINISHING, counters);
                }
            });
        }
        return HdrRenderer.render(WIDTH, HEIGHT, app -> {
            TestVisibilityBuffer.requireSupport(app, technique);
            app.setTimer(new SteadyTimer());
            app.getCamera().setFrustumPerspective(45f, (float) WIDTH / HEIGHT, 0.2f, 100f);
            lookAround(app, 0);
            Node root = app.getRootNode();
            root.addLight(new DirectionalLight(new Vector3f(0.3f, -0.7f, 1f).normalizeLocal(),
                    ColorRGBA.White.mult(2.5f)));
            root.addLight(((Node) app.getAssetManager().loadModel("Scenes/defaultProbe.j3o"))
                    .getLocalLightList().get(0));
            root.addLight(new PointLight(new Vector3f(1f, 0.8f, 2.5f), new ColorRGBA(20f, 4f, 2f, 1f), 5f));
            Geometry floor = TestDeferredLighting.pbr(app.getAssetManager(),
                    new Geometry("Floor", new Box(25f, 0.1f, 25f)), ColorRGBA.Gray, 0f, 0.8f);
            floor.setLocalTranslation(0f, -0.1f, 0f);
            root.attachChild(floor);
            FrameGraph graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.GEOMETRY, technique);
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
            graph.setReversedDepth(reversedDepth);
            app.getViewPort().setPipeline(graph);
            createPlants(app);
        }, steps);
    }

    @ParameterizedTest
    @EnumSource(Mode.class)
    void looksTheSame(Mode mode) throws Exception {
        String name = "visibility-plants-" + mode;
        VisibilityBuffer technique = new VisibilityBuffer();
        technique.setMeshShaders(mode == Mode.MESH_SHADERS);
        VisibilityCounters counters = new VisibilityCounters(technique);
        boolean reversed = mode == Mode.REVERSED_DEPTH;
        List<HdrRenderer.Frame> expected = render(new GBufferGeometry(), reversed, null);
        List<HdrRenderer.Frame> actual = render(technique, reversed, counters);
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < FRAMES; i++) {
            if (i % 5 == 0) {
                expected.get(i).save(name + "-" + i + "-expected", 0.7f);
                actual.get(i).save(name + "-" + i, 0.7f);
            }
            TestDeferredLighting.compare(name + "-" + i, expected.get(i), actual.get(i), 0.005, problems);
        }
        counters.read(x -> actual.get(FRAMES).get(x, 0, 0));
        System.out.println("visibility counters of " + name + ": " + counters);
        assertEquals("", problems.toString());
        // The floor alone has one.
        assertTrue(counters.meshlets > 100, "plants are drawn as usual: " + counters);
    }
}
