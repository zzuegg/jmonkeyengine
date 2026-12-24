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
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.FastMotionBlur;
import com.jme3.post.technique.MotionBlur;
import com.jme3.post.technique.ShutterBlur;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.system.NanoTimer;
import com.jme3.util.SkyFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Compares motion blur with the average of many moments while the shutter is open, which is
 * what a real camera sees.
 */
@Tag("integration")
class TestMotionBlur {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    private static final int MOMENTS = 128;
    private static final float EXPOSURE_TIME = 0.02f;
    private static final float NOW = 0.5f;

    private FrameGraph graph;
    private Clock clock;
    private Node wheel;
    private Geometry flying;
    private Geometry lamp;

    /** Makes the length of a frame independent of the computer. */
    private static final class Clock extends NanoTimer {
        private float tpf = 1f / 60f;

        @Override
        public float getTimePerFrame() {
            return tpf;
        }

        @Override
        public float getFrameRate() {
            return 1f / tpf;
        }
    }

    private void setUp(SimpleApplication app) {
        clock = new Clock();
        app.setTimer(clock);
        Node root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White.mult(2f)));
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.6f)));
        root.attachChild(SkyFactory.createSky(app.getAssetManager(), "Textures/Sky/Path.hdr", SkyFactory.EnvMapType.EquirectMap));
        Material brick = lit(app, ColorRGBA.White);
        brick.setTexture("DiffuseMap", app.getAssetManager().loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg"));
        for (int i = 0; i < 12; i++) {
            add(root, brick, new Box(8f, 0.1f, 1f), 0f, -0.1f, 4f - 2f * i);
        }
        add(root, brick, new Box(0.6f, 0.6f, 0.6f), -2.2f, 0.6f, -2f);
        add(root, lit(app, ColorRGBA.Blue), new Box(0.1f, 0.8f, 0.1f), 0.9f, 0.8f, 1f);
        flying = add(root, lit(app, ColorRGBA.Red), new Box(0.35f, 0.25f, 0.25f), 0f, 1.2f, 0f);
        lamp = add(root, glowing(app, new ColorRGBA(30f, 24f, 15f, 1f)), new Sphere(12, 12, 0.05f), 0f, 2.2f, -1f);
        wheel = new Node("Wheel");
        wheel.setLocalTranslation(2f, 1f, -1f);
        root.attachChild(wheel);
        for (int i = 0; i < 4; i++) {
            Geometry spoke = add(wheel, lit(app, i == 0 ? ColorRGBA.Orange : ColorRGBA.LightGray),
                    new Box(0.8f, 0.06f, 0.05f), 0f, 0f, 0f);
            spoke.setLocalRotation(new Quaternion().fromAngles(0f, 0f, i * 0.7853982f));
        }
        graph = new FrameGraph(app.getAssetManager());
        app.getViewPort().setPipeline(graph);
    }

    private static Material lit(SimpleApplication app, ColorRGBA color) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        return material;
    }

    private static Material glowing(SimpleApplication app, ColorRGBA color) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", color);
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
    private void move(SimpleApplication app, float time, float speed, float cameraSpeed) {
        float t = (time - NOW) * speed;
        flying.setLocalTranslation(t * 6f - 0.3f, 1.2f, 0f);
        lamp.setLocalTranslation(t * 5f - 1f, 2.2f - t * 3f, -1f);
        wheel.setLocalRotation(new Quaternion().fromAngles(0f, 0f, t * 8f));
        float c = (time - NOW) * cameraSpeed;
        app.getCamera().setLocation(new Vector3f(0f, 1.2f, 5f - c * 5f));
        app.getCamera().lookAt(new Vector3f(c * 3f, 1.2f, 0f), Vector3f.UNIT_Y);
    }

    private static ShutterBlur createTechnique(boolean fast) {
        ShutterBlur result = fast ? new FastMotionBlur() : new MotionBlur();
        result.setExposureTime(EXPOSURE_TIME);
        result.setMaxLength(0.15f);
        return result;
    }

    private static String getPrefix(boolean fast) {
        return fast ? "motion-fast-" : "motion-";
    }

    private static double display(float value) {
        return Math.pow(Math.max(0f, value) / (1.0 + Math.max(0f, value)), 1 / 2.2);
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

    private void compareWithShutter(String name, float speed, float cameraSpeed, double allowed,
            double allowedFast) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < MOMENTS; i++) {
            float time = NOW + EXPOSURE_TIME * ((i + 0.5f) / MOMENTS - 0.5f);
            steps.add(app -> move(app, time, speed, cameraSpeed));
        }
        steps.add(app -> move(app, NOW, speed, cameraSpeed));
        Quality[] qualities = Quality.values();
        for (boolean fast : new boolean[]{false, true}) {
            for (Quality quality : qualities) {
                steps.add(app -> {
                    ShutterBlur technique = createTechnique(fast);
                    technique.setQuality(quality);
                    graph.setTechnique(RenderSlots.MOTION_BLUR, technique);
                    move(app, NOW - 1f / 60f, speed, cameraSpeed);
                });
                steps.add(app -> move(app, NOW, speed, cameraSpeed));
            }
        }
        HdrRenderer.Frame reference = new HdrRenderer.Frame(WIDTH, HEIGHT);
        List<HdrRenderer.Frame> kept = new ArrayList<>();
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps, frame -> {
            int step = next[0]++;
            if (step < MOMENTS) {
                for (int i = 0; i < frame.rgba.length; i++) {
                    reference.rgba[i] += frame.rgba[i] / MOMENTS;
                }
            } else if ((step - MOMENTS) % 2 == 0) {
                kept.add(frame);
            }
        });
        reference.save("motion-" + name + "-shutter", 0.7f);
        kept.get(0).save("motion-" + name + "-off", 0.7f);
        double off = difference(reference, kept.get(0));
        double light = reference.measure(0)[0];
        for (int i = 1; i < kept.size(); i++) {
            boolean fast = i > qualities.length;
            String variant = (fast ? "fast-" : "") + qualities[(i - 1) % qualities.length];
            HdrRenderer.Frame frame = kept.get(i);
            frame.save("motion-" + name + "-" + variant, 0.7f);
            double on = difference(reference, frame);
            System.out.printf("%s %s: difference from the shutter %.4f without and %.4f with motion blur, "
                    + "light %.0f instead of %.0f%n", name, variant, off, on, frame.measure(0)[0], light);
            assertTrue(on < off * (fast ? allowedFast : allowed), variant + ": " + on + " instead of " + off);
            assertEquals(light, frame.measure(0)[0], light * 0.03);
        }
    }

    @Test
    void objectsLookLikeWithAShutter() throws Exception {
        compareWithShutter("objects", 1f, 0f, 0.5, 0.95);
    }

    @Test
    void cameraLooksLikeWithAShutter() throws Exception {
        compareWithShutter("camera", 0f, 1f, 0.5, 0.5);
    }

    @Test
    void everythingLooksLikeWithAShutter() throws Exception {
        compareWithShutter("both", 1f, 1f, 0.5, 0.8);
    }

    /**
     * Upscaling gives the effect a picture that is larger than the motion vectors. The movement is fast,
     * because upscaling alone already softens a moving picture about as much as short streaks do.
     */
    @ParameterizedTest(name = "fast: {0}")
    @ValueSource(booleans = {false, true})
    void worksAfterUpscaling(boolean fast) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < MOMENTS; i++) {
            float time = NOW + EXPOSURE_TIME * ((i + 0.5f) / MOMENTS - 0.5f);
            steps.add(app -> move(app, time, 1.5f, 1.5f));
        }
        for (int run = 0; run < 2; run++) {
            ShutterBlur technique = run == 0 ? null : createTechnique(fast);
            for (int i = 0; i < 20; i++) {
                float time = NOW + (i - 19) / 60f;
                steps.add(app -> {
                    graph.setRenderScale(0.5f);
                    graph.setTechnique(RenderSlots.MOTION_BLUR, technique);
                    if (graph.getTechnique(RenderSlots.ANTI_ALIASING) == null) {
                        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
                    }
                    move(app, time, 1.5f, 1.5f);
                });
            }
        }
        HdrRenderer.Frame reference = new HdrRenderer.Frame(WIDTH, HEIGHT);
        List<HdrRenderer.Frame> kept = new ArrayList<>();
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps, frame -> {
            int step = next[0]++;
            if (step < MOMENTS) {
                for (int i = 0; i < frame.rgba.length; i++) {
                    reference.rgba[i] += frame.rgba[i] / MOMENTS;
                }
            } else if ((step - MOMENTS) % 20 == 19) {
                kept.add(frame);
            }
        });
        reference.save(getPrefix(fast) + "upscaled-shutter", 0.7f);
        kept.get(0).save(getPrefix(fast) + "upscaled-off", 0.7f);
        kept.get(1).save(getPrefix(fast) + "upscaled-on", 0.7f);
        double off = difference(reference, kept.get(0));
        double on = difference(reference, kept.get(1));
        System.out.printf("upscaled: difference from the shutter %.4f without and %.4f with motion blur%n", off, on);
        assertTrue(on < off * 0.8, on + " instead of " + off);
    }

    /** The same moment must look the same, whatever the frame rate. */
    @ParameterizedTest(name = "fast: {0}")
    @ValueSource(booleans = {false, true})
    void streaksDoNotDependOnTheFrameRate(boolean fast) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> move(app, NOW, 1f, 1f));
        steps.add(app -> graph.setTechnique(RenderSlots.MOTION_BLUR, createTechnique(fast)));
        float[] lengths = {1f / 144f, 1f / 60f, 1f / 30f};
        for (float length : lengths) {
            steps.add(app -> {
                clock.tpf = length;
                move(app, NOW - length, 1f, 1f);
            });
            // The frame before this one ends with the new length.
            steps.add(app -> move(app, NOW, 1f, 1f));
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        double off = difference(frames.get(0), frames.get(5));
        double quick = difference(frames.get(3), frames.get(5));
        double slow = difference(frames.get(7), frames.get(5));
        System.out.printf("frame rate: speed 144 differs by %.4f from 60, 30 by %.4f, no blur by %.4f%n",
                quick, slow, off);
        assertTrue(quick < off * 0.25, "144 frames per second: " + quick);
        assertTrue(slow < off * 0.25, "30 frames per second: " + slow);
    }

    /**
     * Moves everything at a constant speed, and measures how much each pixel jumps back and
     * forth.
     */
    @ParameterizedTest(name = "fast: {0}")
    @ValueSource(booleans = {false, true})
    void isCalmWhenTheCameraMoves(boolean fast) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int run = 0; run < 2; run++) {
            RenderTechnique technique = run == 0 ? null : createTechnique(fast);
            for (int i = 0; i < 30; i++) {
                float time = NOW + (i - 20) / 60f;
                boolean first = i == 0;
                steps.add(app -> {
                    move(app, time, 0.5f, 0.3f);
                    if (first) {
                        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
                        graph.setTechnique(RenderSlots.MOTION_BLUR, technique);
                    }
                });
            }
        }
        double[] jumps = new double[2];
        HdrRenderer.Frame[] last = new HdrRenderer.Frame[2];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps, frame -> {
            int step = next[0]++;
            if (step == 55) {
                frame.saveUnchecked(getPrefix(fast) + "moving", 0.7f);
            }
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
        System.out.printf("jumps: %.5f without and %.5f with motion blur%n", jumps[0], jumps[1]);
        assertTrue(jumps[1] < jumps[0], "jumps: " + jumps[1] + " instead of " + jumps[0]);
    }

    /**
     * What stands still must stay sharp in front of something bright that moves, also through
     * gaps of 2 cm. Broken pixels must not spread.
     */
    @ParameterizedTest(name = "fast: {0}")
    @ValueSource(booleans = {false, true})
    void lightDoesNotLeakOverEdges(boolean fast) throws Exception {
        Geometry[] bright = new Geometry[1];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            int now = i;
            steps.add(app -> {
                bright[0].setLocalTranslation(now * 0.8f, 0f, -10f);
                graph.setTechnique(RenderSlots.MOTION_BLUR, now == 0 ? null : createTechnique(fast));
            });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            clock = new Clock();
            app.setTimer(clock);
            Node root = app.getRootNode();
            for (int i = 0; i < 20; i++) {
                add(root, glowing(app, ColorRGBA.Gray), new Box(0.1f, 1f, 0.01f), i * 0.22f - 2f, 0f, 0f);
            }
            bright[0] = add(root, glowing(app, new ColorRGBA(50000f, 50000f, 50000f, 1f)), new Box(20f, 2f, 0.1f),
                    0f, 0f, -10f);
            add(root, glowing(app, new ColorRGBA(Float.NaN, 1f, 1f, 1f)), new Box(0.3f, 0.3f, 0.1f), 0f, 3f, -10f);
            app.getCamera().setLocation(new Vector3f(0f, 0f, 5f));
            app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
            graph = new FrameGraph(app.getAssetManager());
            app.getViewPort().setPipeline(graph);
        }, steps);
        int walls = 0;
        int broken = 0;
        for (int i = 0; i < frames.get(0).rgba.length; i += 4) {
            float before = frames.get(0).rgba[i];
            float after = frames.get(2).rgba[i];
            if (before > 0.01f && before < 1f) {
                walls++;
                assertEquals(before, after, 0.001f, "Pixel " + i / 4 % WIDTH + ", " + i / 4 / WIDTH);
            }
            broken += Float.isNaN(after) ? 1 : 0;
        }
        System.out.println(walls + " pixels of the wall, " + broken + " broken ones");
        assertTrue(walls > WIDTH * 50);
        assertEquals(0, broken);
    }

    /** Nothing must be blurred when nothing moves, and after a jump that was announced. */
    @ParameterizedTest(name = "fast: {0}")
    @ValueSource(booleans = {false, true})
    void staysSharpWithoutMovement(boolean fast) throws Exception {
        ShutterBlur technique = createTechnique(fast);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> move(app, NOW, 1f, 1f));
        steps.add(app -> graph.setTechnique(RenderSlots.MOTION_BLUR, technique));
        steps.add(app -> { });
        steps.add(app -> move(app, NOW - 0.1f, 1f, 1f));
        steps.add(app -> {
            move(app, NOW, 1f, 1f);
            technique.reset();
        });
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        assertEquals(0.0, difference(frames.get(0), frames.get(2)), 1e-4);
        assertEquals(0.0, difference(frames.get(0), frames.get(4)), 1e-4);
        assertTrue(difference(frames.get(0), frames.get(3)) > 0.01);
    }

    @ParameterizedTest(name = "fast: {0}")
    @ValueSource(booleans = {false, true})
    void worksWithParallelCamerasAndReversedDepth(boolean fast) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            int now = i;
            steps.add(app -> {
                app.getCamera().setParallelProjection(true);
                app.getCamera().setFrustum(-100f, 100f, -4f, 4f, 2.25f, -2.25f);
                graph.setReversedDepth(now >= 4);
                move(app, NOW + (now % 2 - 1) / 60f, 1f, 0f);
                if (now == 2) {
                    graph.setTechnique(RenderSlots.MOTION_BLUR, createTechnique(fast));
                }
            });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        frames.get(3).save(getPrefix(fast) + "parallel", 0.7f);
        assertTrue(difference(frames.get(1), frames.get(3)) > 0.01, "nothing is blurred");
        assertEquals(0.0, difference(frames.get(3), frames.get(5)), 0.002);
    }
}
