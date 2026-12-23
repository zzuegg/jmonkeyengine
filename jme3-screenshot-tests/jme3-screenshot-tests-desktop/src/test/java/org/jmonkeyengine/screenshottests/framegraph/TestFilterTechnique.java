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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.Filter;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.FilterTechnique;
import com.jme3.post.filters.BloomFilter;
import com.jme3.post.filters.CartoonEdgeFilter;
import com.jme3.post.filters.DepthOfFieldFilter;
import com.jme3.post.filters.FogFilter;
import com.jme3.post.filters.TranslucentBucketFilter;
import com.jme3.post.ssao.SSAOFilter;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.ForwardTransparency;
import com.jme3.renderer.pipeline.ForwardPipeline;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Image;
import com.jme3.water.WaterFilter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares filters in a slot of the frame graph with the same filters in a FilterPostProcessor.
 */
@Tag("integration")
class TestFilterTechnique {

    private static final int WIDTH = 320;
    private static final int HEIGHT = 180;
    /** Water and similar effects need a few frames until everything has been rendered once. */
    private static final int FRAMES = 3;

    private FrameGraph graph;

    private void setUp(SimpleApplication app) {
        app.getRootNode().addLight(
                new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White.mult(2f)));
        app.getRootNode().addLight(new AmbientLight(ColorRGBA.White.mult(0.4f)));
        app.getViewPort().setBackgroundColor(new ColorRGBA(0.2f, 0.4f, 0.8f, 1f));
        add(app, ColorRGBA.Gray, new Box(8f, 0.1f, 8f), 0f, -1.1f, 0f);
        add(app, ColorRGBA.Orange, new Sphere(24, 32, 1f), -1.2f, 0.2f, 0f);
        add(app, ColorRGBA.Green, new Box(0.6f, 1.4f, 0.6f), 1.3f, 0f, -1f);
        app.getCamera().setLocation(new Vector3f(0f, 1.6f, 6f));
        app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        graph = new FrameGraph(app.getAssetManager());
    }

    private static void add(SimpleApplication app, ColorRGBA color, Mesh mesh, float x, float y, float z) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        app.getRootNode().attachChild(geometry);
    }

    private static WaterFilter water(SimpleApplication app) {
        WaterFilter water = new WaterFilter(app.getRootNode(), new Vector3f(-1f, -2f, -1.5f).normalizeLocal());
        water.setSpeed(0f);
        water.setWaterHeight(-0.4f);
        water.setMaxAmplitude(0.2f);
        return water;
    }

    private static double difference(HdrRenderer.Frame a, HdrRenderer.Frame b) {
        double sum = 0;
        for (int i = 0; i < a.rgba.length; i++) {
            if (i % 4 != 3) {
                sum += Math.abs(a.rgba[i] - b.rgba[i]);
            }
        }
        return sum / (a.width * a.height * 3);
    }

    private void addSteps(List<Consumer<SimpleApplication>> steps, Consumer<SimpleApplication> first) {
        steps.add(first);
        for (int i = 1; i < FRAMES; i++) {
            steps.add(app -> { });
        }
    }

    /** Renders without the filter, with a FilterPostProcessor, and in a slot. */
    private void compare(String name, Function<SimpleApplication, Filter> create) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        FilterPostProcessor[] processor = new FilterPostProcessor[1];
        addSteps(steps, app -> { });
        addSteps(steps, app -> {
            processor[0] = new FilterPostProcessor(app.getAssetManager());
            processor[0].setFrameBufferFormat(Image.Format.RGBA16F);
            processor[0].addFilter(create.apply(app));
            app.getViewPort().addProcessor(processor[0]);
        });
        addSteps(steps, app -> {
            app.getViewPort().removeProcessor(processor[0]);
            graph.setTechnique(RenderSlots.EFFECTS, new FilterTechnique(create.apply(app)));
            app.getViewPort().setPipeline(graph);
        });
        addSteps(steps, app -> graph.setReversedDepth(true));
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        HdrRenderer.Frame plain = frames.get(FRAMES - 1);
        HdrRenderer.Frame expected = frames.get(2 * FRAMES - 1);
        HdrRenderer.Frame actual = frames.get(3 * FRAMES - 1);
        expected.save("filter-" + name + "-processor", 1f);
        actual.save("filter-" + name + "-slot", 1f);
        double effect = difference(plain, expected);
        double error = difference(expected, actual);
        System.out.printf("%s changes the picture by %.5f, and the slot differs by %.6f%n", name, effect, error);
        assertTrue(effect > 0.002, name + " has no effect: " + effect);
        // Rounded differently: bloom makes the picture much brighter than the others.
        assertTrue(error < Math.max(0.0005, effect * 0.002), name + " differs by " + error);

        HdrRenderer.Frame reversed = frames.get(4 * FRAMES - 1);
        reversed.save("filter-" + name + "-reversed-depth", 1f);
        error = difference(expected, reversed);
        System.out.printf("%s differs by %.6f with reversed depth%n", name, error);
        assertTrue(error < Math.max(0.0005, effect * 0.002), name + " differs by " + error + " with reversed depth");
    }

    @Test
    void fog() throws Exception {
        compare("fog", app -> new FogFilter(ColorRGBA.Red, 1.5f, 20f));
    }

    @Test
    void water() throws Exception {
        compare("water", TestFilterTechnique::water);
    }

    /** Has passes of its own, which read the image of the scene. */
    @Test
    void bloom() throws Exception {
        compare("bloom", app -> {
            BloomFilter bloom = new BloomFilter(BloomFilter.GlowMode.Scene);
            bloom.setExposurePower(1f);
            return bloom;
        });
    }

    /** Draws the normals of the scene. */
    @Test
    void cartoonEdge() throws Exception {
        compare("cartoon-edge", app -> new CartoonEdgeFilter());
    }

    /** Draws the normals of the scene, and has passes that read the depth. */
    @Test
    void ambientOcclusion() throws Exception {
        compare("ssao", app -> new SSAOFilter(2f, 4f, 0.4f, 0.1f));
    }

    /** The normals are in a buffer that is as large as the view port, not as the output. */
    @Test
    void ambientOcclusionInHalfTheOutput() throws Exception {
        HdrRenderer.Frame[] frames = new HdrRenderer.Frame[2];
        for (int i = 0; i < 2; i++) {
            boolean half = i == 0;
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            addSteps(steps, app -> {
                app.getCamera().setFrustumPerspective(45f, WIDTH / (float) HEIGHT, 1f, 100f);
                app.getCamera().setViewPort(half ? 0.5f : 0f, 1f, 0f, 1f);
                graph.setTechnique(RenderSlots.EFFECTS, new FilterTechnique(new SSAOFilter(2f, 4f, 0.4f, 0.1f)));
                app.getViewPort().setPipeline(graph);
            });
            frames[i] = HdrRenderer.render(half ? WIDTH : WIDTH / 2, HEIGHT, this::setUp, steps).get(FRAMES - 1);
        }
        frames[0].save("filter-ssao-half", 1f);
        double error = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH / 2; x++) {
                error += Math.abs(frames[0].get(x + WIDTH / 2, y, 1) - frames[1].get(x, y, 1));
            }
        }
        error /= WIDTH / 2 * HEIGHT;
        assertTrue(error < 0.0005, "Differs from a view port that fills the output: " + error);
    }

    @Test
    void ambientOcclusionAtLowerResolution() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        SSAOFilter ssao = new SSAOFilter(2f, 4f, 0.4f, 0.1f);
        addSteps(steps, app -> {
            graph.setTechnique(RenderSlots.EFFECTS, new FilterTechnique(ssao));
            app.getViewPort().setPipeline(graph);
        });
        addSteps(steps, app -> graph.setRenderScale(0.5f));
        addSteps(steps, app -> ssao.setEnabled(false));
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        HdrRenderer.Frame full = frames.get(FRAMES - 1);
        HdrRenderer.Frame half = frames.get(2 * FRAMES - 1);
        HdrRenderer.Frame off = frames.get(3 * FRAMES - 1);
        half.save("filter-ssao-lower-resolution", 1f);
        double[] darker = new double[2];
        double error = 0;
        // Without the edges of objects, which are blurred at half the resolution: the ground in front.
        int count = 0;
        for (int y = 5; y < HEIGHT / 4; y++) {
            for (int x = 5; x < WIDTH - 5; x++) {
                darker[0] += off.get(x, y, 1) - full.get(x, y, 1);
                darker[1] += off.get(x, y, 1) - half.get(x, y, 1);
                error += Math.abs(full.get(x, y, 1) - half.get(x, y, 1));
                count++;
            }
        }
        System.out.printf("occlusion on the ground: %.5f, at half the resolution %.5f, difference %.5f%n",
                darker[0] / count, darker[1] / count, error / count);
        assertTrue(Math.abs(darker[0] - darker[1]) / count < 0.005, "Not as dark at half the resolution");
        assertTrue(error / count < 0.01, "Differs at half the resolution: " + error / count);
    }

    @Test
    void depthOfField() throws Exception {
        compare("depth-of-field", app -> {
            DepthOfFieldFilter filter = new DepthOfFieldFilter();
            filter.setFocusDistance(0f);
            filter.setFocusRange(3f);
            filter.setBlurScale(2f);
            return filter;
        });
    }

    /** Runs before tone mapping, can be turned off, and follows the resolution of the graph. */
    @Test
    void changesWhileRunning() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        FogFilter fog = new FogFilter(new ColorRGBA(50f, 0f, 0f, 1f), 50f, 1f);
        addSteps(steps, app -> {
            graph.setTechnique(RenderSlots.VOLUMETRICS, new FilterTechnique(fog));
            graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping(ToneMapping.Curve.CLAMP));
            app.getViewPort().setPipeline(graph);
        });
        addSteps(steps, app -> graph.setRenderScale(0.5f));
        addSteps(steps, app -> fog.setEnabled(false));
        addSteps(steps, app -> {
            fog.setEnabled(true);
            graph.setRenderScale(1f);
        });
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        HdrRenderer.Frame full = frames.get(FRAMES - 1);
        HdrRenderer.Frame half = frames.get(2 * FRAMES - 1);
        HdrRenderer.Frame off = frames.get(3 * FRAMES - 1);
        HdrRenderer.Frame again = frames.get(4 * FRAMES - 1);
        int x = WIDTH / 2;
        int y = HEIGHT / 4;
        assertEquals(1f, full.get(x, y, 0), 0.01f, "Tone mapping must see the fog");
        assertEquals(1f, half.get(x, y, 0), 0.01f);
        assertTrue(difference(full, half) < 0.02, "Half resolution differs by " + difference(full, half));
        assertTrue(full.get(x, y, 2) < 0.1f, "The fog is not red: " + full.get(x, y, 2));
        assertTrue(off.get(x, y, 2) > 0.3f, "The filter is still on: " + off.get(x, y, 2));
        assertTrue(difference(full, again) < 1e-4, "Differs after turning it on again: " + difference(full, again));
    }

    @Test
    void canStartTurnedOff() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        FogFilter fog = new FogFilter(ColorRGBA.Red, 50f, 1f);
        fog.setEnabled(false);
        addSteps(steps, app -> {
            graph.setTechnique(RenderSlots.VOLUMETRICS, new FilterTechnique(fog));
            app.getViewPort().setPipeline(graph);
        });
        addSteps(steps, app -> fog.setEnabled(true));
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        assertTrue(frames.get(FRAMES - 1).get(WIDTH / 2, HEIGHT / 4, 1) > 0.1f);
        assertTrue(frames.get(2 * FRAMES - 1).get(WIDTH / 2, HEIGHT / 4, 1) < 0.01f, "The fog is still off");
    }

    /** The mirror image of the water must not enter the graph again. */
    @Test
    void waterInTheDefaultPipeline() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        addSteps(steps, app -> {
            graph.setTechnique(RenderSlots.WATER, new FilterTechnique(water(app)));
            app.getViewPort().setPipeline(graph);
        });
        addSteps(steps, app -> {
            app.getViewPort().setPipeline(null);
            app.getGuiViewPort().setPipeline(new ForwardPipeline());
            app.getRenderManager().setPipeline(graph);
        });
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        double error = difference(frames.get(FRAMES - 1), frames.get(2 * FRAMES - 1));
        assertTrue(error < 1e-4, "Differs as the default pipeline: " + error);
    }

    @Test
    void movesToAnotherViewPort() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        addSteps(steps, app -> {
            graph.setTechnique(RenderSlots.VOLUMETRICS, new FilterTechnique(new FogFilter(ColorRGBA.Red, 50f, 1f)));
            app.getViewPort().setPipeline(graph);
        });
        addSteps(steps, app -> {
            ViewPort old = app.getViewPort();
            app.getRenderManager().removeMainView(old);
            ViewPort other = app.getRenderManager().createMainView("Other", app.getCamera());
            other.setClearFlags(true, true, true);
            other.attachScene(app.getRootNode());
            other.setOutputFrameBuffer(old.getOutputFrameBuffer());
            other.setPipeline(graph);
        });
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        for (int step = 1; step <= 2; step++) {
            HdrRenderer.Frame frame = frames.get(step * FRAMES - 1);
            assertTrue(frame.get(WIDTH / 2, HEIGHT / 4, 1) < 0.01f, "No fog in view port " + step);
            assertTrue(frame.get(WIDTH / 2, HEIGHT / 4, 0) > 0.9f, "No fog in view port " + step);
        }
    }

    /** A filter can cover the objects of one transparent bucket, and not those of the other. */
    @Test
    void betweenTheTransparentBuckets() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        addSteps(steps, app -> {
            for (int i = 0; i < 2; i++) {
                add(app, ColorRGBA.Black, new Box(0.5f, 0.5f, 0.01f), i * 2f - 1f, 1f, 4f);
                Geometry pane = (Geometry) app.getRootNode().getChild(app.getRootNode().getQuantity() - 1);
                Material material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
                material.setColor("Color", new ColorRGBA(0f, 1f, 0f, 0.5f));
                material.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
                pane.setMaterial(material);
                pane.setQueueBucket(i == 0 ? Bucket.Transparent : Bucket.Translucent);
            }
            graph.addTechnique(RenderSlots.CLOUDS, new ForwardTransparency(Bucket.Transparent));
            graph.setTechnique(RenderSlots.WATER, new FilterTechnique(new FogFilter(ColorRGBA.Red, 50f, 0.01f)));
            graph.setTechnique(RenderSlots.TRANSPARENCY, new ForwardTransparency(Bucket.Translucent));
            app.getViewPort().setPipeline(graph);
        });
        HdrRenderer.Frame frame = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps).get(FRAMES - 1);
        frame.save("filter-between-buckets", 1f);
        int y = HEIGHT / 2;
        int translucent = 0;
        for (int x = 0; x < WIDTH; x++) {
            float green = frame.get(x, y, 1);
            if (x < WIDTH / 2) {
                assertTrue(green < 0.01f, "The filter does not cover the transparent bucket: " + green);
            } else if (Math.abs(green - 0.5f) < 0.01f) {
                translucent++;
            }
        }
        assertTrue(translucent > 20, "The filter covers the translucent bucket: " + translucent);
    }

    /** One graph for two halves of the screen. Each needs its own mirror image of the scene. */
    @Test
    void twoViewPorts() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        ViewPort[] second = new ViewPort[1];
        FilterTechnique[] technique = new FilterTechnique[1];
        addSteps(steps, app -> {
            technique[0] = new FilterTechnique(() -> water(app));
            graph.setTechnique(RenderSlots.WATER, technique[0]);
            app.getViewPort().setPipeline(graph);
            app.getCamera().setViewPort(0f, 0.5f, 0f, 1f);
            second[0] = app.getRenderManager().createMainView("Second", app.getCamera().clone());
            second[0].getCamera().setViewPort(0.5f, 1f, 0f, 1f);
            second[0].setBackgroundColor(app.getViewPort().getBackgroundColor());
            // The first view port clears the whole output.
            second[0].setClearFlags(false, false, false);
            second[0].attachScene(app.getRootNode());
            second[0].setOutputFrameBuffer(app.getViewPort().getOutputFrameBuffer());
            second[0].setPipeline(graph);
        });
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        HdrRenderer.Frame frame = frames.get(FRAMES - 1);
        frame.save("filter-two-view-ports", 1f);
        assertNotNull(technique[0].getFilter(second[0]));
        double error = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH / 2; x++) {
                // The sky of the second one stays transparent, but the water covers it.
                if (y < HEIGHT / 3) {
                    error += Math.abs(frame.get(x, y, 1) - frame.get(x + WIDTH / 2, y, 1));
                }
            }
        }
        error /= WIDTH / 2 * (HEIGHT / 3);
        assertTrue(error < 0.001, "The halves differ by " + error);
    }

    @Test
    void refusesWhatCannotWork() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> new FilterTechnique(new TranslucentBucketFilter()));
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> {
            graph.setTechnique(RenderSlots.VOLUMETRICS, new FilterTechnique(new FogFilter()));
            app.getViewPort().setPipeline(graph);
            ViewPort other = app.getRenderManager().createMainView("Other", app.getCamera().clone());
            assertNotSame(other, app.getViewPort());
            other.attachScene(app.getRootNode());
            other.setPipeline(graph);
        });
        Throwable e = assertThrows(Exception.class, () -> HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps));
        while (e.getCause() != null) {
            e = e.getCause();
        }
        assertTrue(e.getMessage().contains("one view port"), e.toString());
    }
}
