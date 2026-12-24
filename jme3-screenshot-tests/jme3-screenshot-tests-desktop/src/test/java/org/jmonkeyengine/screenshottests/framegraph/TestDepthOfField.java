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
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.DepthOfField;
import com.jme3.post.technique.FastDepthOfField;
import com.jme3.post.technique.LensBlur;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.renderer.Camera;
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
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Compares depth of field with the average of many pictures that are taken from different
 * points of a lens, which is what a real camera sees.
 */
@Tag("integration")
class TestDepthOfField {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    private static final int LENS_POINTS = 256;
    private static final float FOCUS = 5f;

    private FrameGraph graph;

    /** Sees the scene through one point of the lens. */
    private static class LensPoint extends RenderTechnique {
        private final float fStop;

        LensPoint(float fStop) {
            this.fStop = fStop;
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
        }

        @Override
        protected void updateCamera(Camera camera, int width, int height, long frame) {
            Matrix4f projection = camera.getProjectionMatrix().clone();
            // Points that cover a disk evenly.
            float index = frame % LENS_POINTS + 0.5f;
            float focalLength = projection.m11 * 0.024f / 2f;
            float distance = FastMath.sqrt(index / LENS_POINTS) * focalLength / fStop / 2f;
            float x = distance * FastMath.cos(index * 2.3999632f);
            float y = distance * FastMath.sin(index * 2.3999632f);
            camera.setLocation(camera.getLocation().subtract(camera.getLeft().mult(x)).add(camera.getUp().mult(y)));
            projection.m02 -= projection.m00 * x / FOCUS;
            projection.m12 -= projection.m11 * y / FOCUS;
            camera.setProjectionMatrix(projection);
        }
    }

    private static LensBlur createTechnique(boolean fast, float fStop) {
        LensBlur result = fast ? new FastDepthOfField() : new DepthOfField();
        result.setFocusDistance(FOCUS);
        result.setFStop(fStop);
        result.setMaxRadius(0.08f);
        return result;
    }

    private static String getPrefix(boolean fast) {
        return fast ? "dof-fast-" : "dof-";
    }

    private void setUp(SimpleApplication app) {
        Node root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White.mult(2f)));
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.6f)));
        root.attachChild(SkyFactory.createSky(app.getAssetManager(), "Textures/Sky/Path.hdr", SkyFactory.EnvMapType.EquirectMap));
        Material ground = lit(app, ColorRGBA.White);
        ground.setTexture("DiffuseMap", app.getAssetManager().loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg"));
        for (int i = 0; i < 12; i++) {
            add(root, ground, new Box(8f, 0.1f, 1f), 0f, -0.1f, 4f - 2f * i);
        }
        // In focus.
        add(root, lit(app, ColorRGBA.Orange), new Sphere(32, 48, 0.6f), 0f, 0.6f, 0f);
        for (int i = 0; i < 6; i++) {
            add(root, lit(app, ColorRGBA.LightGray), new Box(0.02f, 0.6f, 0.02f), 1f + 0.12f * i, 0.6f, 0f);
        }
        // Behind the focus.
        add(root, lit(app, ColorRGBA.Blue), new Box(0.6f, 0.6f, 0.6f), -2.2f, 0.6f, -4f);
        add(root, lit(app, ColorRGBA.Red), new Box(0.6f, 1.2f, 0.6f), 2.5f, 1.2f, -8f);
        for (int i = 0; i < 9; i++) {
            add(root, glowing(app, new ColorRGBA(30f, 24f, 15f, 1f)), new Sphere(12, 12, 0.06f),
                    i * 1.1f - 4.4f, 2.6f + 0.3f * (i % 3), -7f);
        }
        // Closer than the focus.
        add(root, lit(app, ColorRGBA.Green), new Box(0.12f, 0.5f, 0.12f), -0.9f, 0.7f, 2.6f);
        add(root, lit(app, ColorRGBA.White), new Sphere(24, 24, 0.12f), 0.75f, 0.75f, 2.9f);
        app.getCamera().setLocation(new Vector3f(0f, 1.2f, FOCUS));
        app.getCamera().lookAt(new Vector3f(0f, 1.2f, 0f), Vector3f.UNIT_Y);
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

    /** Everything should look like it does through a lens. */
    @Test
    void looksLikeALens() throws Exception {
        compareWithLens("small", 0.35f, 0.45, 0.5);
    }

    @Test
    void looksLikeALargeLens() throws Exception {
        compareWithLens("large", 0.12f, 0.25, 0.4);
    }

    private void compareWithLens(String name, float fStop, double allowed, double allowedFast) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < LENS_POINTS; i++) {
            int now = i;
            steps.add(app -> {
                if (now == 0) {
                    graph.setTechnique(RenderSlots.EFFECTS, new LensPoint(fStop));
                }
            });
        }
        steps.add(app -> graph.setTechnique(RenderSlots.EFFECTS, null));
        for (boolean fast : new boolean[]{false, true}) {
            for (Quality quality : Quality.values()) {
                steps.add(app -> {
                    LensBlur technique = createTechnique(fast, fStop);
                    technique.setQuality(quality);
                    graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, technique);
                });
            }
        }
        HdrRenderer.Frame reference = new HdrRenderer.Frame(WIDTH, HEIGHT);
        List<HdrRenderer.Frame> kept = new ArrayList<>();
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps, frame -> {
            if (next[0]++ < LENS_POINTS) {
                for (int i = 0; i < frame.rgba.length; i++) {
                    reference.rgba[i] += frame.rgba[i] / LENS_POINTS;
                }
            } else {
                kept.add(frame);
            }
        });
        reference.save("dof-" + name + "-lens", 0.7f);
        double off = difference(reference, kept.get(0));
        kept.get(0).save("dof-" + name + "-off", 0.7f);
        for (int i = 1; i < kept.size(); i++) {
            boolean fast = i > Quality.values().length;
            String variant = (fast ? "fast-" : "") + Quality.values()[(i - 1) % Quality.values().length];
            HdrRenderer.Frame frame = kept.get(i);
            frame.save("dof-" + name + "-" + variant, 0.7f);
            double on = difference(reference, frame);
            System.out.printf("%s %s: difference from the lens %.4f without and %.4f with depth of field, "
                    + "light %.4f instead of %.4f%n", name, variant, off, on, frame.measure(0)[0], reference.measure(0)[0]);
            assertTrue(on < off * (fast ? allowedFast : allowed), variant + ": " + on + " instead of " + off);
            assertEquals(reference.measure(0)[0], frame.measure(0)[0], reference.measure(0)[0] * 0.03);
        }
    }

    /** The background is blurred five times as much as the bars, which must stay as solid as in a lens. */
    @Test
    void outlinesStaySolid() throws Exception {
        List<HdrRenderer.Frame> frames = renderFast(0.25f, app -> {
            Node root = app.getRootNode();
            for (int i = 0; i < 9; i++) {
                add(root, glowing(app, new ColorRGBA(0.05f, 0.05f, 0.05f, 1f)), new Box(0.1f, 1f, 0.01f),
                        i * 0.7f - 2.8f, 0f, -1.25f);
            }
            add(root, glowing(app, ColorRGBA.White), new Box(200f, 200f, 0.1f), 0f, 0f, -150f);
        });
        HdrRenderer.Frame reference = frames.get(0);
        List<HdrRenderer.Frame> kept = frames.subList(1, frames.size());
        reference.save("dof-outlines-lens", 1f);
        double off = difference(reference, kept.get(0));
        for (Quality quality : Quality.values()) {
            HdrRenderer.Frame frame = kept.get(quality.ordinal() + 1);
            frame.save("dof-outlines-" + quality, 1f);
            // The middle of the bars, which nothing behind may shine through.
            double shines = 0;
            for (int x = 0; x < WIDTH; x++) {
                if (kept.get(0).get(x, HEIGHT / 2, 0) < 0.1f && reference.get(x, HEIGHT / 2, 0) < 0.06f) {
                    shines = Math.max(shines, frame.get(x, HEIGHT / 2, 0) - reference.get(x, HEIGHT / 2, 0));
                }
            }
            double on = difference(reference, frame);
            System.out.printf("outlines %s: difference from the lens %.4f, %.4f without; background in bars %.3f%n",
                    quality, on, off, shines);
            assertTrue(shines < 0.1, "the background shines through: " + shines);
        }
    }

    /** Something close must have soft edges, also when what is behind it is in focus. */
    @Test
    void closeObjectsHaveSoftEdges() throws Exception {
        List<HdrRenderer.Frame> frames = renderFast(0.35f, app -> {
            Node root = app.getRootNode();
            add(root, glowing(app, new ColorRGBA(0.9f, 0.6f, 0.1f, 1f)), new Box(0.1f, 3f, 0.01f), 0f, 0f, 3f);
            add(root, glowing(app, new ColorRGBA(0.05f, 0.1f, 0.4f, 1f)), new Box(20f, 20f, 0.01f), 0f, 0f, 0f);
        });
        HdrRenderer.Frame reference = frames.get(0);
        reference.save("dof-close-lens", 1f);
        double off = difference(reference, frames.get(1));
        double soft = getLargestStep(reference);
        for (Quality quality : Quality.values()) {
            HdrRenderer.Frame frame = frames.get(quality.ordinal() + 2);
            frame.save("dof-close-" + quality, 1f);
            double on = difference(reference, frame);
            double step = getLargestStep(frame);
            System.out.printf("close %s: difference from the lens %.4f, %.4f without; largest step %.3f instead of"
                    + " %.3f, %.3f without%n", quality, on, off, step, soft, getLargestStep(frames.get(1)));
            assertTrue(on < off * 0.5, "difference from the lens: " + on);
            assertTrue(step < soft * 2.5, "the edge is sharp: " + step);
        }
    }

    /** How much neighbors in the middle row differ at most. */
    private static double getLargestStep(HdrRenderer.Frame frame) {
        double step = 0;
        for (int x = 1; x < WIDTH; x++) {
            step = Math.max(step, Math.abs(display(frame.get(x, HEIGHT / 2, 0))
                    - display(frame.get(x - 1, HEIGHT / 2, 0))));
        }
        return step;
    }

    /** Renders a scene with a calculated lens, without a lens, and in all qualities of the fast version. */
    private List<HdrRenderer.Frame> renderFast(float fStop, Consumer<SimpleApplication> scene) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < LENS_POINTS; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> graph.setTechnique(RenderSlots.EFFECTS, null));
        for (Quality quality : Quality.values()) {
            steps.add(app -> {
                LensBlur technique = createTechnique(true, fStop);
                technique.setQuality(quality);
                graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, technique);
            });
        }
        HdrRenderer.Frame reference = new HdrRenderer.Frame(WIDTH, HEIGHT);
        List<HdrRenderer.Frame> kept = new ArrayList<>();
        kept.add(reference);
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            scene.accept(app);
            app.getCamera().setLocation(new Vector3f(0f, 0f, FOCUS));
            app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
            graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.EFFECTS, new LensPoint(fStop));
            app.getViewPort().setPipeline(graph);
        }, steps, frame -> {
            if (next[0]++ < LENS_POINTS) {
                for (int i = 0; i < frame.rgba.length; i++) {
                    reference.rgba[i] += frame.rgba[i] / LENS_POINTS;
                }
            } else {
                kept.add(frame);
            }
        });
        return kept;
    }

    /**
     * Moves the camera slowly, and measures how much each pixel jumps back and forth.
     */
    @ParameterizedTest(name = "fast: {0}")
    @ValueSource(booleans = {false, true})
    void isCalmWhenTheCameraMoves(boolean fast) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int run = 0; run < 2; run++) {
            RenderTechnique technique = run == 0 ? null : createTechnique(fast, 0.35f);
            for (int i = 0; i < 30; i++) {
                int now = i;
                steps.add(app -> {
                    app.getCamera().setLocation(new Vector3f(now * 0.004f, 1.2f + now * 0.002f, FOCUS));
                    if (now == 0) {
                        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
                        graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, technique);
                    }
                });
            }
        }
        double[] jumps = new double[2];
        HdrRenderer.Frame[] last = new HdrRenderer.Frame[2];
        double[][] map = new double[2][WIDTH * HEIGHT];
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
                        map[step / 30][i / 4] += d * d;
                    }
                }
                jumps[step / 30] += Math.sqrt(sum / (WIDTH * HEIGHT * 3)) / 10;
            }
            last[0] = last[1];
            last[1] = frame;
        });
        for (int run = 0; run < 2; run++) {
            HdrRenderer.Frame picture = new HdrRenderer.Frame(WIDTH, HEIGHT);
            for (int i = 0; i < picture.rgba.length; i++) {
                picture.rgba[i] = (float) Math.sqrt(map[run][i / 4] / 30) * 10f;
            }
            picture.save(getPrefix(fast) + "jumps-" + run, 1f);
        }
        System.out.printf("jumps: %.5f without and %.5f with depth of field%n", jumps[0], jumps[1]);
        assertTrue(jumps[1] < jumps[0], "jumps: " + jumps[1] + " instead of " + jumps[0]);
    }

    /**
     * A wall in focus with gaps of 2 cm, in front of something very bright, must look the same
     * as without the effect. Broken pixels must not spread.
     */
    @ParameterizedTest(name = "fast: {0}")
    @ValueSource(booleans = {false, true})
    void lightDoesNotLeakOverEdges(boolean fast) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> { });
        steps.add(app -> graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, createTechnique(fast, 0.35f)));
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            Node root = app.getRootNode();
            for (int i = 0; i < 20; i++) {
                add(root, glowing(app, ColorRGBA.Gray), new Box(0.1f, 1f, 0.01f), i * 0.22f - 2f, 0f, 0f);
            }
            add(root, glowing(app, new ColorRGBA(50000f, 50000f, 50000f, 1f)), new Box(20f, 2f, 0.1f), 0f, 0f, -10f);
            add(root, glowing(app, new ColorRGBA(Float.NaN, 1f, 1f, 1f)), new Box(0.3f, 0.3f, 0.1f), 0f, 3f, -10f);
            app.getCamera().setLocation(new Vector3f(0f, 0f, FOCUS));
            app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
            graph = new FrameGraph(app.getAssetManager());
            app.getViewPort().setPipeline(graph);
        }, steps);
        frames.get(1).save(getPrefix(fast) + "gaps", 0.7f);
        int walls = 0;
        int broken = 0;
        for (int i = 0; i < frames.get(0).rgba.length; i += 4) {
            float before = frames.get(0).rgba[i];
            float after = frames.get(1).rgba[i];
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

    /** Parallel cameras have no lens, and swapping the camera must not need anything else. */
    @ParameterizedTest(name = "fast: {0}")
    @ValueSource(booleans = {false, true})
    void parallelCamerasSeeEverythingSharp(boolean fast) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, createTechnique(fast, 0.35f)));
        steps.add(app -> {
            app.getCamera().setParallelProjection(true);
            app.getCamera().setFrustum(-100f, 100f, -4f, 4f, 2.25f, -2.25f);
        });
        steps.add(app -> graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, null));
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        assertEquals(0.0, difference(frames.get(1), frames.get(2)), 1e-6);
    }

    @ParameterizedTest(name = "fast: {0}")
    @ValueSource(booleans = {false, true})
    void reversedDepthLooksTheSame(boolean fast) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, createTechnique(fast, 0.35f)));
        steps.add(app -> graph.setReversedDepth(true));
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        assertEquals(0.0, difference(frames.get(0), frames.get(1)), 0.002);
    }

    /** After upscaling, the depth has fewer pixels than the picture. */
    @ParameterizedTest(name = "fast: {0}")
    @ValueSource(booleans = {false, true})
    void worksWithUpscaling(boolean fast) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int run = 0; run < 2; run++) {
            float scale = run == 0 ? 1f : 0.5f;
            for (int i = 0; i < 50; i++) {
                boolean first = i == 0;
                steps.add(app -> {
                    if (first) {
                        graph.setRenderScale(scale);
                        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
                        graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, createTechnique(fast, 0.35f));
                    }
                });
            }
        }
        steps.add(app -> graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, null));
        HdrRenderer.Frame[] kept = new HdrRenderer.Frame[3];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps, frame -> {
            int step = next[0]++;
            if (step % 50 == 49 || step == 100) {
                kept[step / 50] = frame;
            }
        });
        kept[0].save(getPrefix(fast) + "full-resolution", 0.7f);
        kept[1].save(getPrefix(fast) + "upscaled", 0.7f);
        double upscaled = difference(kept[0], kept[1]);
        double without = difference(kept[0], kept[2]);
        System.out.printf("upscaling: difference from the full resolution %.4f, and %.4f without depth of field%n",
                upscaled, without);
        assertTrue(upscaled < without * 0.3, upscaled + " instead of less than " + without);
    }

    /** The automatic focus must find the ball in the center, and move to what replaces it. */
    @ParameterizedTest(name = "fast: {0}")
    @ValueSource(booleans = {false, true})
    void focusesOnTheCenter(boolean fast) throws Exception {
        LensBlur technique = createTechnique(fast, 0.35f);
        technique.setFocusDistance(4.4f);
        LensBlur automatic = createTechnique(fast, 0.35f);
        automatic.setAutoFocus(true);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> {
            app.getCamera().lookAt(new Vector3f(0f, 0.6f, 0f), Vector3f.UNIT_Y);
            graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, technique);
        });
        steps.add(app -> graph.setTechnique(RenderSlots.DEPTH_OF_FIELD, automatic));
        steps.add(app -> app.getCamera().lookAt(new Vector3f(-2.2f, 0.6f, -3.4f), Vector3f.UNIT_Y));
        steps.add(app -> automatic.resetFocus());
        steps.add(app -> { });
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        double found = difference(frames.get(0), frames.get(1));
        double jump = difference(frames.get(2), frames.get(3));
        double stays = difference(frames.get(3), frames.get(4));
        frames.get(3).save(getPrefix(fast) + "focused-on-blue", 0.7f);
        System.out.printf("focus: %.5f from the fixed one, %.5f at the jump, %.5f after it%n", found, jump, stays);
        assertTrue(found < 0.004, "difference from the fixed focus: " + found);
        assertTrue(jump > 0.01, "the focus did not move: " + jump);
        assertTrue(stays < 0.0005, "the focus still moves: " + stays);
    }
}
