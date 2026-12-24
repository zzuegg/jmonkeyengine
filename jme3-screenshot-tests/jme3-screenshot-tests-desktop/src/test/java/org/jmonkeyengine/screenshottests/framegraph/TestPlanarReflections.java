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
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.FlatMirror;
import com.jme3.post.technique.PlanarReflections;
import com.jme3.post.technique.ScreenSpaceReflections;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Texture;
import com.jme3.util.SkyFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares {@link PlanarReflections} with the exact light that a rough mirror reflects, calculated
 * with many rays for each pixel, and with pictures from a mirrored camera. So there are no
 * reference images.
 */
@Tag("integration")
class TestPlanarReflections {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    private static final float[] SKY = {0.10f, 0.16f, 0.30f};

    /** A box of the scene, also for the exact calculation. */
    private static final class Part {
        final float[] bounds;
        final float[] color;
        /** Less than 0 if it is not a mirror. */
        final float roughness;

        Part(float[] bounds, float[] color, float roughness) {
            this.bounds = bounds;
            this.color = color;
            this.roughness = roughness;
        }
    }

    private final List<Part> parts = new ArrayList<>();
    private PlanarReflections mirrors;
    private FrameGraph graph;
    /** The exact calculation looks at every n-th pixel in both directions, with this many rays. */
    private int gap = 2;
    private int rays = 512;

    private void start(SimpleApplication app) {
        parts.clear();
        mirrors = new PlanarReflections();
        graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        graph.setTechnique(RenderSlots.REFLECTIONS, mirrors);
        app.getViewPort().setPipeline(graph);
        app.getViewPort().setBackgroundColor(new ColorRGBA(SKY[0], SKY[1], SKY[2], 1f));
        app.getCamera().setFrustumPerspective(50f, (float) WIDTH / HEIGHT, 0.1f, 500f);
        look(app.getCamera(), 0f, 2.5f, 9f, 0f, 0.6f, 0f);
    }

    private static void look(Camera camera, float x, float y, float z, float tx, float ty, float tz) {
        camera.setLocation(new Vector3f(x, y, z));
        camera.lookAt(new Vector3f(tx, ty, tz), Vector3f.UNIT_Y);
    }

    private static Geometry add(SimpleApplication app, Mesh mesh, Material material, float x, float y, float z) {
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        app.getRootNode().attachChild(geometry);
        return geometry;
    }

    private static Material createMaterial(SimpleApplication app, ColorRGBA color, float metallic, float roughness) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", metallic);
        material.setFloat("Roughness", roughness);
        return material;
    }

    private Geometry addPart(SimpleApplication app, float x, float y, float z, float ex, float ey, float ez,
            Material material, float[] color, float roughness) {
        parts.add(new Part(new float[]{x - ex, y - ey, z - ez, x + ex, y + ey, z + ez}, color, roughness));
        return add(app, new Box(ex, ey, ez), material, x, y, z);
    }

    private void addGlowing(SimpleApplication app, float x, float y, float z, float ex, float ey, float ez,
            float r, float g, float b) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", new ColorRGBA(r, g, b, 1f));
        addPart(app, x, y, z, ex, ey, ez, material, new float[]{r, g, b}, -1f);
    }

    private void addMirror(SimpleApplication app, float x, float y, float z, float ex, float ey, float ez,
            float roughness) {
        // No light shines, so mirrors that are seen in mirrors are black.
        addPart(app, x, y, z, ex, ey, ez, createMaterial(app, ColorRGBA.White, 1f, roughness), new float[3], roughness)
                .addControl(new FlatMirror());
    }

    /** Tiles that are rougher from left to right, with pillars that stand on them. */
    private void createHall(SimpleApplication app) {
        float[] roughness = {0f, 0.15f, 0.3f, 0.45f};
        for (int i = 0; i < 4; i++) {
            float x = -4.5f + 3f * i;
            addMirror(app, x, -0.1f, 0f, 1.5f, 0.1f, 5f, roughness[i]);
            addGlowing(app, x - 0.6f, 1f, -2f, 0.2f, 1f, 0.2f, 0.9f, 0.5f, 0.1f);
            addGlowing(app, x + 0.6f, 0.4f, 1f, 0.25f, 0.4f, 0.25f, 0.1f, 0.6f, 0.2f);
            // Small and bright, close to the mirror and far from it
            addGlowing(app, x, 0.3f, 0f, 0.1f, 0.1f, 0.1f, 8f, 7f, 5f);
            addGlowing(app, x + 0.3f, 3f, -3f, 0.1f, 0.1f, 0.1f, 5f, 6f, 9f);
        }
        addGlowing(app, 0f, 2f, -5.2f, 6f, 2f, 0.2f, 0.4f, 0.35f, 0.3f);
    }

    // ------------------------------------------------------ the exact calculation

    private Part hit(double[] from, double[] direction, double[] distance) {
        Part result = null;
        distance[0] = Double.POSITIVE_INFINITY;
        for (Part part : parts) {
            double enter = -1e30;
            double leave = Double.POSITIVE_INFINITY;
            for (int i = 0; i < 3; i++) {
                double a = (part.bounds[i] - from[i]) / direction[i];
                double b = (part.bounds[i + 3] - from[i]) / direction[i];
                enter = Math.max(enter, Math.min(a, b));
                leave = Math.min(leave, Math.max(a, b));
            }
            if (enter <= leave && enter > 1e-5 && enter < distance[0]) {
                distance[0] = enter;
                result = part;
            }
        }
        return result;
    }

    /** Returns the color of a pixel, and 1 at the end if it shows a mirror. */
    private double[] trace(Camera camera, float x, float y) {
        Vector3f start = camera.getWorldCoordinates(new Vector2f(x, y), 0f);
        Vector3f ray = camera.getWorldCoordinates(new Vector2f(x, y), 0.5f).subtractLocal(start).normalizeLocal();
        double[] from = {start.x, start.y, start.z};
        double[] direction = {ray.x, ray.y, ray.z};
        double[] distance = new double[1];
        Part part = hit(from, direction, distance);
        if (part == null) {
            return new double[]{SKY[0], SKY[1], SKY[2], 0};
        }
        if (part.roughness < 0f) {
            return new double[]{part.color[0], part.color[1], part.color[2], 0};
        }
        // The side of the box, and two directions along it
        int axis = 0;
        double side = 1;
        double closest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < 3; i++) {
            from[i] += direction[i] * distance[0];
            for (int k = 0; k < 2; k++) {
                double gap = Math.abs(from[i] - part.bounds[i + 3 * k]);
                if (gap < closest) {
                    closest = gap;
                    axis = i;
                    side = 2 * k - 1;
                }
            }
        }
        // Only the large sides reflect.
        int thinnest = 0;
        for (int i = 1; i < 3; i++) {
            if (part.bounds[i + 3] - part.bounds[i] < part.bounds[thinnest + 3] - part.bounds[thinnest]) {
                thinnest = i;
            }
        }
        if (axis != thinnest) {
            return new double[4];
        }
        int u = (axis + 1) % 3;
        int v = (axis + 2) % 3;
        double[] view = {-direction[u], -direction[v], -direction[axis] * side};
        double alpha = part.roughness * part.roughness;
        double[] sum = new double[4];
        int count = alpha == 0 ? 1 : rays;
        for (int i = 0; i < count; i++) {
            double[] micro = alpha == 0 ? new double[]{0, 0, 1}
                    : sampleVisibleNormal(view, alpha, (i + 0.5) / count, i * 0.6180339887498949 % 1);
            double cosine = 2 * (view[0] * micro[0] + view[1] * micro[1] + view[2] * micro[2]);
            double z = cosine * micro[2] - view[2];
            if (z <= 0) {
                continue;
            }
            double[] next = new double[3];
            next[u] = cosine * micro[0] - view[0];
            next[v] = cosine * micro[1] - view[1];
            next[axis] = z * side;
            Part target = hit(from, next, distance);
            // How much is not blocked by the small bumps, on the way out
            double a = alpha * alpha;
            double weight = alpha == 0 ? 1 : getMasking(z, a, view[2]);
            for (int c = 0; c < 3; c++) {
                sum[c] += weight * (target == null ? SKY[c] : target.color[c]);
            }
            sum[3] += weight;
        }
        double share = getReflectedShare(part.roughness, view[2]);
        return new double[]{sum[0] / sum[3] * share, sum[1] / sum[3] * share, sum[2] / sum[3] * share, 1};
    }

    /** The masking and shadowing in both directions divided by that in the direction of the view. */
    private static double getMasking(double light, double a, double view) {
        double lambdaLight = (Math.sqrt(1 + a * (1 / (light * light) - 1)) - 1) / 2;
        double lambdaView = (Math.sqrt(1 + a * (1 / (view * view) - 1)) - 1) / 2;
        return (1 + lambdaView) / (1 + lambdaView + lambdaLight);
    }

    /** What the engine uses for all reflections, see integrateBRDFApprox in PBR.glsllib. */
    private static double getReflectedShare(double roughness, double view) {
        double x = 1 - roughness;
        double a = Math.min(x * x, Math.pow(2, -9.28 * view)) * x + 0.0425 - 0.0275 * roughness;
        return -1.04 * a + 1.04 - 0.572 * roughness + 1.04 * a - 0.04 + 0.022 * roughness;
    }

    /** See Eric Heitz, "Sampling the GGX Distribution of Visible Normals". */
    private static double[] sampleVisibleNormal(double[] view, double alpha, double r1, double r2) {
        double[] v = normalize(new double[]{alpha * view[0], alpha * view[1], view[2]});
        double length = v[0] * v[0] + v[1] * v[1];
        double[] t1 = length > 0 ? new double[]{-v[1] / Math.sqrt(length), v[0] / Math.sqrt(length), 0}
                : new double[]{1, 0, 0};
        double[] t2 = {v[1] * t1[2] - v[2] * t1[1], v[2] * t1[0] - v[0] * t1[2], v[0] * t1[1] - v[1] * t1[0]};
        double radius = Math.sqrt(r1);
        double angle = 2 * Math.PI * r2;
        double p1 = radius * Math.cos(angle);
        double p2 = radius * Math.sin(angle);
        double s = 0.5 * (1 + v[2]);
        p2 = (1 - s) * Math.sqrt(1 - p1 * p1) + s * p2;
        double p3 = Math.sqrt(Math.max(0, 1 - p1 * p1 - p2 * p2));
        return normalize(new double[]{alpha * (p1 * t1[0] + p2 * t2[0] + p3 * v[0]),
                alpha * (p1 * t1[1] + p2 * t2[1] + p3 * v[1]),
                Math.max(1e-9, p1 * t1[2] + p2 * t2[2] + p3 * v[2])});
    }

    private static double[] normalize(double[] v) {
        double length = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        return new double[]{v[0] / length, v[1] / length, v[2] / length};
    }

    private Frame trace(Camera camera) {
        Frame result = new Frame(WIDTH / gap, HEIGHT / gap);
        IntStream.range(0, result.height).parallel().forEach(y -> {
            for (int x = 0; x < result.width; x++) {
                double[] value = trace(camera, x * gap + 0.5f, y * gap + 0.5f);
                for (int c = 0; c < 4; c++) {
                    result.rgba[(y * result.width + x) * 4 + c] = (float) value[c];
                }
            }
        });
        return result;
    }

    /**
     * Compares the mirrors in a frame with the exact result.
     *
     * @return the mean error relative to the mean brightness
     */
    private double compare(String name, Frame frame, Camera camera) {
        Frame exact = trace(camera);
        double error = 0;
        double light = 0;
        int count = 0;
        for (int y = 0; y < exact.height; y++) {
            for (int x = 0; x < exact.width; x++) {
                if (exact.get(x, y, 3) == 0f) {
                    continue;
                }
                count++;
                for (int c = 0; c < 3; c++) {
                    // Small bright things must not hide everything else.
                    float expected = Math.min(1f, exact.get(x, y, c));
                    error += Math.abs(Math.min(1f, frame.get(x * gap, y * gap, c)) - expected);
                    light += expected;
                }
            }
        }
        System.out.printf("mirror %s: error %.4f of %d pixels%n", name, error / light, count);
        frame.saveUnchecked("mirror-" + name, 1f);
        exact.saveUnchecked("mirror-" + name + "-exact", 1f);
        assertTrue(count > 1000, "no mirror in " + name);
        return error / light;
    }

    // ----------------------------------------------------------------- the tests

    @Test
    void matchesExactReflections() throws Exception {
        List<String> names = new ArrayList<>();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (Quality quality : Quality.values()) {
            steps.add(app -> graph.setQuality(quality));
            names.add(quality.toString());
        }
        steps.add(app -> {
            graph.setQuality(Quality.HIGH);
            graph.setReversedDepth(true);
        });
        names.add("reversed");
        steps.add(app -> {
            graph.setReversedDepth(false);
            app.getCamera().setParallelProjection(true);
            app.getCamera().setFrustum(-20f, 50f, -6f, 6f, 3.375f, -3.375f);
        });
        names.add("parallel");
        steps.add(app -> {
            app.getCamera().setParallelProjection(false);
            app.getCamera().setFrustumPerspective(50f, (float) WIDTH / HEIGHT, 0.1f, 500f);
            // Tilted, and close to the floor
            app.getCamera().setLocation(new Vector3f(5f, 0.5f, 5f));
            app.getCamera().lookAt(new Vector3f(0f, 0.5f, 0f), new Vector3f(0.4f, 1f, 0f));
        });
        names.add("tilted");
        steps.add(app -> {
            // On the wall, in addition to the floor
            addMirror(app, 5.9f, 1.8f, 0f, 0.05f, 1.6f, 3f, 0f);
            look(app.getCamera(), -3f, 2f, 7f, 4f, 1f, 0f);
        });
        names.add("wall");
        List<Double> errors = new ArrayList<>();
        SimpleApplication[] application = new SimpleApplication[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            application[0] = app;
            start(app);
            createHall(app);
        }, steps, frame -> errors.add(compare(names.get(errors.size()), frame, application[0].getCamera())));
        // What is above the picture is missing when the camera looks at a rough floor from close by.
        double[] limits = {0.13, 0.1, 0.08, 0.08, 0.08, 0.13, 0.2, 0.1};
        for (int i = 0; i < errors.size(); i++) {
            assertTrue(errors.get(i) < limits[i], names.get(i) + ": " + errors.get(i));
        }
    }

    /**
     * Finds noise that moves with the camera: how much the difference to the exact picture changes
     * from one frame to the next.
     */
    @Test
    void doesNotFlickerWhileTheCameraMoves() throws Exception {
        gap = 4;
        rays = 2048;
        int frames = 6;
        Quality[] qualities = {Quality.LOW, Quality.MEDIUM, Quality.HIGH};
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < qualities.length * frames; i++) {
            Quality quality = qualities[i / frames];
            float t = i % frames * 0.01f;
            steps.add(app -> {
                graph.setQuality(quality);
                look(app.getCamera(), 3f * t, 2.5f, 9f - 2f * t, 4f * t, 0.6f, 0f);
            });
        }
        // For smooth and rough tiles
        double[][] changes = new double[qualities.length][4];
        int[][] counts = new int[qualities.length][4];
        Frame[] before = new Frame[2];
        int[] next = new int[1];
        SimpleApplication[] application = new SimpleApplication[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            application[0] = app;
            start(app);
            createHall(app);
        }, steps, frame -> {
            int step = next[0]++;
            Camera camera = application[0].getCamera();
            Frame exact = trace(camera);
            for (int i = 0; step % frames > 0 && i < exact.width * exact.height; i++) {
                int x = i % exact.width;
                int y = i / exact.width;
                if (exact.get(x, y, 3) == 0f || before[1].get(x, y, 3) == 0f) {
                    continue;
                }
                Vector2f place = new Vector2f(x * gap + 0.5f, y * gap + 0.5f);
                Vector3f start = camera.getWorldCoordinates(place, 0f);
                Vector3f end = camera.getWorldCoordinates(place, 0.9f);
                float side = start.x + start.y / (start.y - end.y) * (end.x - start.x);
                int tile = Math.max(0, Math.min(3, (int) ((side + 6f) / 3f)));
                double change = 0;
                for (int c = 0; c < 3; c++) {
                    change = Math.max(change, Math.abs(Math.min(1f, frame.get(x * gap, y * gap, c))
                            - Math.min(1f, before[0].get(x * gap, y * gap, c))
                            - Math.min(1f, exact.get(x, y, c)) + Math.min(1f, before[1].get(x, y, c))));
                }
                changes[step / frames][tile] += change;
                counts[step / frames][tile]++;
            }
            before[0] = frame;
            before[1] = exact;
        });
        StringBuilder result = new StringBuilder();
        boolean good = true;
        for (int i = 0; i < qualities.length; i++) {
            result.append("mirror in motion ").append(qualities[i]).append(':');
            for (int k = 0; k < 4; k++) {
                double change = changes[i][k] / counts[i][k];
                result.append(String.format(" %.4f", change));
                good &= change < (qualities[i] == Quality.LOW ? 0.025 : 0.012);
            }
            result.append('\n');
        }
        System.out.print(result);
        assertTrue(good, result.toString());
    }

    /**
     * Compares with a picture that a camera below the floor takes without the floor, for lamps, the
     * sky, shadows of the sun and transparent objects.
     */
    @Test
    void showsEverythingInTheScene() throws Exception {
        Geometry[] floor = new Geometry[1];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        // The sky is not there in the first frames.
        for (int i = 0; i < 4; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> {
            floor[0].removeFromParent();
            Camera camera = app.getCamera();
            Vector3f location = camera.getLocation().clone();
            Vector3f direction = camera.getDirection().clone();
            location.y *= -1f;
            direction.y *= -1f;
            camera.setLocation(location);
            camera.lookAtDirection(direction, Vector3f.UNIT_Y);
        });
        steps.add(app -> { });
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app);
            graph.setQuality(Quality.HIGH);
            DirectionalLight sun = new DirectionalLight(new Vector3f(-1f, -0.8f, -0.6f).normalizeLocal(),
                    ColorRGBA.White.mult(2f));
            app.getRootNode().addLight(sun);
            graph.setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
            for (int i = 0; i < 3; i++) {
                PointLight lamp = new PointLight(new Vector3f(3f * i - 3f, 0.6f, 1f),
                        new ColorRGBA(i == 0 ? 6f : 0f, i == 1 ? 6f : 0f, i == 2 ? 6f : 0f, 1f), 5f);
                app.getRootNode().addLight(lamp);
            }
            Texture sky = app.getAssetManager().loadTexture("Textures/Sky/Bright/BrightSky.dds");
            app.getRootNode().attachChild(SkyFactory.createSky(app.getAssetManager(), sky, SkyFactory.EnvMapType.CubeMap));
            app.getRootNode().setShadowMode(ShadowMode.CastAndReceive);
            Material gray = createMaterial(app, ColorRGBA.LightGray, 0f, 0.9f);
            add(app, new Box(5f, 1.5f, 0.2f), gray, 0f, 1.5f, -3f);
            for (int i = 0; i < 4; i++) {
                add(app, new Box(0.2f, 1f, 0.2f), gray, 2.4f * i - 3.6f, 1f, -1f);
                add(app, new Sphere(32, 32, 0.4f), gray, 2.4f * i - 3f, 0.6f, 0.6f);
            }
            Material glass = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            glass.setColor("Color", new ColorRGBA(0.8f, 0.1f, 0.1f, 0.5f));
            glass.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
            Geometry pane = add(app, new Box(0.6f, 0.5f, 0.05f), glass, 0f, 0.7f, 1.5f);
            pane.setQueueBucket(Bucket.Transparent);
            pane.setShadowMode(ShadowMode.Off);
            floor[0] = add(app, new Quad(40f, 40f), createMaterial(app, ColorRGBA.White, 1f, 0f), -20f, 0f, 20f);
            floor[0].rotate(-FastMath.HALF_PI, 0f, 0f);
            floor[0].setShadowMode(ShadowMode.Off);
            floor[0].addControl(new FlatMirror());
            look(app.getCamera(), 0f, 1.8f, 8f, 0f, 0.2f, 0f);
        }, steps);
        Frame mirror = frames.get(3);
        Frame expected = frames.get(5);
        mirror.save("mirror-scene", 1f);
        expected.save("mirror-scene-expected", 1f);
        double error = 0;
        double light = 0;
        for (int y = 0; y < HEIGHT / 3; y++) {
            for (int x = 0; x < WIDTH; x++) {
                for (int c = 0; c < 3; c++) {
                    // The highlights of the sun and the lamps on the floor itself are black at the
                    // roughness of 0.
                    float value = Math.min(1f, expected.get(x, HEIGHT - 1 - y, c));
                    error += Math.abs(Math.min(1f, mirror.get(x, y, c)) - value);
                    light += value;
                }
            }
        }
        System.out.printf("mirror of the whole scene: error %.4f%n", error / light);
        assertTrue(light > 1000, "Nothing there");
        assertTrue(error < 0.05 * light, "The mirror shows something else: " + error / light);
    }

    /** Other techniques reflect in everything but the mirrors, whatever the order. */
    @Test
    void worksWithOtherReflections() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            int variant = i;
            for (int k = 0; k < 15; k++) {
                boolean first = k == 0;
                steps.add(app -> {
                    if (first) {
                        graph.setTechnique(RenderSlots.REFLECTIONS, null);
                        if (variant == 1 || variant == 2) {
                            graph.addTechnique(RenderSlots.REFLECTIONS, new ScreenSpaceReflections());
                        }
                        if (variant != 1) {
                            graph.addTechnique(RenderSlots.REFLECTIONS, new PlanarReflections());
                        }
                        if (variant == 3) {
                            graph.addTechnique(RenderSlots.REFLECTIONS, new ScreenSpaceReflections());
                        }
                    }
                });
            }
        }
        Frame[] results = new Frame[4];
        Frame[] places = new Frame[1];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app);
            createHall(app);
            addPart(app, 0f, 1.2f, 2f, 0.8f, 0.8f, 0.8f, createMaterial(app, ColorRGBA.White, 1f, 0f), new float[3], -1f);
            gap = 1;
            rays = 1;
            places[0] = trace(app.getCamera());
        }, steps, frame -> {
            results[next[0] / 15] = frame;
            next[0]++;
        });
        for (int i = 0; i < 4; i++) {
            results[i].save("mirror-combined-" + i, 1f);
        }
        double mirrorError = 0;
        double orderError = 0;
        double otherLight = 0;
        for (int i = 0; i < WIDTH * HEIGHT; i++) {
            boolean mirror = places[0].rgba[i * 4 + 3] > 0f;
            for (int c = 0; c < 3; c++) {
                int k = i * 4 + c;
                float value = results[2].rgba[k];
                orderError += Math.abs(value - results[3].rgba[k]) / (WIDTH * HEIGHT);
                if (mirror) {
                    mirrorError += Math.abs(value - results[0].rgba[k]) / (WIDTH * HEIGHT);
                } else {
                    otherLight += Math.abs(value - results[0].rgba[k]) / (WIDTH * HEIGHT);
                }
            }
        }
        System.out.printf("mirror combined: on mirrors %.5f, order %.5f, elsewhere %.5f%n",
                mirrorError, orderError, otherLight);
        assertTrue(mirrorError < 0.001, "The mirrors look different: " + mirrorError);
        assertTrue(orderError < 0.001, "The order matters: " + orderError);
        assertTrue(otherLight > 0.001, "Nothing else reflects: " + otherLight);
    }
}
