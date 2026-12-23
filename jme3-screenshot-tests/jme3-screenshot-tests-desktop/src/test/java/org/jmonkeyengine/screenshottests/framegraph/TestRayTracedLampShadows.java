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
import com.jme3.light.AreaLight;
import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.RayTracedLampShadows;
import com.jme3.post.technique.RayTracedShadows;
import com.jme3.post.technique.SubsurfaceScattering;
import com.jme3.renderer.Caps;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.system.AppSettings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Compares {@link RayTracedLampShadows} with the sum of pictures that show one lamp each, in
 * still pictures and while lamps, objects or the camera move.
 */
@Tag("integration")
class TestRayTracedLampShadows {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    private static final int SETTLED = 40;

    private final List<Light> lamps = new ArrayList<>();
    private final RayTracedLampShadows shadows = new RayTracedLampShadows();
    private FrameGraph graph;
    private Geometry ball;
    /** The wall in the middle of the rooms. */
    private Geometry door;
    private boolean supported;
    private boolean rooms;
    private boolean skin;
    private final List<Vector3f> places = new ArrayList<>();
    private final List<Consumer<SimpleApplication>> steps = new ArrayList<>();
    private final Map<Integer, String> names = new HashMap<>();
    private final Map<String, Frame> pictures = new HashMap<>();

    @BeforeEach
    void requireVulkan() {
        Assumptions.assumeTrue(AppSettings.LWJGL_VULKAN.equals(System.getProperty("jme.screenshot.renderer")));
    }

    private Geometry add(SimpleApplication app, Mesh mesh, ColorRGBA color, float metallic, float roughness, float x,
            float y, float z) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", metallic);
        material.setFloat("Roughness", roughness);
        if (skin && metallic == 0f) {
            material.setFloat("Subsurface", 1f);
            material.setFloat("SubsurfaceTranslucency", 0.5f);
        }
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        app.getRootNode().attachChild(geometry);
        return geometry;
    }

    /** A hall with pillars and lamps of many colors. */
    private void setUp(SimpleApplication app) {
        look(app, 0f);
        ColorRGBA gray = new ColorRGBA(0.6f, 0.6f, 0.6f, 1f);
        add(app, new Box(12f, 0.1f, 12f), gray, 0f, 0.4f, 0f, -0.1f, 0f);
        add(app, new Box(12f, 4f, 0.1f), gray, 0f, 0.9f, 0f, 4f, -7f);
        add(app, new Box(0.1f, 4f, 12f), gray, 0f, 0.9f, -8f, 4f, 0f);
        for (int i = 0; i < 10; i++) {
            add(app, new Box(0.2f, 1.5f, 0.2f), ColorRGBA.White, 0f, 0.7f, (i % 5) * 2.8f - 5.6f, 1.5f,
                    i / 5 * 4f - 4f);
        }
        ball = add(app, new Sphere(32, 32, 0.6f), ColorRGBA.Orange, 0f, 0.3f, 0f, 0.6f, 2f);
        add(app, new Sphere(32, 32, 0.6f), new ColorRGBA(0.9f, 0.8f, 0.6f, 1f), 1f, 0.35f, 3f, 0.6f, 2.5f);
        if (rooms) {
            // Most lamps are behind these walls.
            add(app, new Box(0.1f, 2f, 5f), gray, 0f, 0.7f, -2.6f, 2f, -2.5f);
            add(app, new Box(0.1f, 2f, 5f), gray, 0f, 0.7f, 2.2f, 2f, -2.5f);
            door = add(app, new Box(3f, 1.4f, 0.1f), gray, 0f, 0.7f, 0f, 1.4f, -1.2f);
            add(app, new Box(3f, 1.4f, 0.1f), gray, 0f, 0.7f, 5f, 1.4f, 0.8f);
            add(app, new Box(3f, 1.4f, 0.1f), gray, 0f, 0.7f, -5f, 1.4f, 0.8f);
        }
        for (Light lamp : lamps) {
            app.getRootNode().addLight(lamp);
        }
        setUpGraph(app);
    }

    private void setUpGraph(SimpleApplication app) {
        supported = app.getRenderer().getCaps().contains(Caps.RayQuery);
        app.getRootNode().setShadowMode(ShadowMode.CastAndReceive);
        graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        if (skin) {
            graph.setTechnique(RenderSlots.SUBSURFACE_SCATTERING, new SubsurfaceScattering());
        }
        app.getViewPort().setPipeline(graph);
    }

    private static void look(SimpleApplication app, float x) {
        app.getCamera().setLocation(new Vector3f(x, 4.5f, 9.5f));
        app.getCamera().lookAt(new Vector3f(x * 0.5f, 0.8f, 0f), Vector3f.UNIT_Y);
    }

    private void addLamps(int count, float brightness) {
        Random random = new Random(3);
        for (int i = 0; i < count; i++) {
            float hue = i * 0.618f % 1f;
            ColorRGBA color = new ColorRGBA(
                    0.4f + 0.6f * FastMath.sqr(FastMath.cos(FastMath.PI * hue)),
                    0.4f + 0.6f * FastMath.sqr(FastMath.cos(FastMath.PI * (hue - 0.333f))),
                    0.4f + 0.6f * FastMath.sqr(FastMath.cos(FastMath.PI * (hue - 0.667f))), 1f).mult(brightness);
            Vector3f position = new Vector3f(random.nextFloat() * 14f - 7f, 1f + random.nextFloat() * (rooms ? 1.5f : 3f),
                    random.nextFloat() * 11f - 6f);
            places.add(position);
            lamps.add(i % 4 == 3
                    ? new SpotLight(position, new Vector3f(0.2f, -1f, 0.1f).normalizeLocal(), 12f, color.mult(3f), 0.6f, 0.9f)
                    : new PointLight(position, color, 10f));
        }
    }

    /**
     * Adds steps for a while without changes.
     *
     * @param first runs before the first of them
     */
    private void settle(int count, Consumer<SimpleApplication> first) {
        steps.add(first);
        for (int i = 1; i < count; i++) {
            steps.add(app -> { });
        }
    }

    /** Keeps the picture of the last step. */
    private void keep(String name) {
        names.put(steps.size() - 1, name);
    }

    /**
     * Adds a picture for each lamp alone. {@link #run} adds them up.
     */
    private void addReference(String name) {
        for (Light lamp : lamps) {
            settle(SETTLED, app -> {
                for (Light other : lamps) {
                    other.setEnabled(other == lamp);
                }
                RayTracedShadows single = new RayTracedShadows(lamp);
                single.setLampRadius(shadows.getLampRadius());
                graph.setTechnique(RenderSlots.SHADOWS, single);
            });
            keep(name);
        }
        steps.add(app -> {
            for (Light other : lamps) {
                other.setEnabled(true);
            }
            graph.setTechnique(RenderSlots.SHADOWS, shadows);
        });
    }

    /** Renders all steps. Pictures with the same name are added up. */
    private void run() throws Exception {
        run(this::setUp);
    }

    private void run(Consumer<SimpleApplication> setUp) throws Exception {
        int[] next = {0};
        HdrRenderer.render(WIDTH, HEIGHT, setUp, steps, frame -> {
            String name = names.get(next[0]++);
            if (name != null) {
                Frame sum = pictures.putIfAbsent(name, frame);
                for (int i = 0; sum != null && i < sum.rgba.length; i++) {
                    sum.rgba[i] += frame.rgba[i];
                }
            }
        });
        assertTrue(supported, "The driver can't trace rays");
    }

    /** Returns the difference as a part of the brightness of b. */
    private static double compare(Frame a, Frame b) {
        double difference = 0;
        double sum = 0;
        for (int i = 0; i < a.rgba.length; i++) {
            if (i % 4 != 3) {
                difference += Math.abs(a.rgba[i] - b.rgba[i]);
                sum += b.rgba[i];
            }
        }
        return difference / sum;
    }

    private static void saveDifference(Frame a, Frame b, String name) throws Exception {
        Frame difference = new Frame(WIDTH, HEIGHT);
        for (int i = 0; i < a.rgba.length; i++) {
            difference.rgba[i] = Math.abs(a.rgba[i] - b.rgba[i]) * 3f;
        }
        difference.save(name, 1f);
    }

    /** Moves the camera, the ball and the lamps. Each value is a time from 0 to 1. */
    private void move(SimpleApplication app, float cameraTime, float ballTime, float lampTime) {
        look(app, cameraTime * 1.5f);
        ball.setLocalTranslation(ballTime * 1.8f, 0.6f, 2f);
        for (int i = 0; i < lamps.size(); i++) {
            Vector3f position = places.get(i).add(FastMath.sin(lampTime * 2f + i) - FastMath.sin(i), 0f,
                    FastMath.cos(lampTime * 2f + i) - FastMath.cos(i));
            if (lamps.get(i) instanceof PointLight) {
                ((PointLight) lamps.get(i)).setPosition(position);
            } else {
                ((SpotLight) lamps.get(i)).setPosition(position);
            }
        }
    }

    /**
     * Moves the camera, the ball or the lamps for a second. Keeps the picture of the last
     * moving frame, and the same view after a while.
     */
    private void addMotion(String kind) {
        for (int i = 1; i <= 30; i++) {
            float time = i / 30f;
            steps.add(app -> move(app, kind.equals("camera") ? time : 0f, kind.equals("ball") ? time : 0f,
                    kind.equals("lamps") ? time : 0f));
        }
        keep(kind + "-moving");
        settle(SETTLED, app -> { });
        keep(kind + "-settled");
        settle(10, app -> move(app, 0f, 0f, 0f));
    }

    /** Lamps that burn like fires change in every frame, but each only a little. */
    @Test
    void flamesHaveLittleNoise() throws Exception {
        setUpLamps(true);
        settle(10, app -> { });
        List<ColorRGBA> colors = new ArrayList<>();
        lamps.forEach(lamp -> colors.add(lamp.getColor().clone()));
        Random random = new Random(5);
        for (int i = 0; i < 30; i++) {
            steps.add(app -> {
                for (int j = 0; j < lamps.size(); j++) {
                    lamps.get(j).setColor(colors.get(j).mult(0.8f + 0.2f * random.nextFloat()));
                }
            });
        }
        keep("burning");
        settle(SETTLED, app -> { });
        keep("settled");
        run();
        pictures.get("burning").save("rt-lamps-flames", 1f);
        double error = compare(pictures.get("burning"), pictures.get("settled"));
        System.out.printf("measure flames: %.4f%n", error);
        assertTrue(error < 0.03, "Noise: " + error);
    }

    private void setUpLamps(boolean rooms) {
        this.rooms = rooms;
        addLamps(rooms ? 24 : 16, rooms ? 6f : 3f);
        shadows.setLampRadius(0.15f);
    }

    /** In the rooms, most lamps are behind walls. With skin, light spreads below the surface of the objects. */
    @ParameterizedTest
    @ValueSource(strings = {"hall", "rooms", "skin"})
    void looksLikeSingleLamps(String scene) throws Exception {
        skin = scene.equals("skin");
        setUpLamps(scene.equals("rooms"));
        settle(2, app -> { });
        keep("first");
        settle(SETTLED, app -> { });
        keep("before");
        settle(1, app -> { });
        keep("still");
        addReference("reference");
        run();
        String name = "rt-lamps-" + scene;
        Frame reference = pictures.get("reference");
        reference.save(name + "-reference", 1f);
        pictures.get("first").save(name + "-first", 1f);
        pictures.get("still").save(name, 1f);
        saveDifference(pictures.get("still"), reference, name + "-difference");
        double error = compare(pictures.get("still"), reference);
        double first = compare(pictures.get("first"), reference);
        double flicker = compare(pictures.get("still"), pictures.get("before"));
        String values = String.format("%s: error %.4f, second frame %.4f, flicker %.4f", name, error, first, flicker);
        System.out.println("measure " + values);
        assertTrue(error < 0.035, "Not like the lamps alone: " + values);
        assertTrue(first < 0.05, "Needs too long: " + values);
        assertTrue(flicker < 0.015, "Noise in a still picture: " + values);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void nothingTrails(boolean rooms) throws Exception {
        setUpLamps(rooms);
        settle(10, app -> { });
        List<String> kinds = List.of("camera", "ball", "lamps");
        kinds.forEach(this::addMotion);
        run();
        for (String kind : kinds) {
            String name = "rt-lamps-" + (rooms ? "rooms" : "hall") + "-" + kind;
            Frame moving = pictures.get(kind + "-moving");
            Frame settled = pictures.get(kind + "-settled");
            moving.save(name, 1f);
            saveDifference(moving, settled, name + "-difference");
            double error = compare(moving, settled);
            System.out.printf("measure %s moving: %.4f%n", name, error);
            assertTrue(error < 0.04, "Shadows lag behind: " + name + " " + error);
        }
    }

    /** The lamps behind a wall become visible at once, although they have not changed. */
    @Test
    void openedDoorLetsLightIn() throws Exception {
        setUpLamps(true);
        settle(SETTLED, app -> { });
        keep("closed");
        settle(5, app -> door.removeFromParent());
        keep("5");
        settle(5, app -> { });
        keep("10");
        settle(SETTLED, app -> { });
        keep("open");
        run();
        Frame open = pictures.get("open");
        double change = compare(pictures.get("closed"), open);
        double after5 = compare(pictures.get("5"), open);
        double after10 = compare(pictures.get("10"), open);
        pictures.get("5").save("rt-lamps-door-5", 1f);
        open.save("rt-lamps-door-open", 1f);
        saveDifference(pictures.get("5"), open, "rt-lamps-door-difference");
        String values = String.format("change %.4f, after 5 frames %.4f, after 10 frames %.4f", change, after5, after10);
        System.out.println("measure door: " + values);
        assertTrue(after5 < 0.05, "Light comes too late: " + values);
        assertTrue(after10 < 0.035, "Light comes too late: " + values);
    }

    /** The first lamp gets its shadows from another technique, which must not change the picture. */
    @Test
    void sharesLightsWithOtherShadows() throws Exception {
        setUpLamps(false);
        settle(SETTLED, app -> { });
        keep("alone");
        settle(SETTLED, app -> {
            RayTracedShadows other = new RayTracedShadows(lamps.get(0));
            other.setLampRadius(shadows.getLampRadius());
            graph.setTechnique(RenderSlots.SHADOWS, other);
            graph.addTechnique(RenderSlots.SHADOWS, shadows);
        });
        keep("shared");
        run();
        pictures.get("shared").save("rt-lamps-shared", 1f);
        double difference = compare(pictures.get("shared"), pictures.get("alone"));
        System.out.printf("measure shared: %.4f%n", difference);
        assertTrue(difference < 0.03, "Not the same picture: " + difference);
    }

    private static final Vector3f BLOCKER = new Vector3f(0.2f, 1.2f, 0f);
    private static final float BLOCKER_RADIUS = 0.4f;

    /** Returns which part of the light of an area light gets past a ball to a point on the floor. */
    private static float getVisiblePart(AreaLight light, Vector3f point) {
        final int size = 64;
        Vector3f right = light.getHalfWidth(new Vector3f());
        Vector3f up = light.getHalfHeight(new Vector3f());
        Vector3f forward = right.cross(up).normalizeLocal();
        float radius = up.length();
        double all = 0;
        double visible = 0;
        for (int i = 0; i < size * size; i++) {
            float u = (i % size + 0.5f) / size * 2f - 1f;
            float v = (i / size + 0.5f) / size * 2f - 1f;
            float angle = v * FastMath.PI;
            Vector3f normal = forward;
            Vector3f place;
            switch (light.getShape()) {
                case Rectangle:
                    place = right.mult(u).addLocal(up.mult(v));
                    break;
                case Disk:
                    float distance = FastMath.sqrt((u + 1f) / 2f);
                    place = right.mult(distance * FastMath.cos(angle)).addLocal(up.mult(distance * FastMath.sin(angle)));
                    break;
                case Sphere:
                    float ring = FastMath.sqrt(1f - u * u);
                    normal = new Vector3f(ring * FastMath.cos(angle), u, ring * FastMath.sin(angle));
                    place = normal.mult(radius);
                    break;
                default:
                    normal = up.mult(FastMath.cos(angle) / radius).addLocal(forward.mult(FastMath.sin(angle)));
                    place = right.mult(u).addLocal(normal.mult(radius));
            }
            Vector3f toLight = place.addLocal(light.getPosition()).subtractLocal(point);
            float length = toLight.length();
            toLight.divideLocal(length);
            double weight = Math.max(0f, toLight.y) * Math.max(0f, -toLight.dot(normal)) / (length * length);
            all += weight;
            Vector3f toBall = BLOCKER.subtract(point);
            float along = toBall.dot(toLight);
            if (toBall.lengthSquared() - along * along > BLOCKER_RADIUS * BLOCKER_RADIUS) {
                visible += weight;
            }
        }
        return (float) (visible / all);
    }

    /** Compares the soft shadow of a ball with what the shape of the light gives. */
    @ParameterizedTest
    @EnumSource
    void areaLightsHaveSoftShadows(AreaLight.Shape shape) throws Exception {
        AreaLight light = new AreaLight(shape, shape == AreaLight.Shape.Tube ? 2f : 1.2f,
                shape == AreaLight.Shape.Tube ? 0.2f : 0.8f, new Vector3f(0f, 3f, 0f), ColorRGBA.White.mult(4f));
        light.setDirection(Vector3f.UNIT_Y.negate(), Vector3f.UNIT_Z);
        List<Vector3f> points = new ArrayList<>();
        List<Vector3f> pixels = new ArrayList<>();
        settle(20, app -> {
            graph.setTechnique(RenderSlots.SHADOWS, null);
            for (float x = -2f; x <= 2.5f; x += 0.1f) {
                for (float z = -1f; z <= 1f; z += 0.25f) {
                    points.add(new Vector3f(x, 0f, z));
                    pixels.add(app.getCamera().getScreenCoordinates(new Vector3f(x, 0f, z)));
                }
            }
        });
        keep("open");
        settle(SETTLED, app -> graph.setTechnique(RenderSlots.SHADOWS, shadows));
        keep("shadow");
        Vector3f eye = new Vector3f(0f, 2.6f, 4.5f);
        run(app -> {
            app.getCamera().setLocation(eye);
            app.getCamera().lookAt(new Vector3f(0f, 0.2f, 0f), Vector3f.UNIT_Y);
            add(app, new Box(12f, 0.1f, 12f), ColorRGBA.White, 0f, 1f, 0f, -0.1f, 0f);
            add(app, new Sphere(64, 64, BLOCKER_RADIUS), ColorRGBA.Orange, 0f, 1f, BLOCKER.x, BLOCKER.y, BLOCKER.z);
            app.getRootNode().addLight(light);
            setUpGraph(app);
        });
        String name = "rt-lamps-area-" + shape.name().toLowerCase(Locale.ROOT);
        pictures.get("shadow").save(name, 1f);
        double error = 0;
        double worst = 0;
        double darkest = 1;
        int count = 0;
        for (int i = 0; i < points.size(); i++) {
            Vector3f point = points.get(i);
            Vector3f sight = point.subtract(eye).normalizeLocal();
            Vector3f toBall = BLOCKER.subtract(eye);
            float along = toBall.dot(sight);
            if (toBall.lengthSquared() - along * along < 1.2f * BLOCKER_RADIUS * BLOCKER_RADIUS) {
                continue; // behind the ball
            }
            int x = (int) pixels.get(i).x;
            int y = (int) pixels.get(i).y;
            double part = pictures.get("shadow").get(x, y, 1) / pictures.get("open").get(x, y, 1);
            double expected = getVisiblePart(light, point);
            error += Math.abs(part - expected);
            worst = Math.max(worst, Math.abs(part - expected));
            darkest = Math.min(darkest, expected);
            count++;
        }
        error /= count;
        String values = String.format("%s: error %.4f, worst %.4f, %d points, darkest %.3f", name, error, worst, count,
                darkest);
        System.out.println("measure " + values);
        assertTrue(darkest < 0.5, "The test shows no shadow: " + values);
        assertTrue(error < 0.02, "Wrong shadow: " + values);
        assertTrue(worst < 0.12, "Wrong shadow: " + values);
    }

    /** What a small scene with few lamps is about. */
    enum Stage {
        /** Lighting.j3md has its own falloff, and a near lamp is blocked. */
        OldMaterial,
        /** Nothing is in the way of lamps that share no color. */
        StrongColors,
        /** The only blue lamp is much weaker than the others. */
        WeakColor,
        /** The highlight of a close lamp on polished metal is brighter than half floats can store. */
        PolishedMetal
    }

    /** A floor with something on it, seen from above. */
    private void setUpStage(SimpleApplication app, Material floor) {
        app.getCamera().setLocation(new Vector3f(0f, 5f, 5f));
        app.getCamera().lookAt(new Vector3f(0f, 0f, 0f), Vector3f.UNIT_Y);
        Geometry ground = add(app, new Box(5f, 0.1f, 4f), new ColorRGBA(0.6f, 0.6f, 0.6f, 1f), 0f, 0.6f, 0f, -0.1f, 0f);
        if (floor != null) {
            ground.setMaterial(floor);
        }
        for (Light lamp : lamps) {
            app.getRootNode().addLight(lamp);
        }
        setUpGraph(app);
    }

    /** Returns the largest difference of a color, as a part of its brightness. */
    private static double compareColors(Frame a, Frame b) {
        double worst = 0;
        for (int channel = 0; channel < 3; channel++) {
            double difference = 0;
            double sum = 0;
            for (int i = channel; i < a.rgba.length; i += 4) {
                assertTrue(Float.isFinite(a.rgba[i]), "Not a number at " + i / 4);
                // Highlights can be brighter than everything else together.
                difference += Math.abs(Math.min(a.rgba[i], 4f) - Math.min(b.rgba[i], 4f));
                sum += Math.min(b.rgba[i], 4f);
            }
            worst = Math.max(worst, sum > 0 ? difference / sum : 0);
        }
        return worst;
    }

    @ParameterizedTest
    @EnumSource
    void smallScenesLookLikeSingleLamps(Stage stage) throws Exception {
        shadows.setLampRadius(0.05f);
        switch (stage) {
            case OldMaterial:
                lamps.add(new PointLight(new Vector3f(-1.5f, 1f, 0f), ColorRGBA.White.mult(1.5f), 12f));
                lamps.add(new PointLight(new Vector3f(3f, 4f, 0f), ColorRGBA.White.mult(1.5f), 12f));
                lamps.add(new SpotLight(new Vector3f(3f, 3f, 2f), new Vector3f(-1f, -1f, -0.5f).normalizeLocal(), 12f,
                        ColorRGBA.White, 0.3f, 0.9f));
                break;
            case StrongColors:
                lamps.add(new PointLight(new Vector3f(-1.5f, 3f, 0f), new ColorRGBA(6f, 0f, 0f, 1f), 20f));
                lamps.add(new PointLight(new Vector3f(1.5f, 3f, 0f), new ColorRGBA(0f, 6f, 0f, 1f), 20f));
                lamps.add(new PointLight(new Vector3f(0f, 3f, -1.5f), new ColorRGBA(0f, 0f, 6f, 1f), 20f));
                break;
            case WeakColor:
                lamps.add(new PointLight(new Vector3f(-1.5f, 3f, 0f), new ColorRGBA(8f, 8f, 0f, 1f), 20f));
                lamps.add(new PointLight(new Vector3f(1.5f, 3f, 0f), new ColorRGBA(0f, 0f, 0.3f, 1f), 20f));
                break;
            default:
                lamps.add(new PointLight(new Vector3f(0f, 0.3f, 0f), ColorRGBA.White.mult(20f), 20f));
                lamps.add(new PointLight(new Vector3f(1.5f, 3f, -1f), ColorRGBA.White.mult(3f), 20f));
        }
        settle(SETTLED, app -> { });
        keep("before");
        settle(1, app -> { });
        keep("still");
        addReference("reference");
        run(app -> {
            Material floor = null;
            if (stage == Stage.OldMaterial) {
                floor = new Material(app.getAssetManager(), "Common/MatDefs/Light/Lighting.j3md");
                floor.setBoolean("UseMaterialColors", true);
                floor.setColor("Diffuse", ColorRGBA.Gray);
                floor.setColor("Specular", ColorRGBA.Gray);
                floor.setFloat("Shininess", 30f);
                add(app, new Box(0.5f, 0.05f, 0.5f), ColorRGBA.Gray, 0f, 0.7f, -1.5f, 0.7f, 0f);
            } else if (stage == Stage.PolishedMetal) {
                floor = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
                floor.setFloat("Metallic", 1f);
                floor.setFloat("Roughness", 0.01f);
                floor.setColor("BaseColor", ColorRGBA.White);
            }
            setUpStage(app, floor);
        });
        String name = "rt-lamps-stage-" + stage.name().toLowerCase(Locale.ROOT);
        Frame reference = pictures.get("reference");
        reference.save(name + "-reference", 1f);
        pictures.get("still").save(name, 1f);
        saveDifference(pictures.get("still"), reference, name + "-difference");
        double error = compareColors(pictures.get("still"), reference);
        double flicker = compareColors(pictures.get("still"), pictures.get("before"));
        String values = String.format("%s: error %.4f, flicker %.4f", name, error, flicker);
        System.out.println("measure " + values);
        assertTrue(error < 0.035, "Not like the lamps alone: " + values);
        assertTrue(flicker < 0.012, "Noise in a still picture: " + values);
    }

    /** How a lamp behind a wall changes without moving. */
    enum Change { On, Off, Range, Angle }

    /** The light must neither shine through the wall at first, nor stay dark where others shine. */
    @ParameterizedTest
    @EnumSource
    void changedLampStaysBehindWall(Change change) throws Exception {
        shadows.setLampRadius(0.05f);
        ColorRGBA bright = ColorRGBA.White.mult(30f);
        Vector3f place = new Vector3f(-2.5f, 1.5f, 0f);
        Light changing = change == Change.Angle
                ? new SpotLight(place, new Vector3f(1f, -1f, 0f).normalizeLocal(), 20f, bright, 0.05f, 0.1f)
                : new PointLight(place, change == Change.On ? ColorRGBA.Black : bright, change == Change.Range ? 1.6f : 20f);
        lamps.add(changing);
        lamps.add(new PointLight(new Vector3f(2.5f, 3f, 0f), ColorRGBA.White.mult(3f), 20f));
        settle(SETTLED, app -> { });
        steps.add(app -> {
            switch (change) {
                case On:
                    changing.setColor(bright);
                    break;
                case Off:
                    changing.setColor(ColorRGBA.Black);
                    break;
                case Range:
                    ((PointLight) changing).setRadius(20f);
                    break;
                default:
                    ((SpotLight) changing).setSpotOuterAngle(1.4f);
                    ((SpotLight) changing).setSpotInnerAngle(1.2f);
            }
        });
        keep("1");
        steps.add(app -> { });
        keep("2");
        settle(3, app -> { });
        keep("5");
        settle(SETTLED, app -> { });
        keep("settled");
        run(app -> {
            add(app, new Box(0.1f, 2f, 5f), ColorRGBA.Gray, 0f, 0.7f, -1.5f, 2f, 0f);
            setUpStage(app, null);
        });
        Frame settled = pictures.get("settled");
        double[] errors = new double[3];
        String[] frames = {"1", "2", "5"};
        for (int i = 0; i < frames.length; i++) {
            Frame frame = pictures.get(frames[i]);
            frame.save("rt-lamps-" + change + "-" + frames[i], 1f);
            // Only the side that the lamp does not reach.
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    if (x < WIDTH * 0.45) {
                        for (int c = 0; c < 3; c++) {
                            frame.rgba[(y * WIDTH + x) * 4 + c] = 0f;
                            settled.rgba[(y * WIDTH + x) * 4 + c] = 0f;
                        }
                    }
                }
            }
            errors[i] = compare(frame, settled);
        }
        settled.save("rt-lamps-" + change + "-settled", 1f);
        String values = String.format("%s: error in frame 1 %.4f, 2 %.4f, 5 %.4f", change, errors[0], errors[1], errors[2]);
        System.out.println("measure change " + values);
        assertTrue(errors[0] < 0.06, "The lamp shines through the wall: " + values);
        assertTrue(errors[2] < 0.025, "The lamp shines through the wall: " + values);
    }
}
