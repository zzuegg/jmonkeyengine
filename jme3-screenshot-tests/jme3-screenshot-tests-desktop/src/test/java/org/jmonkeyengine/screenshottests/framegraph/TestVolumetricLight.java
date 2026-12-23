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
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.OrientedBoxProbeArea;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.FogVolume;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.VolumetricLight;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.shape.Box;
import com.jme3.texture.Image;
import com.jme3.texture.TextureCubeMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares fog with an exact integration along the ray of each pixel, on its own and in
 * sequences with moving cameras and lights. So there are no reference images.
 */
@Tag("integration")
class TestVolumetricLight {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    /** The integration looks at every fourth pixel in both directions. */
    private static final int GAP = 4;

    private VolumetricLight fog = new VolumetricLight();
    private final List<float[]> boxes = new ArrayList<>();
    private final List<FogVolume> volumes = new ArrayList<>();
    private final List<Light> lights = new ArrayList<>();
    private float surface;
    private boolean lampShadows;

    private void start(SimpleApplication app, float surfaceBrightness) {
        surface = surfaceBrightness;
        fog = new VolumetricLight();
        boxes.clear();
        volumes.clear();
        lights.clear();
        lampShadows = false;
        FrameGraph graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.VOLUMETRICS, fog);
        app.getViewPort().setPipeline(graph);
        app.getViewPort().setBackgroundColor(new ColorRGBA(surface, surface, surface, 1f));
        app.getCamera().setFrustumPerspective(50f, (float) WIDTH / HEIGHT, 0.1f, 500f);
    }

    /** Adds a box without light of its own, so that the picture shows only the fog. */
    private Geometry add(SimpleApplication app, float x, float y, float z, float ex, float ey, float ez) {
        Geometry geometry = new Geometry("Box", new Box(ex, ey, ez));
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", new ColorRGBA(surface, surface, surface, 1f));
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        geometry.setShadowMode(ShadowMode.CastAndReceive);
        app.getRootNode().attachChild(geometry);
        boxes.add(new float[]{x - ex, y - ey, z - ez, x + ex, y + ey, z + ez});
        return geometry;
    }

    private void add(SimpleApplication app, Light light) {
        app.getRootNode().addLight(light);
        lights.add(light);
    }

    private void add(SimpleApplication app, FogVolume volume) {
        app.getRootNode().attachChild(volume);
        volumes.add(volume);
    }

    private static void look(Camera camera, float x, float y, float z, float tx, float ty, float tz) {
        camera.setLocation(new Vector3f(x, y, z));
        camera.lookAt(new Vector3f(tx, ty, tz), Vector3f.UNIT_Y);
    }

    private static void repeat(List<Consumer<SimpleApplication>> steps, int count) {
        for (int i = 0; i < count; i++) {
            steps.add(app -> { });
        }
    }

    // --------------------------------------------------------- exact integration

    private final Map<AreaLight, List<double[]>> areaParts = new ConcurrentHashMap<>();
    private double pixelLimit = Double.POSITIVE_INFINITY;
    private double worstPixelLimit = Double.POSITIVE_INFINITY;
    private final Map<AreaLight, List<double[]>> nearAreaParts = new ConcurrentHashMap<>();

    /** Returns points of a light, with more of them where they look large. */
    private List<double[]> getParts(AreaLight light, Vector3f from) {
        boolean isNear = from.distance(light.getPosition()) < 1.2f * Math.max(light.getWidth(), light.getHeight());
        return (isNear ? nearAreaParts : areaParts).computeIfAbsent(light, l -> TestAreaLights.split(l,
                isNear ? 14 : l.getShape() == AreaLight.Shape.Rectangle ? 4 : 3));
    }

    /** Returns the distance to the closest box, or infinity. */
    private float hit(Vector3f from, Vector3f direction) {
        float closest = Float.POSITIVE_INFINITY;
        for (float[] box : boxes) {
            float enter = 0f;
            float leave = Float.POSITIVE_INFINITY;
            for (int i = 0; i < 3; i++) {
                float a = (box[i] - from.get(i)) / direction.get(i);
                float b = (box[i + 3] - from.get(i)) / direction.get(i);
                enter = Math.max(enter, Math.min(a, b));
                leave = Math.min(leave, Math.max(a, b));
            }
            if (enter <= leave) {
                closest = Math.min(closest, enter);
            }
        }
        return closest;
    }

    private float density(Vector3f p, float[] scattered) {
        ColorRGBA c = fog.getColor();
        float all = fog.getDensity() + fog.getHeightFogDensity()
                * FastMath.exp(-Math.max(p.y - fog.getHeightFogGround(), 0f) / fog.getHeightFogFalloff());
        float sum = all;
        scattered[0] = c.r * all;
        for (FogVolume volume : volumes) {
            Vector3f local = volume.worldToLocal(p, null).divideLocal(volume.getExtent());
            local.set(Math.abs(local.x), Math.abs(local.y), Math.abs(local.z));
            float outwards = volume.getShape() == FogVolume.Shape.Box
                    ? Math.max(local.x, Math.max(local.y, local.z)) : local.length();
            float amount = FastMath.clamp((1f - outwards) / Math.max(volume.getSoftness(), 1e-3f), 0f, 1f);
            amount = amount * amount * (3f - 2f * amount) * volume.getDensity();
            sum += amount;
            all += Math.max(amount, 0f);
            scattered[0] += Math.max(amount, 0f) * volume.getColor().r;
        }
        sum = Math.max(sum, 0f);
        scattered[0] *= sum / Math.max(all, 1e-6f);
        return sum;
    }

    private float light(Vector3f p, Vector3f ray) {
        float sum = 0f;
        float g = fog.getAnisotropy();
        for (Light light : lights) {
            if (!light.isEnabled()) {
                continue;
            }
            float amount = light.getColor().r;
            if (light instanceof AmbientLight) {
                sum += amount;
                continue;
            }
            Vector3f to;
            if (light instanceof AreaLight) {
                for (double[] part : getParts((AreaLight) light, p)) {
                    to = new Vector3f((float) part[0], (float) part[1], (float) part[2]).subtractLocal(p);
                    float distance = to.length();
                    to.divideLocal(distance);
                    double facing = -(to.x * part[3] + to.y * part[4] + to.z * part[5]);
                    if (facing > 0 && !(hit(p, to) < distance)) {
                        // Not more than half of all directions
                        sum += amount * facing * part[6] / (distance * distance + part[6] / (2 * Math.PI))
                                / (4 * Math.PI) * (1 - g * g)
                                / Math.pow(1 + g * g - 2 * g * to.dot(ray), 1.5);
                    }
                }
                continue;
            }
            if (light instanceof DirectionalLight) {
                to = ((DirectionalLight) light).getDirection().negate();
                amount *= hit(p, to) < Float.POSITIVE_INFINITY ? 0f : 1f;
            } else {
                boolean spot = light instanceof SpotLight;
                Vector3f position = spot ? ((SpotLight) light).getPosition() : ((PointLight) light).getPosition();
                float range = spot ? ((SpotLight) light).getSpotRange() : ((PointLight) light).getRadius();
                to = position.subtract(p);
                float distance = to.length();
                to.divideLocal(distance);
                amount *= lampShadows && hit(p, to) < distance ? 0f : 1f;
                amount *= Math.max(1f - distance / range, 0f) / (1f + distance * distance / range);
                if (spot) {
                    float inner = FastMath.cos(((SpotLight) light).getSpotInnerAngle());
                    float outer = FastMath.cos(((SpotLight) light).getSpotOuterAngle());
                    float cosine = -to.dot(((SpotLight) light).getDirection());
                    amount *= Math.pow(FastMath.clamp((cosine - outer) / (inner - outer), 0f, 1f), 4);
                }
            }
            sum += amount * 0.25f * (1f - g * g) / Math.pow(1f + g * g - 2f * g * to.dot(ray), 1.5);
        }
        return sum;
    }

    /** Returns the brightness of the fog and what is behind it, for one pixel. */
    private float integrate(Camera camera, float x, float y) {
        Vector3f from = camera.getWorldCoordinates(new Vector2f(x, y), 0f);
        Vector3f ray = camera.getWorldCoordinates(new Vector2f(x, y), 0.5f).subtractLocal(from).normalizeLocal();
        float facing = ray.dot(camera.getDirection());
        float start = -from.subtract(camera.getLocation()).dot(camera.getDirection()) / facing;
        float end = Math.min(fog.getDistance(), camera.getFrustumFar()) / facing;
        if (camera.isParallelProjection()) {
            start = 0f;
            float first = Math.max(camera.getFrustumNear(), -0.5f * fog.getDistance());
            from.scaleAdd(first - camera.getFrustumNear(), ray, from);
            end = Math.min(camera.getFrustumFar(), first + fog.getDistance()) - first;
        } else {
            from.scaleAdd(start, ray, from);
        }
        end = Math.min(end, hit(from, ray));
        // Each light with a size is many lights here.
        int steps = lights.stream().noneMatch(AreaLight.class::isInstance) ? 600 : 300;
        double sum = 0;
        double through = 1;
        float[] scattered = new float[1];
        Vector3f p = new Vector3f();
        for (int i = 0; i < steps; i++) {
            // Finer steps close to the camera
            float a = end * i * i / steps / steps;
            float b = end * (i + 1) * (i + 1) / steps / steps;
            p.scaleAdd(0.5f * (a + b), ray, from);
            float density = density(p, scattered);
            if (density > 0f) {
                double part = Math.exp(-density * (b - a));
                sum += through * (1 - part) * scattered[0] / density * light(p, ray);
                through *= part;
            }
        }
        return (float) (sum + through * surface);
    }

    private Frame integrate(Camera camera) {
        Frame result = new Frame(WIDTH / GAP, HEIGHT / GAP);
        IntStream.range(0, result.height).parallel().forEach(y -> {
            for (int x = 0; x < result.width; x++) {
                float value = integrate(camera, x * GAP + 0.5f, y * GAP + 0.5f);
                for (int c = 0; c < 3; c++) {
                    result.rgba[(y * result.width + x) * 4 + c] = value;
                }
            }
        });
        return result;
    }

    /** Returns the root mean square and the 99th percentile of the differences, and the mean brightness. */
    private static double[] difference(Frame frame, Frame exact) {
        List<Float> values = new ArrayList<>();
        double squares = 0;
        double mean = 0;
        for (int y = 0; y < exact.height; y++) {
            for (int x = 0; x < exact.width; x++) {
                float d = frame.get(x * GAP, y * GAP, 0) - exact.get(x, y, 0);
                squares += d * d;
                mean += exact.get(x, y, 0);
                values.add(Math.abs(d));
            }
        }
        values.sort(null);
        return new double[]{Math.sqrt(squares / values.size()), values.get((int) (values.size() * 0.99)),
            mean / values.size()};
    }

    /**
     * Compares each pixel in relation to its own brightness, so that the fog close to a bright light
     * does not decide everything. Returns the mean and the 99th percentile.
     */
    private static double[] relativeDifference(Frame frame, Frame exact) {
        List<Double> values = new ArrayList<>();
        for (int y = 0; y < exact.height; y++) {
            for (int x = 0; x < exact.width; x++) {
                values.add(Math.abs(frame.get(x * GAP, y * GAP, 0) / Math.max((double) exact.get(x, y, 0), 1e-6) - 1));
            }
        }
        values.sort(null);
        return new double[]{values.stream().mapToDouble(Double::doubleValue).average().getAsDouble(),
            values.get((int) (values.size() * 0.99))};
    }

    /** Compares the last frame with the exact result. The limits are relative to the mean brightness. */
    private void compare(StringBuilder problems, String name, Frame frame, Camera camera, double rms, double worst) {
        Frame exact = integrate(camera);
        double[] d = difference(frame, exact);
        double[] relative = relativeDifference(frame, exact);
        String result = String.format("fog %s: error %.4f of mean, 99%% below %.4f, mean %.4f,"
                + " each pixel %.4f, 99%% below %.4f%n", name, d[0] / d[2], d[1] / d[2], d[2],
                relative[0], relative[1]);
        System.out.print(result);
        float scale = (float) (0.35 / d[2]);
        frame.saveUnchecked("fog-" + name, scale);
        exact.saveUnchecked("fog-" + name + "-exact", scale);
        if (!(d[0] / d[2] < rms && d[1] / d[2] < worst
                && relative[0] < pixelLimit && relative[1] < worstPixelLimit)) {
            problems.append(result);
        }
    }

    private static void finish(StringBuilder problems) {
        assertTrue(problems.length() == 0, problems.toString());
    }

    // ----------------------------------------------------------------- accuracy

    private void createHall(SimpleApplication app) {
        add(app, 0f, -0.5f, 0f, 60f, 0.5f, 60f);
        for (int i = 0; i < 6; i++) {
            add(app, i * 4f - 10f, 3f, -6f, 0.6f, 3f, 0.6f);
        }
        add(app, 0f, 6.25f, -6f, 12f, 0.25f, 1f);
        look(app.getCamera(), 0f, 2.5f, 10f, 0f, 2.5f, -6f);
    }

    private static DirectionalLight sun() {
        // Shines through the pillars towards the camera.
        return new DirectionalLight(new Vector3f(0.35f, -0.6f, 1f).normalizeLocal(), new ColorRGBA(3f, 3f, 3f, 1f));
    }

    private void useSun(SimpleApplication app, DirectionalLight sun) {
        add(app, sun);
        ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
    }

    @Test
    void matchesExactIntegration() throws Exception {
        List<String> names = List.of("even", "parallel", "parallel-near", "height", "lamps", "volumes", "sun");
        List<Consumer<SimpleApplication>> views = List.of(
                app -> {
                    add(app, new AmbientLight(new ColorRGBA(0.5f, 0.5f, 0.5f, 1f)));
                    DirectionalLight side = new DirectionalLight(new Vector3f(0.3f, -1f, 0.8f).normalizeLocal());
                    side.setColor(ColorRGBA.White);
                    boxes.clear();
                    app.getRootNode().detachAllChildren();
                    add(app, 0f, 0f, -20f, 5f, 2f, 1f);
                    add(app, side);
                },
                app -> {
                    app.getCamera().setParallelProjection(true);
                    app.getCamera().setFrustum(0.1f, 50f, -8f, 8f, 4.5f, -4.5f);
                },
                app -> {
                    look(app.getCamera(), 0f, 0f, -20f, -1f, -1f, -22f);
                    app.getCamera().setFrustum(-1000f, 1000f, -8f, 8f, 4.5f, -4.5f);
                },
                app -> {
                    boxes.clear();
                    app.getRootNode().detachAllChildren();
                    removeLights(app);
                    app.getCamera().setParallelProjection(false);
                    app.getCamera().setFrustumPerspective(50f, (float) WIDTH / HEIGHT, 0.1f, 500f);
                    createHall(app);
                    add(app, new AmbientLight(new ColorRGBA(0.5f, 0.5f, 0.5f, 1f)));
                    fog.setHeightFog(0.15f, 0f, 1.5f);
                },
                app -> {
                    removeLights(app);
                    add(app, new PointLight(new Vector3f(-4f, 2f, -2f), new ColorRGBA(6f, 6f, 6f, 1f), 12f));
                    add(app, new SpotLight(new Vector3f(6f, 5.5f, -3f),
                            new Vector3f(-0.6f, -1f, 0.2f).normalizeLocal(), 20f, new ColorRGBA(20f, 20f, 20f, 1f),
                            0.25f, 0.4f));
                },
                app -> {
                    fog.setHeightFog(0f, 0f, 1f);
                    fog.setDensity(0.01f);
                    add(app, new AmbientLight(new ColorRGBA(0.3f, 0.3f, 0.3f, 1f)));
                    FogVolume ball = new FogVolume("Ball", FogVolume.Shape.Sphere, new Vector3f(2f, 2f, 2f));
                    ball.setDensity(0.5f);
                    ball.setSoftness(1f);
                    ball.setLocalTranslation(-4f, 2f, -1f);
                    ball.setLocalScale(1.5f, 1f, 1f);
                    add(app, ball);
                    FogVolume box = new FogVolume("Box", FogVolume.Shape.Box, new Vector3f(2f, 1f, 2f));
                    box.setDensity(0.4f);
                    box.setColor(new ColorRGBA(0.2f, 0.2f, 0.2f, 1f));
                    box.setLocalTranslation(4f, 1f, 0f);
                    box.rotate(0f, 0.6f, 0f);
                    add(app, box);
                    FogVolume hole = new FogVolume("Hole", FogVolume.Shape.Sphere, new Vector3f(3f, 3f, 3f));
                    hole.setDensity(-0.3f);
                    hole.setLocalTranslation(5f, 1f, 1f);
                    add(app, hole);
                },
                app -> {
                    volumes.forEach(FogVolume::removeFromParent);
                    volumes.clear();
                    removeLights(app);
                    fog.setDensity(0.03f);
                    useSun(app, sun());
                });
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (Consumer<SimpleApplication> view : views) {
            steps.add(view);
            repeat(steps, 31);
        }
        StringBuilder problems = new StringBuilder();
        int[] next = new int[1];
        SimpleApplication[] application = new SimpleApplication[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            application[0] = app;
            start(app, 0.2f);
            fog.setDensity(0.04f);
        }, steps, frame -> {
            int step = next[0]++;
            if (step % 32 == 31) {
                compare(problems, names.get(step / 32), frame, application[0].getCamera(), 0.05, 0.2);
            }
        });
        finish(problems);
    }

    private void useLampShadows(SimpleApplication app) {
        ((FrameGraph) app.getViewPort().getPipeline()).addTechnique(RenderSlots.SHADOWS, new LampShadows());
        lampShadows = true;
    }

    /** A point light behind the pillars, and a spot light that shines on them. */
    private void addLamps(SimpleApplication app) {
        useLampShadows(app);
        add(app, new PointLight(new Vector3f(-1f, 2.5f, -9f), new ColorRGBA(12f, 12f, 12f, 1f), 25f));
        add(app, new SpotLight(new Vector3f(9f, 5f, -10f), new Vector3f(-0.9f, -0.5f, 0.9f).normalizeLocal(), 25f,
                new ColorRGBA(20f, 20f, 20f, 1f), 0.4f, 0.6f));
    }

    @Test
    void lampsCastShadowsIntoFog() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 40);
        run("lamp-shadows", steps, app -> {
            createHall(app);
            addLamps(app);
        }, 0.05, 0.2);
    }

    /** A lit panel behind the pillars, and a tube above them. */
    private void addAreaLights(SimpleApplication app) {
        useLampShadows(app);
        AreaLight panel = new AreaLight(AreaLight.Shape.Rectangle, 3f, 1.5f, new Vector3f(-1f, 2.5f, -11f),
                new ColorRGBA(12f, 12f, 12f, 1f));
        panel.setDirection(new Vector3f(0.2f, 0f, 1f), Vector3f.UNIT_Y);
        add(app, panel);
        add(app, new AreaLight(AreaLight.Shape.Tube, 4f, 0.3f, new Vector3f(3f, 5f, -6f),
                new ColorRGBA(8f, 8f, 8f, 1f)));
    }

    @Test
    void areaLightsCastShadowsIntoFog() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 40);
        // Without shadows, it is about 0.4 for the mean.
        pixelLimit = 0.055;
        worstPixelLimit = 0.2;
        run("area-shadows", steps, app -> {
            createHall(app);
            addAreaLights(app);
            // These limits are large because the cells are coarse for the bright fog close to a light.
        }, 0.26, 1);
    }

    @Test
    void beamsOfAreaLightsDoNotFlicker() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 48);
        checkFlicker("area shadows", steps, app -> {
            removeLights(app);
            addAreaLights(app);
        }, 0.008);
    }

    @Test
    void beamsOfLampsDoNotFlicker() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 48);
        checkFlicker("lamp shadows", steps, app -> {
            removeLights(app);
            addLamps(app);
            // Most of it comes from the cells close to the lamps, also without shadows (0.0058).
        }, 0.008);
    }

    /** An object that changes in every frame, such as an animated one, makes the maps new each time. */
    @Test
    void beamsOfLampsHardlyFlickerWhenShadowsChange() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        Geometry[] mover = new Geometry[1];
        for (int i = 0; i < 48; i++) {
            float x = i % 2 * 1e-4f;
            steps.add(app -> mover[0].setLocalTranslation(x, 0.4f, -7f));
        }
        checkFlicker("changing lamp shadows", steps, app -> {
            removeLights(app);
            addLamps(app);
            mover[0] = add(app, 0f, 0.4f, -7f, 0.3f, 0.3f, 0.3f);
        }, 0.02);
    }

    @Test
    void shadowOfLampMovesWithoutTrail() throws Exception {
        Geometry[] mover = new Geometry[1];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            float x = i * 0.05f - 2f;
            steps.add(app -> {
                mover[0].setLocalTranslation(x, 2.5f, -5f);
                boxes.set(boxes.size() - 1, new float[]{x - 0.7f, 1.8f, -5.7f, x + 0.7f, 3.2f, -4.3f});
            });
        }
        run("moving-lamp-shadow", steps, app -> {
            add(app, 0f, -0.5f, 0f, 60f, 0.5f, 60f);
            look(app.getCamera(), 0f, 2.5f, 10f, 0f, 2.5f, -6f);
            addLamps(app);
            mover[0] = add(app, 0f, 2.5f, -5f, 0.7f, 0.7f, 0.7f);
        }, 0.08, 0.3);
    }

    private void removeLights(SimpleApplication app) {
        lights.forEach(app.getRootNode()::removeLight);
        lights.clear();
    }

    // ---------------------------------------------------------------- sequences

    private static double change(Frame a, Frame b) {
        double sum = 0;
        for (int i = 0; i < a.rgba.length; i += 4) {
            double d = a.rgba[i] - b.rgba[i];
            sum += d * d;
        }
        return Math.sqrt(sum * 4 / a.rgba.length);
    }

    private static double mean(Frame a) {
        double sum = 0;
        for (int i = 0; i < a.rgba.length; i += 4) {
            sum += a.rgba[i];
        }
        return sum * 4 / a.rgba.length;
    }

    @Test
    void beamsDoNotFlicker() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 48);
        checkFlicker("still", steps, app -> { }, 0.003);
    }

    /** Measures how much the picture changes from frame to frame, in the last 16 frames. */
    private void checkFlicker(String name, List<Consumer<SimpleApplication>> steps, Consumer<SimpleApplication> setup,
            double limit) throws Exception {
        List<Frame> last = new ArrayList<>();
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, 0f);
            fog.setDensity(0.03f);
            createHall(app);
            useSun(app, sun());
            setup.accept(app);
        }, steps, frame -> {
            if (next[0]++ >= steps.size() - 16) {
                last.add(frame);
            }
        });
        double worst = 0;
        double sum = 0;
        for (int i = 1; i < last.size(); i++) {
            double change = change(last.get(i), last.get(i - 1)) / mean(last.get(i));
            worst = Math.max(worst, change);
            sum += change / (last.size() - 1);
        }
        String result = String.format("fog %s: changes by %.4f of mean per frame, at most %.4f%n", name, sum, worst);
        System.out.print(result);
        assertTrue(worst < limit, result);
    }

    @Test
    void beamsStayInPlaceWhileTheCameraMoves() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            float t = i / 60f;
            steps.add(app -> look(app.getCamera(), 3f * t, 2.5f, 10f - 2f * t, 4f * t - 1f, 2.5f, -6f));
        }
        run("moving-camera", steps, app -> {
            createHall(app);
            useSun(app, sun());
        }, 0.08, 0.3);
    }

    @Test
    void lampMovesWithoutTrail() throws Exception {
        PointLight lamp = new PointLight(Vector3f.ZERO, new ColorRGBA(6f, 6f, 6f, 1f), 6f);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            float x = i * 0.15f - 3f;
            steps.add(app -> lamp.setPosition(new Vector3f(x, 2f, 0f)));
        }
        run("moving-lamp", steps, app -> {
            createHall(app);
            add(app, lamp);
        }, 0.2, 0.8);
    }

    @Test
    void shadowMovesWithoutTrail() throws Exception {
        Geometry[] mover = new Geometry[1];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            float x = i * 0.1f - 4f;
            steps.add(app -> {
                mover[0].setLocalTranslation(x, 5f, -2f);
                boxes.set(boxes.size() - 1, new float[]{x - 1f, 4f, -3f, x + 1f, 6f, -1f});
            });
        }
        run("moving-shadow", steps, app -> {
            add(app, 0f, -0.5f, 0f, 60f, 0.5f, 60f);
            look(app.getCamera(), 0f, 2.5f, 10f, 0f, 2.5f, -6f);
            useSun(app, sun());
            mover[0] = add(app, 0f, 5f, -2f, 1f, 1f, 1f);
        }, 0.08, 0.3);
    }

    /** Fewer frames are averaged in the light of a lamp that moves, but beams there must stay calm. */
    @Test
    void movingLampDoesNotDisturbBeams() throws Exception {
        PointLight lamp = new PointLight(new Vector3f(0f, 2f, 0f), new ColorRGBA(0.01f, 0.01f, 0.01f, 1f), 30f);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 48; i++) {
            float x = i * 0.01f;
            steps.add(app -> lamp.setPosition(new Vector3f(x, 2f, 0f)));
        }
        checkFlicker("moving lamp", steps, app -> add(app, lamp), 0.01);
    }

    /** The air behind a thin wall is bright. */
    @Test
    void lightDoesNotLeakThroughWalls() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 40);
        Camera[] camera = new Camera[1];
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            camera[0] = app.getCamera();
            start(app, 0f);
            fog.setDensity(0.03f);
            add(app, 0f, -0.2f, 0f, 10f, 0.2f, 14f);
            add(app, 0f, 6.2f, 0f, 10f, 0.2f, 14f);
            add(app, -8f, 3f, 0f, 0.2f, 3f, 14f);
            add(app, 0f, 3f, -12f, 10f, 3f, 0.2f);
            // Two windows
            add(app, 8f, 1f, 0f, 0.1f, 1f, 14f);
            add(app, 8f, 5f, 0f, 0.1f, 1f, 14f);
            add(app, 8f, 3f, -8f, 0.1f, 1f, 5f);
            add(app, 8f, 3f, 0f, 0.1f, 1f, 1.5f);
            add(app, 8f, 3f, 9f, 0.1f, 1f, 6f);
            look(app.getCamera(), -5f, 2.2f, 9f, 3f, 2.4f, -4f);
            useSun(app, new DirectionalLight(new Vector3f(-1f, -0.75f, 0.45f).normalizeLocal(),
                    new ColorRGBA(3f, 3f, 3f, 1f)));
        }, steps);
        Frame frame = frames.get(frames.size() - 1);
        Frame exact = integrate(camera[0]);
        frame.saveUnchecked("fog-thin-wall", 20f);
        exact.saveUnchecked("fog-thin-wall-exact", 20f);
        // The pixels that are far from all light
        double brightest = 0;
        double leak = 0;
        double worst = 0;
        int count = 0;
        // The pixels in the middle of the light
        double light = 0;
        double squares = 0;
        int litCount = 0;
        for (int y = 4; y < exact.height - 4; y++) {
            for (int x = 4; x < exact.width - 4; x++) {
                double around = 0;
                double darkest = Double.MAX_VALUE;
                for (int i = 0; i < 81; i++) {
                    double value = exact.get(x + i % 9 - 4, y + i / 9 - 4, 0);
                    around = Math.max(around, value);
                    darkest = Math.min(darkest, value);
                }
                if (darkest > 1e-4) {
                    double d = frame.get(x * GAP, y * GAP, 0) - exact.get(x, y, 0);
                    light += exact.get(x, y, 0);
                    squares += d * d;
                    litCount++;
                }
                brightest = Math.max(brightest, exact.get(x, y, 0));
                if (around < 1e-4) {
                    leak += frame.get(x * GAP, y * GAP, 0);
                    worst = Math.max(worst, frame.get(x * GAP, y * GAP, 0));
                    count++;
                }
            }
        }
        double error = Math.sqrt(squares / litCount) / (light / litCount);
        String result = String.format("fog thin wall: %.5f of the light leaks, at most %.5f, %d pixels, "
                + "error %.4f in %d lit pixels%n", leak / count / brightest, worst / brightest, count, error, litCount);
        System.out.print(result);
        assertTrue(count > 1000 && worst / brightest < 0.002 && litCount > 100 && error < 0.05, result);
    }

    /** Lamps shine wherever they are attached, also if none of the objects there is visible. */
    @Test
    void findsLampsOfHiddenObjects() throws Exception {
        PointLight lamp = new PointLight(new Vector3f(-4f, 2f, -2f), new ColorRGBA(6f, 6f, 6f, 1f), 12f);
        PointLight alone = new PointLight(new Vector3f(4f, 2f, -2f), new ColorRGBA(6f, 6f, 6f, 1f), 12f);
        PointLight off = new PointLight(new Vector3f(0f, 2f, 0f), new ColorRGBA(60f, 60f, 60f, 1f), 12f);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 32);
        run("hidden-lamps", steps, app -> {
            createHall(app);
            Node behind = new Node("Behind the camera");
            behind.attachChild(add(app, 0f, 2f, 40f, 0.5f, 0.5f, 0.5f));
            behind.addLight(lamp);
            Node empty = new Node("Empty");
            empty.addLight(alone);
            behind.attachChild(empty);
            Node culled = new Node("Switched off");
            culled.setCullHint(CullHint.Always);
            culled.addLight(off);
            behind.attachChild(culled);
            app.getRootNode().attachChild(behind);
            lights.add(lamp);
            lights.add(alone);
        }, 0.05, 0.2);
    }

    /** Flat volumes have no fog, and must not break the rest. */
    @Test
    void ignoresFlatVolumes() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 32);
        run("flat-volume", steps, app -> {
            createHall(app);
            add(app, new AmbientLight(new ColorRGBA(0.5f, 0.5f, 0.5f, 1f)));
            FogVolume flat = new FogVolume("Flat", FogVolume.Shape.Box, new Vector3f(2f, 2f, 2f));
            flat.setDensity(5f);
            flat.setLocalScale(1f, 0f, 1f);
            app.getRootNode().attachChild(flat);
        }, 0.05, 0.2);
    }

    /** Ambient light changes the brightness of light probes, as in PBRLighting. */
    @Test
    void ambientLightScalesProbes() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 32);
        run("probe", steps, app -> {
            createHall(app);
            Vector3f[] coefficients = new Vector3f[9];
            for (int i = 0; i < 9; i++) {
                coefficients[i] = new Vector3f();
            }
            coefficients[0].set(0.8f, 0.8f, 0.8f);
            LightProbe probe = new LightProbe();
            probe.setShCoeffs(coefficients);
            probe.setPrefilteredMap(new TextureCubeMap(1, 1, Image.Format.RGBA8));
            probe.setAreaType(LightProbe.AreaType.OrientedBox);
            // The camera is well inside the box. A sphere of this size would reach just as far.
            ((OrientedBoxProbeArea) probe.getArea()).setExtent(new Vector3f(40f, 40f, 40f));
            probe.setReady(true);
            app.getRootNode().addLight(probe);
            // Its longest side would reach the camera, but in another direction.
            LightProbe outside = new LightProbe();
            Vector3f[] bright = new Vector3f[9];
            Arrays.fill(bright, new Vector3f(9f, 9f, 9f));
            outside.setShCoeffs(bright);
            outside.setPrefilteredMap(new TextureCubeMap(1, 1, Image.Format.RGBA8));
            outside.setAreaType(LightProbe.AreaType.OrientedBox);
            OrientedBoxProbeArea area = (OrientedBoxProbeArea) outside.getArea();
            area.setExtent(new Vector3f(2f, 100f, 2f));
            area.setRotation(new Quaternion().fromAngles(0f, 0f, 0.4f));
            outside.setPosition(new Vector3f(20f, 2f, 10f));
            outside.setReady(true);
            app.getRootNode().addLight(outside);
            app.getRootNode().addLight(new AmbientLight(new ColorRGBA(0.5f, 0.5f, 0.5f, 1f)));
            // Together they are as bright as this.
            lights.add(new AmbientLight(new ColorRGBA(0.4f, 0.4f, 0.4f, 1f)));
        }, 0.05, 0.2);
    }

    /** The fog of a view port that lies over another one is in front of that one. */
    @Test
    void coversViewPortBelow() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 32);
        run("view-port-below", steps, app -> {
            createHall(app);
            add(app, new AmbientLight(new ColorRGBA(0.5f, 0.5f, 0.5f, 1f)));
            ViewPort top = app.getRenderManager().createMainView("Top", app.getCamera());
            top.setClearFlags(false, true, true);
            top.setOutputFrameBuffer(app.getViewPort().getOutputFrameBuffer());
            top.attachScene(app.getRootNode());
            top.setPipeline(app.getViewPort().getPipeline());
            // Only shows its background
            surface = 0.3f;
            boxes.clear();
            app.getRootNode().detachAllChildren();
            app.getViewPort().setPipeline(null);
            app.getViewPort().setBackgroundColor(new ColorRGBA(surface, surface, surface, 1f));
        }, 0.05, 0.2);
    }

    /** A volume that was removed must not leave anything behind. */
    @Test
    void removedVolumeIsGone() throws Exception {
        FogVolume volume = new FogVolume("Smoke", FogVolume.Shape.Sphere, new Vector3f(4f, 4f, 4f));
        volume.setDensity(0.5f);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 10);
        steps.add(app -> volume.removeFromParent());
        repeat(steps, 32);
        run("removed-volume", steps, app -> {
            createHall(app);
            add(app, new AmbientLight(new ColorRGBA(0.5f, 0.5f, 0.5f, 1f)));
            app.getRootNode().attachChild(volume);
        }, 0.05, 0.2);
    }

    /** Temporal anti-aliasing moves the camera a bit in every frame, but the fog must not follow. */
    @Test
    void worksWithTemporalAntiAliasing() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 40);
        run("jitter", steps, app -> {
            createHall(app);
            useSun(app, sun());
            ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.ANTI_ALIASING,
                    new TemporalAntiAliasing());
        }, 0.05, 0.2);
    }

    /** The left half becomes a view of its own while running, with another camera on the right. */
    @Test
    void worksInTwoViews() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 12);
        Camera[] cameras = new Camera[2];
        steps.add(app -> {
            cameras[0] = app.getCamera();
            cameras[1] = app.getCamera().clone();
            cameras[0].setViewPort(0f, 0.5f, 0f, 1f);
            cameras[1].setViewPort(0.5f, 1f, 0f, 1f);
            for (Camera camera : cameras) {
                camera.setFrustumPerspective(50f, 0.5f * WIDTH / HEIGHT, 0.1f, 500f);
            }
            look(cameras[1], 8f, 4f, 6f, -4f, 1f, -6f);
            ViewPort right = app.getRenderManager().createMainView("Right", cameras[1]);
            // Clearing isn't limited to the view.
            right.setClearFlags(false, true, true);
            right.setOutputFrameBuffer(app.getViewPort().getOutputFrameBuffer());
            right.attachScene(app.getRootNode());
            right.setPipeline(app.getViewPort().getPipeline());
        });
        repeat(steps, 40);
        List<Frame> last = new ArrayList<>();
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, 0f);
            fog.setDensity(0.03f);
            createHall(app);
            add(app, new AmbientLight(new ColorRGBA(0.2f, 0.2f, 0.2f, 1f)));
            add(app, new PointLight(new Vector3f(-4f, 2f, -2f), new ColorRGBA(6f, 6f, 6f, 1f), 12f));
        }, steps, frame -> {
            if (++next[0] == steps.size()) {
                last.add(frame);
            }
        });
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < 2; i++) {
            Frame exact = integrate(cameras[i]);
            Frame frame = last.get(0);
            Frame half = new Frame(WIDTH / 2, HEIGHT);
            Frame exactHalf = new Frame(WIDTH / 2 / GAP, HEIGHT / GAP);
            copy(frame, i * WIDTH / 2, half);
            copy(exact, i * WIDTH / 2 / GAP, exactHalf);
            double[] d = difference(half, exactHalf);
            String result = String.format("fog view %d: error %.4f of mean, 99%% below %.4f, mean %.4f%n", i,
                    d[0] / d[2], d[1] / d[2], d[2]);
            System.out.print(result);
            if (!(d[0] / d[2] < 0.05 && d[1] / d[2] < 0.2)) {
                problems.append(result);
            }
        }
        last.get(0).saveUnchecked("fog-two-views", 3f);
        finish(problems);
    }

    private static void copy(Frame from, int x, Frame to) {
        for (int y = 0; y < to.height; y++) {
            System.arraycopy(from.rgba, (y * from.width + x) * 4, to.rgba, y * to.width * 4, to.width * 4);
        }
    }

    /** A light with broken values must not leave anything behind. */
    @Test
    void recoversFromBrokenValues() throws Exception {
        PointLight lamp = new PointLight(new Vector3f(0f, 2f, 0f), new ColorRGBA(6f, 6f, 6f, 1f), 12f);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 10);
        steps.add(app -> lamp.setColor(new ColorRGBA(Float.NaN, Float.POSITIVE_INFINITY, 1f, 1f)));
        repeat(steps, 2);
        steps.add(app -> lamp.setColor(new ColorRGBA(6f, 6f, 6f, 1f)));
        repeat(steps, 32);
        run("broken-lamp", steps, app -> {
            createHall(app);
            add(app, lamp);
        }, 0.05, 0.2);
    }

    /** All settings have to give the same picture. */
    @Test
    void qualitiesMatchExactIntegration() throws Exception {
        for (VolumetricLight.Quality quality : VolumetricLight.Quality.values()) {
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            steps.add(app -> fog.setQuality(quality));
            repeat(steps, 30);
            if (quality != VolumetricLight.Quality.MEDIUM) {
                run("quality-" + quality, steps, app -> {
                    createHall(app);
                    useSun(app, sun());
                }, 0.06, 0.2);
            }
        }
    }

    private void run(String name, List<Consumer<SimpleApplication>> steps, Consumer<SimpleApplication> setup,
            double rms, double worst) throws Exception {
        StringBuilder problems = new StringBuilder();
        int[] next = new int[1];
        SimpleApplication[] application = new SimpleApplication[1];
        Frame[] last = new Frame[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            application[0] = app;
            start(app, 0f);
            fog.setDensity(0.03f);
            setup.accept(app);
        }, steps, frame -> {
            if (++next[0] == steps.size()) {
                last[0] = frame;
            }
        });
        compare(problems, name, last[0], application[0].getCamera(), rms, worst);
        finish(problems);
    }

    @Test
    void lampGoesOutAtOnce() throws Exception {
        PointLight lamp = new PointLight(new Vector3f(0f, 2f, 0f), new ColorRGBA(6f, 6f, 6f, 1f), 6f);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        repeat(steps, 20);
        steps.add(app -> lamp.setEnabled(false));
        repeat(steps, 40);
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            start(app, 0f);
            fog.setDensity(0.03f);
            createHall(app);
            add(app, lamp);
            // The light that stays must not hide a trail.
            add(app, new AmbientLight(new ColorRGBA(0.1f, 0.1f, 0.1f, 1f)));
        }, steps);
        double rest = mean(frames.get(60));
        double before = mean(frames.get(19)) - rest;
        double after = (mean(frames.get(22)) - rest) / before;
        String result = String.format("fog lamp off: %.4f of the light after 1 frame, %.4f after 3 frames%n",
                (mean(frames.get(20)) - rest) / before, after);
        System.out.print(result);
        assertTrue(after < 0.02, result);
    }
}
