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

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.FlatMirror;
import com.jme3.post.technique.LensEffects;
import com.jme3.post.technique.SubsurfaceScattering;
import com.jme3.post.technique.TechniqueCatalog;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Runs everything in the {@link TechniqueCatalog} in every quality. Checks that the picture is
 * complete and calm, saves it, and prints how long it took compared with the scene without the
 * technique. A technique is tested here as soon as it is in the catalog.
 */
@Tag("integration")
class TestTechniqueChoices {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    /** Frames for each choice, enough for techniques that use previous frames. */
    private static final int FRAMES = 12;

    private FrameGraph graph;
    private Geometry ball;

    private static final class Run {
        final RenderSlot slot;
        final TechniqueCatalog.Choice choice;
        final Quality quality;
        final List<Long> times = new ArrayList<>();
        boolean supported = true;
        double brightness;
        double jump;

        Run(RenderSlot slot, TechniqueCatalog.Choice choice, Quality quality) {
            this.slot = slot;
            this.choice = choice;
            this.quality = quality;
        }

        double getMilliseconds() {
            // The first frames load shaders.
            long[] sorted = times.stream().skip(3).mapToLong(Long::longValue).sorted().toArray();
            return sorted[sorted.length / 2] / 1e6;
        }

        String getName() {
            return choice == null ? "nothing" : slot + "-" + choice.getName().replaceAll("[^A-Za-z0-9]+", "-")
                    + "-" + quality;
        }
    }

    private void setUp(SimpleApplication app) {
        app.getViewPort().setBackgroundColor(new ColorRGBA(0.25f, 0.4f, 0.8f, 1f));
        app.getRootNode().addLight(new DirectionalLight(new Vector3f(-0.6f, -1f, -0.7f).normalizeLocal(),
                new ColorRGBA(1.5f, 1.3f, 1.1f, 1f)));
        app.getRootNode().addLight(new AmbientLight(new ColorRGBA(0.8f, 0.9f, 1.2f, 1f)));
        app.getRootNode().addLight(new PointLight(new Vector3f(1.5f, 1.5f, 1.5f), new ColorRGBA(4f, 2f, 1f, 1f), 8f));
        add(app, new Box(12f, 0.1f, 12f), new ColorRGBA(0.35f, 0.33f, 0.3f, 1f), 0.25f, 0f, -0.1f, -4f);
        Geometry mirror = add(app, new Quad(2.4f, 2f), new ColorRGBA(0.6f, 0.6f, 0.6f, 1f), 0.1f, -1.2f, 0.01f, 2f);
        mirror.rotate(-FastMath.HALF_PI, 0f, 0f);
        mirror.addControl(new FlatMirror());
        for (int i = 0; i < 6; i++) {
            float x = (i - 2.5f) * 1.5f;
            add(app, new Box(0.4f, 0.5f + 0.2f * i, 0.4f), new ColorRGBA(0.3f + 0.1f * i, 0.5f, 0.9f - 0.12f * i, 1f),
                    0.1f + 0.15f * i, x, 0.5f + 0.2f * i, -2f - i % 3);
            Geometry lamp = add(app, new Sphere(16, 16, 0.08f), ColorRGBA.Black, 1f, x, 0.3f, 0.5f);
            Material glow = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            glow.setColor("Color", new ColorRGBA(30f, 12f + 4f * i, 4f + 6f * i, 1f));
            lamp.setMaterial(glow);
        }
        ball = add(app, new Sphere(32, 32, 0.5f), new ColorRGBA(0.8f, 0.2f, 0.15f, 1f), 0.3f, 0f, 0.6f, 1f);
        ball.getMaterial().setFloat("Subsurface", 1f);
        ball.getMaterial().setInt("SubsurfaceProfile", SubsurfaceScattering.SKIN);
        // So close to the camera that a lens can't show it sharply.
        add(app, new Box(0.02f, 1f, 0.02f), new ColorRGBA(0.9f, 0.6f, 0.1f, 1f), 0.5f, -0.25f, 1.4f, 4.6f);
        app.getCamera().setLocation(new Vector3f(0.5f, 1.8f, 5.5f));
        app.getCamera().lookAt(new Vector3f(0f, 0.7f, 0f), Vector3f.UNIT_Y);
        graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        app.getViewPort().setPipeline(graph);
    }

    private static Geometry add(SimpleApplication app, Mesh mesh, ColorRGBA color, float roughness,
            float x, float y, float z) {
        Material material;
        if (mesh instanceof Box) {
            // This one receives the ambient light without a light probe.
            material = new Material(app.getAssetManager(), "Common/MatDefs/Light/Lighting.j3md");
            material.setBoolean("UseMaterialColors", true);
            material.setColor("Diffuse", color);
            material.setColor("Ambient", color);
            material.setColor("Specular", new ColorRGBA(0.2f, 0.2f, 0.2f, 1f));
            material.setFloat("Shininess", 100f * (1f - roughness) + 1f);
        } else {
            material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
            material.setColor("BaseColor", color);
            material.setFloat("Metallic", 0f);
            material.setFloat("Roughness", roughness);
        }
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        app.getRootNode().attachChild(geometry);
        return geometry;
    }

    @Test
    void everyChoiceInEveryQuality() throws Exception {
        TechniqueCatalog catalog = new TechniqueCatalog();
        List<Run> runs = new ArrayList<>();
        // The first one warms up.
        runs.add(new Run(null, null, Quality.MEDIUM));
        runs.add(new Run(null, null, Quality.MEDIUM));
        for (RenderSlot slot : catalog.getSlots()) {
            for (TechniqueCatalog.Choice choice : catalog.getChoices(slot)) {
                for (Quality quality : Quality.values()) {
                    runs.add(new Run(slot, choice, quality));
                }
            }
        }
        // The program gets a bit faster over time, so the scene alone is measured again.
        runs.add(new Run(null, null, Quality.MEDIUM));
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        long[] start = new long[1];
        for (int i = 0; i < runs.size(); i++) {
            Run run = runs.get(i);
            RenderSlot last = i == 0 ? null : runs.get(i - 1).slot;
            for (int j = 0; j < FRAMES; j++) {
                int frame = j;
                steps.add(app -> {
                    // Moves at first, so that moving things and the history are tested too.
                    ball.setLocalTranslation(FastMath.sin(Math.min(frame, 5) * 0.1f), 0.6f, 1f);
                    if (frame == 0) {
                        if (last != null) {
                            graph.setTechnique(last, null);
                        }
                        graph.setQuality(run.quality);
                        graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
                        if (run.choice != null) {
                            run.supported = run.choice.isSupported(app.getRenderer());
                            run.choice.use(graph);
                        }
                    }
                    LensEffects lens = graph.getTechnique(LensEffects.class);
                    if (lens != null && frame == FRAMES - 2) {
                        // Film grain changes on purpose, everything else must be calm.
                        // TestLensEffects tests the grain.
                        lens.setGrain(0f);
                    }
                    start[0] = System.nanoTime();
                });
            }
        }
        int[] next = new int[1];
        Frame[] previous = new Frame[1];
        List<String> problems = new ArrayList<>();
        HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps, frame -> {
            Run run = runs.get(next[0] / FRAMES);
            run.times.add(System.nanoTime() - start[0]);
            if (next[0] % FRAMES == 4 && run.supported && run.quality == Quality.MEDIUM) {
                frame.saveUnchecked("choice-" + run.getName() + "-moving", 1f);
            }
            if (next[0]++ % FRAMES == FRAMES - 1) {
                finish(run, frame, previous[0], problems);
            }
            previous[0] = frame;
        });
        Run nothing = runs.get(runs.size() - 1);
        for (Run run : runs.subList(1, runs.size())) {
            System.out.printf("choice %-50s %s%n", run.getName(), !run.supported ? "not supported"
                    : String.format("%+7.1f ms, brightness %.3f, jump %.5f",
                            run.getMilliseconds() - (run == nothing ? 0 : nothing.getMilliseconds()),
                            run.brightness, run.jump));
            if (run.brightness < nothing.brightness * 0.4 || run.brightness > nothing.brightness * 2.5) {
                problems.add(run.getName() + " has the brightness " + run.brightness + " instead of "
                        + nothing.brightness);
            }
            if (run.jump > 0.004) {
                problems.add(run.getName() + " flickers by " + run.jump);
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    /** Techniques share results such as motion vectors, so they are also used next to each other. */
    @Test
    void allSlotsTogether() throws Exception {
        TechniqueCatalog catalog = new TechniqueCatalog();
        catalog.add(RenderSlots.LIGHTING, "Deferred", DeferredLighting::new);
        catalog.add(RenderSlots.LIGHTING, "Forward", ForwardLighting::new);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (TechniqueCatalog.Choice lighting : catalog.getChoices(RenderSlots.LIGHTING)) {
            for (int i = 0; i < 7; i++) {
                int number = i;
                for (int frame = 0; frame < 3; frame++) {
                    boolean first = frame == 0;
                    names.add(lighting.getName() + " with all choices " + number);
                    steps.add(app -> {
                        if (first) {
                            for (RenderSlot slot : catalog.getSlots()) {
                                List<TechniqueCatalog.Choice> choices = catalog.getChoices(slot);
                                choices.get(number % choices.size()).use(graph);
                            }
                            lighting.use(graph);
                            graph.setQuality(Quality.LOW);
                        }
                    });
                }
            }
        }
        List<String> problems = new ArrayList<>();
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps, frame -> {
            String name = names.get(next[0]++);
            double sum = 0;
            for (float value : frame.rgba) {
                sum += value;
            }
            // Alpha alone is a quarter.
            if (!(sum / frame.rgba.length > 0.27)) {
                problems.add(name + " is black or has broken pixels");
            }
        });
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    /** In a split screen, view ports do not start in the corner of the window. */
    @Test
    void everyChoiceInTheCornerOfASplitScreen() throws Exception {
        int width = WIDTH / 2;
        int height = HEIGHT / 2;
        int count = 6;
        TechniqueCatalog catalog = new TechniqueCatalog();
        List<Run> runs = new ArrayList<>();
        for (RenderSlot slot : catalog.getSlots()) {
            for (TechniqueCatalog.Choice choice : catalog.getChoices(slot)) {
                runs.add(new Run(slot, choice, Quality.MEDIUM));
            }
        }
        List<List<Frame>> frames = List.of(new ArrayList<>(), new ArrayList<>());
        for (int part = 0; part < 2; part++) {
            float start = part * 0.5f;
            List<Frame> results = frames.get(part);
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int i = 0; i < runs.size() * count; i++) {
                Run run = runs.get(i / count);
                boolean first = i % count == 0;
                steps.add(app -> {
                    if (!first) {
                        return;
                    }
                    app.getCamera().setFrustumPerspective(45f, WIDTH / (float) HEIGHT, 0.1f, 100f);
                    app.getCamera().setViewPort(start, 1f, start, 1f);
                    for (RenderSlot slot : catalog.getSlots()) {
                        graph.setTechnique(slot, null);
                    }
                    graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
                    run.choice.use(graph);
                    LensEffects lens = graph.getTechnique(LensEffects.class);
                    if (lens != null) {
                        // The grain belongs to the pixels of the window.
                        lens.setGrain(0f);
                    }
                });
            }
            int[] next = new int[1];
            HdrRenderer.render(width * (part + 1), height * (part + 1), this::setUp, steps, frame -> {
                if (next[0]++ % count == count - 1) {
                    results.add(frame);
                }
            });
        }
        List<String> problems = new ArrayList<>();
        for (int i = 0; i < runs.size(); i++) {
            double error = 0;
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    error += Math.abs(show(frames.get(0).get(i).get(x, y, 1))
                            - show(frames.get(1).get(i).get(x + width, y + height, 1)));
                }
            }
            error /= width * height;
            System.out.printf("split screen %-50s %.5f%n", runs.get(i).getName(), error);
            if (!(error < 0.01)) {
                problems.add(runs.get(i).getName() + " differs from a view port that fills the output: " + error);
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    private static void finish(Run run, Frame frame, Frame previous, List<String> problems) {
        double sum = 0;
        double jump = 0;
        for (int i = 0; i < frame.rgba.length; i++) {
            float value = frame.rgba[i];
            if (!(value >= 0f && value <= 1.001f)) {
                problems.add(run.getName() + " has the value " + value);
                break;
            }
            if (i % 4 == 1) {
                sum += show(value);
                jump += Math.abs(show(value) - show(previous.rgba[i]));
            }
        }
        run.brightness = sum / (WIDTH * HEIGHT);
        run.jump = jump / (WIDTH * HEIGHT);
        if (run.supported) {
            frame.saveUnchecked("choice-" + run.getName(), 1f);
        }
    }

    private static double show(float value) {
        return Math.pow(value, 1 / 2.2);
    }
}
