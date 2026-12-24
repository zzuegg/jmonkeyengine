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

import com.jme3.app.SimpleApplication;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.CameraExposure;
import com.jme3.post.technique.Fxaa;
import com.jme3.post.technique.Smaa;
import com.jme3.post.technique.SpatialUpscaling;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.util.SkyFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compares all kinds of anti-aliasing and upscaling with the picture they should reach: the
 * average of many frames that see the scene from different points inside the pixels. The
 * camera moves, so this also measures how much edges flicker.
 */
@Tag("integration")
class TestAntiAliasingQuality {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    private static final int SHIFTS = 64;
    /** The number of frames that are compared. */
    private static final int TIMES = 5;
    /** For how many frames temporal anti-aliasing runs before that. */
    private static final int WARM_UP = 80;

    private FrameGraph graph;

    /** How far a technique is away from the truth. */
    private static final class Result {
        /** The average difference as seen on a display, 1 for black and white. */
        double error;
        /** How much the error changes from frame to frame. */
        double flicker;
    }

    /** Moves the scene inside the pixels, on a regular grid. */
    private static final class Shift extends RenderTechnique {
        private int index;

        @Override
        protected void build(FrameGraphBuilder builder) {
        }

        @Override
        protected void updateCamera(Camera camera, int width, int height, long frame) {
            Matrix4f shift = new Matrix4f();
            shift.m03 = ((index % 8 + 0.5f) / 8f - 0.5f) * 2f / width;
            shift.m13 = ((index / 8 + 0.5f) / 8f - 0.5f) * 2f / height;
            camera.setProjectionMatrix(shift.mult(camera.getProjectionMatrix()));
        }
    }

    private static Geometry add(Node parent, Material material, Mesh mesh, float x, float y, float z) {
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        parent.attachChild(geometry);
        return geometry;
    }

    private static Material lit(SimpleApplication app, ColorRGBA color) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 0.5f);
        return material;
    }

    /** Textures, thin bars and highlights. */
    private static void addScene(SimpleApplication app) {
        Node root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White.mult(2f)));
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.4f)));
        root.addLight(((Node) app.getAssetManager().loadModel("Scenes/defaultProbe.j3o")).getLocalLightList().get(0));
        root.attachChild(SkyFactory.createSky(app.getAssetManager(), "Textures/Sky/Path.hdr", SkyFactory.EnvMapType.EquirectMap));
        add(root, lit(app, ColorRGBA.Gray), new Box(8f, 0.1f, 8f), 0f, -0.1f, 0f);
        Material dark = lit(app, ColorRGBA.DarkGray);
        for (int i = 0; i < 16; i++) {
            add(root, dark, new Box(0.03f, 1f, 0.03f), i * 0.4f - 3f, 1f, -3f);
        }
        add(root, dark, new Box(3.2f, 0.03f, 0.03f), 0f, 1.5f, -3f);
        Material brick = lit(app, ColorRGBA.White);
        brick.setTexture("BaseColorMap", app.getAssetManager().loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg"));
        add(root, brick, new Box(0.6f, 0.6f, 0.6f), -1.5f, 0.8f, 0f).rotate(0.3f, 0.7f, 0f);
        Material metal = lit(app, ColorRGBA.Orange);
        metal.setFloat("Metallic", 1f);
        metal.setFloat("Roughness", 0.15f);
        add(root, metal, new Sphere(32, 48, 0.6f), 1.6f, 0.6f, 0f);
        add(root, lit(app, ColorRGBA.Red), new Box(0.3f, 0.3f, 0.3f), 0f, 2f, 1f).rotate(0.1f, 0.3f, 0.2f);
        add(root, lit(app, ColorRGBA.Blue), new Box(1.2f, 0.05f, 0.05f), 0f, 0.6f, 1.5f).rotate(0f, 0f, 0.07f);
    }

    /** Boxes and circles with even colors, so that every difference comes from the edges. */
    private static void addShapes(SimpleApplication app, ColorRGBA background, ColorRGBA... colors) {
        app.getViewPort().setBackgroundColor(background);
        Random random = new Random(3);
        for (int i = 0; i < 24; i++) {
            Material material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            material.setColor("Color", colors[i % colors.length]);
            Mesh mesh = i % 3 == 0 ? new Sphere(48, 48, 0.3f) : new Box(0.15f + 0.4f * random.nextFloat(), 0.1f, 0.01f);
            add(app.getRootNode(), material, mesh, (i % 6 - 2.5f) * 1.05f, (i / 6 - 1f) * 0.95f + 0.4f, i * 0.001f)
                    .rotate(0f, 0f, random.nextFloat() * 1.6f);
        }
    }

    private static ColorRGBA color(float r, float g, float b, float brightness) {
        return new ColorRGBA(r * brightness, g * brightness, b * brightness, 1f);
    }

    private static void addShapes(SimpleApplication app, float brightness) {
        addShapes(app, color(0.6f, 0.7f, 0.9f, brightness), color(0.05f, 0.05f, 0.05f, brightness),
                color(3f, 2f, 1f, brightness), color(0.5f, 0.1f, 0.1f, brightness),
                color(0.05f, 0.25f, 0.6f, brightness), color(0.3f, 0.3f, 0.3f, brightness));
    }

    private static void look(SimpleApplication app, float time) {
        app.getCamera().setLocation(new Vector3f(time * 0.012f, 1.6f + time * 0.004f, 5f));
        app.getCamera().lookAt(new Vector3f(time * 0.012f, 0.9f, 0f), Vector3f.UNIT_Y);
    }

    private static double display(float value) {
        return Math.pow(Math.max(value, 0f), 1 / 2.2);
    }

    /** Returns the error of a color channel at a time. */
    private static double error(HdrRenderer.Frame[] frames, HdrRenderer.Frame[] truth, int time, int i) {
        return display(frames[time].rgba[i]) - display(truth[time].rgba[i]);
    }

    private static Result compare(HdrRenderer.Frame[] frames, HdrRenderer.Frame[] truth) {
        Result result = new Result();
        double errors = 0;
        double changes = 0;
        for (int time = 0; time < TIMES; time++) {
            for (int i = 0; i < WIDTH * HEIGHT * 4; i++) {
                if (i % 4 == 3) {
                    continue;
                }
                double error = error(frames, truth, time, i);
                errors += error * error;
                if (time > 0 && time < TIMES - 1) {
                    double change = error(frames, truth, time - 1, i) - 2 * error + error(frames, truth, time + 1, i);
                    changes += change * change;
                }
            }
        }
        result.error = Math.sqrt(errors / (WIDTH * HEIGHT * 3.0 * TIMES));
        result.flicker = Math.sqrt(changes / (WIDTH * HEIGHT * 3.0 * (TIMES - 2)));
        return result;
    }

    /**
     * Measures several techniques.
     *
     * @param speed how fast the camera moves, 1 for about one pixel in each frame
     * @param common sets what all techniques and the truth have in common
     * @param variants by their names, set the technique to be measured
     */
    private Map<String, Result> measure(String name, float speed, Consumer<SimpleApplication> scene,
            Consumer<FrameGraph> common, Map<String, Consumer<FrameGraph>> variants) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        List<Consumer<HdrRenderer.Frame>> uses = new ArrayList<>();
        HdrRenderer.Frame[] truth = new HdrRenderer.Frame[TIMES];
        Shift shift = new Shift();
        for (int t = 0; t < TIMES; t++) {
            int time = t;
            truth[t] = new HdrRenderer.Frame(WIDTH, HEIGHT);
            for (int i = 0; i < SHIFTS; i++) {
                int index = i;
                steps.add(app -> {
                    look(app, time * speed);
                    shift.index = index;
                });
                uses.add(frame -> {
                    for (int k = 0; k < frame.rgba.length; k++) {
                        truth[time].rgba[k] += frame.rgba[k] / SHIFTS;
                    }
                });
            }
        }
        Map<String, HdrRenderer.Frame[]> captured = new LinkedHashMap<>();
        variants.forEach((variant, change) -> {
            HdrRenderer.Frame[] frames = new HdrRenderer.Frame[TIMES];
            captured.put(variant, frames);
            int warmUp = variant.startsWith("TAA") ? WARM_UP : 2;
            for (int t = -warmUp; t < TIMES; t++) {
                int time = t;
                steps.add(app -> {
                    look(app, time * speed);
                    if (time == -warmUp) {
                        graph.setRenderScale(1f);
                        graph.setTechnique(RenderSlots.ANTI_ALIASING, null);
                        change.accept(graph);
                    }
                });
                uses.add(frame -> {
                    if (time >= 0) {
                        frames[time] = frame;
                    }
                });
            }
        });
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            scene.accept(app);
            graph = new FrameGraph(app.getAssetManager());
            common.accept(graph);
            graph.setTechnique(RenderSlots.ANTI_ALIASING, shift);
            app.getViewPort().setPipeline(graph);
        }, steps, frame -> uses.get(next[0]++).accept(frame));

        truth[0].save("quality-" + name + "-truth", 1f);
        Map<String, Result> results = new LinkedHashMap<>();
        captured.forEach((variant, frames) -> {
            Result result = compare(frames, truth);
            results.put(variant, result);
            System.out.printf("%s, %s: error %.4f, flicker %.4f%n", name, variant, result.error, result.flicker);
            frames[0].saveUnchecked("quality-" + name + "-" + variant, 1f);
        });
        return results;
    }

    private static void addAll(Map<String, Consumer<FrameGraph>> variants, String name, float scale,
            Supplier<RenderTechnique> factory) {
        for (Quality quality : Quality.values()) {
            variants.put(name + " " + quality, graph -> {
                RenderTechnique technique = factory.get();
                technique.setQuality(quality);
                graph.setRenderScale(scale);
                graph.setTechnique(RenderSlots.ANTI_ALIASING, technique);
            });
        }
    }

    private static Map<String, Consumer<FrameGraph>> edgeTechniques() {
        Map<String, Consumer<FrameGraph>> variants = new LinkedHashMap<>();
        variants.put("off", graph -> { });
        addAll(variants, "FXAA", 1f, Fxaa::new);
        addAll(variants, "SMAA", 1f, Smaa::new);
        return variants;
    }

    private static void useToneMapping(FrameGraph graph) {
        ToneMapping toneMapping = new ToneMapping();
        toneMapping.setDithered(false);
        graph.setTechnique(RenderSlots.TONE_MAPPING, toneMapping);
    }

    private static void assertBelow(Map<String, Result> results, String name, String other, double error, double flicker) {
        Result a = results.get(name);
        Result b = results.get(other);
        assertTrue(a.error <= b.error * error, name + " has an error of " + a.error + ", " + other + " " + b.error);
        assertTrue(a.flicker <= b.flicker * flicker, name + " flickers by " + a.flicker + ", " + other + " " + b.flicker);
    }

    /** Checks that no quality is worse than the one below it. */
    private static void assertQualitiesInOrder(Map<String, Result> results, String name) {
        assertBelow(results, name + " MEDIUM", name + " LOW", 1.02, 1.1);
        assertBelow(results, name + " HIGH", name + " MEDIUM", 1.02, 1.1);
        assertBelow(results, name + " ULTRA", name + " HIGH", 1.02, 1.1);
    }

    private void checkShapes(String name, float brightness, Consumer<FrameGraph> common) throws Exception {
        Map<String, Result> results = measure(name, 1f, app -> addShapes(app, brightness), common, edgeTechniques());
        for (String technique : new String[]{"FXAA", "SMAA"}) {
            assertQualitiesInOrder(results, technique);
            assertBelow(results, technique + " LOW", "off", 0.65, 0.7);
            assertBelow(results, technique + " MEDIUM", "off", 0.58, 0.6);
            assertBelow(results, technique + " ULTRA", "off", 0.52, 0.55);
        }
    }

    @Test
    void edgesOfShapes() throws Exception {
        checkShapes("shapes", 1f, TestAntiAliasingQuality::useToneMapping);
    }

    /** What counts is how bright the picture is after the exposure, not how bright the light is. */
    @Test
    void edgesInVeryBrightLight() throws Exception {
        checkShapes("bright", 256f, graph -> {
            useToneMapping(graph);
            CameraExposure exposure = new CameraExposure();
            exposure.setExposureTime(exposure.getExposureTime() / 16f);
            graph.setTechnique(RenderSlots.EXPOSURE, exposure);
            graph.getTechnique(ToneMapping.class).setExposure(-4f);
        });
    }

    @Test
    void edgesWithoutToneMapping() throws Exception {
        checkShapes("no-tone-mapping", 0.33f, graph -> { });
    }

    /** Only HIGH and ULTRA see edges between colors with the same brightness. */
    @Test
    void edgesOfColors() throws Exception {
        Map<String, Result> results = measure("colors", 1f,
                app -> addShapes(app, new ColorRGBA(0.9f, 0.05f, 0.05f, 1f), new ColorRGBA(0.05f, 0.099f, 0.4f, 1f)),
                TestAntiAliasingQuality::useToneMapping, edgeTechniques());
        assertBelow(results, "SMAA HIGH", "off", 0.6, 0.6);
        assertBelow(results, "SMAA ULTRA", "off", 0.6, 0.6);
    }

    @Test
    void edgesInScene() throws Exception {
        Map<String, Result> results = measure("scene", 1f, TestAntiAliasingQuality::addScene,
                TestAntiAliasingQuality::useToneMapping, edgeTechniques());
        for (Quality quality : Quality.values()) {
            assertBelow(results, "FXAA " + quality, "off", 0.9, 0.85);
            assertBelow(results, "SMAA " + quality, "off", 0.85, 0.85);
        }
    }

    private Map<String, Result> measureUpscaling(String name, Consumer<SimpleApplication> scene, float scale)
            throws Exception {
        Map<String, Consumer<FrameGraph>> variants = new LinkedHashMap<>();
        variants.put("stretched", graph -> graph.setRenderScale(scale));
        addAll(variants, "Upscaling", scale, SpatialUpscaling::new);
        return measure(name + "-" + scale, 1f, app -> {
            // Without it, steps in the small picture get larger, whatever the filter is.
            Assumptions.assumeTrue(app.getRenderer().getCaps().contains(Caps.TextureMultisample),
                    "This computer has no multisampling for the graph.");
            scene.accept(app);
        }, graph -> {
            useToneMapping(graph);
            graph.setSamples(4);
        }, variants);
    }

    @Test
    void upscalingShapes() throws Exception {
        for (float scale : new float[]{0.67f, 0.5f}) {
            Map<String, Result> results = measureUpscaling("upscaled-shapes", app -> addShapes(app, 1f), scale);
            assertQualitiesInOrder(results, "Upscaling");
            assertBelow(results, "Upscaling LOW", "stretched", 0.9, 1.1);
            assertBelow(results, "Upscaling MEDIUM", "stretched", 0.8, 1.0);
            assertBelow(results, "Upscaling HIGH", "stretched", 0.68, 1.0);
        }
    }

    /** Most of this scene are textures, where a plain filter is good too. */
    @Test
    void upscalingScene() throws Exception {
        for (float scale : new float[]{0.67f, 0.5f}) {
            Map<String, Result> results = measureUpscaling("upscaled-scene", TestAntiAliasingQuality::addScene, scale);
            assertBelow(results, "Upscaling LOW", "stretched", 0.92, 1.1);
            assertBelow(results, "Upscaling MEDIUM", "stretched", 0.92, 1.1);
            assertBelow(results, "Upscaling HIGH", "Upscaling LOW", 1.02, 1.0);
            assertBelow(results, "Upscaling ULTRA", "Upscaling LOW", 1.02, 1.0);
        }
    }

    @Test
    void smoothingAndUpscaling() throws Exception {
        Map<String, Consumer<FrameGraph>> variants = new LinkedHashMap<>();
        variants.put("stretched", graph -> graph.setRenderScale(0.67f));
        addAll(variants, "FXAA", 0.67f, Fxaa::new);
        addAll(variants, "SMAA", 0.67f, Smaa::new);
        Map<String, Result> results = measure("upscaled-edges", 1f, app -> addShapes(app, 1f),
                TestAntiAliasingQuality::useToneMapping, variants);
        for (String technique : new String[]{"FXAA", "SMAA"}) {
            assertQualitiesInOrder(results, technique);
            // Stretching blurs, which hides steps as well, but they flicker more.
            assertBelow(results, technique + " LOW", "stretched", 1.1, 0.9);
            assertBelow(results, technique + " MEDIUM", "stretched", 0.92, 0.8);
            assertBelow(results, technique + " ULTRA", "stretched", 0.85, 0.75);
        }
    }

    private Map<String, Result> measureTemporal(String name, float speed) throws Exception {
        Map<String, Consumer<FrameGraph>> variants = new LinkedHashMap<>();
        variants.put("off", graph -> { });
        addAll(variants, "TAA", 1f, TemporalAntiAliasing::new);
        addAll(variants, "TAA half", 0.5f, TemporalAntiAliasing::new);
        return measure("temporal-" + name, speed, TestAntiAliasingQuality::addScene,
                TestAntiAliasingQuality::useToneMapping, variants);
    }

    @Test
    void temporalWhileStandingStill() throws Exception {
        Map<String, Result> results = measureTemporal("still", 0f);
        assertQualitiesInOrder(results, "TAA");
        assertTrue(results.get("TAA LOW").error < results.get("off").error * 0.35, "TAA LOW is not smooth.");
        assertTrue(results.get("TAA LOW").flicker < 0.006, "TAA LOW flickers.");
        assertBelow(results, "TAA ULTRA", "TAA MEDIUM", 0.92, 0.5);
        assertTrue(results.get("TAA half LOW").error < results.get("off").error * 0.7, "Upscaling loses details.");
        assertTrue(results.get("TAA half LOW").flicker < 0.006, "Upscaling flickers.");
    }

    @Test
    void temporalWhileMovingSlowly() throws Exception {
        Map<String, Result> results = measureTemporal("slow", 0.13f);
        assertBelow(results, "TAA LOW", "off", 0.6, 0.8);
        assertBelow(results, "TAA MEDIUM", "off", 0.75, 0.6);
        // Sharper than MEDIUM, and ULTRA is also calmer.
        assertBelow(results, "TAA HIGH", "TAA MEDIUM", 0.8, 1.5);
        assertBelow(results, "TAA ULTRA", "TAA MEDIUM", 0.8, 1.0);
        assertBelow(results, "TAA half HIGH", "TAA half MEDIUM", 0.9, 1.3);
        assertBelow(results, "TAA half ULTRA", "TAA half HIGH", 0.95, 1.15);
    }

    @Test
    void temporalWhileMoving() throws Exception {
        Map<String, Result> results = measureTemporal("moving", 3f);
        assertBelow(results, "TAA HIGH", "TAA MEDIUM", 0.95, 1.0);
        assertBelow(results, "TAA ULTRA", "TAA MEDIUM", 0.9, 0.9);
        assertBelow(results, "TAA half ULTRA", "TAA half MEDIUM", 1.0, 1.0);
    }
}
