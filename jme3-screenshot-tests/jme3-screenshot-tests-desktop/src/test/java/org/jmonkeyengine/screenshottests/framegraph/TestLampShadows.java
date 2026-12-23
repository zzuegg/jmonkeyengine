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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.app.SimpleApplication;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Measures {@link LampShadows}: where the shadows are, and whether they stay calm while
 * lamps, objects or the camera move.
 */
@Tag("integration")
class TestLampShadows {
    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    private static final String PHONG = "Common/MatDefs/Light/Lighting.j3md";
    /** After this many frames without a change, all parts of the maps are there. */
    private static final int SETTLE = 60;
    private static final String PBR = "Common/MatDefs/Light/PBRLighting.j3md";

    private FrameGraph graph;
    private LampShadows shadows;
    private Camera camera;
    private Node root;
    private String matDef = PBR;
    /** The middle of the places on the ground that are watched. */
    private float middle;
    /** Whether to wait until the visible parts of the maps are finer. */
    private boolean tiled;
    private boolean reversedDepth;

    private Geometry add(SimpleApplication app, Mesh mesh, ColorRGBA color, float x, float y, float z) {
        Material material = new Material(app.getAssetManager(), matDef);
        if (matDef.equals(PBR)) {
            material.setColor("BaseColor", color);
            material.setFloat("Metallic", 0f);
            material.setFloat("Roughness", 0.8f);
        } else {
            material.setBoolean("UseMaterialColors", true);
            material.setColor("Diffuse", color);
            material.setColor("Ambient", color);
        }
        Geometry geometry = new Geometry("object", mesh);
        geometry.setMaterial(material);
        geometry.setLocalTranslation(x, y, z);
        root.attachChild(geometry);
        return geometry;
    }

    private void setUp(SimpleApplication app, RenderTechnique lighting) {
        root = app.getRootNode();
        camera = app.getCamera();
        root.setShadowMode(ShadowMode.CastAndReceive);
        camera.setFrustumPerspective(60f, (float) camera.getWidth() / camera.getHeight(), 0.1f, 200f);
        graph = new FrameGraph(app.getAssetManager());
        shadows = new LampShadows();
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        graph.setTechnique(RenderSlots.LIGHTING, lighting);
        app.getViewPort().setPipeline(graph);
    }

    private void look(float x, float y, float z, float targetX, float targetY, float targetZ) {
        camera.setLocation(new Vector3f(x, y, z));
        camera.lookAt(new Vector3f(targetX, targetY, targetZ), Vector3f.UNIT_Y);
    }

    private static void withoutSlang(SimpleApplication app) {
        app.getRenderer().getCaps().remove(Caps.Slang);
    }

    private static double getDifference(HdrRenderer.Frame a, HdrRenderer.Frame b) {
        double sum = 0;
        for (int i = 1; i < a.rgba.length; i += 4) {
            sum += Math.abs(a.rgba[i] - b.rgba[i]);
        }
        return sum / (a.rgba.length / 4);
    }

    // A room from -ROOM to ROOM with balls, for comparing with rays.
    private static final Vector3f ROOM = new Vector3f(5f, 3f, 6f);
    private static final float[][] BALLS = {{1.5f, 0.2f, 0.4f, 0.5f}, {-1.6f, 0.5f, 0.3f, 0.4f},
        {0.3f, 1.7f, -0.2f, 0.4f}, {-0.2f, -1.4f, 0.5f, 0.5f}, {0.5f, -0.3f, -1.8f, 0.6f}, {-0.6f, 0.4f, 1.9f, 0.5f},
        {1.6f, 1.2f, 1.4f, 0.4f}, {-1.3f, -1.1f, -1.5f, 0.5f}, {3.5f, -2.4f, -4f, 0.6f}, {-3.6f, -2f, 3f, 0.5f}};

    private void addRoom(SimpleApplication app) {
        float wall = 0.2f;
        for (int axis = 0; axis < 3; axis++) {
            for (int side = -1; side <= 1; side += 2) {
                Vector3f size = ROOM.add(wall * 2f, wall * 2f, wall * 2f);
                size.set(axis, wall);
                Vector3f center = new Vector3f();
                center.set(axis, side * (ROOM.get(axis) + wall));
                add(app, new Box(size.x, size.y, size.z), ColorRGBA.White, center.x, center.y, center.z);
            }
        }
        for (float[] ball : BALLS) {
            add(app, new Sphere(64, 128, ball[3]), ColorRGBA.White, ball[0], ball[1], ball[2]);
        }
    }

    /** Returns the distance to a ball along a ray, or infinity. */
    private static double hitBall(Vector3f start, Vector3f direction, float[] ball, double grow) {
        double x = start.x - ball[0];
        double y = start.y - ball[1];
        double z = start.z - ball[2];
        double b = x * direction.x + y * direction.y + z * direction.z;
        double radius = ball[3] + grow;
        double c = x * x + y * y + z * z - radius * radius;
        double root = b * b - c;
        if (root < 0 || c < 0) {
            return Double.POSITIVE_INFINITY;
        }
        double t = -b - Math.sqrt(root);
        return t > 0 ? t : Double.POSITIVE_INFINITY;
    }

    private static boolean isBlocked(Vector3f light, Vector3f point, double grow, int except) {
        Vector3f direction = point.subtract(light);
        double distance = direction.length();
        direction.divideLocal((float) distance);
        for (int i = 0; i < BALLS.length; i++) {
            if (i != except && hitBall(light, direction, BALLS[i], grow) < distance) {
                return true;
            }
        }
        return false;
    }

    /** Compares lit and dark pixels with rays, in all directions from the light. */
    private void comparePlaces(String name, RenderTechnique lighting, boolean slang, Light light, Vector3f position)
            throws Exception {
        comparePlaces(name, lighting, slang, light, position, null, false);
    }

    /**
     * Compares lit and dark pixels with rays.
     *
     * @param change moves the light with true, or moves it back with false. The picture is
     *     taken right after moving it, while another light uses up the budget. Null if it
     *     stands still.
     * @param turned true if the light does not reach everything when it moves, so that only
     *     dark places can be compared
     */
    private void comparePlaces(String name, RenderTechnique lighting, boolean slang, Light light, Vector3f position,
            Consumer<Boolean> change, boolean turned) throws Exception {
        // It has a single face, which leaves the full resolution to the other light.
        // Nothing is in its light, so reading its map by mistake would look like light.
        SpotLight important = new SpotLight(new Vector3f(0f, 50f, 0f), Vector3f.UNIT_Y, 500f, ColorRGBA.Black, 0.4f,
                0.5f);
        int perView = (change == null ? 2 : 3) + (tiled ? SETTLE : 0);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        List<Vector3f[]> views = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Vector3f eye = new Vector3f(i % 2 == 0 ? 4.5f : -4.5f, i % 3 - 1.2f, i < 3 ? 5.3f : -5.3f);
            Vector3f target = new Vector3f(i % 2 == 0 ? -2f : 2f, i % 3 == 1 ? 2f : -2f, i < 3 ? -3f : 3f);
            views.add(new Vector3f[]{eye, target});
            steps.add(app -> {
                look(eye.x, eye.y, eye.z, target.x, target.y, target.z);
                graph.setTechnique(RenderSlots.SHADOWS, null);
                if (change != null) {
                    change.accept(true);
                }
            });
            steps.add(app -> {
                graph.setTechnique(RenderSlots.SHADOWS, shadows);
                if (change != null) {
                    change.accept(false);
                }
            });
            for (int j = 0; tiled && j < SETTLE; j++) {
                steps.add(app -> { });
            }
            if (change != null) {
                steps.add(app -> {
                    change.accept(true);
                    // Lights that turn come first, so this one has to turn too.
                    important.setDirection(important.getDirection().add(0.05f, 0f, 0f));
                });
            }
        }
        List<HdrRenderer.Frame> frames = new ArrayList<>();
        int[] next = {0};
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            if (!slang) {
                withoutSlang(app);
            }
            setUp(app, lighting);
            shadows.setLampRadius(0f);
            // For edges that are as sharp as those of the rays.
            shadows.setDetail(tiled ? 4f : 1f);
            // Lamps only get finer parts if their whole maps are too coarse.
            shadows.setMaxFaceSize(tiled ? 128 : 1024);
            graph.setReversedDepth(reversedDepth);
            addRoom(app);
            if (change != null) {
                shadows.setFacesPerFrame(1);
                // It gets the first place in the texture, where missing faces must not look.
                root.addLight(important);
            }
            root.addLight(light);
        }, steps, frame -> {
            int index = next[0]++ % perView;
            if (index == 0) {
                frames.add(frame);
            } else if (index == perView - 1) {
                frames.add(frame);
                assertTrue(!tiled || shadows.getTileCount() > 20, "tiles: " + shadows.getTileCount());
            }
        });
        int dark = 0;
        int lit = 0;
        int wrong = 0;
        int corners = 0;
        double cornerLight = 0;
        for (int i = 0; i < views.size(); i++) {
            HdrRenderer.Frame full = frames.get(i * 2);
            HdrRenderer.Frame frame = frames.get(i * 2 + 1);
            HdrRenderer.Frame errors = new HdrRenderer.Frame(WIDTH, HEIGHT);
            Vector3f eye = views.get(i)[0];
            look(eye.x, eye.y, eye.z, views.get(i)[1].x, views.get(i)[1].y, views.get(i)[1].z);
            camera.update();
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    float expected = full.get(x, y, 1);
                    float light01 = expected > 0f ? frame.get(x, y, 1) / expected : 1f;
                    int index = (y * WIDTH + x) * 4;
                    errors.rgba[index + 1] = frame.get(x, y, 1);
                    if (expected < 1e-3f) {
                        continue;
                    }
                    Vector2f pixel = new Vector2f(x + 0.5f, y + 0.5f);
                    Vector3f ray = camera.getWorldCoordinates(pixel, 0.9f).subtractLocal(eye).normalizeLocal();
                    double distance = Double.POSITIVE_INFINITY;
                    int ball = -1;
                    for (int k = 0; k < 3; k++) {
                        distance = Math.min(distance, (Math.copySign(ROOM.get(k), ray.get(k)) - eye.get(k)) / ray.get(k));
                    }
                    for (int k = 0; k < BALLS.length; k++) {
                        double hit = hitBall(eye, ray, BALLS[k], 0);
                        if (hit < distance) {
                            distance = hit;
                            ball = k;
                        }
                    }
                    Vector3f point = ray.mult((float) distance).addLocal(eye);
                    if (ball >= 0) {
                        // Next to its own shadow, the shape of the mesh matters.
                        Vector3f normal = point.subtract(BALLS[ball][0], BALLS[ball][1], BALLS[ball][2]).normalizeLocal();
                        if (normal.dot(position.subtract(point).normalizeLocal()) < 0.15f) {
                            continue;
                        }
                    }
                    int walls = 0;
                    for (int k = 0; k < 3; k++) {
                        walls += Math.abs(point.get(k)) > ROOM.get(k) - 0.03f ? 1 : 0;
                    }
                    if (ball < 0 && walls > 1) {
                        // In the corners, the filter sees both walls.
                        if (!isBlocked(position, point, 0.03, ball)) {
                            corners++;
                            cornerLight += light01;
                        }
                        continue;
                    }
                    if (isBlocked(position, point, -0.03, ball)) {
                        dark++;
                        if (light01 > 0.02f) {
                            wrong++;
                            errors.rgba[index] = 1f;
                        }
                    } else if (!isBlocked(position, point, 0.03, ball)) {
                        lit += light01 > 0.98f ? 1 : 0;
                        if (light01 < 0.98f && !turned) {
                            wrong++;
                            errors.rgba[index + 2] = 1f;
                        }
                    }
                }
            }
            errors.save("lamp-shadows-place-" + name + "-" + i, 1f);
        }
        System.out.printf("measure place %s: shadow %d, light %d, wrong %d, light in corners %.3f%n", name, dark, lit,
                wrong, cornerLight / corners);
        assertTrue(turned || cornerLight / corners > 0.95, "dark corners: " + cornerLight / corners);
        assertTrue(turned || dark > 5000 && lit > 100000, "wrong view: " + dark + ", " + lit);
        assertTrue(wrong < (dark + lit) * 0.0002, "wrong pixels: " + wrong);
    }

    /** The finer parts of the maps must show the same as whole maps. */
    @Test
    void finerPartsAreInTheRightPlace() throws Exception {
        tiled = true;
        ColorRGBA color = ColorRGBA.White.mult(20f);
        Vector3f down = new Vector3f(0.3f, -1f, 0.2f).normalizeLocal();
        for (boolean slang : new boolean[]{true, false}) {
            String name = slang ? "-slang" : "";
            comparePlaces("tiles-point" + name, new ForwardPlusLighting(), slang, new PointLight(POSITION, color, 30f),
                    POSITION);
            comparePlaces("tiles-spot" + name, new ForwardPlusLighting(), slang,
                    new SpotLight(POSITION, down, 30f, color, 0.6f, 0.7f), POSITION);
        }
        comparePlaces("tiles-deferred", new DeferredLighting(), true, new PointLight(POSITION, color, 30f), POSITION);
        reversedDepth = true;
        comparePlaces("tiles-reversed", new DeferredLighting(), true, new PointLight(POSITION, color, 30f), POSITION);
    }

    private static final Vector3f POSITION = new Vector3f(0.1f, 0.2f, -0.1f);

    @Test
    void pointLightsInDeferredLighting() throws Exception {
        for (String def : new String[]{PBR, PHONG}) {
            matDef = def;
            comparePlaces("deferred-" + (def.equals(PBR) ? "pbr" : "phong"), new DeferredLighting(), true,
                    new PointLight(POSITION, ColorRGBA.White.mult(def.equals(PBR) ? 20f : 1f), 30f), POSITION);
        }
    }

    @Test
    void pointLightsInForwardLighting() throws Exception {
        for (boolean slang : new boolean[]{true, false}) {
            for (String def : new String[]{PBR, PHONG}) {
                matDef = def;
                comparePlaces("forward-" + (def.equals(PBR) ? "pbr" : "phong") + (slang ? "-slang" : ""),
                        new ForwardPlusLighting(), slang,
                        new PointLight(POSITION, ColorRGBA.White.mult(def.equals(PBR) ? 20f : 1f), 30f), POSITION);
            }
        }
    }

    @Test
    void spotLights() throws Exception {
        float[] angles = {0.7f, 1.3f};
        for (float angle : angles) {
            for (boolean slang : new boolean[]{true, false}) {
                comparePlaces("spot-" + (int) (angle * 10f) + (slang ? "-slang" : ""), new ForwardPlusLighting(),
                        slang, new SpotLight(POSITION, new Vector3f(0.3f, -1f, 0.2f).normalizeLocal(), 30f,
                                ColorRGBA.White.mult(20f), angle * 0.8f, angle), POSITION);
            }
        }
    }

    /**
     * A lamp has moved, but its map is rendered later. Until then its shadows must be those
     * of the old place, without places where surfaces shadow themselves.
     */
    @Test
    void movedLampsWaitForTheirMaps() throws Exception {
        Vector3f moved = POSITION.add(0.2f, -0.15f, 0.25f);
        for (String def : new String[]{PBR, PHONG}) {
            matDef = def;
            float power = def.equals(PBR) ? 20f : 1f;
            String name = def.equals(PBR) ? "moved-pbr" : "moved-phong";
            PointLight light = new PointLight(POSITION, ColorRGBA.White.mult(power), 30f);
            Consumer<Boolean> move = away -> light.setPosition(away ? moved : POSITION);
            comparePlaces(name + "-deferred", new DeferredLighting(), true, light, POSITION, move, false);
            comparePlaces(name + "-slang", new ForwardPlusLighting(), true, light, POSITION, move, false);
            comparePlaces(name, new ForwardPlusLighting(), false, light, POSITION, move, false);
        }
    }

    /**
     * A spot light has turned, but its map is rendered later. It must not shine through
     * anything in the places that the map does not show.
     */
    @Test
    void turnedLampsWaitForTheirMaps() throws Exception {
        Vector3f before = new Vector3f(1f, -0.3f, 0.2f).normalizeLocal();
        Vector3f after = new Vector3f(-1f, -0.3f, 0.4f).normalizeLocal();
        for (float angle : new float[]{0.7f, 1.2f}) {
            for (boolean slang : new boolean[]{true, false}) {
                SpotLight light = new SpotLight(POSITION, before, 20f, ColorRGBA.White.mult(20f), angle * 0.9f, angle);
                comparePlaces("turned-" + Math.round(angle * 10f) + (slang ? "-slang" : ""), new ForwardPlusLighting(),
                        slang, light, POSITION, away -> light.setDirection(away ? after : before), true);
            }
        }
    }

    /**
     * The smallest texture is enough for a dozen lamps. With a hundred lamps, little is left
     * of their shadows, but nothing must go wrong.
     */
    @Test
    void smallTexturesWork() throws Exception {
        for (boolean many : new boolean[]{false, true}) {
            List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                if (many) {
                    setUpManyLamps(app);
                } else {
                    setUpHall(app, new DeferredLighting());
                }
                shadows.setMapSize(1024);
            }, List.of(app -> { }, app -> shadows.setMapSize(4096),
                    app -> graph.setTechnique(RenderSlots.SHADOWS, null)));
            String name = many ? "hundred lamps" : "twelve lamps";
            frames.get(0).save("lamp-shadows-small-texture-" + (many ? 100 : 12), 1f);
            double difference = getDifference(frames.get(0), frames.get(1));
            double all = getDifference(frames.get(1), frames.get(2));
            System.out.printf("measure small texture, %s: difference %.5f, without shadows %.5f%n", name, difference, all);
            assertTrue(difference < all * (many ? 1.0 : 0.4), name + ": " + difference + " of " + all);
            float[] small = frames.get(0).rgba;
            for (int i = 0; i < small.length; i++) {
                assertTrue(small[i] >= 0f && small[i] <= frames.get(2).rgba[i] + 1e-3f, "shadows add light");
            }
        }
    }

    private void setUpHall(SimpleApplication app, RenderTechnique lighting) {
        setUp(app, lighting);
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.03f)));
        add(app, new Box(40f, 0.1f, 40f), ColorRGBA.LightGray, 0f, -0.1f, 0f);
        add(app, new Box(40f, 5f, 0.1f), ColorRGBA.LightGray, 0f, 5f, -18f);
        ColorRGBA[] colors = {new ColorRGBA(1f, 0.7f, 0.4f, 1f), new ColorRGBA(0.5f, 0.7f, 1f, 1f),
            new ColorRGBA(1f, 0.4f, 0.3f, 1f), new ColorRGBA(0.6f, 1f, 0.5f, 1f)};
        for (int i = 0; i < 12; i++) {
            float x = (i % 4 - 1.5f) * 5f;
            float z = 2f - i / 4 * 6f;
            add(app, new Cylinder(8, 32, 0.35f, 5f, true), ColorRGBA.White, x + 1.5f, 2.5f, z)
                    .rotate(FastMath.HALF_PI, 0f, 0f);
            add(app, new Sphere(32, 32, 0.5f), ColorRGBA.White, x - 0.7f, 0.5f, z + 1.4f);
            add(app, new Box(0.5f, 0.3f, 0.2f), ColorRGBA.Orange, x + 0.4f, 0.3f, z - 1.8f).rotate(0f, i, 0f);
            add(app, new Box(0.02f, 0.6f, 0.02f), ColorRGBA.Red, x - 1.5f, 0.6f, z);
            if (i % 3 == 2) {
                root.addLight(new SpotLight(new Vector3f(x, 4.5f, z), new Vector3f(0.2f, -1f, 0.1f).normalizeLocal(),
                        9f, colors[i % 4].mult(40f), 0.5f, 0.7f));
            } else {
                root.addLight(new PointLight(new Vector3f(x, 1.6f + i % 2, z), colors[i % 4].mult(8f), 8f));
            }
        }
        look(0.5f, 3.2f, 10f, 0f, 1f, -4f);
    }

    /** Draws a scene for a visual review. */
    @Test
    void shadowsLookTheSameInForwardAndDeferredLighting() throws Exception {
        List<HdrRenderer.Frame> frames = HdrRenderer.render(960, 540, app -> setUpHall(app, new DeferredLighting()),
                List.of(app -> { },
                        app -> graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting()),
                        app -> shadows.setLampRadius(0.15f),
                        app -> graph.setTechnique(RenderSlots.SHADOWS, null)));
        String[] names = {"deferred", "forward", "large-lamps", "none"};
        for (int i = 0; i < names.length; i++) {
            frames.get(i).save("lamp-shadows-" + names[i], 0.8f);
        }
        double difference = getDifference(frames.get(0), frames.get(1));
        System.out.printf("measure forward and deferred: average difference %.5f, without shadows %.5f%n",
                difference, getDifference(frames.get(1), frames.get(3)));
        assertTrue(difference < 0.004, "average difference " + difference);
    }

    /**
     * The light of the sun and the lamps must add up, with shadows of both. Half transparent,
     * instanced and animated objects are in the picture too.
     */
    @Test
    void lampsWorkTogetherWithTheSun() throws Exception {
        for (RenderTechnique lighting : new RenderTechnique[]{new DeferredLighting(), new ForwardPlusLighting()}) {
            DirectionalLight sun = new DirectionalLight(new Vector3f(-0.5f, -1f, -0.3f).normalizeLocal(),
                    ColorRGBA.White.mult(0.5f));
            List<Light> lamps = new ArrayList<>();
            Joint joint = new Joint("bone");
            List<HdrRenderer.Frame> frames = HdrRenderer.render(960, 540, app -> {
                setUpHall(app, lighting);
                for (Light light : root.getLocalLightList()) {
                    if (light instanceof AmbientLight) {
                        light.setEnabled(false);
                    } else {
                        lamps.add(light);
                    }
                }
                root.addLight(sun);
                graph.addTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
                Geometry glass = add(app, new Box(1f, 0.02f, 1f), new ColorRGBA(0.5f, 0.8f, 1f, 0.5f), -1f, 1f, 6f);
                glass.getMaterial().getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
                glass.setQueueBucket(Bucket.Transparent);
                glass.setShadowMode(ShadowMode.Receive);
                addInstances(app);
                addAnimatedModel(app, joint);
                look(0.5f, 3.2f, 12f, 0f, 1f, 0f);
            }, List.of(app -> { }, app -> { }, app -> sun.setEnabled(false), app -> {
                sun.setEnabled(true);
                lamps.forEach(light -> light.setEnabled(false));
            }, app -> {
                sun.setEnabled(false);
                lamps.forEach(light -> light.setEnabled(true));
                joint.setLocalTranslation(new Vector3f(0f, 1f, 0f));
            }));
            String name = lighting instanceof DeferredLighting ? "deferred" : "forward";
            frames.get(1).save("lamp-shadows-with-sun-" + name, 1f);
            frames.get(2).save("lamp-shadows-without-sun-" + name, 1f);
            double sum = 0;
            for (int i = 1; i < frames.get(1).rgba.length; i += 4) {
                sum += Math.abs(frames.get(1).rgba[i] - frames.get(2).rgba[i] - frames.get(3).rgba[i]);
            }
            double difference = sum / (960 * 540);
            double moved = getDifference(frames.get(2), frames.get(4));
            System.out.printf("measure lamps and sun %s: difference %.6f, animation %.5f%n", name, difference, moved);
            assertTrue(difference < 1e-4, "the lights do not add up: " + difference);
            assertTrue(moved > 1e-4, "the animation changed nothing");
        }
    }

    private void addInstances(SimpleApplication app) {
        InstancedNode node = new InstancedNode("instances");
        Mesh mesh = new Sphere(16, 16, 0.2f);
        for (int i = 0; i < 5; i++) {
            Geometry geometry = add(app, mesh, ColorRGBA.Yellow, i * 0.9f - 3f, 0.7f, 7f);
            geometry.getMaterial().setBoolean("UseInstancing", true);
            if (i > 0) {
                geometry.setMaterial(((Geometry) node.getChild(0)).getMaterial());
            }
            node.attachChild(geometry);
        }
        node.instance();
        root.attachChild(node);
    }

    private void addAnimatedModel(SimpleApplication app, Joint joint) {
        Mesh mesh = new Box(0.3f, 0.3f, 0.3f);
        int vertices = mesh.getVertexCount();
        FloatBuffer weights = BufferUtils.createFloatBuffer(vertices * 4);
        for (int i = 0; i < vertices; i++) {
            weights.put(1f).put(0f).put(0f).put(0f);
        }
        weights.flip();
        mesh.setBuffer(VertexBuffer.Type.BoneIndex, 4, BufferUtils.createByteBuffer(vertices * 4));
        mesh.setBuffer(VertexBuffer.Type.BoneWeight, 4, weights);
        // Filled when the graphics card moves the vertices.
        mesh.setBuffer(new VertexBuffer(VertexBuffer.Type.HWBoneIndex));
        mesh.setBuffer(new VertexBuffer(VertexBuffer.Type.HWBoneWeight));
        mesh.setMaxNumWeights(1);
        mesh.generateBindPose();
        Geometry geometry = add(app, mesh, ColorRGBA.Pink, 0f, 0f, 0f);
        Node model = new Node("model");
        model.attachChild(geometry);
        model.setLocalTranslation(-2f, 0.6f, 5f);
        model.addControl(new SkinningControl(new Armature(new Joint[]{joint})));
        root.attachChild(model);
    }

    /** A lamp above the ground, and objects around it whose shadows are in the view. */
    private void setUpLamp(SimpleApplication app) {
        matDef = PHONG;
        setUp(app, new DeferredLighting());
        add(app, new Box(30f, 0.1f, 30f), ColorRGBA.White, 0f, -0.1f, 0f);
        for (int i = 0; i < 24; i++) {
            float angle = i * 2.4f;
            float distance = 0.5f + i * 0.09f;
            Mesh mesh = i % 3 == 0 ? new Sphere(24, 32, 0.15f)
                    : i % 3 == 1 ? new Box(0.05f, 0.05f, 0.4f) : new Box(0.2f, 0.02f, 0.2f);
            Geometry geometry = add(app, mesh, ColorRGBA.White, FastMath.cos(angle) * distance, 1.8f + i % 3 * 0.3f,
                    FastMath.sin(angle) * distance);
            geometry.rotate(i, 0.7f * i, 0f);
            // The camera only sees their shadows.
            geometry.getMaterial().getAdditionalRenderState().setFaceCullMode(FaceCullMode.FrontAndBack);
        }
        root.addLight(new PointLight(new Vector3f(0f, 3f, 0f), ColorRGBA.White.mult(2f), 20f));
    }

    /**
     * Follows the light at places on the ground.
     *
     * @param begin the first frame that counts
     * @return the average unsteady change at the edges of shadows, and the largest change
     *     between two frames, how much more frames with new maps change, and how many
     *     these are
     */
    private double[] measureMotion(String name, int begin, int frames, float reach, Consumer<Integer> motion)
            throws Exception {
        int size = 200;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < frames; i++) {
            int frame = i;
            steps.add(app -> motion.accept(frame));
        }
        List<float[]> samples = new ArrayList<>();
        int[] faces = new int[frames];
        HdrRenderer.render(WIDTH, HEIGHT, this::setUpLamp, steps, frame -> {
            int index = samples.size();
            if (index % 20 == 0) {
                frame.saveUnchecked("lamp-shadows-" + name + "-" + index, 1f);
            }
            faces[index] = shadows.getRenderedFaces() + shadows.getRenderedTiles();
            float[] values = new float[size * size];
            for (int i = 0; i < values.length; i++) {
                Vector3f screen = camera.getScreenCoordinates(new Vector3f((i % size / (float) size - 0.5f) * reach + middle,
                        0f, (i / size / (float) size - 0.5f) * reach));
                float x = screen.x - 0.5f;
                float y = screen.y - 0.5f;
                int left = (int) x;
                int bottom = (int) y;
                if (index < begin && !(x >= 0f && y >= 0f && x < WIDTH - 1 && y < HEIGHT - 1)) {
                    continue;
                }
                float low = FastMath.interpolateLinear(x - left, frame.get(left, bottom, 1),
                        frame.get(left + 1, bottom, 1));
                float high = FastMath.interpolateLinear(x - left, frame.get(left, bottom + 1, 1),
                        frame.get(left + 1, bottom + 1, 1));
                values[i] = FastMath.interpolateLinear(y - bottom, low, high);
            }
            // Averages about two pixels, because pixels move over the places too.
            float[] averages = new float[values.length];
            for (int i = 0; i < values.length; i++) {
                int x = Math.max(1, Math.min(size - 2, i % size));
                int y = Math.max(1, Math.min(size - 2, i / size));
                for (int k = 0; k < 9; k++) {
                    averages[i] += values[x + k % 3 - 1 + (y + k / 3 - 1) * size] / 9f;
                }
            }
            samples.add(averages);
        });
        float brightest = 0f;
        for (float v : samples.get(begin)) {
            brightest = Math.max(brightest, v);
        }
        double flicker = 0;
        double largest = 0;
        int largestFrame = 0;
        int edges = 0;
        double[] perFrame = new double[frames];
        for (int i = 0; i < size * size; i++) {
            double sum = 0;
            float min = Float.MAX_VALUE;
            float max = 0f;
            for (int f = begin; f < frames; f++) {
                float v = samples.get(f)[i] / brightest;
                min = Math.min(min, v);
                max = Math.max(max, v);
                if (f > begin) {
                    double change = Math.abs(v - samples.get(f - 1)[i] / brightest);
                    sum += change;
                    perFrame[f] += change;
                    if (change > largest) {
                        largest = change;
                        largestFrame = f;
                    }
                }
            }
            if (max - min > 0.02f) {
                edges++;
                flicker += sum - Math.abs(samples.get(frames - 1)[i] - samples.get(begin)[i]) / brightest;
            }
        }
        flicker /= edges;
        // Compares frames with new maps to those next to them.
        StringBuilder redrawn = new StringBuilder();
        int count = 0;
        double worst = 0;
        for (int f = begin + 2; f < frames - 1; f++) {
            if (faces[f] > 0) {
                count++;
                worst = Math.max(worst, perFrame[f] / (perFrame[f - 1] + perFrame[f + 1]) * 2);
                redrawn.append(redrawn.length() < 60 ? " " + f : "");
            }
        }
        System.out.printf("measure motion %s: edges %d, flicker %.4f, largest change %.3f (%d), "
                + "new maps change %.2f times as much, rendered in%s%n", name, edges, flicker, largest, largestFrame,
                worst, redrawn);
        return new double[]{flicker, largest, worst, count};
    }

    /** The resolution changes several times on the way. */
    @Test
    void shadowsDoNotPopWhenTheCameraComesCloser() throws Exception {
        comeCloser(false);
        comeCloser(true);
    }

    private void comeCloser(boolean tiled) throws Exception {
        double[] result = measureMotion(tiled ? "closer-tiles" : "closer", 0, 160, 3f, frame -> {
            shadows.setTiled(tiled);
            shadows.setMaxFaceSize(tiled ? 256 : 1024);
            shadows.setDetail(tiled ? 2f : 1f);
            float distance = 28f * FastMath.pow(0.988f, frame);
            look(0f, distance * 0.8f, distance * 0.6f, 0f, 0f, 0f);
            ((PointLight) root.getLocalLightList().get(0)).setRadius(8f);
        });
        assertTrue(result[1] < 0.1, "largest change " + result[1]);
        assertTrue(result[3] >= 2, "the resolution did not change");
        assertTrue(result[2] < 2.0, "a new resolution is visible: " + result[2]);
    }

    /** New ground comes into view all the time, and finds its parts of the maps in time. */
    @Test
    void shadowsStayCalmWhenTheCameraPasses() throws Exception {
        // The edge of the shadow of a ball.
        middle = 1.65f;
        double[] result = measureMotion("passing", SETTLE, 260, 0.7f, frame -> {
            shadows.setMaxFaceSize(256);
            float x = 1.85f - 0.002f * Math.max(0, frame - SETTLE);
            look(x, 1f, 0.8f, x, 0f, 0f);
        });
        assertTrue(result[1] < 0.03, "largest change " + result[1]);
        assertTrue(result[2] < 1.5, "new parts are visible: " + result[2]);
        assertTrue(result[3] >= 5, "no new parts: " + result[3]);
    }

    /** Finer parts of a place that comes into view must not pop in, if the lamp has others already. */
    @Test
    void shadowsStayCalmAfterTheCameraTurns() throws Exception {
        middle = 1.65f;
        int turned = SETTLE + 8;
        int[] before = {0};
        double[] result = measureMotion("turning", turned, turned + 60, 0.7f, frame -> {
            shadows.setMaxFaceSize(256);
            float angle = FastMath.HALF_PI * Math.max(0f, 1f - Math.max(0, frame - SETTLE) / 8f);
            before[0] = frame == SETTLE ? shadows.getTileCount() : before[0];
            look(1.65f, 1f, 0.8f, 1.65f - 1.28f * FastMath.sin(angle), 0f, 0.8f - 0.8f * FastMath.cos(angle));
        });
        assertTrue(before[0] > 5, "no parts before: " + before[0]);
        assertTrue(result[3] >= 1, "no new parts: " + result[3]);
        assertTrue(result[1] < 0.03, "largest change " + result[1]);
    }

    /** Close to the ground, whole maps are much too coarse for a lamp. */
    @Test
    void finerPartsMakeShadowsSharper() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> {
            // Hard shadows, because parts are not needed for those that are very soft.
            shadows.setLampRadius(0f);
            look(1.3f, 0.15f, 0.65f, 1.3f, 0f, 0.4f);
            shadows.setTiled(false);
            shadows.setMapSize(16384);
            shadows.setMaxFaceSize(4096);
            shadows.setDetail(4f);
        });
        steps.add(app -> {
            shadows.setMapSize(4096);
            shadows.setMaxFaceSize(1024);
            shadows.setDetail(1f);
        });
        steps.add(app -> shadows.setTiled(true));
        for (int i = 0; i < 160; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> {
            shadows.setFacesPerFrame(10000);
            shadows.refresh();
        });
        List<HdrRenderer.Frame> frames = new ArrayList<>();
        int[] next = {0};
        int[] rendered = {0};
        HdrRenderer.render(WIDTH, HEIGHT, this::setUpLamp, steps, frame -> {
            int index = next[0]++;
            if (index < 2 || index >= steps.size() - 20) {
                frames.add(frame);
                rendered[0] += index > 2 && index < steps.size() - 1 ? shadows.getRenderedTiles() : 0;
            }
        });
        HdrRenderer.Frame last = frames.get(frames.size() - 2);
        frames.get(0).save("lamp-shadows-parts-reference", 1f);
        frames.get(1).save("lamp-shadows-parts-none", 1f);
        last.save("lamp-shadows-parts", 1f);
        double before = getDifference(frames.get(1), frames.get(0));
        double after = getDifference(last, frames.get(0));
        double change = 0;
        for (int i = 3; i < frames.size() - 1; i++) {
            for (int j = 1; j < last.rgba.length; j += 4) {
                change = Math.max(change, Math.abs(frames.get(i).rgba[j] - frames.get(i - 1).rgba[j]));
            }
        }
        System.out.printf("measure finer parts: difference %.5f, without %.5f, change of a still picture %.4f, "
                + "%d parts, %d rendered again%n", after, before, change, shadows.getTileCount(), rendered[0]);
        assertTrue(after < before * 0.5, "difference " + after + ", without finer parts " + before);
        assertTrue(change < 0.01, "a still picture changes: " + change);
        assertArrayEquals(frames.get(frames.size() - 1).rgba, last.rgba, "kept parts differ from new ones");
    }

    @Test
    void shadowsMoveSteadilyWithTheLamp() throws Exception {
        double[] result = measureMotion("moving-lamp", 0, 40, 3f, frame -> {
            look(0f, 4f, 3f, 0f, 0f, 0f);
            ((PointLight) root.getLocalLightList().get(0)).setPosition(
                    new Vector3f(frame * 0.0005f, 3f, frame * 0.0003f));
        });
        assertTrue(result[0] < 0.03, "flicker " + result[0]);
        assertTrue(result[1] < 0.15, "largest change " + result[1]);
    }

    @Test
    void shadowsMoveSteadilyWithObjects() throws Exception {
        for (boolean close : new boolean[]{false, true}) {
            middle = close ? 1.25f : 0f;
            String name = "moving-object" + (close ? "-close" : "");
            double[] result = measureMotion(name, 0, 120, close ? 1f : 3f, frame -> {
                if (close) {
                    look(middle, 1f, 0.8f, middle, 0f, 0f);
                } else {
                    look(0f, 4f, 3f, 0f, 0f, 0f);
                }
                root.getChild(1).move(0.0007f, 0f, 0.0004f);
            });
            assertTrue(result[0] < 0.03, "flicker " + result[0]);
            assertTrue(result[1] < 0.15, "largest change " + result[1]);
        }
    }

    /** Maps that are kept must give exactly the same picture as new ones. */
    @Test
    void keptMapsHaveTheSameShadows() throws Exception {
        int[] faces = new int[7];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        // The faces are counted one frame later.
        steps.add(app -> look(0f, 4f, 3f, 0f, 0f, 0f));
        steps.add(app -> { });
        steps.add(app -> {
            faces[0] = shadows.getRenderedFaces();
            root.getChild(5).move(0.4f, 0f, 0.1f);
        });
        steps.add(app -> {
            faces[1] = shadows.getRenderedFaces();
            shadows.refresh();
        });
        steps.add(app -> {
            faces[2] = shadows.getRenderedFaces();
            root.detachChildAt(8);
        });
        steps.add(app -> shadows.refresh());
        // The lamp is out of the view, while an object moves.
        steps.add(app -> look(0f, 4f, 40f, 0f, 4f, 80f));
        steps.add(app -> {
            faces[3] = shadows.getRenderedFaces();
            root.getChild(3).move(0f, 0f, 0.3f);
        });
        steps.add(app -> look(0f, 4f, 3f, 0f, 0f, 0f));
        steps.add(app -> {
            faces[4] = shadows.getRenderedFaces();
            shadows.refresh();
        });
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUpLamp, steps);
        assertEquals(0, faces[0], "nothing has changed");
        assertTrue(faces[1] > 0 && faces[1] < 6, "faces around the moved object: " + faces[1]);
        assertEquals(6, faces[2], "faces after refresh()");
        assertEquals(0, faces[3], "the lamp is not visible");
        assertTrue(faces[4] > 0 && faces[4] < 6, "faces around the object that moved out of view: " + faces[4]);
        assertArrayEquals(frames.get(3).rgba, frames.get(2).rgba, "a moved object");
        assertArrayEquals(frames.get(5).rgba, frames.get(4).rgba, "a removed object");
        assertArrayEquals(frames.get(9).rgba, frames.get(8).rgba, "a lamp that was out of the view");
        assertTrue(getDifference(frames.get(0), frames.get(3)) > 1e-4, "moving changed nothing");
        assertTrue(getDifference(frames.get(3), frames.get(5)) > 1e-4, "removing changed nothing");
    }

    /** The width of a soft edge follows from the size of the lamp and the height of the edge. */
    @Test
    void edgesGetSofterWithDistance() throws Exception {
        float[] heights = {0.3f, 0.6f, 1.2f, 1.6f};
        float lampHeight = 4f;
        float radius = 0.1f;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        Geometry[] plate = new Geometry[1];
        for (float height : heights) {
            // The edge of its shadow is always at 0.
            steps.add(app -> plate[0].setLocalTranslation(-5f, height + 0.0005f, 0f));
        }
        float viewWidth = 0.6f;
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            matDef = PHONG;
            setUp(app, new DeferredLighting());
            add(app, new Box(30f, 0.1f, 30f), ColorRGBA.White, 0f, -0.1f, 0f);
            root.addLight(new PointLight(new Vector3f(0f, lampHeight, 0f), ColorRGBA.White.mult(2f), 20f));
            shadows.setLampRadius(radius);
            plate[0] = add(app, new Box(5f, 0.0005f, 5f), ColorRGBA.White, 0f, 1f, 0f);
            camera.setLocation(new Vector3f(0f, 0.2f, 0f));
            camera.lookAtDirection(new Vector3f(0f, -1f, 0f), Vector3f.UNIT_Z);
            camera.setParallelProjection(true);
            float half = viewWidth / 2f;
            camera.setFrustum(0f, 30f, -half, half, half * HEIGHT / WIDTH, -half * HEIGHT / WIDTH);
        }, steps);
        for (int i = 0; i < heights.length; i++) {
            HdrRenderer.Frame frame = frames.get(i);
            frame.save("lamp-shadows-soft-" + i, 1f);
            float lit = Math.max(frame.get(5, HEIGHT / 2, 1), frame.get(WIDTH - 5, HEIGHT / 2, 1));
            int soft = 0;
            float step = 0f;
            for (int x = 1; x < WIDTH; x++) {
                float light = frame.get(x, HEIGHT / 2, 1) / lit;
                soft += light > 0.1f && light < 0.9f ? 1 : 0;
                step = Math.max(step, Math.abs(light - frame.get(x - 1, HEIGHT / 2, 1) / lit));
            }
            // 80% of the light of a round lamp comes through this part of the edge.
            double expected = 2 * radius * heights[i] / (lampHeight - heights[i]) * 0.687;
            double width = soft * viewWidth / WIDTH;
            System.out.printf("measure softness at height %.1f: %.4f, expected %.4f, largest step %.3f%n",
                    heights[i], width, expected, step);
            assertEquals(expected, width, expected * 0.15 + 0.012, "softness at height " + heights[i]);
        }
    }

    private void setUpManyLamps(SimpleApplication app) {
        matDef = PHONG;
        setUp(app, new DeferredLighting());
        add(app, new Box(60f, 0.1f, 60f), ColorRGBA.White, 0f, -0.1f, 0f);
        for (int i = 0; i < 400; i++) {
            float x = i % 20 * 2f - 19f;
            float z = 5f - i / 20 * 2f;
            Mesh mesh = i % 2 == 0 ? new Sphere(16, 24, 0.3f) : new Box(0.2f, 0.5f, 0.2f);
            add(app, mesh, ColorRGBA.White, x, 0.5f, z);
            if (i % 4 == 0) {
                root.addLight(new PointLight(new Vector3f(x + 1f, 1.5f, z + 0.7f),
                        new ColorRGBA(0.3f + i % 5 * 0.15f, 0.5f, 0.9f - i % 7 * 0.1f, 1f), 4f));
            }
        }
        look(0f, 9f, 16f, 0f, 0f, -8f);
    }

    /** All 100 lamps get shadows, and moving all of them stays within the limit. */
    @Test
    void hundredLampsShareTheTexture() throws Exception {
        int[] most = {0};
        int[] first = {0};
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> { });
        for (int i = 0; i < 25; i++) {
            int frame = i;
            steps.add(app -> {
                if (frame == 0) {
                    first[0] = shadows.getRenderedFaces();
                } else {
                    most[0] = Math.max(most[0], shadows.getRenderedFaces());
                }
                for (Light light : root.getLocalLightList()) {
                    PointLight lamp = (PointLight) light;
                    lamp.setPosition(lamp.getPosition().add(0.02f, 0f, 0.01f));
                }
            });
        }
        // Then all catch up.
        for (int i = 0; i < 160; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> {
            assertEquals(0, shadows.getRenderedFaces(), "still rendering");
            shadows.setFacesPerFrame(10000);
            shadows.refresh();
        });
        steps.add(app -> graph.setTechnique(RenderSlots.SHADOWS, null));
        List<HdrRenderer.Frame> kept = new ArrayList<>();
        int[] next = {0};
        HdrRenderer.render(WIDTH, HEIGHT, this::setUpManyLamps, steps, frame -> {
            int index = next[0]++;
            if (index == 0 || index == 25 || index >= 185) {
                frame.saveUnchecked("lamp-shadows-hundred-" + index, 1f);
                kept.add(frame);
            }
        });
        System.out.printf("measure hundred lamps: %d faces in the first frame, then at most %d, shadows %.4f%n",
                first[0], most[0], getDifference(kept.get(2), kept.get(4)));
        assertTrue(first[0] > 400, "faces in the first frame: " + first[0]);
        assertTrue(most[0] > 25 && most[0] < 32 + 6, "faces in a frame: " + most[0]);
        assertArrayEquals(kept.get(3).rgba, kept.get(2).rgba, "after catching up");
        assertTrue(getDifference(kept.get(2), kept.get(4)) > 0.002, "no shadows");
    }

    /** Only relative numbers, because there is no real graphics hardware here. */
    @Test
    void keepingMapsSavesTime() throws Exception {
        int frames = 12;
        double[] times = new double[3];
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        long[] last = {0};
        for (int mode = 0; mode < 3; mode++) {
            for (int i = 0; i < frames; i++) {
                int m = mode;
                int frame = i;
                steps.add(app -> {
                    if (frame == 0) {
                        shadows.setFacesPerFrame(10000);
                        graph.setTechnique(RenderSlots.SHADOWS, m == 2 ? null : shadows);
                    } else if (m == 1) {
                        shadows.refresh();
                    }
                    last[0] = System.nanoTime();
                });
            }
        }
        int[] next = {0};
        HdrRenderer.render(WIDTH, HEIGHT, this::setUpManyLamps, steps, frame -> {
            int index = next[0]++;
            if (index % frames > 2) {
                times[index / frames] += (System.nanoTime() - last[0]) * 1e-6 / (frames - 3);
            }
        });
        System.out.printf("measure time: kept maps %.0f, new maps in every frame %.0f, no shadows %.0f%n",
                times[0], times[1], times[2]);
        assertTrue(times[0] < times[1], "keeping maps saves nothing");
    }
}
