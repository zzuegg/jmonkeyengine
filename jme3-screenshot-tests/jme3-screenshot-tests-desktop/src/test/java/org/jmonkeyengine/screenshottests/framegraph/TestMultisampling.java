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
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.Caps;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Torus;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares the edges of objects with {@link FrameGraph#setSamples(int)} with a picture that
 * was drawn at 8 times the resolution.
 */
@Tag("integration")
class TestMultisampling {

    private static final int WIDTH = 320;
    private static final int HEIGHT = 240;
    private static final int FINER = 8;

    private FrameGraph graph;
    private Node wheel;

    private void setUp(SimpleApplication app, float skyBrightness) {
        Assumptions.assumeTrue(app.getRenderer().getCaps().contains(Caps.TextureMultisample),
                "no textures with several samples");
        graph = new FrameGraph(app.getAssetManager());
        app.getViewPort().setPipeline(graph);
        app.getViewPort().setBackgroundColor(ColorRGBA.Black);
        app.getCamera().setLocation(new Vector3f(0f, 0f, 6f));
        app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        Node root = app.getRootNode();
        root.detachAllChildren();

        Geometry sky = add(app, new Quad(40f, 40f), new ColorRGBA(0.6f, 0.8f, 1f, 1f).mult(skyBrightness));
        sky.setLocalTranslation(-20f, -20f, -10f);
        sky.setQueueBucket(Bucket.Sky);
        root.attachChild(sky);

        Material lit = new Material(app.getAssetManager(), "Common/MatDefs/Light/Lighting.j3md");
        wheel = new Node("Wheel");
        for (int i = 0; i < 12; i++) {
            Geometry spoke = new Geometry("Spoke", new Box(0.03f, 1.8f, 0.05f));
            spoke.setMaterial(lit);
            spoke.rotate(0f, 0f, i * FastMath.PI / 12f + 0.05f);
            wheel.attachChild(spoke);
        }
        Geometry rim = new Geometry("Rim", new Torus(64, 16, 0.08f, 1.8f));
        rim.setMaterial(lit);
        wheel.attachChild(rim);
        root.attachChild(wheel);

        Geometry glass = add(app, new Quad(1.6f, 1.6f), new ColorRGBA(0.8f, 0.1f, 0.1f, 0.6f));
        glass.getMaterial().getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        glass.setQueueBucket(Bucket.Transparent);
        glass.setLocalTranslation(0.3f, -0.4f, 1f);
        glass.rotate(0f, 0f, 0.3f);
        root.attachChild(glass);

        AmbientLight ambient = new AmbientLight(ColorRGBA.White.mult(0.1f));
        root.addLight(ambient);
        root.addLight(new DirectionalLight(new Vector3f(-1f, -1f, -2f).normalizeLocal(), ColorRGBA.White));
        root.addLight(new PointLight(new Vector3f(1f, 1f, 2f), new ColorRGBA(1f, 0.6f, 0.2f, 1f), 10f));
    }

    private static Geometry add(SimpleApplication app, Mesh mesh, ColorRGBA color) {
        Geometry result = new Geometry("Object", mesh);
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", color);
        result.setMaterial(material);
        return result;
    }

    /** Draws at a high resolution and takes the average of the final colors. */
    private HdrRenderer.Frame renderReference(float sky, Consumer<SimpleApplication> settings) throws Exception {
        HdrRenderer.Frame fine = HdrRenderer.render(WIDTH * FINER, HEIGHT * FINER, app -> {
            setUp(app, sky);
            settings.accept(app);
        }, List.of(app -> { })).get(0);
        HdrRenderer.Frame result = new HdrRenderer.Frame(WIDTH, HEIGHT);
        for (int i = 0; i < fine.rgba.length / 4; i++) {
            int x = i % fine.width / FINER;
            int y = i / fine.width / FINER;
            for (int c = 0; c < 4; c++) {
                result.rgba[(y * WIDTH + x) * 4 + c] += fine.rgba[i * 4 + c] / (FINER * FINER);
            }
        }
        return result;
    }

    private static double getError(HdrRenderer.Frame frame, HdrRenderer.Frame reference) {
        double sum = 0;
        for (int i = 0; i < frame.rgba.length; i++) {
            double difference = i % 4 == 3 ? 0 : frame.rgba[i] - reference.rgba[i];
            sum += difference * difference;
        }
        return Math.sqrt(sum / (WIDTH * HEIGHT * 3));
    }

    private void compare(String name, float sky, double maxShare, Consumer<SimpleApplication> settings)
            throws Exception {
        HdrRenderer.Frame reference = renderReference(sky, settings);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        int[] samples = {1, 2, 4, 8};
        for (int count : samples) {
            steps.add(app -> graph.setSamples(count));
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, sky);
            settings.accept(app);
        }, steps);
        double[] errors = new double[samples.length];
        for (int i = 0; i < samples.length; i++) {
            errors[i] = getError(frames.get(i), reference);
            System.out.printf("measure %s: %d samples, difference %.4f%n", name, samples[i], errors[i]);
            frames.get(i).save("msaa-" + name + "-" + samples[i], 1f);
        }
        reference.save("msaa-" + name + "-reference", 1f);
        assertTrue(errors[0] > 0.02, "nothing to smooth: " + errors[0]);
        assertTrue(errors[2] < errors[0] * maxShare, "4 samples: " + errors[2] + ", without: " + errors[0]);
    }

    @Test
    void edgesAreSmooth() throws Exception {
        compare("forward", 1f, 0.45, app -> { });
    }

    @Test
    void edgesAreSmoothWithForwardPlusAndReversedDepth() throws Exception {
        compare("plus", 1f, 0.45, app -> {
            graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting());
            graph.setReversedDepth(true);
        });
    }

    /** Averages of HDR colors would show nothing but the sky. */
    @Test
    void edgesInFrontOfABrightSkyAreSmooth() throws Exception {
        compare("bright", 20f, 0.55, app -> graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping()));
    }

    /** Reads the image before the slot of the sky. The glass that follows has no samples. */
    @Test
    void edgesAreSmoothWithAmbientOcclusion() throws Exception {
        compare("occlusion", 1f, 0.65, app -> graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION,
                new GroundTruthAmbientOcclusion()));
    }

    /** One infinite sample must not turn a pixel black or spread to others. */
    @Test
    void infiniteColorsStayBright() throws Exception {
        HdrRenderer.Frame frame = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, 1e9f);
            graph.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
            graph.setSamples(4);
        }, List.of(app -> { })).get(0);
        for (float value : frame.rgba) {
            assertTrue(Float.isFinite(value), "not a number");
        }
        assertTrue(frame.rgba[0] > 0.8f, "sky: " + frame.rgba[0]);
    }

    /** The motion of objects is found with the resolved depth. */
    @Test
    void worksTogetherWithTemporalAntiAliasing() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            steps.add(app -> wheel.rotate(0f, 0f, 0.01f));
        }
        HdrRenderer.Frame reference = renderReference(1f, app -> wheel.rotate(0f, 0f, 0.4f));
        double[] errors = new double[2];
        for (int i = 0; i < 2; i++) {
            int samples = i == 0 ? 1 : 4;
            HdrRenderer.Frame last = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app, 1f);
                graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
                graph.setSamples(samples);
            }, steps).get(steps.size() - 1);
            errors[i] = getError(last, reference);
            System.out.printf("measure moving wheel with temporal anti-aliasing: %d samples, difference %.4f%n",
                    samples, errors[i]);
            last.save("msaa-temporal-" + samples, 1f);
        }
        assertTrue(errors[1] < errors[0] * 1.05, "worse with samples: " + errors[1] + ", without: " + errors[0]);
    }
}
