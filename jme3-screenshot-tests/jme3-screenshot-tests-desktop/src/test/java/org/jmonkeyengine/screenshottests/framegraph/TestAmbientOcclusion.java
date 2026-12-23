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
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.material.Material;
import com.jme3.material.TechniqueDef;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.GroundTruthAmbientOcclusion.Quality;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKey;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Image.Format;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Measures ambient occlusion: against exact solutions for simple scenes, and for noise,
 * flicker and ghosting in sequences. The reference for those is the same technique with a
 * very high quality and many frames, so there are no reference images.
 */
@Tag("integration")
class TestAmbientOcclusion {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;

    private final GroundTruthAmbientOcclusion occlusion = new GroundTruthAmbientOcclusion();
    private FrameGraph graph;
    private Geometry mover;

    /** Saves the occlusion in gray. The other channels hold other values. */
    private static void save(Frame frame, String name) {
        Frame gray = new Frame(WIDTH, HEIGHT);
        for (int i = 0; i < gray.rgba.length; i++) {
            gray.rgba[i] = frame.rgba[i & ~3];
        }
        gray.saveUnchecked(name, 1f);
    }

    /** Shows a texture instead of the scene. */
    private static class Show extends RenderTechnique {
        private final FrameKey<FrameTexture> key;
        private Material material;

        Show(FrameKey<FrameTexture> key) {
            this.key = key;
        }

        @Override
        protected void initialize(AssetManager assetManager, RenderManager renderManager) {
            material = new Material(assetManager, "Common/MatDefs/FrameGraph/Present.j3md");
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            FrameTexture copy = builder.createTexture("Shown", TextureDesc.screen(Format.RGBA32F));
            builder.addPass("Show").write(copy).fullscreen(material).texture("Texture", builder.get(key));
            builder.publish(FrameKeys.SCENE_COLOR, copy);
        }
    }

    private void start(SimpleApplication app, FrameKey<FrameTexture> shown) {
        graph = new FrameGraph(app.getAssetManager());
        useGBuffer(true);
        graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, occlusion);
        graph.setTechnique(RenderSlots.FINISHING, new Show(shown));
        app.getViewPort().setPipeline(graph);
    }

    /** Without a G-buffer before it, the occlusion has to derive the normals from the depth. */
    private void useGBuffer(boolean gBuffer) {
        graph.setTechnique(RenderSlots.GEOMETRY, gBuffer ? new GBufferGeometry() : null);
        graph.setTechnique(RenderSlots.LIGHTING, gBuffer ? new DeferredLighting()
                : new ForwardLighting());
    }

    private static Geometry add(SimpleApplication app, String name, Mesh mesh, float x, float y, float z) {
        Geometry geometry = new Geometry(name, mesh);
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", ColorRGBA.Gray);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 1f);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        app.getRootNode().attachChild(geometry);
        return geometry;
    }

    private static void perspective(Camera camera) {
        camera.setParallelProjection(false);
        camera.setFrustumPerspective(50f, (float) WIDTH / HEIGHT, 0.1f, 500f);
    }

    private static void orthographic(Camera camera, float halfHeight) {
        orthographic(camera, halfHeight, 0.1f, 100f);
    }

    private static void orthographic(Camera camera, float halfHeight, float near, float far) {
        camera.setParallelProjection(true);
        float halfWidth = halfHeight * WIDTH / HEIGHT;
        camera.setFrustum(near, far, -halfWidth, halfWidth, halfHeight, -halfHeight);
    }

    private static void look(Camera camera, float x, float y, float z, float tx, float ty, float tz) {
        camera.setLocation(new Vector3f(x, y, z));
        camera.lookAt(new Vector3f(tx, ty, tz), Vector3f.UNIT_Y);
    }

    /** Moves the camera away from what it looks at, which does not change a parallel projection. */
    private static void moveBack(Camera camera, float distance) {
        camera.setLocation(camera.getLocation().subtract(camera.getDirection().mult(distance)));
    }

    private static void repeat(List<Consumer<SimpleApplication>> steps, int count) {
        for (int i = 0; i < count; i++) {
            steps.add(app -> { });
        }
    }

    // ----------------------------------------------------------------- accuracy

    @Test
    void flatSurfacesAreNotOccluded() throws Exception {
        List<Consumer<SimpleApplication>> steps = List.of(
                app -> look(app.getCamera(), 0f, 2f, 5f, 0f, 0f, 0f),
                app -> useGBuffer(false),
                app -> look(app.getCamera(), 0f, 0.3f, 5f, 0f, 0f, -5f),
                app -> useGBuffer(true),
                app -> {
                    orthographic(app.getCamera(), 3f);
                    look(app.getCamera(), 3f, 2f, 5f, 0f, 0f, 0f);
                },
                app -> useGBuffer(false),
                // Most of the scene is behind the camera.
                app -> {
                    useGBuffer(true);
                    orthographic(app.getCamera(), 3f, -1000f, 1000f);
                    look(app.getCamera(), 0f, 0f, 0f, -3f, -2f, -5f);
                },
                app -> {
                    orthographic(app.getCamera(), 3f, 0.1f, 2000f);
                    moveBack(app.getCamera(), 1500f);
                });
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, FrameKeys.AMBIENT_OCCLUSION);
            perspective(app.getCamera());
            add(app, "Floor", new Box(50f, 0.1f, 50f), 0f, -0.1f, 0f);
        }, steps);
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < frames.size(); i++) {
            Frame frame = frames.get(i);
            float darkest = 1f;
            int dark = 0;
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    darkest = Math.min(darkest, frame.get(x, y, 0));
                    dark += frame.get(x, y, 0) < 0.98f ? 1 : 0;
                }
            }
            String result = String.format("flat %d: darkest %.4f, %d below 0.98%n", i, darkest, dark);
            System.out.print(result);
            save(frame, "ao-flat-" + i);
            if (darkest < 0.95f || dark > 20) {
                problems.append(result);
            }
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    /**
     * A wall of height h at the distance x hides (1 - x / sqrt(x² + h²)) / 2 of the light
     * from the floor.
     */
    @Test
    void wallMatchesExactSolution() throws Exception {
        List<String> names = List.of("perspective", "from depth", "orthographic", "orthographic from depth",
                "orthographic, negative near", "orthographic, far camera");
        List<Consumer<SimpleApplication>> views = List.of(
                app -> useGBuffer(true),
                app -> useGBuffer(false),
                app -> {
                    useGBuffer(true);
                    orthographic(app.getCamera(), 2.5f);
                },
                app -> useGBuffer(false),
                app -> {
                    useGBuffer(true);
                    moveBack(app.getCamera(), -6f);
                    orthographic(app.getCamera(), 2.5f, -1000f, 1000f);
                },
                app -> {
                    moveBack(app.getCamera(), 1500f);
                    orthographic(app.getCamera(), 2.5f, 0.1f, 2000f);
                });
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (Consumer<SimpleApplication> view : views) {
            steps.add(view);
            repeat(steps, 31);
        }
        Camera[] cameras = new Camera[steps.size()];
        for (int i = 0; i < cameras.length; i++) {
            int index = i;
            steps.set(i, steps.get(i).andThen(app -> cameras[index] = app.getCamera().clone()));
        }
        StringBuilder problems = new StringBuilder();
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, FrameKeys.AMBIENT_OCCLUSION);
            // So large that the wall is not faded out.
            occlusion.setRadius(6f);
            occlusion.setQuality(Quality.ULTRA);
            perspective(app.getCamera());
            look(app.getCamera(), 0.5f, 3f, 5f, 0f, 0.5f, 0f);
            add(app, "Floor", new Box(60f, 0.1f, 60f), 0f, -0.1f, 0f);
            add(app, "Wall", new Box(60f, 0.5f, 1f), 0f, 0.5f, -1f);
        }, steps, frame -> {
            int step = next[0]++;
            if (step % 32 != 31) {
                return;
            }
            String name = names.get(step / 32);
            save(frame, "ao-wall-" + step / 32);
            for (float distance : new float[]{0.05f, 0.1f, 0.25f, 0.5f, 1f, 2f}) {
                double expected = 1 - 0.5 * (1 - distance / Math.sqrt(distance * distance + 1));
                double sum = 0;
                double squares = 0;
                int count = 0;
                for (float x = -1.5f; x <= 1.5f; x += 0.02f) {
                    Vector3f screen = cameras[step].getScreenCoordinates(new Vector3f(x, 0f, distance));
                    float value = frame.get((int) screen.x, (int) screen.y, 0);
                    sum += value;
                    squares += (value - expected) * (value - expected);
                    count++;
                }
                String result = String.format("wall %s at %.2f: %.3f, expected %.3f, error %.3f%n", name, distance,
                        sum / count, expected, Math.sqrt(squares / count));
                System.out.print(result);
                if (Math.abs(sum / count - expected) > 0.03 || Math.sqrt(squares / count) > 0.04) {
                    problems.append(result);
                }
            }
        });
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** Next to a high wall, half of the light is gone, and the rest comes from an angle of atan(2 / pi). */
    @Test
    void bentNormalsPointToTheOpenSide() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 32);
        // Derives the normals from the depth, which only exists after forward lighting.
        steps.add(app -> {
            useGBuffer(false);
            graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, null);
            graph.setTechnique(RenderSlots.REFLECTIONS, occlusion);
        });
        repeat(steps, 31);
        steps.add(app -> occlusion.setTemporal(false));
        Camera[] camera = new Camera[1];
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            occlusion.setBentNormals(true);
            occlusion.setRadius(20f);
            start(app, FrameKeys.BENT_NORMALS);
            perspective(app.getCamera());
            look(app.getCamera(), 0f, 1.5f, 3f, 0f, 0f, 0f);
            camera[0] = app.getCamera().clone();
            add(app, "Floor", new Box(60f, 0.1f, 60f), 0f, -0.1f, 0f);
            add(app, "Wall", new Box(60f, 50f, 1f), 0f, 50f, -1f);
        }, steps);
        StringBuilder problems = new StringBuilder();
        for (int i : new int[]{31, 63, 64}) {
            Vector3f mean = new Vector3f();
            for (float x = -0.5f; x <= 0.5f; x += 0.01f) {
                Vector3f screen = camera[0].getScreenCoordinates(new Vector3f(x, 0f, 0.15f));
                float nx = frames.get(i).get((int) screen.x, (int) screen.y, 0);
                float ny = frames.get(i).get((int) screen.x, (int) screen.y, 1);
                mean.addLocal(unpack(nx, ny));
            }
            mean.normalizeLocal();
            Vector3f expected = new Vector3f(0f, FastMath.PI / 2f, 1f).normalizeLocal();
            float degrees = mean.angleBetween(expected) * FastMath.RAD_TO_DEG;
            String result = String.format("bent normal %d: %s, expected %s, %.1f degrees off%n", i, mean, expected, degrees);
            System.out.print(result);
            if (!(degrees < 5f)) {
                problems.append(result);
            }
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** The same as GBuffer_unpackNormal. */
    private static Vector3f unpack(float x, float y) {
        Vector3f n = new Vector3f(x, y, 1f - Math.abs(x) - Math.abs(y));
        if (n.z < 0f) {
            n.x = (1f - Math.abs(y)) * (x >= 0f ? 1f : -1f);
            n.y = (1f - Math.abs(x)) * (y >= 0f ? 1f : -1f);
        }
        return n.normalizeLocal();
    }

    // ---------------------------------------------------------------- sequences

    private void createObjects(SimpleApplication app) {
        add(app, "Floor", new Box(30f, 0.1f, 30f), 0f, -0.1f, 0f);
        add(app, "Wall", new Box(30f, 2f, 0.5f), 0f, 2f, -4f);
        for (int i = 0; i < 7; i++) {
            add(app, "Box", new Box(0.3f, 0.2f + 0.15f * i, 0.3f), i * 1.1f - 3.5f, 0.2f + 0.15f * i, -2.8f);
            add(app, "Ball", new Sphere(24, 32, 0.35f), i * 1.1f - 3.3f, 0.35f, 0f);
            // Thin objects are the hardest for half the resolution.
            Geometry pole = add(app, "Pole", new Cylinder(2, 12, 0.03f, 2f), i * 0.5f - 1.5f, 1f, -1.4f);
            pole.rotate(FastMath.HALF_PI, 0f, 0f);
        }
        mover = add(app, "Mover", new Box(0.4f, 0.6f, 0.4f), -2f, 0.6f, 1.2f);
    }

    /** Root mean square, 99.9th percentile and mean of the differences. */
    private static double[] difference(Frame a, Frame b, int shift, int border) {
        List<Float> values = new ArrayList<>();
        double squares = 0;
        double sum = 0;
        for (int y = border; y < HEIGHT - border; y++) {
            for (int x = border; x < WIDTH - border - shift; x++) {
                float d = a.get(x, y, 0) - b.get(x + shift, y, 0);
                sum += d;
                squares += d * d;
                values.add(Math.abs(d));
            }
        }
        values.sort(null);
        return new double[]{Math.sqrt(squares / values.size()), values.get((int) (values.size() * 0.999)),
            sum / values.size()};
    }

    private static void check(StringBuilder problems, String name, double[] difference, double rms, double worst) {
        String result = String.format("%s: %.4f, 99.9%% below %.3f, mean %.4f%n", name, difference[0],
                difference[1], difference[2]);
        System.out.print(result);
        if (!(difference[0] <= rms && difference[1] <= worst)) {
            problems.append(result);
        }
    }

    /** Runs a sequence, then lets a reference converge at its end. Returns the last frames of both. */
    private Frame[] compareWithReference(String name, Consumer<SimpleApplication> setup, int frames,
            Consumer<Integer> animation) throws Exception {
        return compareWithReference(name, FrameKeys.AMBIENT_OCCLUSION, setup, frames, animation);
    }

    private Frame[] compareWithReference(String name, FrameKey<FrameTexture> shown,
            Consumer<SimpleApplication> setup, int frames, Consumer<Integer> animation) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < frames; i++) {
            int frame = i;
            steps.add(app -> animation.accept(frame));
        }
        steps.add(app -> occlusion.setQuality(Quality.ULTRA));
        repeat(steps, 47);
        Frame[] result = new Frame[3];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, shown);
            createObjects(app);
            perspective(app.getCamera());
            look(app.getCamera(), 0f, 3f, 6f, 0f, 0.5f, -1f);
            setup.accept(app);
        }, steps, frame -> {
            int step = next[0]++;
            if (step == frames - 2) {
                result[0] = frame;
            } else if (step == frames - 1) {
                result[1] = frame;
            } else if (step == steps.size() - 1) {
                result[2] = frame;
            }
        });
        save(result[1], "ao-" + name);
        save(result[2], "ao-" + name + "-reference");
        Frame error = new Frame(WIDTH, HEIGHT);
        for (int i = 0; i < error.rgba.length; i += 4) {
            error.rgba[i] = Math.max(0f, result[1].rgba[i] - result[2].rgba[i]) * 4f;
            error.rgba[i + 1] = Math.max(0f, result[2].rgba[i] - result[1].rgba[i]) * 4f;
        }
        error.saveUnchecked("ao-" + name + "-error", 1f);
        return result;
    }

    @Test
    void stillImageDoesNotFlicker() throws Exception {
        Frame[] frames = compareWithReference("still", app -> { }, 40, frame -> { });
        StringBuilder problems = new StringBuilder();
        check(problems, "still, flicker", difference(frames[0], frames[1], 0, 0), 0.002, 0.02);
        check(problems, "still, noise", difference(frames[1], frames[2], 0, 0), 0.017, 0.09);
        assertTrue(problems.length() == 0, problems.toString());
    }

    @Test
    void movingCameraStaysClean() throws Exception {
        Camera[] camera = new Camera[1];
        Frame[] frames = compareWithReference("moving-camera", app -> camera[0] = app.getCamera(), 40, frame -> {
            float t = frame * 0.05f;
            look(camera[0], -1f + t, 2.5f, 6f - 0.5f * t, 0.3f * t, 0.5f, -1f);
        });
        StringBuilder problems = new StringBuilder();
        check(problems, "moving camera", difference(frames[1], frames[2], 0, 0), 0.024, 0.14);
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** The picture moves by exactly one pixel per frame, so everything else that changes is flicker. */
    private void pan(String name, float near, float far, float back) throws Exception {
        Camera[] camera = new Camera[1];
        Vector3f[] start = new Vector3f[1];
        Frame[] frames = compareWithReference(name, app -> {
            camera[0] = app.getCamera();
            orthographic(camera[0], 2.5f, near, far);
            moveBack(camera[0], back);
            start[0] = camera[0].getLocation().clone();
        }, 40, frame -> camera[0].setLocation(
                start[0].add(camera[0].getLeft().mult(-5f / HEIGHT * frame))));
        StringBuilder problems = new StringBuilder();
        check(problems, name + ", flicker", difference(frames[1], frames[0], 1, 2), 0.002, 0.02);
        check(problems, name + ", noise", difference(frames[1], frames[2], 0, 0), 0.023, 0.12);
        assertTrue(problems.length() == 0, problems.toString());
    }

    @Test
    void movingCameraDoesNotFlicker() throws Exception {
        pan("panning", 0.1f, 100f, 0f);
    }

    /** Common for games with a parallel view. The camera is in the middle of the scene. */
    @Test
    void movingCameraWithNegativeNearPlaneDoesNotFlicker() throws Exception {
        pan("panning-negative-near", -1000f, 1000f, -6f);
    }

    @Test
    void movingFarCameraDoesNotFlicker() throws Exception {
        pan("panning-far", 0.1f, 2000f, 1500f);
    }

    @Test
    void movingObjectLeavesNoTrail() throws Exception {
        Camera[] camera = new Camera[1];
        Frame[] frames = compareWithReference("moving-object", app -> camera[0] = app.getCamera(), 40,
                frame -> mover.setLocalTranslation(-2f + 0.08f * frame, 0.6f, 1.2f));
        StringBuilder problems = new StringBuilder();
        // The floor where the object was a moment ago. A trail would make it too dark.
        double darkest = 0;
        for (float x = -2.4f; x < 0.4f; x += 0.01f) {
            for (float z = 1.65f; z < 2.2f; z += 0.01f) {
                Vector3f screen = camera[0].getScreenCoordinates(new Vector3f(x, 0f, z));
                darkest = Math.max(darkest, frames[2].get((int) screen.x, (int) screen.y, 0)
                        - frames[1].get((int) screen.x, (int) screen.y, 0));
            }
        }
        String trail = String.format("moving object, trail: %.3f%n", darkest);
        System.out.print(trail);
        if (darkest > 0.06) {
            problems.append(trail);
        }
        check(problems, "moving object", difference(frames[1], frames[2], 0, 0), 0.02, 0.13);
        assertTrue(problems.length() == 0, problems.toString());
    }

    @Test
    void bentNormalsFollowMovingObject() throws Exception {
        occlusion.setBentNormals(true);
        Frame[] frames = compareWithReference("moving-bent-normals", FrameKeys.BENT_NORMALS, app -> { }, 40, frame -> {
            mover.setLocalTranslation(-2f + 0.05f * frame, 0.6f, 1.2f);
            mover.rotate(0f, 0.02f, 0f);
        });
        List<Float> values = new ArrayList<>();
        Frame picture = new Frame(WIDTH, HEIGHT);
        double sum = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                float angle = FastMath.RAD_TO_DEG * unpack(frames[1].get(x, y, 0), frames[1].get(x, y, 1))
                        .angleBetween(unpack(frames[2].get(x, y, 0), frames[2].get(x, y, 1)));
                values.add(angle);
                sum += angle;
                picture.rgba[(y * WIDTH + x) * 4] = angle / 45f;
            }
        }
        picture.saveUnchecked("ao-moving-bent-normals-error", 1f);
        values.sort(null);
        float worst = values.get((int) (values.size() * 0.999));
        String result = String.format("moving bent normals: %.2f degrees off, 99.9%% below %.1f%n",
                sum / values.size(), worst);
        System.out.print(result);
        assertTrue(sum / values.size() < 1.5 && worst < 25f, result);
    }

    /** The history of the bent normals is empty at first, even if the one of the occlusion is not. */
    @Test
    void bentNormalsCanBeTurnedOnLater() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 30);
        steps.add(app -> {
            occlusion.setBentNormals(true);
            graph.setTechnique(RenderSlots.FINISHING, new Show(FrameKeys.BENT_NORMALS));
        });
        // Close to the direction that an empty texture stands for.
        float angle = 10f * FastMath.DEG_TO_RAD;
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, FrameKeys.AMBIENT_OCCLUSION);
            perspective(app.getCamera());
            look(app.getCamera(), 0f, 0f, 5f, 0f, 0f, 0f);
            add(app, "Wall", new Box(60f, 60f, 0.1f), 0f, 0f, 0f).rotate(0f, angle, 0f);
        }, steps);
        Frame last = frames.get(frames.size() - 1);
        Vector3f normal = unpack(last.get(WIDTH / 2, HEIGHT / 2, 0), last.get(WIDTH / 2, HEIGHT / 2, 1));
        float degrees = normal.angleBetween(new Vector3f(FastMath.sin(angle), 0f, FastMath.cos(angle)))
                * FastMath.RAD_TO_DEG;
        System.out.printf("bent normals turned on: %.2f degrees off%n", degrees);
        assertTrue(degrees < 0.5f, "bent normal is " + normal + ", " + degrees + " degrees off");
    }

    /** A mesh without usable normals must not break its surroundings. */
    @Test
    void brokenNormalsDoNotSpread() throws Exception {
        occlusion.setBentNormals(true);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 20);
        steps.add(app -> graph.setTechnique(RenderSlots.FINISHING, new Show(FrameKeys.BENT_NORMALS)));
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, FrameKeys.AMBIENT_OCCLUSION);
            createObjects(app);
            perspective(app.getCamera());
            look(app.getCamera(), 0f, 3f, 6f, 0f, 0.5f, -1f);
            Mesh mesh = new Box(0.4f, 0.4f, 0.4f);
            FloatBuffer normals = (FloatBuffer) mesh.getBuffer(VertexBuffer.Type.Normal).getData();
            for (int i = 0; i < normals.limit(); i++) {
                normals.put(i, 0f);
            }
            add(app, "Broken", mesh, 1.5f, 0.4f, 1.5f);
        }, steps);
        int[] broken = new int[2];
        for (int i = 0; i < broken.length; i++) {
            for (float value : frames.get(19 + i).rgba) {
                broken[i] += Float.isFinite(value) ? 0 : 1;
            }
        }
        String result = String.format("broken values: %d in the occlusion, %d in the bent normals%n", broken[0],
                broken[1]);
        System.out.print(result);
        assertTrue(broken[0] == 0 && broken[1] == 0, result);
    }

    // ----------------------------------------------------------------- lighting

    /** Stands for another way to get the occlusion. */
    private static class OtherOcclusion extends RenderTechnique {
        @Override
        protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            FrameTexture white = builder.createTexture("White", TextureDesc.screen(Format.RGBA16F));
            builder.addPass("White").write(white, ColorRGBA.White).execute(context -> { });
            builder.publish(FrameKeys.AMBIENT_OCCLUSION, white);
        }
    }

    @Test
    void replacedOcclusionDoesNotDarkenTheImage() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 4);
        steps.add(app -> occlusion.setEnabled(false));
        repeat(steps, 3);
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, FrameKeys.SCENE_COLOR);
            useGBuffer(false);
            graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
            graph.addTechnique(RenderSlots.AMBIENT_OCCLUSION, new OtherOcclusion());
            app.getRootNode().addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal()));
            createObjects(app);
            perspective(app.getCamera());
            look(app.getCamera(), 0f, 3f, 6f, 0f, 0.5f, -1f);
        }, steps);
        double[] difference = difference(frames.get(3), frames.get(7), 0, 0);
        System.out.printf("replaced occlusion: %.4f%n", difference[0]);
        assertTrue(difference[0] < 1e-4, "the image differs by " + difference[0]);
    }

    /** Deferred lighting only darkens indirect light, and forward lighting the finished image. */
    @Test
    void darkensTheScene() throws Exception {
        DirectionalLight sun = new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White);
        LightProbe[] probe = new LightProbe[1];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        List<Consumer<SimpleApplication>> views = List.of(
                app -> { },
                app -> occlusion.setEnabled(false),
                app -> {
                    occlusion.setEnabled(true);
                    occlusion.setBentNormals(true);
                },
                // Lights the scene with a G-buffer that did not exist before.
                app -> graph.setTechnique(RenderSlots.GEOMETRY, null),
                app -> useGBuffer(false),
                // The G-buffer exists, but forward lighting does not use the result.
                app -> graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry()),
                app -> occlusion.setEnabled(false),
                app -> {
                    useGBuffer(true);
                    probe[0].setEnabled(false);
                },
                app -> occlusion.setEnabled(true));
        for (Consumer<SimpleApplication> view : views) {
            steps.add(view);
            repeat(steps, 15);
        }
        List<String> names = List.of("deferred", "deferred-off", "deferred-bent-normals", "deferred-late", "forward",
                "forward-with-g-buffer", "forward-off", "sun-only-off", "sun-only");
        double[] corner = new double[names.size()];
        double[] open = new double[names.size()];
        double[] background = new double[names.size()];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, FrameKeys.SCENE_COLOR);
            Node scene = (Node) app.getAssetManager().loadModel("Scenes/defaultProbe.j3o");
            probe[0] = (LightProbe) scene.getLocalLightList().get(0);
            app.getRootNode().addLight(probe[0]);
            app.getRootNode().addLight(sun);
            app.getViewPort().setBackgroundColor(new ColorRGBA(0.2f, 0.4f, 0.8f, 1f));
            createObjects(app);
            perspective(app.getCamera());
            look(app.getCamera(), 0f, 3f, 6f, 0f, 1.6f, -1f);
        }, steps, frame -> {
            int step = next[0]++;
            if (step % 16 != 15) {
                return;
            }
            int i = step / 16;
            frame.saveUnchecked("ao-scene-" + names.get(i), 1f);
            Camera camera = new Camera(WIDTH, HEIGHT);
            perspective(camera);
            look(camera, 0f, 3f, 6f, 0f, 1.6f, -1f);
            Vector3f at = camera.getScreenCoordinates(new Vector3f(4.6f, 0f, -3.47f));
            corner[i] = frame.get((int) at.x, (int) at.y, 1);
            at = camera.getScreenCoordinates(new Vector3f(4.6f, 0f, -1.8f));
            open[i] = frame.get((int) at.x, (int) at.y, 1);
            background[i] = frame.get(5, HEIGHT - 2, 1);
            System.out.printf("still scene %s: corner %.4f, open floor %.4f, background %.4f%n", names.get(i),
                    corner[i], open[i], background[i]);
        });
        for (int i = 0; i < corner.length; i++) {
            String name = names.get(i);
            int off = name.startsWith("deferred") ? 1 : name.startsWith("forward") ? 6 : 7;
            double darkening = corner[i] / corner[off];
            if (i == off || i == 8) {
                assertTrue(Math.abs(darkening - 1) < 0.001, name + " darkens the sun: " + darkening);
            } else {
                assertTrue(darkening > 0.3 && darkening < 0.8, name + " has the wrong darkness: " + darkening);
            }
            assertTrue(Math.abs(open[i] / open[off] - 1) < 0.02, name + " darkens the open floor");
            assertTrue(Math.abs(background[i] / background[off] - 1) < 0.001, name + " darkens the background");
        }
    }

    // ------------------------------------------------------------- forward lighting

    /** A floor and a wall without any lighting, whose alpha tells how much of it is ambient light. */
    private static void addShare(SimpleApplication app, float share) {
        for (int i = 0; i < 2; i++) {
            Geometry geometry = add(app, "Share", i == 0 ? new Box(60f, 0.1f, 60f) : new Box(60f, 0.5f, 1f),
                    0f, i == 0 ? -0.1f : 0.5f, i == 0 ? 0f : -1f);
            Material material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            material.setColor("Color", new ColorRGBA(0.5f, 0.5f, 0.5f, share));
            geometry.setMaterial(material);
        }
    }

    /** The alpha of the scene limits the occlusion to ambient light. */
    @Test
    void darkensOnlyTheAmbientShare() throws Exception {
        float[] shares = {1f, 0.5f, 0f};
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (float share : shares) {
            steps.add(app -> {
                app.getRootNode().detachAllChildren();
                addShare(app, share);
            });
            repeat(steps, 15);
        }
        steps.add(app -> {
            app.getRootNode().detachAllChildren();
            addShare(app, 1f);
            occlusion.setAmbientShareInAlpha(false);
        });
        repeat(steps, 15);
        steps.add(app -> {
            occlusion.setAmbientShareInAlpha(true);
            occlusion.setUnknownAmbientShare(0.5f);
        });
        repeat(steps, 15);
        steps.add(app -> app.getRootNode().detachAllChildren());
        List<Frame> last = new ArrayList<>();
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, occlusion);
            app.getViewPort().setPipeline(graph);
            occlusion.setAmbientShareInAlpha(true);
            perspective(app.getCamera());
            look(app.getCamera(), 0.5f, 3f, 5f, 0f, 0.5f, 0f);
        }, steps, frame -> {
            if (++next[0] % 16 == 0) {
                last.add(frame);
            }
        });
        double[] darkening = new double[5];
        for (int i = 0; i < 5; i++) {
            Frame frame = last.get(i);
            for (int y = 0; y < HEIGHT / 2; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    darkening[i] += 0.5 - frame.get(x, y, 0);
                    assertTrue(frame.get(x, y, 3) > 0.99f, "Alpha is " + frame.get(x, y, 3));
                }
            }
            darkening[i] /= WIDTH * HEIGHT / 2;
            save(frame, "ao-share-" + i);
        }
        System.out.printf("ambient share 1: %.5f darker, 0.5: %.5f, 0: %.5f, turned off: %.5f, unknown: %.5f%n",
                darkening[0], darkening[1], darkening[2], darkening[3], darkening[4]);
        assertTrue(darkening[0] > 0.005, "No occlusion: " + darkening[0]);
        assertTrue(Math.abs(darkening[1] / darkening[0] - 0.5) < 0.03, "Half: " + darkening[1]);
        assertTrue(Math.abs(darkening[2]) < 1e-4, "Direct light is darker by " + darkening[2]);
        assertTrue(Math.abs(darkening[3] - darkening[0]) < 0.0005, "Turned off: " + darkening[3]);
        assertTrue(Math.abs(darkening[4] / darkening[0] - 0.5) < 0.03, "Unknown: " + darkening[4]);
    }

    /** Lights in further passes are not lost, and the ambient light still gets darker. */
    @Test
    void ambientShareWithManyLights() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        int[] batches = {4, 1};
        for (int i = 0; i < 4; i++) {
            int batch = batches[i % 2];
            boolean on = i < 2;
            steps.add(app -> {
                app.getRenderManager().setSinglePassLightBatchSize(batch);
                occlusion.setIntensity(on ? 1f : 0f);
            });
            repeat(steps, 15);
        }
        List<Frame> last = new ArrayList<>();
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, occlusion);
            app.getViewPort().setPipeline(graph);
            occlusion.setAmbientShareInAlpha(true);
            perspective(app.getCamera());
            look(app.getCamera(), 0.5f, 3f, 5f, 0f, 0.5f, 0f);
            app.getRenderManager().setPreferredLightMode(TechniqueDef.LightMode.SinglePass);
            addShare(app, 1f);
            Material material = new Material(app.getAssetManager(), "TestMatDefs/AmbientShare.j3md");
            material.setColor("Color", ColorRGBA.White);
            app.getRootNode().setMaterial(material);
            app.getRootNode().addLight(new AmbientLight(ColorRGBA.White.mult(0.2f)));
            for (int i = 0; i < 3; i++) {
                app.getRootNode().addLight(new DirectionalLight(new Vector3f(i, -1f, 0f).normalizeLocal(),
                        ColorRGBA.White.mult(0.1f)));
            }
        }, steps, frame -> {
            if (++next[0] % 16 == 0) {
                last.add(frame);
            }
        });
        double[] mean = new double[4];
        for (int i = 0; i < 4; i++) {
            for (int y = 0; y < HEIGHT / 2; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    mean[i] += last.get(i).get(x, y, 0) / (WIDTH * HEIGHT / 2);
                }
            }
        }
        System.out.printf("four lights per pass: %.5f, one: %.5f, without occlusion: %.5f, %.5f%n", mean[0], mean[1],
                mean[2], mean[3]);
        assertEquals(0.5, mean[2], 0.002, "All lights in one pass");
        assertEquals(0.5, mean[3], 0.002, "Lights of further passes");
        assertTrue(mean[0] < 0.4985, "No occlusion with one pass: " + mean[0]);
        assertTrue(mean[1] < 0.4985, "No occlusion with several passes: " + mean[1]);
    }
}
