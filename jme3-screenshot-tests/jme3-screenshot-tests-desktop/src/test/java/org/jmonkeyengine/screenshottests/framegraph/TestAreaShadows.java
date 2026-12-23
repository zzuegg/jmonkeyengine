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
import com.jme3.bounding.BoundingBox;
import com.jme3.light.AreaLight;
import com.jme3.light.AreaLight.Shape;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Ray;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.CenterQuad;
import com.jme3.scene.shape.Sphere;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares the shadows of {@link AreaLight} in {@link LampShadows} with rays to many points of
 * the light, and measures whether they stay calm while something moves.
 */
@Tag("integration")
class TestAreaShadows {
    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    private static final int PARTS = 24;
    private static final Vector3f EYE = new Vector3f(0.5f, 3.6f, 5.5f);

    /** Center and radius. */
    private static final float[][] BALLS = {{-1.6f, 0.9f, 0.4f, 0.35f}, {1.7f, 0.4f, 1.3f, 0.4f}};
    /** Center and half of the size. */
    private static final float[][] BOXES = {
        // On the ground, a thin pole, and a table
        {0f, 0.3f, 0f, 0.4f, 0.3f, 0.3f}, {-0.6f, 0.75f, 1.2f, 0.03f, 0.75f, 0.03f},
        {1.9f, 0.7f, -0.7f, 0.5f, 0.04f, 0.4f}, {1.45f, 0.33f, -1.05f, 0.03f, 0.33f, 0.03f},
        {2.35f, 0.33f, -1.05f, 0.03f, 0.33f, 0.03f}, {1.45f, 0.33f, -0.35f, 0.03f, 0.33f, 0.03f},
        {2.35f, 0.33f, -0.35f, 0.03f, 0.33f, 0.03f}};

    private FrameGraph graph;
    private LampShadows shadows;
    private Camera camera;

    private static List<AreaLight> createLights() {
        ColorRGBA color = new ColorRGBA(6f, 6f, 6f, 1f);
        AreaLight panel = new AreaLight(Shape.Rectangle, 1.6f, 0.5f, new Vector3f(0.2f, 2.6f, -0.4f), color);
        panel.setDirection(new Vector3f(0.05f, -1f, 0.1f), Vector3f.UNIT_Z);
        AreaLight window = new AreaLight(Shape.Rectangle, 2f, 1.2f, new Vector3f(-0.3f, 1.3f, -2.6f), color);
        window.setDirection(new Vector3f(0.1f, -0.1f, 1f), Vector3f.UNIT_Y);
        AreaLight disk = new AreaLight(Shape.Disk, 1f, 1f, new Vector3f(-0.4f, 2.5f, 0.3f), color);
        disk.setDirection(new Vector3f(0.1f, -1f, -0.1f), Vector3f.UNIT_Z);
        AreaLight ball = new AreaLight(Shape.Sphere, 0.6f, 0.6f, new Vector3f(-0.4f, 2.2f, 0.2f), color);
        AreaLight tube = new AreaLight(Shape.Tube, 2.4f, 0.1f, new Vector3f(0f, 2f, 0.1f), color.mult(3f));
        tube.setRotation(new Quaternion().fromAngles(0f, 0.3f, 0f));
        return List.of(panel, window, disk, ball, tube);
    }

    private void setUp(SimpleApplication app, RenderTechnique lighting, boolean slang) {
        if (!slang) {
            app.getRenderer().getCaps().remove(Caps.Slang);
        }
        camera = app.getCamera();
        camera.setFrustumPerspective(50f, (float) camera.getWidth() / camera.getHeight(), 0.1f, 200f);
        camera.setLocation(EYE);
        camera.lookAt(new Vector3f(0.2f, 0.2f, 0f), Vector3f.UNIT_Y);
        shadows = new LampShadows();
        graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        graph.setTechnique(RenderSlots.LIGHTING, lighting);
        app.getViewPort().setPipeline(graph);
        app.getRootNode().setShadowMode(ShadowMode.CastAndReceive);
    }

    private static Geometry pbr(SimpleApplication app, Geometry geometry, float x, float y, float z) {
        TestDeferredLighting.pbr(app.getAssetManager(), geometry, new ColorRGBA(0.7f, 0.7f, 0.7f, 1f), 0f, 0.9f);
        TestDeferredLighting.place(app.getRootNode(), geometry, x, y, z);
        return geometry;
    }

    private static void addScene(SimpleApplication app) {
        pbr(app, new Geometry("Floor", new Box(8f, 0.1f, 8f)), 0f, -0.1f, 0f);
        for (float[] b : BALLS) {
            pbr(app, new Geometry("Ball", new Sphere(48, 96, b[3])), b[0], b[1], b[2]);
        }
        for (float[] b : BOXES) {
            pbr(app, new Geometry("Box", new Box(b[3], b[4], b[5])), b[0], b[1], b[2]);
        }
        TestDeferredLighting.smoothHighlights(app.getRootNode(), false);
    }

    private static void setLight(SimpleApplication app, AreaLight light) {
        app.getRootNode().getLocalLightList().clear();
        app.getRootNode().addLight(light);
    }

    private static boolean isBlocked(double x, double y, double z, double dx, double dy, double dz) {
        for (float[] b : BALLS) {
            double px = x - b[0];
            double py = y - b[1];
            double pz = z - b[2];
            double a = dx * dx + dy * dy + dz * dz;
            double h = px * dx + py * dy + pz * dz;
            double c = px * px + py * py + pz * pz - b[3] * b[3];
            double root = h * h - a * c;
            if (root > 0) {
                double t = (-h - Math.sqrt(root)) / a;
                if (t > 1e-6 && t < 1) {
                    return true;
                }
            }
        }
        double ix = 1 / dx;
        double iy = 1 / dy;
        double iz = 1 / dz;
        for (float[] b : BOXES) {
            double x0 = (b[0] - x) * ix;
            double y0 = (b[1] - y) * iy;
            double z0 = (b[2] - z) * iz;
            double rx = Math.abs(b[3] * ix);
            double ry = Math.abs(b[4] * iy);
            double rz = Math.abs(b[5] * iz);
            double first = Math.max(x0 - rx, Math.max(y0 - ry, z0 - rz));
            double last = Math.min(x0 + rx, Math.min(y0 + ry, z0 + rz));
            if (first < last && last > 1e-6 && first < 1) {
                return true;
            }
        }
        return false;
    }

    /** Returns which part of the diffuse light arrives at a point on the floor. */
    private static double getVisible(List<double[]> parts, double x, double z) {
        double sum = 0;
        double visible = 0;
        for (double[] part : parts) {
            double dx = part[0] - x;
            double dy = part[1];
            double dz = part[2] - z;
            double squared = dx * dx + dy * dy + dz * dz;
            double facing = -(dx * part[3] + dy * part[4] + dz * part[5]);
            if (dy <= 0 || facing <= 0) {
                continue;
            }
            double weight = dy * facing / (squared * squared);
            sum += weight;
            if (!isBlocked(x, 0, z, dx, dy, dz)) {
                visible += weight;
            }
        }
        return sum > 0 ? visible / sum : 1;
    }

    /** Turns a picture without shadows into one with exact shadows on the floor. The rest is black. */
    private HdrRenderer.Frame addExactShadows(HdrRenderer.Frame unshadowed, AreaLight light) {
        HdrRenderer.Frame result = new HdrRenderer.Frame(unshadowed.width, unshadowed.height);
        List<double[]> parts = TestAreaLights.split(light, PARTS);
        Vector3f eye = camera.getLocation();
        IntStream.range(0, unshadowed.height).parallel().forEach(y -> {
            for (int x = 0; x < unshadowed.width; x++) {
                Vector3f direction = camera.getWorldCoordinates(new Vector2f(x + 0.5f, y + 0.5f), 0.9f).subtractLocal(eye);
                float t = -eye.y / direction.y;
                Vector3f point = eye.add(direction.mult(t * 0.9999f));
                int index = (y * unshadowed.width + x) * 4;
                if (direction.y > -1e-4f || Math.max(Math.abs(point.x), Math.abs(point.z)) > 7.9f
                        || isBlocked(eye.x, eye.y, eye.z, point.x - eye.x, point.y - eye.y, point.z - eye.z)) {
                    continue;
                }
                double visible = getVisible(parts, point.x, point.z);
                for (int c = 0; c < 3; c++) {
                    result.rgba[index + c] = (float) (unshadowed.rgba[index + c] * visible);
                }
                result.rgba[index + 3] = 1f;
            }
        });
        return result;
    }

    @Test
    void matchesRays() throws Exception {
        List<AreaLight> lights = createLights();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (AreaLight light : lights) {
            for (int i = 0; i < 2; i++) {
                boolean shadowed = i == 1;
                steps.add(app -> {
                    setLight(app, light);
                    shadows.setLightFilter(l -> shadowed);
                });
            }
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, new DeferredLighting(), false);
            addScene(app);
        }, steps);
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < lights.size(); i++) {
            String name = "area-shadow-" + i + "-" + lights.get(i).getShape();
            HdrRenderer.Frame unshadowed = frames.get(i * 2);
            HdrRenderer.Frame actual = frames.get(i * 2 + 1);
            HdrRenderer.Frame expected = addExactShadows(unshadowed, lights.get(i));
            HdrRenderer.Frame error = new HdrRenderer.Frame(WIDTH, HEIGHT);
            double sum = 0;
            double without = 0;
            double bias = 0;
            double light = 0;
            for (int p = 0; p < expected.rgba.length; p += 4) {
                if (expected.rgba[p + 3] == 0f) {
                    continue;
                }
                double difference = actual.rgba[p] - expected.rgba[p];
                sum += Math.abs(difference);
                bias += difference;
                without += unshadowed.rgba[p] - expected.rgba[p];
                light += unshadowed.rgba[p];
                error.rgba[p + (difference > 0 ? 0 : 2)] = (float) Math.abs(difference);
            }
            actual.save(name + "-map", 0.6f);
            expected.save(name + "-rays", 0.6f);
            error.save(name + "-error", 0.6f);
            // How bright it is where no light should be, and steps between pixels that the rays don't have
            List<Double> core = new ArrayList<>();
            List<Double> stepSizes = new ArrayList<>();
            for (int p = 0; p < expected.rgba.length; p += 4) {
                if (expected.rgba[p + 3] == 0f || unshadowed.rgba[p] < 0.001f) {
                    continue;
                }
                double visible = expected.rgba[p] / unshadowed.rgba[p];
                double lit = actual.rgba[p] / unshadowed.rgba[p];
                if (visible < 0.005) {
                    core.add(lit);
                }
                for (int next : new int[]{p + 4, p + WIDTH * 4}) {
                    if (next < expected.rgba.length && expected.rgba[next + 3] > 0f
                            && unshadowed.rgba[next] > 0.001f) {
                        double step = lit - actual.rgba[next] / unshadowed.rgba[next];
                        double exact = visible - expected.rgba[next] / unshadowed.rgba[next];
                        stepSizes.add(Math.max(Math.abs(step) - Math.abs(exact), 0));
                    }
                }
            }
            core.sort(null);
            stepSizes.sort(null);
            double coreMean = core.stream().mapToDouble(v -> v).average().orElse(0);
            double coreWorst = core.isEmpty() ? 0 : core.get((int) (core.size() * 0.95));
            double step = stepSizes.get((int) (stepSizes.size() * 0.999));
            String result = String.format("%s: error %.4f of the light (bias %.4f), %.3f of the shadows,"
                    + " core %.3f, 95%% below %.3f, steps %.3f%n", name, sum / light, bias / light, sum / without,
                    coreMean, coreWorst, step);
            System.out.print("measure " + result);
            // Without shadows, the first would be 1. The back of the box behind the window is the worst.
            if (!(sum < 0.15 * without && coreMean < 0.02 && coreWorst < 0.1 && step < 0.14)) {
                problems.append(result);
            }
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** All kinds of lights and surfaces together. */
    private static void addMixedScene(SimpleApplication app) {
        addScene(app);
        Node root = app.getRootNode();
        root.getChild("Floor").removeFromParent();
        for (int i = 0; i < 2; i++) {
            Geometry floor = new Geometry("Floor", new Box(4f, 0.1f, 8f));
            if (i == 0) {
                TestDeferredLighting.pbr(app.getAssetManager(), floor, ColorRGBA.Gray, 0f, 0.35f);
            } else {
                Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/Lighting.j3md");
                material.setBoolean("UseMaterialColors", true);
                material.setColor("Diffuse", ColorRGBA.Gray);
                material.setColor("Ambient", ColorRGBA.Gray);
                material.setColor("Specular", ColorRGBA.Gray);
                material.setFloat("Shininess", 60f);
                floor.setMaterial(material);
                floor.setName("Phong");
            }
            TestDeferredLighting.place(root, floor, i * 8f - 4f, -0.1f, 0f);
        }
        // A wall of glass, drawn after the rest.
        for (int i = 0; i < 2; i++) {
            Geometry glass = new Geometry("Glass", new Box(0.8f, 0.6f, 0.02f));
            glass.setMaterial(((Geometry) root.getChild(i == 0 ? "Floor" : "Ball")).getMaterial().clone());
            glass.getMaterial().setColor("BaseColor", new ColorRGBA(0.5f, 0.7f, 1f, 0.6f));
            glass.getMaterial().getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
            glass.setQueueBucket(Bucket.Transparent);
            glass.setShadowMode(ShadowMode.Receive);
            TestDeferredLighting.place(root, glass, i * 2.4f - 1.4f, 0.6f, 2.2f);
        }
        // Thin walls that show their back, and get the shadow of the table
        for (int i = 0; i < 2; i++) {
            Geometry back = new Geometry("Back", new CenterQuad(1.4f, 0.9f));
            back.setMaterial(((Geometry) root.getChild(i == 0 ? "Ball" : "Phong")).getMaterial().clone());
            back.getMaterial().getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
            back.rotate(-FastMath.HALF_PI - 0.5f + FastMath.PI * 1.5f, 0f, 0f);
            TestDeferredLighting.place(root, back, 1.9f, 0.45f, i * 0.8f - 1.1f);
        }
        TestDeferredLighting.smoothHighlights(root, false);
        List<AreaLight> lights = createLights();
        ColorRGBA[] colors = {ColorRGBA.White, ColorRGBA.Orange, ColorRGBA.Cyan, ColorRGBA.Pink, ColorRGBA.Yellow};
        for (int i = 0; i < lights.size(); i++) {
            lights.get(i).setColor(colors[i].mult(i == 4 ? 4f : 1.5f));
            root.addLight(lights.get(i));
        }
    }

    @Test
    void looksTheSameWithAllTechniques() throws Exception {
        List<List<HdrRenderer.Frame>> results = new ArrayList<>();
        for (int variant = 0; variant < 4; variant++) {
            boolean slang = variant % 2 == 1;
            RenderTechnique lighting = variant < 2 ? new ForwardPlusLighting() : new DeferredLighting();
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            steps.add(app -> { });
            steps.add(app -> {
                camera.setLocation(new Vector3f(-3f, 0.8f, 4.5f));
                camera.lookAt(new Vector3f(0.4f, 0.4f, 0f), Vector3f.UNIT_Y);
            });
            steps.add(app -> shadows.setLightFilter(light -> false));
            results.add(HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app, lighting, slang);
                addMixedScene(app);
            }, steps));
        }
        StringBuilder problems = new StringBuilder();
        String[] names = {"forward-glsl", "forward-slang", "deferred-glsl", "deferred-slang"};
        for (int variant = 0; variant < names.length; variant++) {
            for (int step = 0; step < 3; step++) {
                String name = "area-shadow-" + names[variant] + "-" + step;
                results.get(variant).get(step).save(name, 0.6f);
                if (variant > 0) {
                    TestDeferredLighting.compare(name, results.get(0).get(step), results.get(variant).get(step), 0.004,
                            problems);
                }
            }
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** Returns how much the brightness of a pixel bends within three frames: the mean, and the largest. */
    private static double[] measureJumps(List<HdrRenderer.Frame> frames, boolean[] skipped, String name) throws Exception {
        double[] jump = new double[WIDTH * HEIGHT];
        double sum = 0;
        double light = 0;
        for (int i = 1; i + 1 < frames.size(); i++) {
            for (int p = 0; p < jump.length; p++) {
                double before = frames.get(i - 1).rgba[p * 4];
                double now = frames.get(i).rgba[p * 4];
                double after = frames.get(i + 1).rgba[p * 4];
                if (skipped[p]) {
                    continue;
                }
                double bend = Math.abs(before - 2 * now + after);
                sum += bend;
                light += now;
                jump[p] = Math.max(jump[p], bend);
            }
        }
        HdrRenderer.Frame picture = new HdrRenderer.Frame(WIDTH, HEIGHT);
        for (int p = 0; p < jump.length; p++) {
            picture.rgba[p * 4] = (float) jump[p];
        }
        picture.save(name + "-jumps", 10f);
        frames.get(0).save(name + "-first", 0.6f);
        frames.get(frames.size() - 1).save(name + "-last", 0.6f);
        Arrays.sort(jump);
        return new double[]{sum / light, jump[(int) (jump.length * 0.999)]};
    }

    /** Light on the floor that changes slowly must do so without steps, whatever moves. */
    @Test
    void calmWhileMoving() throws Exception {
        StringBuilder problems = new StringBuilder();
        for (int variant = 0; variant < 3; variant++) {
            int mover = variant;
            Geometry[] ball = new Geometry[1];
            AreaLight[] light = new AreaLight[1];
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int i = 0; i < 24; i++) {
                float moved = i * 0.01f;
                steps.add(app -> {
                    if (mover == 0) {
                        ball[0].setLocalTranslation(-0.6f + moved, 0.9f, 0.8f);
                    } else if (mover == 1) {
                        light[0].setPosition(new Vector3f(0.2f + moved, 2.4f, 0.3f));
                    } else {
                        // Only so little that the pixels stay on the same surfaces.
                        camera.setLocation(EYE.add(moved * 0.02f, 0f, 0f));
                    }
                });
            }
            steps.add(app -> shadows.setLightFilter(l -> false));
            List<HdrRenderer.Frame> frames = new ArrayList<>(HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app, new ForwardPlusLighting(), app.getRenderer().getCaps().contains(Caps.Slang));
                pbr(app, new Geometry("Floor", new Box(8f, 0.1f, 8f)), 0f, -0.1f, 0f);
                ball[0] = pbr(app, new Geometry("Ball", new Sphere(48, 96, 0.3f)), -0.6f, 0.9f, 0.8f);
                pbr(app, new Geometry("Box", new Box(0.4f, 0.3f, 0.3f)), 1.2f, 0.3f, 0.5f);
                pbr(app, new Geometry("Box", new Box(0.03f, 0.75f, 0.03f)), 0.4f, 0.75f, 1.4f);
                // So that only the light on the floor counts.
                for (Spatial child : app.getRootNode().getChildren()) {
                    if (!child.getName().equals("Floor")) {
                        ((Geometry) child).getMaterial().setColor("BaseColor", ColorRGBA.Black);
                    }
                }
                light[0] = new AreaLight(Shape.Rectangle, 1.2f, 0.6f, new Vector3f(0.2f, 2.4f, 0.3f),
                        new ColorRGBA(6f, 6f, 6f, 1f));
                light[0].setDirection(new Vector3f(0f, -1f, 0f), Vector3f.UNIT_Z);
                app.getRootNode().addLight(light[0]);
            }, steps));
            String[] names = {"object", "light", "camera"};
            HdrRenderer.Frame unshadowed = frames.remove(frames.size() - 1);
            // Only the floor counts, where nothing moves in front of it.
            boolean[] skipped = new boolean[WIDTH * HEIGHT];
            double hidden = 0;
            double all = 0;
            for (int p = 0; p < skipped.length; p++) {
                Vector3f direction = camera.getWorldCoordinates(new Vector2f(p % WIDTH + 0.5f, p / WIDTH + 0.5f), 0.9f)
                        .subtractLocal(EYE).normalizeLocal();
                Vector3f toBall = new Vector3f(mover == 0 ? -0.485f : -0.6f, 0.9f, 0.8f).subtractLocal(EYE);
                Ray ray = new Ray(EYE, direction);
                skipped[p] = direction.y > -0.05f || toBall.cross(direction).length() < (mover == 0 ? 0.45f : 0.32f)
                        || new BoundingBox(new Vector3f(1.2f, 0.3f, 0.5f), 0.42f, 0.32f, 0.32f).intersects(ray)
                        || new BoundingBox(new Vector3f(0.4f, 0.75f, 1.4f), 0.05f, 0.77f, 0.05f).intersects(ray);
                if (!skipped[p]) {
                    hidden += Math.abs(unshadowed.rgba[p * 4] - frames.get(23).rgba[p * 4]);
                    all += unshadowed.rgba[p * 4];
                }
            }
            double[] jumps = measureJumps(frames, skipped, "area-shadow-moving-" + names[variant]);
            String result = String.format("area shadow, moving %s: bends by %.5f of the light, 99.9%% of the pixels"
                    + " by less than %.4f, shadows take %.3f of the light%n", names[variant], jumps[0], jumps[1],
                    hidden / all);
            System.out.print("measure " + result);
            if (!(jumps[0] < 0.005 && jumps[1] < 0.02 && hidden > 0.03 * all)) {
                problems.append(result);
            }
        }
        assertTrue(problems.length() == 0, problems.toString());
    }
}
