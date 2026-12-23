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
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.util.SkyFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares temporal anti-aliasing with the average of many frames that see the scene from
 * different points inside the pixels, which is the picture it should reach.
 */
@Tag("integration")
class TestTemporalAntiAliasing {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    private static final int REFERENCE_FRAMES = 64;

    private FrameGraph graph;
    private Node turning;
    private Geometry flying;
    /** Whether everything only moves in every second frame. */
    private boolean isUneven;

    /** Moves the scene inside the pixels, on a regular grid. */
    static class Shift extends RenderTechnique {
        @Override
        protected void build(FrameGraphBuilder builder) {
        }

        @Override
        protected void updateCamera(Camera camera, int width, int height, long frame) {
            float x = ((frame % 8) + 0.5f) / 8f - 0.5f;
            float y = ((frame / 8 % 8) + 0.5f) / 8f - 0.5f;
            Matrix4f shift = new Matrix4f();
            shift.m03 = x * 2f / width;
            shift.m13 = y * 2f / height;
            camera.setProjectionMatrix(shift.mult(camera.getProjectionMatrix()));
        }
    }

    private void setUp(SimpleApplication app) {
        Node root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White.mult(2f)));
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.4f)));
        root.addLight(((Node) app.getAssetManager().loadModel("Scenes/defaultProbe.j3o")).getLocalLightList().get(0));
        root.attachChild(SkyFactory.createSky(app.getAssetManager(), "Textures/Sky/Path.hdr", SkyFactory.EnvMapType.EquirectMap));
        add(root, material(app, ColorRGBA.Gray), new Box(8f, 0.1f, 8f), 0f, -0.1f, 0f);
        // Thin wires, thinner than a pixel in the distance.
        Material dark = material(app, ColorRGBA.DarkGray);
        for (int i = 0; i < 16; i++) {
            add(root, dark, new Box(0.012f, 1f, 0.012f), i * 0.4f - 3f, 1f, -3f);
        }
        add(root, dark, new Box(3.2f, 0.012f, 0.012f), 0f, 1.5f, -3f);
        turning = new Node("Turning");
        turning.setLocalTranslation(-1.5f, 0.8f, 0f);
        root.attachChild(turning);
        Material brick = material(app, ColorRGBA.White);
        brick.setTexture("BaseColorMap", app.getAssetManager().loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg"));
        add(turning, brick, new Box(0.6f, 0.6f, 0.6f), 0f, 0f, 0f);
        Geometry metal = add(root, material(app, ColorRGBA.Orange), new Sphere(32, 48, 0.6f), 1.6f, 0.6f, 0f);
        metal.getMaterial().setFloat("Metallic", 1f);
        metal.getMaterial().setFloat("Roughness", 0.15f);
        flying = add(root, material(app, ColorRGBA.Red), new Box(0.3f, 0.3f, 0.3f), 0f, 2f, 1f);
        app.getCamera().setLocation(new Vector3f(0f, 1.6f, 5f));
        app.getCamera().lookAt(new Vector3f(0f, 0.9f, 0f), Vector3f.UNIT_Y);
        graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        app.getViewPort().setPipeline(graph);
    }

    private static Material material(SimpleApplication app, ColorRGBA color) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 0.5f);
        return material;
    }

    private static Geometry add(Node parent, Material material, Mesh mesh, float x, float y, float z) {
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        parent.attachChild(geometry);
        return geometry;
    }

    /** The scene at a point in time. */
    private void move(SimpleApplication app, float time, boolean cameraMoves) {
        if (isUneven) {
            time = 2f * FastMath.floor(time / 2f);
        }
        turning.setLocalRotation(new Quaternion().fromAngles(0.3f, time * 0.03f, 0f));
        flying.setLocalTranslation(time * 0.12f - 3f, 2f, 1f);
        if (cameraMoves) {
            app.getCamera().setLocation(new Vector3f(FastMath.sin(time * 0.04f) * 0.8f, 1.6f, 5f - time * 0.01f));
            app.getCamera().lookAt(new Vector3f(0f, 0.9f, 0f), Vector3f.UNIT_Y);
        }
    }

    private static double display(float value) {
        return Math.pow(value / (1.0 + value), 1 / 2.2);
    }

    /** Returns the root mean square difference, as seen on a display. */
    private static double difference(HdrRenderer.Frame a, HdrRenderer.Frame b) {
        double sum = 0;
        for (int i = 0; i < a.rgba.length; i++) {
            if (i % 4 != 3) {
                double d = display(a.rgba[i]) - display(b.rgba[i]);
                sum += d * d;
            }
        }
        return Math.sqrt(sum / (a.width * a.height * 3));
    }

    private void run(String name, int time, float speed, double allowed, double allowedFlicker) throws Exception {
        run(name, time, speed, 1f, allowed, allowedFlicker);
    }

    private void run(String name, int time, float speed, float scale, double allowed, double allowedFlicker)
            throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < REFERENCE_FRAMES; i++) {
            int shift = i;
            steps.add(app -> {
                move(app, time, true);
                if (shift == 0) {
                    graph.setTechnique(RenderSlots.ANTI_ALIASING, new Shift());
                }
            });
        }
        steps.add(app -> {
            graph.setTechnique(RenderSlots.ANTI_ALIASING, null);
            graph.setRenderScale(scale);
        });
        int frames = scale < 1f ? 100 : 40;
        for (int i = time - frames; i <= time; i++) {
            int now = i;
            steps.add(app -> {
                move(app, time + (now - time) * speed, true);
                if (now == time - frames) {
                    graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
                }
            });
        }
        HdrRenderer.Frame reference = new HdrRenderer.Frame(WIDTH, HEIGHT);
        HdrRenderer.Frame[] kept = new HdrRenderer.Frame[3];
        double[] flicker = new double[1];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps, frame -> {
            int step = next[0]++;
            if (step < REFERENCE_FRAMES) {
                for (int i = 0; i < frame.rgba.length; i++) {
                    // Averages what is seen on a display, so that single bright pixels do not dominate.
                    reference.rgba[i] += frame.rgba[i] / (1f + frame.rgba[i]) / REFERENCE_FRAMES;
                }
            } else if (step == REFERENCE_FRAMES) {
                kept[0] = frame;
            } else {
                if (step > REFERENCE_FRAMES + frames - 8) {
                    flicker[0] = Math.max(flicker[0], difference(kept[1], frame));
                }
                kept[1] = frame;
            }
        });
        for (int i = 0; i < reference.rgba.length; i++) {
            reference.rgba[i] = reference.rgba[i] / Math.max(1e-6f, 1f - reference.rgba[i]);
        }
        reference.save("taa-" + name + "-reference", 0.7f);
        kept[0].save("taa-" + name + "-off", 0.7f);
        kept[1].save("taa-" + name + "-on", 0.7f);
        double off = difference(reference, kept[0]);
        double on = difference(reference, kept[1]);
        System.out.printf("%s: difference from the reference %.4f without and %.4f with anti-aliasing, "
                + "difference between frames %.4f%n", name, off, on, flicker[0]);
        assertTrue(on < off * allowed, name + ": " + on + " instead of " + off);
        assertTrue(flicker[0] < allowedFlicker, name + " flickers: " + flicker[0]);
    }

    /**
     * Moves the camera slowly, and measures how much each pixel jumps back and forth.
     */
    @Test
    void shimmering() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int run = 0; run < 2; run++) {
            for (int i = 0; i < 30; i++) {
                int now = i;
                RenderTechnique technique = run == 0 ? null : new TemporalAntiAliasing();
                steps.add(app -> {
                    app.getCamera().setLocation(new Vector3f(now * 0.004f, 1.6f + now * 0.002f, 5f));
                    if (now == 0) {
                        graph.setTechnique(RenderSlots.ANTI_ALIASING, technique);
                    }
                });
            }
        }
        double[] jumps = new double[2];
        HdrRenderer.Frame[] last = new HdrRenderer.Frame[2];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps, frame -> {
            int step = next[0]++;
            if (step % 30 >= 20) {
                double sum = 0;
                for (int i = 0; i < frame.rgba.length; i++) {
                    if (i % 4 != 3) {
                        double d = display(last[0].rgba[i]) - 2 * display(last[1].rgba[i]) + display(frame.rgba[i]);
                        sum += d * d;
                    }
                }
                jumps[step / 30] += Math.sqrt(sum / (WIDTH * HEIGHT * 3)) / 10;
            }
            last[0] = last[1];
            last[1] = frame;
        });
        System.out.printf("shimmering: %.4f without and %.4f with anti-aliasing%n", jumps[0], jumps[1]);
        assertTrue(jumps[1] < jumps[0] * 0.35, "shimmering: " + jumps[1] + " instead of " + jumps[0]);
    }

    /**
     * Moves the camera slowly past a lamp that is thousands of times brighter than what
     * is around it.
     */
    @Test
    void veryBrightEdges() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            int now = i;
            steps.add(app -> app.getCamera().setLocation(new Vector3f(now * 0.0015f, 0f, 5f)));
        }
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            app.getViewPort().setBackgroundColor(new ColorRGBA(0.5f, 0.5f, 0.5f, 1f));
            Material lamp = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            lamp.setColor("Color", new ColorRGBA(5000f, 5000f, 5000f, 1f));
            add(app.getRootNode(), lamp, new Sphere(16, 16, 0.7f), 0f, 0f, 0f);
            graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
            app.getViewPort().setPipeline(graph);
        }, steps, frame -> {
            for (float value : frame.rgba) {
                assertTrue(value >= 0f && value < 6000f, "Wrong value " + value);
            }
        });
    }

    /**
     * While it gets dark quickly, the edges of an object must not be brighter than the sky behind it.
     */
    @Test
    void changingLight() throws Exception {
        for (float scale : new float[]{1f, 0.5f}) {
            int frames = 80;
            float sky = 0.8f;
            Material[] leaves = new Material[1];
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int i = 0; i < frames; i++) {
                float light = (float) Math.pow(0.95, Math.min(40, Math.max(0, i - 20)));
                steps.add(app -> {
                    app.getViewPort().setBackgroundColor(new ColorRGBA(sky * light, sky * light, sky * light, 1f));
                    leaves[0].setColor("Color", new ColorRGBA(0.05f * light, 0.1f * light, 0.02f * light, 1f));
                });
            }
            HdrRenderer.Frame[] last = new HdrRenderer.Frame[1];
            double[] line = new double[1];
            double[] flicker = new double[1];
            int[] next = new int[1];
            HdrRenderer.render(WIDTH, HEIGHT, app -> {
                leaves[0] = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
                add(app.getRootNode(), leaves[0], new Sphere(16, 16, 0.7f), 0f, 0f, 0f);
                add(app.getRootNode(), leaves[0], new Box(3f, 0.02f, 0.02f), 0f, 1f, 0f).rotate(0f, 0f, 0.1f);
                app.getCamera().setLocation(new Vector3f(0f, 0f, 5f));
                graph = new FrameGraph(app.getAssetManager());
                graph.setRenderScale(scale);
                graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
                app.getViewPort().setPipeline(graph);
            }, steps, frame -> {
                double background = sky * Math.pow(0.95, Math.min(40, Math.max(0, next[0]++ - 20)));
                for (int i = 0; i < frame.rgba.length; i += 4) {
                    line[0] = Math.max(line[0], frame.rgba[i] / background);
                }
                flicker[0] = last[0] == null ? 0 : difference(last[0], frame);
                last[0] = frame;
            });
            last[0].save("taa-dark" + (scale < 1f ? "-half" : ""), 0.7f);
            System.out.printf("changing light at scale %.1f: edges up to %.2f times as bright as the sky, then a "
                    + "difference between frames of %.4f%n", scale, line[0], flicker[0]);
            assertTrue(line[0] < (scale < 1f ? 1.35 : 1.15), "a bright line around the object: " + line[0]);
            assertTrue(flicker[0] < 0.003, "the edges flicker: " + flicker[0]);
        }
    }

    @Test
    void standingStill() throws Exception {
        run("still", 20, 0f, 0.4, 0.003);
    }

    @Test
    void upscalingWhileStandingStill() throws Exception {
        run("still-two-thirds", 20, 0f, 2f / 3f, 0.4, 0.003);
        run("still-half", 20, 0f, 0.5f, 0.4, 0.003);
    }

    @Test
    void upscalingWhileMoving() throws Exception {
        run("moving-two-thirds", 40, 1f, 2f / 3f, 1.05, 1.0);
        run("moving-half", 40, 1f, 0.5f, 1.05, 1.0);
    }

    /**
     * A bright wire must keep its light, although many frames have no sample of it. A thin
     * transparent spark that flies past, and a wire that disappears, must not stay visible.
     */
    @Test
    void upscalingThinLines() throws Exception {
        Geometry[] lines = new Geometry[2];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 150; i++) {
            int now = i;
            steps.add(app -> {
                if (now == 60) {
                    lines[1] = add(app.getRootNode(), lines[0].getMaterial().clone(), new Box(0.01f, 0.5f, 0.01f),
                            0f, 0f, 0f);
                    lines[1].setQueueBucket(RenderQueue.Bucket.Transparent);
                }
                if (now >= 60 && now < 90) {
                    lines[1].setLocalTranslation((now - 60) * 0.05f + 0.3f, 0f, 0f);
                } else if (now == 90) {
                    lines[1].removeFromParent();
                } else if (now == 120) {
                    lines[0].removeFromParent();
                }
            });
        }
        double[] light = new double[150];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            app.getViewPort().setBackgroundColor(new ColorRGBA(0.05f, 0.05f, 0.05f, 1f));
            Material bright = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            bright.setColor("Color", new ColorRGBA(4f, 4f, 4f, 1f));
            lines[0] = add(app.getRootNode(), bright, new Box(0.006f, 1f, 0.006f), -1f, 0f, 0f);
            app.getCamera().setLocation(new Vector3f(0f, 0f, 5f));
            graph = new FrameGraph(app.getAssetManager());
            graph.setRenderScale(0.5f);
            graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
            app.getViewPort().setPipeline(graph);
        }, steps, new Consumer<HdrRenderer.Frame>() {
            private int step;

            @Override
            public void accept(HdrRenderer.Frame frame) {
                // The wire is on the left side, the spark on the right one.
                boolean right = step >= 60 && step < 120;
                for (int y = HEIGHT / 2 - 40; y < HEIGHT / 2 + 40; y++) {
                    for (int x = right ? WIDTH / 2 : 0; x < (right ? WIDTH : WIDTH / 2); x++) {
                        light[step] += frame.rgba[(y * WIDTH + x) * 4] - 0.05;
                    }
                }
                step++;
            }
        });
        double smallest = Double.MAX_VALUE;
        double largest = 0;
        for (int i = 40; i < 60; i++) {
            smallest = Math.min(smallest, light[i]);
            largest = Math.max(largest, light[i]);
        }
        System.out.printf("thin lines: light of the wire %.1f to %.1f, of the spark %.1f, then %.1f, %.1f after 4 and "
                + "12 frames, of the removed wire %.1f, %.1f, %.1f after 4, 12 and 24 frames%n", smallest, largest,
                light[80], light[94], light[102], light[124], light[132], light[144]);
        assertTrue(smallest > largest * 0.75, "the wire flickers: " + smallest + " to " + largest);
        assertTrue(light[102] < largest * 0.05, "the spark stays: " + light[102]);
        assertTrue(light[144] < largest * 0.05, "the removed wire stays: " + light[144]);
    }

    /**
     * Sparks that fly in front of leaves must be as bright as without anti-aliasing, and leave
     * nothing behind. Glass and a thin transparent wire that stand still must be calm.
     */
    @Test
    void transparentObjects() throws Exception {
        for (float scale : new float[]{1f, 0.5f}) {
            transparentObjects(scale, false);
        }
    }

    /** Many sparks hit the same pixels again and again. */
    @Test
    void denseSparks() throws Exception {
        for (float scale : new float[]{1f, 0.5f}) {
            transparentObjects(scale, true);
        }
    }

    private void transparentObjects(float scale, boolean isDense) throws Exception {
        Geometry[] sparks = new Geometry[8];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 120; i++) {
            int now = i;
            steps.add(app -> {
                if (now == 40 || now == 80) {
                    // Without anti-aliasing, then without sparks.
                    graph.setTechnique(RenderSlots.ANTI_ALIASING, now == 40 ? null : new TemporalAntiAliasing());
                }
                for (int j = 0; j < sparks.length; j++) {
                    float start = isDense ? j * 1.25f : j * 0.63f;
                    float y = isDense ? 0.5f + j / 4 * 0.8f : 0.5f + j * 0.2f;
                    sparks[j].setLocalTranslation(-2.5f + (now * 0.11f + start) % 5f, y, 1f);
                    sparks[j].setCullHint(now < 80 ? Spatial.CullHint.Never : Spatial.CullHint.Always);
                }
            });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            graph.setRenderScale(scale);
            graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
            Material bright = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            bright.setColor("Color", new ColorRGBA(8f, 4f, 1f, 1f));
            for (int i = 0; i < sparks.length; i++) {
                sparks[i] = add(app.getRootNode(), bright, new Box(0.04f, 0.04f, 0.01f), 0f, 0f, 0f);
                sparks[i].setQueueBucket(RenderQueue.Bucket.Transparent);
            }
            Material glass = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            glass.setColor("Color", new ColorRGBA(0.2f, 0.6f, 0.3f, 0.5f));
            glass.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
            add(app.getRootNode(), glass, new Box(0.5f, 0.4f, 0.01f), 1.2f, 0.5f, 1.5f)
                    .setQueueBucket(RenderQueue.Bucket.Transparent);
            Geometry wire = add(app.getRootNode(), glass, new Box(0.01f, 0.6f, 0.01f), -0.6f, 0.6f, 1.5f);
            wire.setQueueBucket(RenderQueue.Bucket.Transparent);
            wire.rotate(0f, 0f, 0.3f);
        }, steps);
        String name = (isDense ? "-dense" : "") + (scale < 1f ? "-half" : "");
        frames.get(39).save("taa-sparks-on" + name, 0.7f);
        frames.get(79).save("taa-sparks-off" + name, 0.7f);
        frames.get(119).save("taa-no-sparks" + name, 0.7f);
        double[] light = {countSparks(frames.get(39), frames.get(119)), countSparks(frames.get(79), frames.get(119))};
        double flicker = 0;
        for (int i = 110; i < 119; i++) {
            flicker = Math.max(flicker, difference(frames.get(i), frames.get(i + 1)));
        }
        System.out.printf("sparks%s: %.0f pixels with and %.0f without anti-aliasing, difference between frames %.4f%n",
                name, light[0], light[1], flicker);
        // With few pixels, a part of each spark is where the one before it was.
        double part = isDense && scale < 1f ? 0.35 : 0.6;
        assertTrue(light[0] > light[1] * part, "the sparks are too faint: " + light[0] + " instead of " + light[1]);
        assertTrue(flicker < 0.003, "transparent objects flicker: " + flicker);
    }

    private static double countSparks(HdrRenderer.Frame frame, HdrRenderer.Frame background) {
        double count = 0;
        for (int i = 0; i < frame.rgba.length; i += 4) {
            count += frame.rgba[i] > background.rgba[i] + 2f ? 1 : 0;
        }
        return count;
    }

    /**
     * The sails of a wheel must not leave lines on what is behind them.
     */
    @Test
    void turningWheel() throws Exception {
        turningWheel(1f, 0.017);
        turningWheel(0.5f, 0.035);
    }

    private void turningWheel(float scale, double allowed) throws Exception {
        Node wheel = new Node("Wheel");
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < REFERENCE_FRAMES + 41; i++) {
            int now = i;
            steps.add(app -> {
                int time = now < REFERENCE_FRAMES ? 40 : now - REFERENCE_FRAMES;
                wheel.setLocalRotation(new Quaternion().fromAngles(0f, 0f, time * 0.15f));
                if (now == 0) {
                    graph.setTechnique(RenderSlots.ANTI_ALIASING, new Shift());
                } else if (now == REFERENCE_FRAMES) {
                    graph.setRenderScale(scale);
                    graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
                }
            });
        }
        HdrRenderer.Frame reference = new HdrRenderer.Frame(WIDTH, HEIGHT);
        HdrRenderer.Frame[] last = new HdrRenderer.Frame[1];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            turning.removeFromParent();
            flying.removeFromParent();
            Node root = app.getRootNode();
            root.attachChild(wheel);
            wheel.setLocalTranslation(0f, 1.3f, 2.5f);
            add(root, material(app, new ColorRGBA(0.02f, 0.03f, 0.06f, 1f)), new Box(1f, 2f, 0.1f), 1f, 1f, 1f);
            ColorRGBA[] colors = {ColorRGBA.Orange, ColorRGBA.Cyan, ColorRGBA.White};
            for (int i = 0; i < 6; i++) {
                Geometry sail = add(wheel, material(app, colors[i % 3]), new Box(0.08f, 0.35f, 0.01f), 0f, 0f, 0f);
                sail.setLocalRotation(new Quaternion().fromAngles(0f, 0f, i * FastMath.TWO_PI / 6f));
                sail.setLocalTranslation(sail.getLocalRotation().mult(new Vector3f(0f, 0.45f, 0f)));
            }
        }, steps, frame -> {
            if (next[0]++ < REFERENCE_FRAMES) {
                for (int i = 0; i < frame.rgba.length; i++) {
                    reference.rgba[i] += frame.rgba[i] / (1f + frame.rgba[i]) / REFERENCE_FRAMES;
                }
            }
            last[0] = frame;
        });
        for (int i = 0; i < reference.rgba.length; i++) {
            reference.rgba[i] = reference.rgba[i] / Math.max(1e-6f, 1f - reference.rgba[i]);
        }
        String name = scale < 1f ? "-half" : "";
        reference.save("taa-wheel-reference", 0.7f);
        last[0].save("taa-wheel" + name, 0.7f);
        double result = difference(reference, last[0]);
        System.out.printf("wheel%s: difference from the reference %.4f%n", name, result);
        assertTrue(result < allowed, "lines behind the wheel: " + result);
    }

    @Test
    void upscalingWhileMovingSlowly() throws Exception {
        run("slow", 40, 0.1f, 1f, 0.7, 1.0);
        run("slow-two-thirds", 40, 0.1f, 2f / 3f, 0.8, 1.0);
        run("slow-half", 40, 0.1f, 0.5f, 0.75, 1.0);
    }

    @Test
    void moving() throws Exception {
        run("moving", 40, 1f, 1.05, 1.0);
    }

    @Test
    void movingUnevenly() throws Exception {
        isUneven = true;
        run("uneven", 41, 1f, 1.05, 1.0);
        run("slow-uneven", 41, 0.25f, 0.75, 1.0);
    }
}
