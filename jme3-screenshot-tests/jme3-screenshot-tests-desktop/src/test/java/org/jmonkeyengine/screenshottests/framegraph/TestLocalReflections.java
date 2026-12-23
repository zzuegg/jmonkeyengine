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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.bounding.BoundingBox;
import com.jme3.environment.FastLightProbeFactory;
import com.jme3.light.AreaLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.OrientedBoxProbeArea;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.RayTracedReflections;
import com.jme3.post.technique.ScreenSpaceReflections;
import com.jme3.post.technique.SubsurfaceScattering;
import com.jme3.renderer.Caps;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.framegraph.technique.LocalReflections;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.visibility.VisibilityBuffer;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.system.AppSettings;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Checks the reflections of rooms: against the light probes of single objects, against a
 * mirrored copy of a room, and for edges, jumps and flicker in motion.
 *
 * <p>There are two rooms side by side, one with warm and one with cold colors, with a door
 * between them. All walls glow by themselves, so that every way to draw them looks the same.
 */
@Tag("integration")
class TestLocalReflections {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    private static final ColorRGBA[] WARM = {new ColorRGBA(0.9f, 0.1f, 0.05f, 1f), new ColorRGBA(0.8f, 0.4f, 0.05f, 1f)};
    private static final ColorRGBA[] COLD = {new ColorRGBA(0.05f, 0.1f, 0.9f, 1f), new ColorRGBA(0.05f, 0.6f, 0.7f, 1f)};

    /** The walls, which the light probes see. */
    private Node walls;
    private Node things;
    private LightProbe warm;
    private LightProbe cold;

    private static Geometry add(SimpleApplication app, Node parent, Mesh mesh, ColorRGBA color, ColorRGBA glow,
            float metallic, float roughness) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", metallic);
        material.setFloat("Roughness", roughness);
        if (glow != null) {
            material.setColor("Emissive", glow);
            material.setFloat("EmissivePower", 0f);
            material.setFloat("EmissiveIntensity", 1f);
        }
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        parent.attachChild(geometry);
        return geometry;
    }

    private void addWall(SimpleApplication app, float x, float y, float z, float ex, float ey, float ez,
            ColorRGBA glow) {
        add(app, walls, new Box(ex, ey, ez), ColorRGBA.Black, glow, 0f, 1f).setLocalTranslation(x, y, z);
    }

    /** Adds a room without the side with the door. */
    private void addRoom(SimpleApplication app, float centerX, ColorRGBA[] colors) {
        float side = Math.signum(centerX);
        addWall(app, centerX, 3.05f, 0f, 3f, 0.05f, 3f, ColorRGBA.White.mult(0.8f));
        for (int i = 0; i < 6; i++) {
            ColorRGBA color = colors[i % 2].mult(1f - 0.1f * i);
            addWall(app, centerX - 2.5f + i, 1.5f, -3.05f, 0.5f, 1.5f, 0.05f, color);
            addWall(app, centerX - 2.5f + i, 1.5f, 3.05f, 0.5f, 1.5f, 0.05f, colors[(i + 1) % 2]);
            addWall(app, centerX + side * 3.05f, 1.5f, -2.5f + i, 0.05f, 1.5f, 0.5f, color);
        }
        // The wall with the door
        for (int s = -1; s <= 1; s += 2) {
            addWall(app, side * 0.05f, 1.5f, s * 1.8f, 0.05f, 1.5f, 1.2f, colors[0].mult(0.5f));
        }
        addWall(app, side * 0.05f, 2.6f, 0f, 0.05f, 0.4f, 0.6f, colors[1].mult(0.5f));
        addWall(app, centerX, -0.05f, 0f, 3f, 0.05f, 3f, colors[1].mult(0.2f));
    }

    private LightProbe bake(SimpleApplication app, float centerX) {
        return LocalReflections.createRoomProbe(app.getRenderManager(), app.getAssetManager(),
                new BoundingBox(new Vector3f(centerX, 1.5f, 0f), 2.95f, 1.5f, 3f), walls);
    }

    private void setUp(SimpleApplication app, boolean floors) {
        walls = new Node("Walls");
        things = new Node("Things");
        addRoom(app, -3f, WARM);
        addRoom(app, 3f, COLD);
        walls.updateGeometricState();
        // The areas end at the walls, which are 0.2 thick.
        warm = bake(app, -3.05f);
        cold = bake(app, 3.05f);
        app.getRootNode().attachChild(walls);
        app.getRootNode().attachChild(things);
        if (floors) {
            // One object in both rooms, which sees a green sky everywhere else.
            Geometry floor = add(app, things, new Box(6f, 0.01f, 3f), ColorRGBA.White, null, 1f, 0f);
            floor.setLocalTranslation(0f, 0.01f, 0f);
            Node sky = new Node("Sky");
            Geometry globe = add(app, sky, new Sphere(16, 16, 20f), ColorRGBA.Black, ColorRGBA.Green, 0f, 1f);
            globe.getMaterial().getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
            sky.updateGeometricState();
            LightProbe skyProbe = FastLightProbeFactory.makeProbe(app.getRenderManager(), app.getAssetManager(), 64,
                    new Vector3f(0f, 1f, 0f), 0.05f, 50f, sky);
            skyProbe.getArea().setRadius(1000f);
            app.getRootNode().addLight(skyProbe);
        }
        app.getRootNode().addLight(warm);
        app.getRootNode().addLight(cold);
    }

    private Geometry addFloor(SimpleApplication app, float x, float roughness) {
        Geometry floor = add(app, things, new Box(3f, 0.01f, 3f), ColorRGBA.LightGray, null, 1f, roughness);
        floor.setLocalTranslation(x, 0.01f, 0f);
        return floor;
    }

    private static LocalReflections setPipeline(SimpleApplication app, boolean local) {
        FrameGraph graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        LocalReflections reflections = local ? new LocalReflections() : null;
        if (local) {
            graph.setTechnique(RenderSlots.LOCAL_REFLECTIONS, reflections);
        }
        app.getViewPort().setPipeline(graph);
        return reflections;
    }

    private static void makeTransparent(Geometry geometry) {
        geometry.setQueueBucket(RenderQueue.Bucket.Transparent);
        geometry.getMaterial().getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
    }

    private static void look(SimpleApplication app, Vector3f from, Vector3f to) {
        app.getCamera().setFrustumPerspective(65f, (float) WIDTH / HEIGHT, 0.05f, 100f);
        app.getCamera().setLocation(from);
        app.getCamera().lookAt(to, Vector3f.UNIT_Y);
    }

    private static List<Consumer<SimpleApplication>> wait(int frames) {
        return Collections.nCopies(frames, app -> { });
    }

    private static double getDifference(Frame a, Frame b) {
        double sum = 0;
        for (int i = 0; i < a.rgba.length; i++) {
            if (i % 4 != 3) {
                sum += Math.abs(a.rgba[i] - b.rgba[i]);
            }
        }
        return sum / (a.width * a.height * 3);
    }

    /** With a single probe, everything must look as with the light probe of the object. */
    @Test
    void singleProbeLooksTheSame() throws Exception {
        List<Frame> pictures = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            int variant = i;
            List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app, false);
                app.getRootNode().removeLight(cold);
                look(app, new Vector3f(-5.5f, 1.8f, 2.7f), new Vector3f(-2.4f, 0.8f, -1f));
                addFloor(app, -3f, 0.3f);
                for (int j = 0; j < 5; j++) {
                    add(app, things, new Sphere(48, 48, 0.4f), ColorRGBA.LightGray, null, j % 2, 0.02f + 0.24f * j)
                            .setLocalTranslation(-5f + j, 0.6f, -1f);
                }
                if (variant < 2) {
                    setPipeline(app, variant == 1);
                } else {
                    things.setCullHint(Node.CullHint.Always);
                    setPipeline(app, false);
                }
            }, wait(3));
            pictures.add(frames.get(2));
            frames.get(2).save("local-single-" + i, 1f);
        }
        double difference = getDifference(pictures.get(0), pictures.get(1));
        double visible = getDifference(pictures.get(0), pictures.get(2));
        System.out.println("difference single probe " + difference + ", objects themselves " + visible);
        assertTrue(visible > 0.02, "The objects are not visible: " + visible);
        assertTrue(difference < 0.006, "Differs from the light probe of the object: " + difference);
    }

    /** Each room must reflect itself, like an opening to a mirrored copy of both. */
    @Test
    void roomsReflectThemselves() throws Exception {
        List<Frame> pictures = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            int variant = i;
            List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app, variant != 2);
                if (variant == 2) {
                    // The rooms again, upside down, seen through the floors.
                    for (int j = walls.getQuantity() - 1; j >= 0; j--) {
                        if (walls.getChild(j).getLocalTranslation().y < 0f) {
                            walls.detachChildAt(j);
                        }
                    }
                    Node copy = (Node) walls.clone();
                    copy.setLocalScale(1f, -1f, 1f);
                    app.getRootNode().attachChild(copy);
                }
                look(app, new Vector3f(-5.8f, 2.2f, 0.4f), new Vector3f(0f, 0.6f, 0f));
                setPipeline(app, variant == 0 || variant == 3);
                if (variant >= 3) {
                    ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.REFLECTIONS,
                            new ScreenSpaceReflections());
                }
            }, wait(variant < 3 ? 3 : 30));
            pictures.add(frames.get(frames.size() - 1));
            pictures.get(i).save("local-rooms-" + i, 1f);
        }
        double local = getDifference(pictures.get(0), pictures.get(2));
        double object = getDifference(pictures.get(1), pictures.get(2));
        double localScreen = getDifference(pictures.get(3), pictures.get(2));
        double objectScreen = getDifference(pictures.get(4), pictures.get(2));
        System.out.println("difference with screen space reflections " + localScreen + ", with probes of objects "
                + objectScreen);
        assertTrue(objectScreen > 3 * localScreen, "Screen space reflections do not use the rooms: " + localScreen);
        assertTrue(localScreen < 0.02, "Screen space reflections differ from the mirrored rooms: " + localScreen);
        System.out.println("difference to mirrored rooms " + local + ", with probes of objects " + object);
        assertTrue(object > 3 * local, "Not better than the probes of the object: " + local + ", " + object);
        assertTrue(local < 0.02, "Differs from the mirrored rooms: " + local);
    }

    /**
     * Balls behind the camera, which reflect their own rooms, seen in a ray traced mirror. A
     * camera at the place of its mirror image shows what is right.
     */
    @Test
    void rayTracedMirrorShowsRooms() throws Exception {
        Assumptions.assumeTrue(AppSettings.LWJGL_VULKAN.equals(System.getProperty("jme.screenshot.renderer")));
        int still = 30;
        int count = 60;
        List<List<Frame>> pictures = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            int variant = i;
            boolean mirrored = variant < 2;
            float x = mirrored ? -3.5f : -7.5f;
            float side = mirrored ? -1f : 1f;
            List<Consumer<SimpleApplication>> steps = new ArrayList<>(wait(still));
            for (int j = still; j < count; j++) {
                float z = -0.4f + 0.02f * (j - still);
                steps.add(app -> app.getCamera().setLocation(new Vector3f(x, 1.6f, z)));
            }
            pictures.add(HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app, false);
                // Without the wall between the rooms, more of the other one is visible.
                for (int j = walls.getQuantity() - 1; j >= 0; j--) {
                    if (Math.abs(walls.getChild(j).getLocalTranslation().x) < 0.1f) {
                        walls.detachChildAt(j);
                    }
                }
                addFloor(app, -3f, 0.4f);
                addFloor(app, 3f, 0.4f);
                // Other probes far away, so that there are more than an object can use.
                app.getRootNode().removeLight(warm);
                app.getRootNode().removeLight(cold);
                addProbes(app.getRootNode(), 3);
                app.getRootNode().addLight(warm);
                app.getRootNode().addLight(cold);
                for (int j = 0; j < 4; j++) {
                    add(app, things, new Sphere(48, 48, 0.7f), ColorRGBA.LightGray, null, j % 2, 0.3f + 0.2f * j)
                            .setLocalTranslation(-1.6f + 1.2f * j, 1.3f + 0.1f * j, -2f + 1.3f * j);
                }
                if (mirrored) {
                    Geometry mirror = add(app, things, new Quad(6f, 3f), ColorRGBA.White, null, 1f, 0f);
                    mirror.setLocalTranslation(-5.5f, 0f, 3f);
                    mirror.rotate(0f, FastMath.HALF_PI, 0f);
                }
                look(app, new Vector3f(x, 1.6f, -0.4f), new Vector3f(x + side, 1.6f, -0.4f));
                if (!mirrored) {
                    // Without what is behind the mirror
                    app.getCamera().setFrustumPerspective(65f, (float) WIDTH / HEIGHT, 2f, 100f);
                }
                setPipeline(app, variant != 1);
                if (mirrored) {
                    ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.REFLECTIONS,
                            new RayTracedReflections());
                }
            }, steps));
        }
        double local = 0;
        double object = 0;
        double noise = 0;
        for (int i = still - 1; i < count; i++) {
            Frame expected = flip(pictures.get(2).get(i));
            local = Math.max(local, getDifference(pictures.get(0).get(i), expected));
            object = Math.max(object, getDifference(pictures.get(1).get(i), expected));
        }
        for (int i = still - 8; i < still; i++) {
            noise = Math.max(noise, getDifference(pictures.get(0).get(i - 1), pictures.get(0).get(i)));
        }
        for (int i : new int[]{still - 1, count - 1}) {
            pictures.get(0).get(i).save("local-traced-" + i, 1f);
            pictures.get(1).get(i).save("local-traced-objects-" + i, 1f);
            flip(pictures.get(2).get(i)).save("local-traced-expected-" + i, 1f);
        }
        String values = local + ", without rooms " + object + ", noise " + noise;
        System.out.println("difference of the ray traced mirror " + values);
        assertTrue(object > 2 * local, "Not better than without rooms: " + values);
        assertTrue(local < 0.02, "The mirror shows something else: " + values);
        assertTrue(noise < 0.002, "The mirror flickers: " + values);
    }

    /** Mirrors a picture from left to right. */
    private static Frame flip(Frame frame) {
        Frame result = new Frame(frame.width, frame.height);
        for (int i = 0; i < result.rgba.length; i++) {
            int x = i / 4 % frame.width;
            result.rgba[i] = frame.rgba[i + 4 * (frame.width - 1 - 2 * x)];
        }
        return result;
    }

    /** A camera that walks from room to room must not see reflections that jump. */
    @Test
    void walkThroughDoor() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>(wait(3));
        int count = 160;
        for (int i = 0; i < count; i++) {
            float x = -2f + 4f * i / (count - 1);
            steps.add(app -> look(app, new Vector3f(x, 1.6f, 0.1f), new Vector3f(x + 3f, 0.4f, 0f)));
        }
        double[][] changes = new double[3][];
        for (int variant = 0; variant < 3; variant++) {
            boolean local = variant != 1;
            boolean forward = variant == 2;
            List<Frame> frames = HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
                setUp(app, true);
                look(app, new Vector3f(-2f, 1.6f, 0.1f), new Vector3f(1f, 0.4f, 0f));
                if (!local) {
                    // Only the walls move
                    things.setCullHint(Node.CullHint.Always);
                }
                setPipeline(app, local);
                if (forward) {
                    FrameGraph graph = (FrameGraph) app.getViewPort().getPipeline();
                    graph.setTechnique(RenderSlots.GEOMETRY, null);
                    graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting());
                    add(app, things, new Box(4f, 0.02f, 0.5f), ColorRGBA.LightGray, null, 1f, 0.2f)
                            .setLocalTranslation(0f, 0.3f, 0.6f);
                    makeTransparent((Geometry) things.getChild(things.getQuantity() - 1));
                }
            }, steps);
            changes[variant] = new double[count - 1];
            for (int i = 1; i < count; i++) {
                changes[variant][i - 1] = getDifference(frames.get(i + 2), frames.get(i + 3));
            }
            for (int i = 0; local && i < 4; i++) {
                frames.get(3 + 53 * i).save("local-door-" + variant + i, 1f);
            }
        }
        // A jump is a change that is much larger than those before and after it.
        double jump = 0;
        double forwardJump = 0;
        double wallJump = 0;
        for (int i = 2; i < count - 3; i++) {
            jump = Math.max(jump, getJump(changes[0], i));
            wallJump = Math.max(wallJump, getJump(changes[1], i));
            forwardJump = Math.max(forwardJump, getJump(changes[2], i));
        }
        System.out.println("jumps in the door " + jump + ", with Forward+ " + forwardJump + ", walls alone " + wallJump);
        assertTrue(jump < 0.003, "Something jumps: " + jump);
        assertTrue(forwardJump < 0.003, "Something jumps with Forward+: " + forwardJump);
    }

    private static double getJump(double[] changes, int i) {
        return changes[i] - Math.max(Math.max(changes[i - 2], changes[i - 1]), Math.max(changes[i + 1], changes[i + 2]));
    }

    /** A turning ball without texture must look the same all the time, also at the seams. */
    @Test
    void turningBallIsSteady() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>(wait(3));
        for (int i = 0; i < 40; i++) {
            // The camera turns with the scene: only the place in the maps changes.
            float angle = i * FastMath.TWO_PI / 40;
            steps.add(app -> {
                Quaternion rotation = new Quaternion().fromAngleAxis(angle, Vector3f.UNIT_Y);
                look(app, new Vector3f(-3f, 1.5f, 0f).add(rotation.mult(new Vector3f(0f, 0.3f, 1.4f))),
                        new Vector3f(-3f, 1.5f, 0f));
            });
        }
        double[] errors = new double[2];
        for (int i = 0; i < 2; i++) {
            float roughness = i * 0.5f;
            List<List<Frame>> pictures = new ArrayList<>();
            for (int variant = 0; variant < 2; variant++) {
                boolean local = variant == 0;
                pictures.add(HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
                    setUp(app, false);
                    app.getRootNode().removeLight(cold);
                    add(app, things, new Sphere(64, 64, 0.6f), ColorRGBA.White, null, 1f, roughness)
                            .setLocalTranslation(-3f, 1.5f, 0f);
                    // Without the technique, these would change the group that is lit by deferred lighting.
                    for (int j = walls.getQuantity() - 1; j >= 0; j--) {
                        if (walls.getChild(j).getLocalTranslation().x > 0f) {
                            walls.detachChildAt(j);
                        }
                    }
                    setPipeline(app, local);
                }, steps));
                pictures.get(variant).get(13).save("local-ball-" + i + variant, 1f);
            }
            for (int j = 3; j < 43; j++) {
                errors[i] = Math.max(errors[i], getDifference(pictures.get(0).get(j), pictures.get(1).get(j)));
            }
        }
        System.out.println("difference turning ball smooth " + errors[0] + ", rough " + errors[1]);
        assertTrue(errors[0] < 0.004, "Seams on the smooth ball: " + errors[0]);
        assertTrue(errors[1] < 0.003, "Seams on the rough ball: " + errors[1]);
    }

    /** A still picture must not change, and a probe that is made again must be used. */
    @Test
    void takesOverNewProbes() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>(wait(5));
        steps.add(app -> {
            for (int i = 0; i < walls.getQuantity(); i++) {
                if (walls.getChild(i).getLocalTranslation().x < 0f) {
                    ((Geometry) walls.getChild(i)).getMaterial().setColor("Emissive", ColorRGBA.Magenta);
                }
            }
            LightProbe probe = bake(app, -3.05f);
            warm.setPrefilteredMap(probe.getPrefilteredEnvMap());
            warm.setShCoeffs(probe.getShCoeffs());
            walls.setCullHint(Node.CullHint.Always);
        });
        steps.addAll(wait(4));
        List<Frame> frames = HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
            setUp(app, true);
            look(app, new Vector3f(-5.5f, 1.8f, 2.7f), new Vector3f(-3f, 0f, 0f));
            setPipeline(app, true);
        }, steps);
        frames.get(9).save("local-again", 1f);
        assertEquals(0.0, getDifference(frames.get(2), frames.get(4)), 1e-6);
        double[] sums = new double[3];
        for (int c = 0; c < 3; c++) {
            sums[c] = frames.get(9).measure(c)[0];
        }
        System.out.println("difference new probe " + sums[0] + " " + sums[1] + " " + sums[2]);
        assertTrue(sums[0] > 1000 && sums[0] > 3 * sums[1], "The new light probe is not used");
    }

    /** The visibility buffer fills the same G-buffer in another way. */
    @Test
    void worksWithVisibilityBuffer() throws Exception {
        List<List<Frame>> pictures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            boolean visibility = i == 1;
            pictures.add(HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
                setUp(app, true);
                look(app, new Vector3f(-5.8f, 2.2f, 0.4f), new Vector3f(0f, 0.6f, 0f));
                setPipeline(app, true);
                if (visibility) {
                    VisibilityBuffer buffer = new VisibilityBuffer();
                    assumeTrue(buffer.isSupported(app.getRenderer()), "no visibility buffer");
                    ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.GEOMETRY, buffer);
                }
            }, wait(3)));
        }
        // Also in the first frame
        for (int i = 0; i < 3; i += 2) {
            double difference = getDifference(pictures.get(0).get(i), pictures.get(1).get(i));
            System.out.println("difference to the visibility buffer " + difference);
            assertEquals(0.0, difference, 0.002);
        }
    }

    /** Forward+ and transparent objects must look the same as with deferred lighting. */
    @Test
    void forwardObjectsLookTheSame() throws Exception {
        boolean[] slang = {true, false};
        for (boolean useSlang : slang) {
            for (int scene = 0; scene < 2; scene++) {
                boolean allTechniques = scene == 1;
                List<Frame> pictures = new ArrayList<>();
                for (int i = 0; i < 4; i++) {
                    int variant = i;
                    List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                        if (!useSlang) {
                            app.getRenderer().getCaps().remove(Caps.Slang);
                        }
                        setUp(app, true);
                        for (int j = 0; j < 4; j++) {
                            // Rough enough to not be changed by the filter of the G-buffer
                            add(app, things, new Sphere(48, 48, 0.4f), ColorRGBA.LightGray, null, j % 2, 0.3f + 0.2f * j)
                                    .setLocalTranslation(-3f + j * 1.4f, 0.6f, -0.6f + 0.2f * j);
                        }
                        look(app, new Vector3f(-5.8f, 2.2f, 0.4f), new Vector3f(0f, 0.6f, 0f));
                        setPipeline(app, variant != 3);
                        FrameGraph graph = (FrameGraph) app.getViewPort().getPipeline();
                        if (allTechniques) {
                            app.getRootNode().addLight(new PointLight(new Vector3f(-3f, 2.5f, 1f), ColorRGBA.White, 6f));
                            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ProbeGlobalIllumination());
                        }
                        if (variant == 1 || variant == 3) {
                            graph.setTechnique(RenderSlots.GEOMETRY, null);
                            graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting());
                        } else if (variant == 2) {
                            for (int j = 0; j < things.getQuantity(); j++) {
                                makeTransparent((Geometry) things.getChild(j));
                            }
                        }
                    }, wait(allTechniques ? 40 : 3));
                    pictures.add(frames.get(frames.size() - 1));
                    pictures.get(i).save("local-forward-" + useSlang + scene + i, 1f);
                }
                double forward = getDifference(pictures.get(0), pictures.get(1));
                double transparent = getDifference(pictures.get(0), pictures.get(2));
                double without = getDifference(pictures.get(0), pictures.get(3));
                String values = "Forward+ " + forward + ", transparent " + transparent + ", without " + without;
                System.out.println("difference to deferred lighting, Slang " + useSlang + ", all " + allTechniques
                        + ": " + values);
                assertTrue(without > 0.05, "The test shows nothing: " + values);
                assertTrue(forward < 0.005, "Forward+ differs: " + values);
                assertTrue(transparent < 0.005, "Transparent objects differ: " + values);
            }
        }
    }

    /**
     * A corner where four rooms and the area outside meet. The largest room is the last one of
     * them in the lists, and must still get its own light. Bumps of the floor do not change
     * which room it belongs to.
     */
    @Test
    void cornerOfFourRooms() throws Exception {
        List<Frame> pictures = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            int variant = i;
            List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                if (variant % 3 == 1) {
                    app.getRenderer().getCaps().remove(Caps.Slang);
                }
                setUp(app, true);
                walls.detachAllChildren();
                Node root = app.getRootNode();
                root.removeLight(warm);
                root.removeLight(cold);
                for (int j = 0; j < 4; j++) {
                    // The walls are 0.1 thick. The rooms get a little larger from one to the next.
                    float size = 2f + 0.1f * j;
                    LightProbe probe = new LightProbe();
                    LightProbe source = j == 3 ? warm : cold;
                    probe.setPrefilteredMap(source.getPrefilteredEnvMap());
                    probe.setNbMipMaps(source.getNbMipMaps());
                    probe.setShCoeffs(source.getShCoeffs());
                    probe.setAreaType(LightProbe.AreaType.OrientedBox);
                    ((OrientedBoxProbeArea) probe.getArea()).setExtent(new Vector3f(size, 1.5f, size));
                    probe.setPosition(new Vector3f((j % 2 == 0 ? -1f : 1f) * (size + 0.05f), 1.5f,
                            (j < 2 ? -1f : 1f) * (size + 0.05f)));
                    probe.setReady(true);
                    root.addLight(probe);
                }
                if (variant > 2) {
                    Geometry floor = (Geometry) things.getChild(0);
                    MikktspaceTangentGenerator.generate(floor);
                    floor.getMaterial().setTexture("NormalMap",
                            app.getAssetManager().loadTexture("Textures/Terrain/BrickWall/BrickWall_normal.jpg"));
                    floor.getMaterial().setFloat("Roughness", 0.3f);
                }
                look(app, new Vector3f(0.8f, 1.2f, 1.2f), new Vector3f(0f, 0f, 0f));
                setPipeline(app, true);
                if (variant != 2) {
                    FrameGraph graph = (FrameGraph) app.getViewPort().getPipeline();
                    graph.setTechnique(RenderSlots.GEOMETRY, null);
                    graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting());
                }
            }, wait(3));
            pictures.add(frames.get(2));
            frames.get(2).save("local-corner-" + i, 1f);
        }
        double languages = getDifference(pictures.get(0), pictures.get(1));
        double deferred = getDifference(pictures.get(0), pictures.get(2));
        double bumps = getDifference(pictures.get(3), pictures.get(4));
        System.out.println("difference in the corner, GLSL " + languages + ", deferred " + deferred
                + ", GLSL with bumps " + bumps);
        assertTrue(languages < 0.0001, "Slang and GLSL differ: " + languages);
        assertTrue(bumps < 0.0005, "Slang and GLSL differ with a normal map: " + bumps);
        assertTrue(deferred < 0.005, "Forward+ and deferred lighting differ: " + deferred);
    }

    /** The probe of one scene must not light the objects of another one in the same view port. */
    @Test
    void scenesKeepTheirProbes() throws Exception {
        List<Frame> pictures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            boolean local = i == 0;
            List<Frame> frames = HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
                setUp(app, true);
                Node other = new Node("Other");
                for (Light light : app.getRootNode().getLocalLightList()) {
                    other.addLight(light);
                }
                app.getRootNode().getLocalLightList().clear();
                Geometry glass = add(app, other, new Sphere(32, 32, 0.5f), ColorRGBA.LightGray, null, 1f, 0.3f);
                glass.setLocalTranslation(-3f, 1f, 0f);
                makeTransparent(glass);
                other.updateGeometricState();
                app.getViewPort().attachScene(other);
                look(app, new Vector3f(-5.8f, 2.2f, 0.4f), new Vector3f(0f, 0.6f, 0f));
                setPipeline(app, local);
            }, wait(3));
            pictures.add(frames.get(2));
            frames.get(2).save("local-scenes-" + i, 1f);
        }
        double difference = getDifference(pictures.get(0), pictures.get(1));
        System.out.println("difference with a second scene " + difference);
        assertTrue(difference < 0.0001, "Objects take the light probes of another scene: " + difference);
    }

    /** View ports with different probes share a graph, and must not take the texture from each other. */
    @Test
    void severalViewPorts() throws Exception {
        List<List<Frame>> pictures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            boolean several = i == 1;
            pictures.add(HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
                setUp(app, true);
                look(app, new Vector3f(-5.8f, 2.2f, 0.4f), new Vector3f(0f, 0.6f, 0f));
                setPipeline(app, true);
                addProbes(app.getRootNode(), 3);
                if (several) {
                    Node other = new Node("Other");
                    other.attachChild(walls.clone());
                    addProbes(other, 7);
                    other.updateGeometricState();
                    ViewPort view = app.getRenderManager().createPreView("Other", app.getCamera().clone());
                    FrameBuffer target = new FrameBuffer(64, 64, 1);
                    target.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.RGBA8));
                    target.setDepthTarget(FrameBuffer.FrameBufferTarget.newTarget(Image.Format.Depth));
                    view.setOutputFrameBuffer(target);
                    view.setClearFlags(true, true, true);
                    view.attachScene(other);
                    view.setPipeline(app.getViewPort().getPipeline());
                }
            }, wait(20)));
        }
        double difference = 0;
        for (int i = 0; i < 20; i++) {
            difference = Math.max(difference, getDifference(pictures.get(0).get(i), pictures.get(1).get(i)));
        }
        System.out.println("difference with another view port " + difference);
        assertEquals(0.0, difference, 1e-4);
    }

    private void addProbes(Node node, int count) {
        for (int i = 0; i < count; i++) {
            LightProbe probe = new LightProbe();
            probe.setPosition(new Vector3f(-60f + 3f * i, -20f, 0f));
            probe.setPrefilteredMap(cold.getPrefilteredEnvMap());
            probe.setNbMipMaps(cold.getNbMipMaps());
            probe.setShCoeffs(cold.getShCoeffs());
            probe.getArea().setRadius(1f);
            probe.setReady(true);
            node.addLight(probe);
        }
    }

    /** Probes that come back after their copies were lost must not show anything else. */
    @Test
    void probesComeBack() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>(wait(4));
        steps.add(app -> {
            warm.setEnabled(false);
            cold.setEnabled(false);
        });
        steps.add(app -> { });
        steps.add(app -> app.getRenderer().resetGLObjects());
        steps.addAll(wait(3));
        steps.add(app -> {
            warm.setEnabled(true);
            cold.setEnabled(true);
        });
        steps.addAll(wait(200));
        List<Frame> frames = HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
            setUp(app, true);
            look(app, new Vector3f(-5.8f, 2.2f, 0.4f), new Vector3f(0f, 0.6f, 0f));
            setPipeline(app, true).setCopiesPerFrame(1);
        }, steps);
        Frame with = frames.get(3);
        Frame without = frames.get(9);
        double wrong = 0;
        for (int i = 10; i < frames.size(); i++) {
            float[] values = frames.get(i).rgba;
            double sum = 0;
            for (int j = 0; j < values.length; j++) {
                float low = Math.min(with.rgba[j], without.rgba[j]);
                float high = Math.max(with.rgba[j], without.rgba[j]);
                sum += Math.max(0f, Math.max(low - values[j], values[j] - high));
            }
            wrong = Math.max(wrong, sum / values.length);
        }
        double end = getDifference(with, frames.get(frames.size() - 1));
        System.out.println("difference while probes come back " + wrong + ", at the end " + end);
        assertTrue(getDifference(with, without) > 0.05, "The test shows nothing");
        assertEquals(0.0, wrong, 0.003);
        assertEquals(0.0, end, 1e-4);
    }

    /** The last probe is used everywhere, and must show the right side far away from its area. */
    @Test
    void farAwayFromTheOnlyRoom() throws Exception {
        for (int i = 0; i < 2; i++) {
            boolean sphere = i == 1;
            for (float distance : new float[]{4f, 8f, 30f, 300f}) {
                List<Frame> frames = HdrRenderer.render(64, 64, app -> {
                    walls = new Node("Walls");
                    things = new Node("Things");
                    addWall(app, -3.05f, 1.5f, 0f, 0.05f, 1.5f, 3f, ColorRGBA.Green);
                    addWall(app, 3.05f, 1.5f, 0f, 0.05f, 1.5f, 3f, ColorRGBA.Red);
                    walls.updateGeometricState();
                    LightProbe probe = LocalReflections.createRoomProbe(app.getRenderManager(), app.getAssetManager(),
                            new BoundingBox(new Vector3f(0f, 1.5f, 0f), 3f, 1.5f, 3f), walls);
                    if (sphere) {
                        probe.setAreaType(LightProbe.AreaType.Spherical);
                        probe.getArea().setRadius(3f);
                    }
                    app.getRootNode().addLight(probe);
                    app.getRootNode().attachChild(things);
                    add(app, things, new Box(0.1f, 5f, 5f), ColorRGBA.White, null, 1f, 0f)
                            .setLocalTranslation(distance + 0.1f, 1.5f, 0f);
                    look(app, new Vector3f(distance - 1f, 1.5f, 0f), new Vector3f(distance, 1.5f, 0f));
                    setPipeline(app, true);
                }, wait(3));
                Frame frame = frames.get(2);
                float red = frame.get(32, 32, 0);
                float green = frame.get(32, 32, 1);
                System.out.println("difference at " + distance + ", sphere " + sphere + ": red " + red + ", green " + green);
                assertTrue(green > 0.8f && red < 0.1f, "The wrong side at " + distance + ": " + red + ", " + green);
            }
        }
    }

    /** Phones can lose everything that is on the graphics card. */
    @Test
    void survivesLostContext() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>(wait(4));
        steps.add(app -> app.getRenderer().resetGLObjects());
        steps.addAll(wait(2));
        List<Frame> frames = HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
            setUp(app, true);
            look(app, new Vector3f(-5.8f, 2.2f, 0.4f), new Vector3f(0f, 0.6f, 0f));
            setPipeline(app, true);
        }, steps);
        double difference = getDifference(frames.get(3), frames.get(6));
        System.out.println("difference after a lost context " + difference);
        assertEquals(0.0, difference, 1e-4);
    }

    /** All techniques of deferred lighting together must fit into the 16 textures of most hardware. */
    @Test
    void worksWithAllOtherTechniques() throws Exception {
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, true);
            PointLight lamp = new PointLight(new Vector3f(-3f, 2.5f, 1f), ColorRGBA.White, 6f);
            app.getRootNode().addLight(lamp);
            AreaLight panel = new AreaLight(AreaLight.Shape.Rectangle, 1f, 1f);
            panel.setPosition(new Vector3f(3f, 2.9f, 0f));
            panel.setDirection(new Vector3f(0f, -1f, 0f), Vector3f.UNIT_X);
            app.getRootNode().addLight(panel);
            Geometry wax = add(app, things, new Sphere(32, 32, 0.4f), ColorRGBA.White, null, 0f, 0.5f);
            wax.setLocalTranslation(-2f, 0.42f, -1f);
            wax.getMaterial().setFloat("Subsurface", 1f);
            app.getRootNode().setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
            look(app, new Vector3f(-5.8f, 2.2f, 0.4f), new Vector3f(0f, 0.6f, 0f));
            setPipeline(app, true);
            FrameGraph graph = (FrameGraph) app.getViewPort().getPipeline();
            graph.setTechnique(RenderSlots.SHADOWS, new LampShadows());
            GroundTruthAmbientOcclusion occlusion = new GroundTruthAmbientOcclusion();
            occlusion.setBentNormals(true);
            graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, occlusion);
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ProbeGlobalIllumination());
            graph.setTechnique(RenderSlots.SUBSURFACE_SCATTERING, new SubsurfaceScattering());
            graph.setTechnique(RenderSlots.REFLECTIONS, new ScreenSpaceReflections());
        }, wait(60));
        Frame frame = frames.get(59);
        frame.save("local-all", 0.7f);
        double flicker = getDifference(frames.get(55), frame);
        // The floor in front reflects the ceiling and the warm walls, not the green sky.
        double red = 0;
        double green = 0;
        for (int y = 5; y < 90; y++) {
            for (int x = 40; x < WIDTH - 40; x++) {
                red += frame.get(x, y, 0);
                green += frame.get(x, y, 1);
            }
        }
        System.out.println("difference with all techniques, red " + red / green + ", in 4 frames " + flicker);
        assertTrue(red > 1.2 * green, "The rooms are not in the floor: " + red / green);
        assertTrue(flicker < 0.002, "Flickers: " + flicker);
    }

    /** More probes than fit at first: the texture grows, and nothing gets lost. */
    @Test
    void manyProbes() throws Exception {
        List<Frame> pictures = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            boolean many = i == 1;
            List<Consumer<SimpleApplication>> steps = new ArrayList<>(wait(3));
            steps.add(app -> {
                if (many) {
                    addProbes(app.getRootNode(), 40);
                }
            });
            steps.addAll(wait(30));
            List<Frame> frames = HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
                setUp(app, true);
                look(app, new Vector3f(-5.8f, 2.2f, 0.4f), new Vector3f(0f, 0.6f, 0f));
                setPipeline(app, true);
            }, steps);
            pictures.add(frames.get(4));
            pictures.add(frames.get(33));
        }
        double first = getDifference(pictures.get(0), pictures.get(2));
        double later = getDifference(pictures.get(1), pictures.get(3));
        System.out.println("difference with many probes " + first + " " + later);
        assertEquals(0.0, first, 1e-4);
        assertEquals(0.0, later, 1e-4);
    }
}
