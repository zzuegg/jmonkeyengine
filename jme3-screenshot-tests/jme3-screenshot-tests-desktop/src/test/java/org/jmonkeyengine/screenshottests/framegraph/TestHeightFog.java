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
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.HeightFog;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares {@link HeightFog} with an exact integration along the ray of each pixel, on its own and
 * while the camera moves. So there are no reference images.
 */
@Tag("integration")
class TestHeightFog {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    private static final float SURFACE = 0.2f;
    private static final float AMBIENT = 0.5f;
    private static final float SUN = 3f;

    /** The integration looks at every fourth pixel in both directions, and at this many places. */
    private int gap = 4;
    private int places = 800;
    private HeightFog fog;
    private DirectionalLight sun;
    private final List<float[]> boxes = new ArrayList<>();
    private boolean shadows;

    private void start(SimpleApplication app) {
        fog = new HeightFog();
        fog.setShafts(HeightFog.Shafts.OFF);
        boxes.clear();
        shadows = false;
        FrameGraph graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.VOLUMETRICS, fog);
        app.getViewPort().setPipeline(graph);
        app.getViewPort().setBackgroundColor(new ColorRGBA(SURFACE, SURFACE, SURFACE, 1f));
        app.getCamera().setFrustumPerspective(50f, (float) WIDTH / HEIGHT, 0.1f, 500f);
        // Shines through the pillars towards the camera.
        sun = new DirectionalLight(new Vector3f(0.35f, -0.6f, 1f).normalizeLocal(), new ColorRGBA(SUN, SUN, SUN, 1f));
        app.getRootNode().addLight(sun);
        app.getRootNode().addLight(new AmbientLight(new ColorRGBA(AMBIENT, AMBIENT, AMBIENT, 1f)));
    }

    /** Adds a box without light of its own, so that the picture shows only the fog. */
    private Geometry add(SimpleApplication app, float x, float y, float z, float ex, float ey, float ez) {
        Geometry geometry = new Geometry("Box", new Box(ex, ey, ez));
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", new ColorRGBA(SURFACE, SURFACE, SURFACE, 1f));
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        geometry.setShadowMode(ShadowMode.CastAndReceive);
        app.getRootNode().attachChild(geometry);
        boxes.add(new float[]{x - ex, y - ey, z - ez, x + ex, y + ey, z + ez});
        return geometry;
    }

    private void createHall(SimpleApplication app) {
        add(app, 0f, -0.5f, 0f, 60f, 0.5f, 60f);
        for (int i = 0; i < 6; i++) {
            add(app, i * 4f - 10f, 3f, -6f, 0.6f, 3f, 0.6f);
        }
        add(app, 0f, 6.25f, -6f, 12f, 0.25f, 1f);
        look(app.getCamera(), 0f, 2.5f, 10f, 0f, 2.5f, -6f);
    }

    private static void look(Camera camera, float x, float y, float z, float tx, float ty, float tz) {
        camera.setLocation(new Vector3f(x, y, z));
        camera.lookAt(new Vector3f(tx, ty, tz), Vector3f.UNIT_Y);
    }

    // --------------------------------------------------------- exact integration

    /** Returns the distance to the closest box, or infinity. */
    private double hit(double x, double y, double z, Vector3f direction) {
        double closest = Double.POSITIVE_INFINITY;
        double[] from = {x, y, z};
        for (float[] box : boxes) {
            double enter = 0;
            double leave = Double.POSITIVE_INFINITY;
            for (int i = 0; i < 3; i++) {
                double a = (box[i] - from[i]) / direction.get(i);
                double b = (box[i + 3] - from[i]) / direction.get(i);
                enter = Math.max(enter, Math.min(a, b));
                leave = Math.min(leave, Math.max(a, b));
            }
            if (enter <= leave) {
                closest = Math.min(closest, enter);
            }
        }
        return closest;
    }

    /** Returns the brightness of the fog and what is behind it, for one pixel. */
    private float integrate(Camera camera, float x, float y) {
        Vector3f from = camera.getWorldCoordinates(new Vector2f(x, y), 0f);
        Vector3f ray = camera.getWorldCoordinates(new Vector2f(x, y), 0.5f).subtractLocal(from).normalizeLocal();
        float facing = ray.dot(camera.getDirection());
        double end;
        if (camera.isParallelProjection()) {
            float first = Math.max(camera.getFrustumNear(), -0.5f * fog.getDistance());
            from.scaleAdd(first - camera.getFrustumNear(), ray, from);
            end = Math.min(camera.getFrustumFar(), first + fog.getDistance()) - first;
        } else {
            from.set(camera.getLocation());
            end = Math.min(fog.getDistance(), camera.getFrustumFar()) / facing;
        }
        end = Math.min(end, hit(from.x, from.y, from.z, ray));
        Vector3f toSun = sun.getDirection().negate();
        double g = fog.getAnisotropy();
        double sunLight = SUN * 0.25 * (1 - g * g) / Math.pow(1 + g * g - 2 * g * toSun.dot(ray), 1.5);
        double sum = 0;
        double through = 1;
        int steps = places;
        for (int i = 0; i < steps; i++) {
            // Finer steps close to the camera
            double a = end * i * i / steps / steps;
            double b = end * (i + 1) * (i + 1) / steps / steps;
            double way = (a + b) / 2;
            double height = from.y + ray.y * way;
            double density = fog.getDensity() + fog.getHeightFogDensity()
                    * Math.exp(-Math.max(height - fog.getHeightFogGround(), 0) / fog.getHeightFogFalloff());
            double part = Math.exp(-density * (b - a));
            boolean lit = !shadows || hit(from.x + ray.x * way, height, from.z + ray.z * way, toSun)
                    == Double.POSITIVE_INFINITY;
            sum += through * (1 - part) * fog.getColor().r * (AMBIENT + (lit ? sunLight : 0));
            through *= part;
        }
        return (float) (sum + through * SURFACE);
    }

    private Frame integrate(Camera camera) {
        Frame result = new Frame(WIDTH / gap, HEIGHT / gap);
        IntStream.range(0, result.height).parallel().forEach(y -> {
            for (int x = 0; x < result.width; x++) {
                float value = integrate(camera, x * gap + 0.5f, y * gap + 0.5f);
                for (int c = 0; c < 3; c++) {
                    result.rgba[(y * result.width + x) * 4 + c] = value;
                }
            }
        });
        return result;
    }

    /**
     * Compares a frame with the exact result. The limits are relative to the brightness of each
     * pixel, for the mean and for 99% of them.
     */
    private void compare(StringBuilder problems, String name, Frame frame, Camera camera, double mean, double worst) {
        Frame exact = integrate(camera);
        List<Double> values = new ArrayList<>();
        double sum = 0;
        double brightness = 0;
        for (int y = 0; y < exact.height; y++) {
            for (int x = 0; x < exact.width; x++) {
                double value = Math.abs(frame.get(x * gap, y * gap, 0) / (double) exact.get(x, y, 0) - 1);
                values.add(value);
                sum += value;
                brightness += exact.get(x, y, 0);
            }
        }
        values.sort(null);
        sum /= values.size();
        double most = values.get((int) (values.size() * 0.99));
        String result = String.format("height fog %s: error %.5f, 99%% below %.5f%n", name, sum, most);
        System.out.print(result);
        float scale = (float) (0.35 * values.size() / brightness);
        frame.saveUnchecked("height-fog-" + name, scale);
        exact.saveUnchecked("height-fog-" + name + "-exact", scale);
        if (!(sum < mean && most < worst)) {
            problems.append(result);
        }
    }

    // ----------------------------------------------------------------- accuracy

    @Test
    void matchesExactIntegration() throws Exception {
        List<String> names = List.of("even", "above", "in-the-fog", "below", "thick", "parallel", "parallel-near");
        List<Consumer<SimpleApplication>> steps = List.of(
                app -> fog.setDensity(0.03f),
                app -> {
                    fog.setDensity(0f);
                    fog.setHeightFog(0.15f, 0f, 1.5f);
                    look(app.getCamera(), 0f, 12f, 10f, 0f, 2.5f, -6f);
                },
                app -> {
                    fog.setDensity(0.01f);
                    look(app.getCamera(), 0f, 1f, 10f, 0f, 2f, -6f);
                },
                // The ground is above a part of the view
                app -> fog.setHeightFog(0.1f, 1.7f, 0.5f),
                app -> fog.setHeightFog(5f, 0f, 0.3f),
                app -> {
                    fog.setHeightFog(0.1f, 1f, 1f);
                    look(app.getCamera(), 0f, 5f, 10f, 0f, 1f, -6f);
                    app.getCamera().setParallelProjection(true);
                    app.getCamera().setFrustum(0.1f, 50f, -8f, 8f, 4.5f, -4.5f);
                },
                app -> {
                    look(app.getCamera(), 0f, 3f, -20f, -1f, 2f, -22f);
                    app.getCamera().setFrustum(-1000f, 1000f, -8f, 8f, 4.5f, -4.5f);
                });
        StringBuilder problems = new StringBuilder();
        int[] next = new int[1];
        SimpleApplication[] application = new SimpleApplication[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            application[0] = app;
            start(app);
            createHall(app);
        }, steps, frame -> compare(problems, names.get(next[0]++), frame, application[0].getCamera(), 0.002, 0.01));
        assertTrue(problems.length() == 0, problems.toString());
    }

    private void useShadowMaps(SimpleApplication app, boolean use) {
        fog.setShafts(use ? HeightFog.Shafts.AUTO : HeightFog.Shafts.SCREEN_SPACE);
        ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.SHADOWS,
                use ? new CascadedSunShadows(sun) : null);
    }

    @Test
    void shaftsMatchExactIntegration() throws Exception {
        List<String> names = new ArrayList<>();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (boolean maps : new boolean[]{true, false}) {
            steps.add(app -> useShadowMaps(app, maps));
            names.add("");
            for (Quality quality : Quality.values()) {
                steps.add(app -> fog.setQuality(quality));
                names.add((maps ? "maps-" : "screen-") + quality);
            }
            steps.add(app -> {
                fog.setDensity(0f);
                fog.setHeightFog(0.15f, 0f, 1.5f);
            });
            names.add((maps ? "maps-" : "screen-") + "height");
            steps.add(app -> {
                fog.setDensity(0.03f);
                fog.setHeightFog(0f, 0f, 1.5f);
            });
            names.add("");
        }
        StringBuilder problems = new StringBuilder();
        int[] next = new int[1];
        SimpleApplication[] application = new SimpleApplication[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            application[0] = app;
            start(app);
            createHall(app);
            fog.setDensity(0.03f);
            shadows = true;
        }, steps, frame -> {
            String name = names.get(next[0]++);
            if (!name.isEmpty()) {
                boolean maps = name.startsWith("maps");
                compare(problems, name, frame, application[0].getCamera(), maps ? 0.03 : 0.1, maps ? 0.2 : 0.5);
            }
        });
        assertTrue(problems.length() == 0, problems.toString());
    }

    /**
     * Finds noise that moves with the camera: how much the difference to the exact picture changes
     * from one frame to the next.
     */
    @Test
    void shaftsDoNotFlickerWhileTheCameraMoves() throws Exception {
        // This needs many exact pictures.
        gap = 8;
        places = 400;
        int frames = 5;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 4 * frames; i++) {
            int run = i / frames;
            float t = i % frames * 0.02f;
            steps.add(app -> {
                if (t == 0f) {
                    useShadowMaps(app, run < 2);
                    fog.setQuality(run % 2 == 0 ? Quality.LOW : Quality.MEDIUM);
                }
                look(app.getCamera(), 3f * t, 2.5f, 10f - 2f * t, 4f * t, 2.5f, -6f);
            });
        }
        double[] changes = new double[4];
        float[][] before = new float[1][];
        int[] next = new int[1];
        SimpleApplication[] application = new SimpleApplication[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            application[0] = app;
            start(app);
            createHall(app);
            fog.setDensity(0.03f);
            shadows = true;
        }, steps, frame -> {
            int step = next[0]++;
            Frame exact = integrate(application[0].getCamera());
            float[] errors = new float[exact.width * exact.height];
            for (int i = 0; i < errors.length; i++) {
                int x = i % exact.width;
                int y = i / exact.width;
                errors[i] = frame.get(x * gap, y * gap, 0) / exact.get(x, y, 0) - 1f;
                if (step % frames > 0) {
                    changes[step / frames] += Math.abs(errors[i] - before[0][i]) / errors.length / (frames - 1);
                }
            }
            before[0] = errors;
        });
        String result = String.format("height fog in motion: maps %.5f %.5f, screen %.5f %.5f%n",
                changes[0], changes[1], changes[2], changes[3]);
        System.out.print(result);
        assertTrue(changes[0] < 0.006 && changes[1] < 0.004 && changes[2] < 0.01 && changes[3] < 0.007, result);
    }

    /** An object in the transparent bucket must look like an opaque one in the same place. */
    @Test
    void transparentObjectsHaveTheSameFog() throws Exception {
        Geometry[] object = new Geometry[1];
        List<Consumer<SimpleApplication>> steps = List.of(
                app -> { },
                app -> {
                    object[0].getMaterial().getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
                    object[0].setQueueBucket(Bucket.Transparent);
                });
        List<Frame> result = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app);
            createHall(app);
            object[0] = add(app, 0f, 2f, 2f, 3f, 1.5f, 0.5f);
            fog.setDensity(0.02f);
            fog.setHeightFog(0.2f, 0f, 1f);
        }, steps);
        double worst = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                float opaque = result.get(0).get(x, y, 0);
                worst = Math.max(worst, Math.abs(result.get(1).get(x, y, 0) / opaque - 1));
            }
        }
        result.get(1).save("height-fog-transparent", 0.5f);
        System.out.printf("height fog on a transparent object: at most %.4f%n", worst);
        assertTrue(worst < 0.03, "differs by " + worst);
    }
}
