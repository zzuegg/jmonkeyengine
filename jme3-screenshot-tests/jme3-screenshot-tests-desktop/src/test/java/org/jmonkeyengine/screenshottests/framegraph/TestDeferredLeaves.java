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
import com.jme3.decal.Decal;
import com.jme3.decal.DecalTechnique;
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.SubsurfaceScattering;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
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
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Light that shines through leaves must look the same with deferred lighting as with forward
 * lighting, and all kinds of light and shadow must know leaves. There are no reference images.
 */
@Tag("integration")
class TestDeferredLeaves {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    private static final ColorRGBA GREEN = new ColorRGBA(0.8f, 1f, 0.35f, 1f);

    private Node root;
    private AssetManager assets;
    private FrameGraph graph;

    /** Every frame takes the same time, so that two runs show the same. */
    private static final class SteadyTimer extends NanoTimer {
        @Override
        public float getTimePerFrame() {
            return 1f / 30f;
        }
    }

    /** Counts what goes into the G-buffer. */
    private static final class Acceptance extends GBufferObjects {
        Acceptance(SimpleApplication app) {
            update(app.getViewPort(), app.getRenderManager());
        }

        void check(Spatial plants, boolean expected) {
            int[] count = new int[1];
            plants.depthFirstTraversal(spatial -> {
                if (spatial instanceof Geometry) {
                    count[0]++;
                    assertEquals(expected, accepts((Geometry) spatial), spatial.getParent().getName());
                }
            });
            assertTrue(count[0] > 0, "no plants");
        }
    }

    private void setUp(SimpleApplication app, boolean deferred) {
        assets = app.getAssetManager();
        root = app.getRootNode();
        app.setTimer(new SteadyTimer());
        app.getRenderManager().setSinglePassLightBatchSize(16);
        app.getCamera().setFrustumPerspective(45f, (float) WIDTH / HEIGHT, 0.2f, 100f);
        app.getCamera().setLocation(new Vector3f(0f, 1.2f, 6f));
        app.getCamera().lookAt(new Vector3f(0f, 0.8f, 0f), Vector3f.UNIT_Y);
        graph = new FrameGraph(assets);
        if (deferred) {
            graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        } else {
            graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
        }
        app.getViewPort().setPipeline(graph);
    }

    private void addFloor(ColorRGBA color) {
        Geometry floor = TestDeferredLighting.pbr(assets, new Geometry("Floor", new Box(8f, 0.1f, 6f)), color, 0f, 0.8f);
        floor.getMaterial().setBoolean("UseSpecularAA", false);
        floor.setLocalTranslation(0f, -0.1f, 0f);
        root.attachChild(floor);
    }

    private Geometry createLeaf() {
        Geometry leaf = TestDeferredLighting.pbr(assets, new Geometry("Leaf", new Quad(0.9f, 0.9f)),
                ColorRGBA.White, 0f, 0.6f);
        leaf.getMaterial().setTexture("BaseColorMap", assets.loadTexture("Interface/Logo/Monkey.png"));
        leaf.getMaterial().setFloat("AlphaDiscardThreshold", 0.5f);
        leaf.rotate(-0.3f, 0f, 0f);
        return leaf;
    }

    private static VegetationType createType(String name, Spatial model, float density) {
        VegetationType type = new VegetationType(name);
        type.addModel(model, 60f);
        type.setDensity(density);
        return type;
    }

    /** Plants on the part of the floor that is to the right of the given place. */
    private Vegetation addPlants(SimpleApplication app, float left, float wind, ColorRGBA translucency,
            ShadowMode shadowMode, List<VegetationType> types) {
        Vegetation vegetation = new Vegetation("Plants", assets, new VegetationGround() {
            @Override
            public float getSampleDistance() {
                return 0.5f;
            }

            @Override
            public Reader createReader() {
                return (x, z) -> x > left && x < 4 && Math.abs(z) < 2 ? 0f : Float.NaN;
            }
        });
        for (VegetationType type : types) {
            type.setTranslucency(translucency);
            type.setShadowMode(shadowMode);
            type.setWindResponse(wind, wind, wind);
            vegetation.addType(type);
        }
        vegetation.setWind(1f, 0.3f, 1f);
        vegetation.setCamera(app.getCamera());
        vegetation.setExecutor(Runnable::run);
        vegetation.setFadeTime(0f);
        root.attachChild(vegetation);
        root.updateGeometricState();
        vegetation.updateLogicalState(0f);
        vegetation.loadNow();
        TestDeferredLighting.smoothHighlights(vegetation, false);
        return vegetation;
    }

    /** Leaves, grass and flat trees. */
    private List<VegetationType> createAllTypes(SimpleApplication app) {
        Spatial tree = assets.loadModel("Models/Tree/Tree.mesh.j3o");
        tree.setLocalScale(0.5f);
        VegetationType trees = new VegetationType("Trees");
        trees.setImpostor(new ImpostorBaker(assets).bake(app.getRenderManager(), tree), 60f);
        trees.setDensity(0.2f);
        return List.of(createType("Bushes", createLeaf(), 1f), createType("Grass", new GrassTuft().create(assets, 3), 20f),
                trees);
    }

    private static List<Consumer<SimpleApplication>> steps(int count) {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            steps.add(app -> { });
        }
        return steps;
    }

    private static double getMean(Frame frame, int firstColumn, int lastColumn) {
        double sum = 0;
        for (int y = 0; y < frame.height; y++) {
            for (int x = firstColumn; x < lastColumn; x++) {
                sum += frame.get(x, y, 0) + frame.get(x, y, 1) + frame.get(x, y, 2);
            }
        }
        return sum / (frame.height * (lastColumn - firstColumn) * 3);
    }

    private static double getMean(Frame frame) {
        return getMean(frame, 0, frame.width);
    }

    private static double getDifference(Frame a, Frame b, int firstColumn, int lastColumn) {
        double sum = 0;
        for (int y = 0; y < a.height; y++) {
            for (int x = firstColumn; x < lastColumn; x++) {
                for (int c = 0; c < 3; c++) {
                    sum += Math.abs(a.get(x, y, c) - b.get(x, y, c));
                }
            }
        }
        return sum / (a.height * (lastColumn - firstColumn) * 3);
    }

    /** Measures brightness that jumps back and forth, which even motion does not do. */
    private static double getFlicker(List<Frame> frames, int first) {
        double sum = 0;
        for (int i = first + 1; i < frames.size() - 1; i++) {
            float[] before = frames.get(i - 1).rgba;
            float[] now = frames.get(i).rgba;
            float[] after = frames.get(i + 1).rgba;
            for (int j = 0; j < now.length; j++) {
                sum += j % 4 == 3 ? 0 : Math.abs(before[j] - 2 * now[j] + after[j]);
            }
        }
        return sum / ((frames.size() - first - 2) * (double) WIDTH * HEIGHT * 3);
    }

    /** The sun stands low behind the plants, which move in the wind. */
    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "true, true"})
    void looksLikeForwardLightingAgainstTheSun(boolean shadows, boolean clouds) throws Exception {
        String name = "leaves-sun-" + shadows + "-" + clouds;
        int count = 12;
        int first = 4;
        List<List<Frame>> frames = new ArrayList<>();
        for (int variant = 0; variant < 3; variant++) {
            boolean deferred = variant > 0;
            boolean translucent = variant < 2;
            List<Consumer<SimpleApplication>> steps = steps(count);
            steps.set(2, app -> {
                if (deferred) {
                    new Acceptance(app).check(root.getChild("Plants"), true);
                }
            });
            frames.add(HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app, deferred);
                graph.setReversedDepth(clouds);
                DirectionalLight sun = new DirectionalLight(new Vector3f(0.3f, -0.5f, 1f).normalizeLocal(),
                        ColorRGBA.White.mult(2.5f));
                root.addLight(sun);
                root.addLight(((Node) assets.loadModel("Scenes/defaultProbe.j3o")).getLocalLightList().get(0));
                root.addLight(new PointLight(new Vector3f(1f, 0.8f, -2.5f), new ColorRGBA(20f, 4f, 2f, 1f), 5f));
                addFloor(ColorRGBA.Gray);
                if (shadows) {
                    CascadedSunShadows technique = new CascadedSunShadows(sun);
                    // Only the G-buffer has these.
                    technique.setContactShadowLength(0f);
                    if (clouds) {
                        graph.setTechnique(RenderSlots.SHADOWS, new TestSunShadows.TestClouds());
                        graph.addTechnique(RenderSlots.SHADOWS, technique);
                    } else {
                        graph.setTechnique(RenderSlots.SHADOWS, technique);
                    }
                }
                addPlants(app, -4f, 1f, translucent ? GREEN : ColorRGBA.BlackNoAlpha, ShadowMode.CastAndReceive,
                        createAllTypes(app));
            }, steps));
        }
        Frame forward = frames.get(0).get(count - 1);
        Frame deferred = frames.get(1).get(count - 1);
        forward.save(name + "-forward", 0.6f);
        deferred.save(name + "-deferred", 0.6f);
        double forwardFlicker = getFlicker(frames.get(0), first);
        double deferredFlicker = getFlicker(frames.get(1), first);
        double through = getMean(deferred) - getMean(frames.get(2).get(count - 1));
        System.out.printf("measure %s: flicker %.5f, forward %.5f, light through leaves %.4f%n", name,
                deferredFlicker, forwardFlicker, through);
        StringBuilder problems = new StringBuilder();
        for (int i = first; i < count; i++) {
            TestDeferredLighting.compare(name, frames.get(0).get(i), frames.get(1).get(i), 0.005, problems);
        }
        assertEquals("", problems.toString());
        assertTrue(through > 0.005, "no light shines through");
        assertTrue(forwardFlicker > 1e-4, "nothing moves");
        assertTrue(deferredFlicker < 1.03 * forwardFlicker, "leaves flicker");
    }

    private Frame renderLamp(boolean area, boolean shadows, boolean wall, boolean translucent) throws Exception {
        return HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, true);
            Vector3f place = new Vector3f(0f, 1f, -3.5f);
            // The lamp itself is out of the picture.
            root.addLight(area ? new AreaLight(AreaLight.Shape.Sphere, 1f, 1f, place, ColorRGBA.White.mult(30f))
                    : new PointLight(place, ColorRGBA.White.mult(50f), 30f));
            if (shadows) {
                graph.setTechnique(RenderSlots.SHADOWS, new LampShadows());
            }
            addPlants(app, -4f, 0f, translucent ? GREEN : ColorRGBA.BlackNoAlpha, ShadowMode.Receive,
                    List.of(createType("Bushes", createLeaf(), 1f), createType("Grass", new GrassTuft().create(assets, 3), 20f)));
            if (wall) {
                Geometry blocker = TestDeferredLighting.pbr(assets, new Geometry("Wall", new Box(6f, 6f, 0.1f)),
                        ColorRGBA.Black, 0f, 1f);
                blocker.setLocalTranslation(0f, 0f, -2.8f);
                blocker.setShadowMode(ShadowMode.Cast);
                root.attachChild(blocker);
            }
        }, steps(5)).get(4);
    }

    @Test
    void shadowsOfLampsReachLeaves() throws Exception {
        Frame open = renderLamp(false, false, false, true);
        Frame receiving = renderLamp(false, true, false, true);
        Frame blocked = renderLamp(false, true, true, true);
        open.save("leaves-lamp", 1f);
        receiving.save("leaves-lamp-shadows", 1f);
        blocked.save("leaves-lamp-blocked", 1f);
        System.out.printf("measure leaves lamp: %.4f, with shadows %.4f, blocked %.4f%n", getMean(open),
                getMean(receiving), getMean(blocked));
        assertTrue(getMean(open) > 0.01, "nothing to see");
        assertEquals(1, getMean(receiving) / getMean(open), 0.01, "leaves shade themselves");
        assertTrue(getMean(blocked) < 0.02 * getMean(open), "light shines through the wall");
    }

    @Test
    void areaLightsShineThroughLeaves() throws Exception {
        Frame with = renderLamp(true, false, false, true);
        Frame without = renderLamp(true, false, false, false);
        with.save("leaves-area", 1f);
        without.save("leaves-area-without", 1f);
        System.out.printf("measure leaves area: %.4f, without %.4f%n", getMean(with), getMean(without));
        assertTrue(getMean(with) > 1.5 * getMean(without), "no light shines through");
    }

    /** What the G-buffer holds for leaves must not be taken for light of their own. */
    @Test
    void leavesAreDarkWithoutLight() throws Exception {
        Frame frame = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, true);
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ProbeGlobalIllumination());
            addFloor(ColorRGBA.White);
            addPlants(app, -4f, 0f, GREEN, ShadowMode.CastAndReceive, createAllTypes(app));
        }, steps(30)).get(29);
        assertEquals(0, getMean(frame), 1e-5);
    }

    /** The G-buffer can't hold both, so these are drawn like before. */
    @Test
    void glowingLeavesStayTheSame() throws Exception {
        List<Frame> frames = new ArrayList<>();
        for (int variant = 0; variant < 2; variant++) {
            boolean deferred = variant == 1;
            List<Consumer<SimpleApplication>> steps = steps(4);
            steps.set(3, app -> new Acceptance(app).check(root.getChild("Plants"), false));
            frames.add(HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app, deferred);
                root.addLight(new DirectionalLight(new Vector3f(0.3f, -0.5f, 1f).normalizeLocal(), ColorRGBA.White));
                addFloor(ColorRGBA.Gray);
                Geometry leaf = createLeaf();
                leaf.getMaterial().setColor("Emissive", new ColorRGBA(0.1f, 0f, 0.3f, 1f));
                addPlants(app, -4f, 0f, GREEN, ShadowMode.CastAndReceive, List.of(createType("Bushes", leaf, 1f)));
            }, steps).get(3));
        }
        StringBuilder problems = new StringBuilder();
        TestDeferredLighting.compare("glowing-leaves", frames.get(0), frames.get(1), 0.005, problems);
        assertEquals("", problems.toString());
    }

    /** Skin on the left, leaves on the right. Neither may change what the other looks like. */
    @Test
    void skinNextToLeaves() throws Exception {
        // 0 has both, 1 has leaves without light through them, 2 has no scattering
        Frame[] frames = new Frame[3];
        for (int variant = 0; variant < 3; variant++) {
            boolean translucent = variant != 1;
            boolean scatters = variant != 2;
            frames[variant] = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app, true);
                DirectionalLight sun = new DirectionalLight(new Vector3f(0.3f, -0.5f, 1f).normalizeLocal(),
                        ColorRGBA.White.mult(5f));
                root.addLight(sun);
                root.addLight(new PointLight(new Vector3f(-1f, 2f, 3f), ColorRGBA.White.mult(10f), 20f));
                graph.setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
                Geometry skin = TestDeferredLighting.pbr(assets, TestDeferredLighting.ball(),
                        new ColorRGBA(0.8f, 0.5f, 0.4f, 1f), 0f, 0.5f);
                skin.getMaterial().setFloat("Subsurface", 1f);
                skin.getMaterial().setFloat("SubsurfaceTranslucency", 0.8f);
                skin.setLocalScale(2f);
                skin.setLocalTranslation(-1.5f, 1f, 0f);
                skin.setShadowMode(ShadowMode.CastAndReceive);
                root.attachChild(skin);
                if (scatters) {
                    SubsurfaceScattering scattering = new SubsurfaceScattering();
                    scattering.setScale(10f);
                    graph.setTechnique(RenderSlots.SUBSURFACE_SCATTERING, scattering);
                }
                addPlants(app, 0.9f, 0f, translucent ? GREEN : ColorRGBA.BlackNoAlpha, ShadowMode.CastAndReceive,
                        List.of(createType("Bushes", createLeaf(), 1.5f),
                                createType("Grass", new GrassTuft().create(assets, 3), 20f)));
            }, steps(5)).get(4);
            frames[variant].save("leaves-skin-" + variant, 0.8f);
        }
        int middle = WIDTH / 2;
        double skin = getDifference(frames[0], frames[1], 0, middle);
        double leaves = getDifference(frames[0], frames[2], middle, WIDTH);
        double scattering = getDifference(frames[0], frames[2], 0, middle);
        double through = getDifference(frames[0], frames[1], middle, WIDTH);
        System.out.printf("measure leaves skin: skin changes by %.6f, leaves by %.6f, scattering %.4f, light through "
                + "leaves %.4f%n", skin, leaves, scattering, through);
        assertTrue(scattering > 0.002 && through > 0.005, "nothing to see");
        assertEquals(0, skin, 1e-5, "leaves change the skin");
        assertEquals(0, leaves, 1e-5, "skin changes the leaves");
    }

    private enum Paint { NONE, BLACK, METAL }

    @Test
    void decalsStopLight() throws Exception {
        double[] light = new double[Paint.values().length];
        for (Paint paint : Paint.values()) {
            Frame frame = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app, true);
                graph.setTechnique(RenderSlots.DECALS, new DecalTechnique());
                root.addLight(new DirectionalLight(new Vector3f(0f, -0.3f, 1f).normalizeLocal(), ColorRGBA.White.mult(2f)));
                addPlants(app, -4f, 0f, GREEN, ShadowMode.CastAndReceive, List.of(createType("Bushes", createLeaf(), 1f)));
                if (paint != Paint.NONE) {
                    Material material = new Material(assets, Decal.MATERIAL);
                    material.setColor("Color", paint == Paint.BLACK ? ColorRGBA.Black : ColorRGBA.White);
                    if (paint == Paint.METAL) {
                        material.setFloat("Metallic", 1f);
                        material.setFloat("Roughness", 1f);
                    }
                    Decal decal = new Decal("Paint", material, 12f, 12f, 12f);
                    decal.placeOn(new Vector3f(), Vector3f.UNIT_Z, 0f);
                    root.attachChild(decal);
                }
            }, steps(5)).get(4);
            frame.save("leaves-decal-" + paint, 1f);
            light[paint.ordinal()] = getMean(frame);
        }
        System.out.printf("measure leaves decals: %.4f, black %.4f, metal %.4f%n", light[0], light[1], light[2]);
        assertTrue(light[0] > 0.01, "nothing to see");
        assertTrue(light[1] < 0.15 * light[0], "light shines through black paint");
        assertTrue(light[2] < 0.4 * light[0], "light shines through metal");
    }
}
