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

import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.light.AmbientLight;
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.ForwardTransparency;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.CenterQuad;
import com.jme3.scene.shape.Sphere;
import com.jme3.system.Timer;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Compares global illumination with path tracing, and checks it for flicker and leaks.
 */
@Tag("integration")
class TestGlobalIllumination {

    private static final int WIDTH = 320;
    private static final int HEIGHT = 180;
    /** Enough for all probes and several bounces. */
    private static final int SETTLE = 90;

    private static final ColorRGBA WHITE = new ColorRGBA(0.7f, 0.7f, 0.7f, 1f);
    private static final ColorRGBA RED = new ColorRGBA(0.7f, 0.08f, 0.05f, 1f);
    private static final ColorRGBA GREEN = new ColorRGBA(0.08f, 0.6f, 0.1f, 1f);

    private FrameGraph graph;
    private ProbeGlobalIllumination illumination;

    /** For tests that find surfaces in another way. */
    ProbeGlobalIllumination createIllumination() {
        return new ProbeGlobalIllumination();
    }

    /** A room with a hole in the roof, two colored walls and a block. */
    private static PathTracedBoxes createRoom() {
        return new PathTracedBoxes()
                .add(-20, -0.5, -20, 20, 0, 20, WHITE)
                .add(-4.4, 0, -4.4, -4, 4.4, 4.4, RED)
                .add(4, 0, -4.4, 4.4, 4.4, 4.4, GREEN)
                .add(-4, 0, -4.4, 4, 4.4, -4, WHITE)
                .add(-4, 0, 4, 4, 4.4, 4.4, WHITE)
                .add(-4, 4, -4, 4, 4.4, -1, WHITE)
                .add(-4, 4, 1.5, 4, 4.4, 4, WHITE)
                .add(-1.5, 0, -2.5, 0, 2, -1, WHITE)
                .sun(new DirectionalLight(new Vector3f(-0.35f, -1f, -0.45f).normalizeLocal(), new ColorRGBA(12f, 11f, 9f, 1f)))
                .sky(new ColorRGBA(0.3f, 0.45f, 0.8f, 1f));
    }

    /** Adds more to the next scene, or null. */
    private Consumer<SimpleApplication> attached;

    private void setUp(SimpleApplication app, PathTracedBoxes scene, Vector3f eye, Vector3f target) {
        app.getRootNode().attachChild(scene.createNode(app.getAssetManager()));
        app.getViewPort().setBackgroundColor(scene.getSky());
        if (attached != null) {
            attached.accept(app);
        }
        look(app.getCamera(), eye, target);
        graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        app.getViewPort().setPipeline(graph);
        illumination = createIllumination();
        illumination.setProbesPerFrame(320);
        illumination.setDrawCallsPerFrame(100000);
        illumination.setReactionTime(0f);
    }

    private static void look(Camera camera, Vector3f eye, Vector3f target) {
        camera.setFrustumPerspective(65f, (float) WIDTH / HEIGHT, 0.1f, 200f);
        camera.setLocation(eye);
        camera.lookAt(target, Vector3f.UNIT_Y);
    }

    private static HdrRenderer.Frame subtract(HdrRenderer.Frame a, HdrRenderer.Frame b) {
        HdrRenderer.Frame result = new HdrRenderer.Frame(a.width, a.height);
        for (int i = 0; i < a.rgba.length; i++) {
            result.rgba[i] = a.rgba[i] - b.rgba[i];
        }
        return result;
    }

    /** Returns the frames without and with global illumination. */
    private List<HdrRenderer.Frame> render(PathTracedBoxes scene, Vector3f eye, Vector3f target) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> { });
        steps.add(app -> graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination));
        for (int i = 0; i < SETTLE; i++) {
            steps.add(app -> { });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> setUp(app, scene, eye, target), steps);
        return List.of(frames.get(0), frames.get(frames.size() - 1));
    }

    private static double compare(String name, HdrRenderer.Frame expected, HdrRenderer.Frame actual) {
        double sum = 0;
        double error = 0;
        double bias = 0;
        for (int i = 0; i < expected.rgba.length; i++) {
            if (i % 4 < 3) {
                sum += Math.abs(expected.rgba[i]);
                error += Math.abs(expected.rgba[i] - actual.rgba[i]);
                bias += actual.rgba[i] - expected.rgba[i];
            }
        }
        System.out.printf("%s: mean error %.1f %%, brightness %+.1f %%%n", name, error / sum * 100, bias / sum * 100);
        return error / sum;
    }

    @Test
    void roomMatchesPathTracing() throws Exception {
        PathTracedBoxes scene = createRoom();
        Vector3f eye = new Vector3f(1.5f, 1.9f, 3.7f);
        Vector3f target = new Vector3f(-0.6f, 1.5f, -2f);
        List<HdrRenderer.Frame> frames = render(scene, eye, target);
        Camera camera = new Camera(WIDTH, HEIGHT);
        look(camera, eye, target);
        HdrRenderer.Frame expected = scene.traceBouncedLight(camera, WIDTH, HEIGHT, 150);
        HdrRenderer.Frame actual = subtract(frames.get(1), frames.get(0));
        expected.save("gi-room-expected", 1.5f);
        actual.save("gi-room-actual", 1.5f);
        double error = compare("room", expected, actual);
        assertTrue(error < 0.2, "differs from path tracing by " + error);
    }

    /** The scene of the example jme3test.light.TestGlobalIllumination, with thin walls. */
    private static PathTracedBoxes createGallery() {
        PathTracedBoxes scene = new PathTracedBoxes()
                .add(-15, -0.5, -15, 15, 0, 15, new ColorRGBA(0.45f, 0.42f, 0.35f, 1f))
                .add(-7, 0, -3.4, 7, 4, -3, WHITE)
                .add(-7, 4, -3.4, 7, 4.4, 2.4, WHITE)
                .add(-7, 0, -3, -6.6, 4, 2, RED)
                .add(6.6, 0, -3, 7, 4, 2, new ColorRGBA(0.08f, 0.3f, 0.7f, 1f))
                .add(1, 0, -2.7, 1.4, 2, 0.3, new ColorRGBA(0.85f, 0.55f, 0.08f, 1f))
                .add(-2.1, 0, -1.7, -1.1, 1, -0.7, WHITE)
                .add(4.25, 0, -2.1, 4.55, 0.3, -1.1, ColorRGBA.Black, new ColorRGBA(6f, 2f, 8f, 1f))
                .sun(new DirectionalLight(new Vector3f(-0.34f, -0.9f, -0.9f).normalizeLocal(), new ColorRGBA(10f, 9f, 7f, 1f)))
                .sky(new ColorRGBA(0.25f, 0.4f, 0.8f, 1f));
        for (int i = 0; i < 5; i++) {
            scene.add(-5.2 + i * 2.5, 0, 1.8, -4.8 + i * 2.5, 4, 2.2, WHITE);
        }
        return scene;
    }

    @Test
    void galleryMatchesPathTracing() throws Exception {
        PathTracedBoxes scene = createGallery();
        Vector3f eye = new Vector3f(-4.6f, 1.8f, 0.9f);
        Vector3f target = new Vector3f(1.5f, 1.5f, -1.5f);
        List<HdrRenderer.Frame> frames = render(scene, eye, target);
        Camera camera = new Camera(WIDTH, HEIGHT);
        look(camera, eye, target);
        HdrRenderer.Frame expected = scene.traceBouncedLight(camera, WIDTH, HEIGHT, 150);
        HdrRenderer.Frame actual = subtract(frames.get(1), frames.get(0));
        expected.save("gi-gallery-expected", 2f);
        actual.save("gi-gallery-actual", 2f);
        double error = compare("gallery", expected, actual);
        assertTrue(error < 0.25, "differs from path tracing by " + error);
    }

    /** A dark room next to a bright yard. Only the wall between them keeps the light out. */
    private static PathTracedBoxes createClosedRoom() {
        return new PathTracedBoxes()
                .add(-20, -0.5, -20, 20, 0, 20, WHITE)
                .add(-3.2, 0, -3.2, -3, 3.2, 3.2, WHITE)
                .add(3, 0, -3.2, 3.2, 3.2, 3.2, WHITE)
                .add(-3, 0, -3.2, 3, 3.2, -3, WHITE)
                .add(-3, 0, 3, 3, 3.2, 3.2, WHITE)
                .add(-3, 3, -3, 3, 3.2, 3, WHITE)
                .sun(new DirectionalLight(new Vector3f(-0.35f, -1f, -0.45f).normalizeLocal(), new ColorRGBA(12f, 11f, 9f, 1f)))
                .sky(new ColorRGBA(0.3f, 0.45f, 0.8f, 1f));
    }

    @Test
    void wallsKeepLightOut() throws Exception {
        PathTracedBoxes scene = createClosedRoom();
        List<HdrRenderer.Frame> inside = render(scene, new Vector3f(2.2f, 1.6f, 2.3f), new Vector3f(-1f, 1.2f, -1f));
        List<HdrRenderer.Frame> outside = render(scene, new Vector3f(-5f, 1.6f, 0f), new Vector3f(-3.2f, 1.2f, 0f));
        double bounced = getBrightness(subtract(outside.get(1), outside.get(0)));
        System.out.printf("leak: %.4f outside%n", bounced);
        assertTrue(bounced > 0.2, "no light bounces outside: " + bounced);
        HdrRenderer.Frame leaked = subtract(inside.get(1), inside.get(0));
        leaked.save("gi-leak", 1.5f);
        double mean = 0;
        double largest = 0;
        for (int i = 0; i < leaked.rgba.length; i += 4) {
            mean += leaked.rgba[i + 1] / (WIDTH * HEIGHT);
            largest = Math.max(largest, leaked.rgba[i + 1]);
        }
        // The ground outside reflects about 2.5.
        System.out.printf("leak: mean %.4f, largest %.4f%n", mean, largest);
        assertTrue(mean < 0.01 && largest < 0.05, "light leaks: " + mean + ", " + largest);
    }

    /** Two closed rooms with a door between them. */
    private static PathTracedBoxes createTwoRooms() {
        return new PathTracedBoxes()
                .add(-6.2, -0.2, -3.2, 6.2, 0, 3.2, WHITE)
                .add(-6.2, 3, -3.2, 6.2, 3.2, 3.2, WHITE)
                .add(-6.2, 0, -3.2, -6, 3, 3.2, RED)
                .add(6, 0, -3.2, 6.2, 3, 3.2, WHITE)
                .add(-6, 0, -3.2, 6, 3, -3, WHITE)
                .add(-6, 0, 3, 6, 3, 3.2, WHITE)
                .add(-0.1, 0, -3, 0.1, 3, 1, WHITE)
                .add(-0.1, 2.2, 1, 0.1, 3, 2.2, WHITE)
                .add(-0.1, 0, 2.2, 0.1, 3, 3, WHITE);
    }

    /** With a lamp in one of the rooms, only light through the door reaches the other. */
    @Test
    void lampsBounceOnlyWhereTheyShine() throws Exception {
        PathTracedBoxes scene = createTwoRooms()
                .lamp(new PointLight(new Vector3f(-3f, 2.2f, -0.5f), new ColorRGBA(60f, 55f, 45f, 1f), 30f));
        Vector3f eye = new Vector3f(5.6f, 1.7f, 2.4f);
        Vector3f target = new Vector3f(0f, 1.3f, -0.6f);
        List<HdrRenderer.Frame> frames = render(scene, eye, target);
        Camera camera = new Camera(WIDTH, HEIGHT);
        look(camera, eye, target);
        HdrRenderer.Frame expected = scene.traceBouncedLight(camera, WIDTH, HEIGHT, 300);
        HdrRenderer.Frame actual = subtract(frames.get(1), frames.get(0));
        expected.save("gi-lamp-expected", 1.5f);
        actual.save("gi-lamp-actual", 1.5f);
        double error = compare("lamp", expected, actual);
        assertTrue(error < 0.35, "differs from path tracing by " + error);
    }

    /** A lamp without a range, so far away that it lights everything like a sun. */
    @Test
    void lampsShineFarAway() throws Exception {
        Vector3f direction = new Vector3f(-0.6f, -0.8f, 0f);
        float distance = 320f;
        ColorRGBA color = new ColorRGBA(8f, 7f, 6f, 1f);
        Vector3f eye = new Vector3f(3f, 2f, 5f);
        Vector3f target = new Vector3f(0f, 0.5f, 0f);
        List<HdrRenderer.Frame> bounced = new ArrayList<>();
        for (boolean isSun : new boolean[]{true, false}) {
            PathTracedBoxes scene = new PathTracedBoxes()
                    .add(-6, -0.5, -6, 6, 0, 6, WHITE)
                    .add(-3.4, 0, -4, -3, 4, 4, RED);
            if (isSun) {
                scene.sun(new DirectionalLight(direction, color));
            } else {
                scene.lamp(new PointLight(direction.mult(-distance), color.mult(distance * distance)));
            }
            List<HdrRenderer.Frame> frames = render(scene, eye, target);
            bounced.add(subtract(frames.get(1), frames.get(0)));
        }
        double difference = compare("far", bounced.get(0), bounced.get(1));
        assertTrue(difference < 0.1, "the lamp differs from a sun by " + difference);
    }

    /** A panel in the ceiling, with and without a mesh that shows where it is. */
    @Test
    void areaLightsBounce() throws Exception {
        AreaLight panel = new AreaLight(AreaLight.Shape.Rectangle, 2f, 1.2f, new Vector3f(-3f, 2.98f, -0.5f),
                new ColorRGBA(24f, 22f, 18f, 1f));
        panel.setDirection(new Vector3f(0f, -1f, 0f), Vector3f.UNIT_Z);
        PathTracedBoxes scene = createTwoRooms().panel(panel);
        Vector3f eye = new Vector3f(-0.6f, 1.7f, 2.4f);
        Vector3f target = new Vector3f(-4f, 1.1f, -2f);
        List<HdrRenderer.Frame> frames = render(scene, eye, target);
        HdrRenderer.Frame actual = subtract(frames.get(1), frames.get(0));
        Camera camera = new Camera(WIDTH, HEIGHT);
        look(camera, eye, target);
        HdrRenderer.Frame expected = scene.traceBouncedLight(camera, WIDTH, HEIGHT, 80);
        expected.save("gi-panel-expected", 1.5f);
        actual.save("gi-panel-actual", 1.5f);
        double error = compare("panel", expected, actual);
        assertTrue(error < 0.3, "differs from path tracing by " + error);

        attached = app -> {
            Geometry mesh = new Geometry("Panel", new CenterQuad(2f, 1.2f));
            Material material = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
            material.setColor("Color", panel.getColor());
            mesh.setMaterial(material);
            mesh.setLocalTranslation(panel.getPosition());
            mesh.setLocalRotation(panel.getRotation());
            app.getRootNode().attachChild(mesh);
        };
        frames = render(scene, eye, target);
        attached = null;
        double difference = compare("panel-mesh", actual, subtract(frames.get(1), frames.get(0)));
        // It hides a part of the ceiling, which reflects.
        assertTrue(difference < 0.12, "the mesh of the light changes the light by " + difference);
    }

    /** Attaches a red wall like the one of followsMovingObjects, which the view does not show. */
    private static void attachWall(SimpleApplication app, String kind) {
        Mesh mesh = new Box(0.15f, 1.5f, 1.5f);
        Geometry wall = new Geometry("Wall", mesh);
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", RED);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 1f);
        wall.setMaterial(material);
        Node parent = new Node("Walls");
        Vector3f place = new Vector3f(1.1f, 1.5f, 1f);
        if (kind.equals("instanced")) {
            InstancedNode instances = new InstancedNode("Instances");
            material.setBoolean("UseInstancing", true);
            instances.attachChild(wall);
            instances.instance();
            wall.setLocalTranslation(place);
            parent = instances;
        } else if (kind.equals("skinned")) {
            // The joint moves it to its place.
            int vertices = mesh.getVertexCount();
            float[] weights = new float[vertices * 4];
            for (int i = 0; i < vertices; i++) {
                weights[i * 4] = 1f;
            }
            mesh.setBuffer(VertexBuffer.Type.BoneIndex, 4, new byte[vertices * 4]);
            mesh.setBuffer(VertexBuffer.Type.BoneWeight, 4, weights);
            for (VertexBuffer.Type type : List.of(VertexBuffer.Type.BoneIndex, VertexBuffer.Type.BoneWeight)) {
                mesh.getBuffer(type).setUsage(VertexBuffer.Usage.CpuOnly);
            }
            for (VertexBuffer.Type type : List.of(VertexBuffer.Type.HWBoneIndex, VertexBuffer.Type.HWBoneWeight)) {
                VertexBuffer buffer = new VertexBuffer(type);
                buffer.setUsage(VertexBuffer.Usage.CpuOnly);
                mesh.setBuffer(buffer);
            }
            mesh.setMaxNumWeights(1);
            mesh.generateBindPose();
            // The engine does not know how far the joint moves it.
            wall.setModelBound(new BoundingBox(Vector3f.ZERO, 2f, 2f, 3f));
            parent.attachChild(wall);
            Joint joint = new Joint("Joint");
            Armature armature = new Armature(new Joint[]{joint});
            armature.saveBindPose();
            armature.saveInitialPose();
            SkinningControl control = new SkinningControl(armature);
            control.setHardwareSkinningPreferred(true);
            parent.addControl(control);
            joint.setLocalTranslation(place.subtract(0f, 1f, 0f));
            parent.setLocalTranslation(0f, 1f, 0f);
        } else {
            wall.setLocalTranslation(place);
            parent.attachChild(wall);
        }
        parent.setName("Walls");
        ((Node) app.getRootNode().getChild("Boxes")).attachChild(parent);
    }

    /** The engine only skins and collects what the camera sees, but all of it reflects light. */
    @Test
    void allKindsOfObjectsBounceLightOutsideOfTheView() throws Exception {
        PathTracedBoxes scene = createRoom();
        // The second time, all lights have settled.
        List<String> kinds = List.of("none", "plain", "plain", "instanced", "skinned");
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (String kind : kinds) {
            steps.add(app -> {
                Spatial old = app.getRootNode().getChild("Walls");
                if (old != null) {
                    old.removeFromParent();
                }
                if (!kind.equals("none")) {
                    attachWall(app, kind);
                }
            });
            for (int i = 1; i < SETTLE; i++) {
                steps.add(app -> { });
            }
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, scene, new Vector3f(0.3f, 1.9f, 3.7f), new Vector3f(-4f, 1.4f, 0f));
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
        }, steps);
        HdrRenderer.Frame plain = frames.get(3 * SETTLE - 1);
        double effect = getDifference(frames.get(SETTLE - 1), plain);
        for (int i = 3; i < kinds.size(); i++) {
            double difference = getDifference(plain, frames.get((i + 1) * SETTLE - 1));
            System.out.printf("%s-wall: %.5f different from a plain one, which changes %.5f%n", kinds.get(i),
                    difference, effect);
            assertTrue(difference < effect * 0.05, kinds.get(i) + ": " + difference + " of " + effect);
        }
    }

    /** A white floor below the open sky. */
    private static PathTracedBoxes createFloor() {
        return new PathTracedBoxes().add(-60, -0.5, -60, 60, 0, 60, WHITE).sky(new ColorRGBA(0.3f, 0.45f, 0.8f, 1f));
    }

    /** Below an open sky, the grid finds the same light as the light probe of that sky has. */
    @Test
    void lightProbeIsTheSky() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> { });
        steps.add(app -> graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination));
        for (int i = 0; i < SETTLE; i++) {
            steps.add(app -> { });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, createFloor(), new Vector3f(0f, 2f, 0f), new Vector3f(0f, 0f, -1f));
            Node probe = (Node) app.getAssetManager().loadModel("Scenes/defaultProbe.j3o");
            app.getRootNode().addLight(probe.getLocalLightList().get(0));
        }, steps);
        double expected = getBrightness(frames.get(0));
        double actual = getBrightness(frames.get(frames.size() - 1));
        System.out.printf("sky: %.4f, light probe: %.4f%n", actual, expected);
        assertTrue(Math.abs(actual - expected) < expected * 0.1, actual + " instead of " + expected);
    }

    /** An ambient light dims the background, as it dims light probes. */
    @Test
    void ambientLightDimsTheSky() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < SETTLE; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> app.getRootNode().addLight(new AmbientLight(new ColorRGBA(0.5f, 0.5f, 0.5f, 1f))));
        for (int i = 0; i < 40; i++) {
            steps.add(app -> { });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, createFloor(), new Vector3f(0f, 2f, 0f), new Vector3f(0f, 0f, -1f));
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
        }, steps);
        double whole = getBrightness(frames.get(SETTLE - 1));
        double half = getBrightness(frames.get(frames.size() - 1));
        System.out.printf("ambient: %.4f of %.4f%n", half, whole);
        // The floor has 0.7 of the sky, which is 0.45.
        assertTrue(Math.abs(whole - 0.315) < 0.03, "wrong light: " + whole);
        assertTrue(Math.abs(half - whole * 0.5) < whole * 0.02, half + " is not half of " + whole);
    }

    /** A map view from high above, once with the grid at the camera and once on the ground. */
    @Test
    void centerCanBeFarFromTheCamera() throws Exception {
        PathTracedBoxes scene = createRoom();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < SETTLE; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> illumination.setCenter(new Vector3f(0f, 1f, 0f)));
        for (int i = 0; i < SETTLE; i++) {
            steps.add(app -> { });
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, scene, new Vector3f(0f, 300f, 0f), Vector3f.ZERO);
            Camera camera = app.getCamera();
            camera.setParallelProjection(true);
            camera.setFrustum(1f, 400f, -8f, 8f, 4.5f, -4.5f);
            camera.lookAtDirection(new Vector3f(0f, -1f, 0f), Vector3f.UNIT_Z);
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
        }, steps);
        HdrRenderer.Frame lit = frames.get(frames.size() - 1);
        lit.save("gi-map", 0.8f);
        double added = getBrightness(lit) - getBrightness(frames.get(SETTLE - 1));
        System.out.printf("center: %.4f more light%n", added);
        assertTrue(added > 0.1, "no light at the center: " + added);
    }

    /** A second view of another scene shares the technique, but not its probes. */
    @Test
    void viewPortsDoNotDisturbEachOther() throws Exception {
        PathTracedBoxes scene = createRoom();
        List<HdrRenderer.Frame> results = new ArrayList<>();
        for (boolean second : new boolean[]{false, true}) {
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int i = 0; i < SETTLE; i++) {
                steps.add(app -> { });
            }
            List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app, scene, new Vector3f(1.5f, 1.9f, 3.7f), new Vector3f(-0.6f, 1.5f, -2f));
                graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
                if (second) {
                    Camera camera = new Camera(64, 64);
                    look(camera, new Vector3f(50f, 3f, 50f), new Vector3f(0f, 0f, 45f));
                    ViewPort view = app.getRenderManager().createPreView("Second", camera);
                    view.setClearFlags(true, true, true);
                    view.setBackgroundColor(ColorRGBA.Green);
                    FrameBuffer target = new FrameBuffer(64, 64, 1);
                    target.addColorTarget(FrameBufferTarget.newTarget(Image.Format.RGBA16F));
                    target.setDepthTarget(FrameBufferTarget.newTarget(Image.Format.Depth));
                    view.setOutputFrameBuffer(target);
                    Node other = createGallery().createNode(app.getAssetManager());
                    other.setLocalTranslation(50f, 0f, 50f);
                    other.updateGeometricState();
                    view.attachScene(other);
                    view.setPipeline(graph);
                }
            }, steps);
            results.add(frames.get(frames.size() - 1));
        }
        double difference = getDifference(results.get(0), results.get(1));
        System.out.printf("second view: %.6f different%n", difference);
        assertTrue(getBrightness(results.get(0)) > 0.1, "the picture is dark");
        assertTrue(difference < 1e-4, "the views disturb each other: " + difference);
    }

    /** Shows only what surfaces reflect from light probes. */
    private static final class ShowReflections extends RenderTechnique {
        @Override
        protected void declare(Requirements requirements) {
            requirements.needs(FrameKeys.AMBIENT_SPECULAR);
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            builder.publish(FrameKeys.SCENE_COLOR, builder.get(FrameKeys.AMBIENT_SPECULAR));
        }
    }

    /** The light probe of the sky lights a closed room, unless the grid knows better. */
    @Test
    void dimsLightProbesInClosedRooms() throws Exception {
        // Its direct light would shine through the walls without shadows.
        PathTracedBoxes scene = createClosedRoom().sun(null);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        steps.add(app -> { });
        steps.add(app -> graph.setTechnique(RenderSlots.REFLECTIONS, new ShowReflections()));
        steps.add(app -> graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination));
        for (int i = 0; i < SETTLE; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> graph.setTechnique(RenderSlots.REFLECTIONS, null));
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app, scene, new Vector3f(2.2f, 1.6f, 2.3f), new Vector3f(-1f, 1.2f, -1f));
            Node probe = (Node) app.getAssetManager().loadModel("Scenes/defaultProbe.j3o");
            app.getRootNode().addLight(probe.getLocalLightList().get(0));
        }, steps);
        double lightBefore = getBrightness(frames.get(0));
        double reflectedBefore = getBrightness(frames.get(1));
        double reflected = getBrightness(frames.get(frames.size() - 2));
        double light = getBrightness(frames.get(frames.size() - 1));
        System.out.printf("light probe: %.4f instead of %.4f, reflections %.4f instead of %.4f%n",
                light, lightBefore, reflected, reflectedBefore);
        assertTrue(reflectedBefore > 0.005 && lightBefore > reflectedBefore, "the light probe has no effect");
        assertTrue(light < lightBefore * 0.02, "the room is not dark: " + light);
        assertTrue(reflected < reflectedBefore * 0.02, "the walls reflect the sky: " + reflected);
    }

    /**
     * Objects of all materials, near the camera and with different normals.
     *
     * @return the parent of the objects, with their lights
     */
    private static Node addForwardObjects(SimpleApplication app, boolean isPhong) {
        AssetManager assets = app.getAssetManager();
        Node boxes = (Node) app.getRootNode().getChild("Boxes");
        Node objects = new Node("Objects");
        boxes.attachChild(objects);
        for (int i = 0; i < 6; i++) {
            Mesh mesh = i < 4 ? new Sphere(32, 48, 0.4f) : new Box(0.4f, 0.4f, 0.4f);
            Geometry geometry = new Geometry("Object", mesh);
            ColorRGBA color = new ColorRGBA(0.8f, 0.4f + i * 0.08f, 0.8f - i * 0.1f, 1f);
            if (isPhong) {
                Material material = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
                material.setBoolean("UseMaterialColors", true);
                material.setColor("Diffuse", color);
                material.setColor("Ambient", color);
                geometry.setMaterial(material);
            } else {
                TestDeferredLighting.pbr(assets, geometry, color, i == 1 ? 1f : 0f, 0.3f + i * 0.14f);
            }
            if (i % 2 == 1) {
                MikktspaceTangentGenerator.generate(geometry);
                geometry.getMaterial().setTexture("NormalMap",
                        assets.loadTexture("Textures/Terrain/BrickWall/BrickWall_normal.jpg"));
            }
            TestDeferredLighting.place(objects, geometry, i * 0.9f - 3f, 0.7f + i % 3 * 0.8f, -0.4f + i % 2 * 0.8f);
        }
        TestDeferredLighting.smoothHighlights(boxes, false);
        return boxes;
    }

    /** Objects that are not in the G-buffer have to look the same as those that are. */
    @ParameterizedTest
    @CsvSource({"false,false,false", "true,false,false", "false,true,false", "true,true,false", "false,false,true",
        "true,false,true"})
    void lightsForwardObjects(boolean slang, boolean isPhong, boolean hasLightProbe) throws Exception {
        AreaLight panel = new AreaLight(AreaLight.Shape.Rectangle, 1.5f, 1f, new Vector3f(-3.9f, 2f, 2f),
                new ColorRGBA(2f, 3f, 4f, 1f));
        panel.setDirection(Vector3f.UNIT_X, Vector3f.UNIT_Y);
        PathTracedBoxes scene = createRoom().panel(panel)
                .lamp(new PointLight(new Vector3f(3f, 2f, -2f), new ColorRGBA(4f, 3f, 2f, 1f), 8f));
        List<Consumer<SimpleApplication>> views = List.of(
                app -> {
                    graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
                    graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
                },
                app -> {
                    graph.setTechnique(RenderSlots.GEOMETRY, null);
                    graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting());
                },
                app -> graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting()));
        List<Consumer<SimpleApplication>> steps = new ArrayList<>(views);
        steps.add(app -> {
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
            graph.setTechnique(RenderSlots.TRANSPARENCY, new ForwardTransparency());
        });
        for (int i = 0; i < SETTLE; i++) {
            steps.add(app -> { });
        }
        steps.addAll(views);
        // Fully opaque, so nothing may change. Their light on the walls would, because it only comes
        // from opaque objects, so the probes keep what they have seen.
        steps.add(app -> {
            illumination.setDrawCallsPerFrame(1);
            ((Node) app.getRootNode().getChild("Objects")).getChildren().forEach(child -> {
                child.setQueueBucket(Bucket.Transparent);
                ((Geometry) child).getMaterial().getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
            });
        });
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            if (slang) {
                Assumptions.assumeTrue(app.getRenderer().getCaps().contains(Caps.Slang));
            } else {
                app.getRenderer().getCaps().remove(Caps.Slang);
            }
            setUp(app, scene, new Vector3f(1.5f, 1.9f, 3.7f), new Vector3f(-0.6f, 1.5f, -2f));
            addForwardObjects(app, isPhong);
            if (hasLightProbe) {
                Node probe = (Node) app.getAssetManager().loadModel("Scenes/defaultProbe.j3o");
                app.getRootNode().addLight(probe.getLocalLightList().get(0));
            }
        }, steps);

        String name = (slang ? "slang" : "glsl") + (isPhong ? "-phong" : "-pbr") + (hasLightProbe ? "-probe" : "");
        int first = steps.size() - 4;
        HdrRenderer.Frame expected = subtract(frames.get(first), frames.get(0));
        expected.save("gi-forward-" + name + "-deferred", 1.5f);
        String[] kinds = {"clustered", "forward", "transparent"};
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < kinds.length; i++) {
            HdrRenderer.Frame before = frames.get(Math.min(i + 1, 2));
            HdrRenderer.Frame actual = subtract(frames.get(first + 1 + i), before);
            actual.save("gi-forward-" + name + "-" + kinds[i], 1.5f);
            double error = compare(name + " " + kinds[i], expected, actual);
            if (!(error < 0.02)) {
                problems.append(kinds[i]).append(" differs from deferred lighting by ").append(error).append('\n');
            }
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** Leaves let the light from behind them through. Only the Slang version of the material can. */
    @Test
    void bouncedLightShinesThroughLeaves() throws Exception {
        PathTracedBoxes scene = new PathTracedBoxes().add(-6, -0.5, -6, 6, 0, 6, WHITE).add(-6, 0, -3, 6, 5, -2, RED)
                .sun(new DirectionalLight(new Vector3f(0f, -0.7f, -0.7f), new ColorRGBA(9f, 9f, 9f, 1f)));
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (float transmission : new float[]{0f, 1f}) {
            steps.add(app -> {
                graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, null);
                ((Geometry) app.getRootNode().getChild("Leaf")).getMaterial()
                        .setFloat("DiffuseTransmission", transmission);
            });
            steps.add(app -> graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination));
            for (int i = 0; i < SETTLE; i++) {
                steps.add(app -> { });
            }
        }
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            Assumptions.assumeTrue(app.getRenderer().getCaps().contains(Caps.Slang));
            setUp(app, scene, new Vector3f(0f, 1.5f, 3f), new Vector3f(0f, 1.5f, 0f));
            graph.setTechnique(RenderSlots.GEOMETRY, null);
            graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting());
            // The red wall is behind the leaf.
            Geometry leaf = TestDeferredLighting.pbr(app.getAssetManager(),
                    new Geometry("Leaf", new CenterQuad(1f, 1f)), ColorRGBA.White, 0f, 1f);
            leaf.getMaterial().setColor("DiffuseTransmissionColor", ColorRGBA.White);
            leaf.setLocalTranslation(0f, 1.5f, 0f);
            ((Node) app.getRootNode().getChild("Boxes")).attachChild(leaf);
        }, steps);
        int center = (HEIGHT / 2 * WIDTH + WIDTH / 2) * 4;
        double[] redness = new double[2];
        for (int i = 0; i < 2; i++) {
            HdrRenderer.Frame bounced = subtract(frames.get((SETTLE + 2) * (i + 1) - 1), frames.get((SETTLE + 2) * i));
            bounced.save("gi-leaf-" + i, 1f);
            redness[i] = bounced.rgba[center] / bounced.rgba[center + 1];
            System.out.printf("leaf: red %.3f, green %.3f%n", bounced.rgba[center], bounced.rgba[center + 1]);
        }
        assertTrue(redness[1] > redness[0] * 1.5, "no light from behind: " + redness[0] + ", " + redness[1]);
    }

    private static double getBrightness(HdrRenderer.Frame frame) {
        double sum = 0;
        for (int i = 0; i < frame.rgba.length; i += 4) {
            sum += frame.rgba[i + 1];
        }
        return sum / (frame.width * frame.height);
    }

    /** Time that does not depend on the speed of the computer. */
    private static final class SteadyTimer extends Timer {
        private long frame;

        @Override
        public long getTime() {
            return frame;
        }

        @Override
        public long getResolution() {
            return 60;
        }

        @Override
        public float getFrameRate() {
            return 60f;
        }

        @Override
        public float getTimePerFrame() {
            return 1f / 60f;
        }

        @Override
        public void update() {
            frame++;
        }

        @Override
        public void reset() {
            frame = 0;
        }
    }

    /**
     * Moves the camera through steps of the grid, then keeps it still, and then changes the
     * sun.
     */
    @Test
    void staysCalmAndFollowsLights() throws Exception {
        PathTracedBoxes scene = createRoom();
        DirectionalLight sun = new DirectionalLight(new Vector3f(-0.35f, -1f, -0.45f).normalizeLocal(), new ColorRGBA(12f, 11f, 9f, 1f));
        scene.sun(sun);
        int moving = 120;
        int still = 20;
        int change = 60;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < SETTLE; i++) {
            steps.add(app -> { });
        }
        for (int i = 0; i < moving; i++) {
            float x = 2.6f - i * 0.03f;
            steps.add(app -> {
                // The same as in a game.
                illumination.setReactionTime(0.1f);
                app.getCamera().setLocation(new Vector3f(x, 1.9f, 3.7f));
            });
        }
        for (int i = 0; i < still; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> sun.setColor(new ColorRGBA(3f, 1.5f, 0.5f, 1f)));
        for (int i = 1; i < change; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, null));
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            app.setTimer(new SteadyTimer());
            setUp(app, scene, new Vector3f(2.6f, 1.9f, 3.7f), new Vector3f(0.5f, 1.5f, -2f));
            illumination.setProbesPerFrame(96);
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
        }, steps);

        checkHasEffect(frames.remove(frames.size() - 1), frames.get(frames.size() - 1));
        double[] differences = new double[moving];
        double usual = 0;
        double worst = 0;
        int worstFrame = 0;
        for (int i = 1; i < moving; i++) {
            differences[i] = getDifference(frames.get(SETTLE + i - 1), frames.get(SETTLE + i));
            usual += differences[i] / (moving - 1);
            if (differences[i] > worst) {
                worst = differences[i];
                worstFrame = i;
            }
        }
        frames.get(SETTLE + worstFrame - 1).save("gi-move-before", 0.8f);
        frames.get(SETTLE + worstFrame).save("gi-move-after", 0.8f);
        System.out.printf("moving: usual change %.5f, largest %.5f in frame %d%n", usual, worst, worstFrame);
        int stillStart = SETTLE + moving + still - 3;
        double flicker = getDifference(frames.get(stillStart), frames.get(stillStart + 2));
        System.out.printf("still: change %.6f%n", flicker);

        int changeStart = SETTLE + moving + still;
        HdrRenderer.Frame last = frames.get(frames.size() - 1);
        // Compared with the frame after the change, because direct light changes at once.
        double whole = getDifference(frames.get(changeStart), last);
        int reaction = 0;
        while (getDifference(frames.get(changeStart + reaction), last) > whole * 0.1) {
            reaction++;
        }
        System.out.printf("sun: 90 %% of a change after %d frames%n", reaction);
        assertTrue(worst < usual * 3, "the picture jumps while the camera moves: " + worst + " instead of " + usual);
        assertTrue(flicker < 1e-3, "flickers: " + flicker);
        assertTrue(reaction < 45, "reacts slowly: " + reaction + " frames");
    }

    /**
     * Walks through a street with the default settings, so that all levels move and new probes
     * come into use all the time.
     */
    @Test
    void doesNotPopWhileWalking() throws Exception {
        PathTracedBoxes scene = new PathTracedBoxes()
                .add(-60, -0.5, -60, 60, 0, 60, WHITE)
                .sun(new DirectionalLight(new Vector3f(-0.75f, -0.6f, -0.3f).normalizeLocal(), new ColorRGBA(9f, 8f, 6f, 1f)))
                .sky(new ColorRGBA(0.3f, 0.45f, 0.8f, 1f));
        Random random = new Random(3);
        for (int i = 0; i < 24; i++) {
            double z = i / 2 * 5 - 40;
            double x = i % 2 == 0 ? -7 : 3;
            ColorRGBA color = new ColorRGBA(0.2f + random.nextFloat() * 0.6f, 0.2f + random.nextFloat() * 0.6f, 0.2f + random.nextFloat() * 0.6f, 1f);
            scene.add(x, 0, z, x + 4, 2 + random.nextInt(5), z + 3.5 + random.nextDouble(), color);
        }
        int walking = 150;
        int resting = 150;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        int settle = 320;
        for (int i = 0; i < settle; i++) {
            steps.add(app -> { });
        }
        for (int i = 0; i < walking; i++) {
            float z = 14f - i * 0.1f;
            steps.add(app -> app.getCamera().setLocation(new Vector3f(0f, 1.8f, z)));
        }
        for (int i = 0; i < resting; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, null));
        List<HdrRenderer.Frame> frames = new ArrayList<>();
        int[] index = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            app.setTimer(new SteadyTimer());
            setUp(app, scene, new Vector3f(0f, 1.8f, 14f), new Vector3f(-0.3f, 2.2f, 4f));
            illumination = createIllumination();
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
        }, steps, frame -> {
            if (index[0]++ >= settle) {
                frames.add(frame);
            }
        });
        checkHasEffect(frames.remove(frames.size() - 1), frames.get(frames.size() - 1));
        double usual = 0;
        double worst = 0;
        int worstFrame = 0;
        StringBuilder all = new StringBuilder();
        for (int i = 1; i < walking; i++) {
            double difference = getDifference(frames.get(i - 1), frames.get(i));
            all.append(String.format("%.4f ", difference));
            usual += difference / (walking - 1);
            if (difference > worst) {
                worst = difference;
                worstFrame = i;
            }
        }
        frames.get(worstFrame - 1).save("gi-walk-before", 0.8f);
        frames.get(worstFrame).save("gi-walk-after", 0.8f);
        HdrRenderer.Frame arrived = frames.get(walking - 1);
        HdrRenderer.Frame rested = frames.get(frames.size() - 1);
        arrived.save("gi-walk-arrived", 0.8f);
        rested.save("gi-walk-rested", 0.8f);
        System.out.println("walks: " + all);
        System.out.printf("walking: usual change %.5f, largest %.5f in frame %d%n", usual, worst, worstFrame);
        double late = getDifference(arrived, rested);
        System.out.printf("walking: %.5f different from the finished light%n", late);
        assertTrue(worst < usual * 3, "the picture jumps while the camera moves: " + worst + " instead of " + usual);
        assertTrue(late < 0.01, "the light is late: " + late);
    }

    /**
     * Slides a red wall through a white room with the default settings. The light it reflects
     * and takes away has to follow without jumps, and has to be complete soon after it stops.
     * The wall is outside of the view, so that only its light changes the picture.
     */
    @Test
    void followsMovingObjects() throws Exception {
        PathTracedBoxes scene = createRoom();
        Node wall = new Node("Wall");
        // Until all probes are ready.
        int settle = 300;
        int moving = 120;
        int resting = 180;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < settle; i++) {
            steps.add(app -> { });
        }
        for (int i = 0; i < moving; i++) {
            float x = 3.5f - i * 0.02f;
            steps.add(app -> wall.setLocalTranslation(x, 0f, 1f));
        }
        for (int i = 0; i < resting; i++) {
            steps.add(app -> { });
        }
        List<HdrRenderer.Frame> frames = new ArrayList<>();
        int[] index = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            app.setTimer(new SteadyTimer());
            setUp(app, scene, new Vector3f(0.3f, 1.9f, 3.7f), new Vector3f(-4f, 1.4f, 0f));
            wall.setLocalTranslation(3.5f, 0f, 1f);
            wall.attachChild(new PathTracedBoxes().add(-0.15, 0, -1.5, 0.15, 3, 1.5, RED).createNode(app.getAssetManager()));
            // Below the node with the sun, because deferred lighting needs the same lights for all.
            ((Node) app.getRootNode().getChild("Boxes")).attachChild(wall);
            illumination = createIllumination();
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, illumination);
        }, steps, frame -> {
            if (index[0]++ >= settle) {
                frames.add(frame);
            }
        });
        double usual = 0;
        double worst = 0;
        for (int i = 1; i < moving; i++) {
            double difference = getDifference(frames.get(i - 1), frames.get(i));
            usual += difference / (moving - 1);
            worst = Math.max(worst, difference);
        }
        HdrRenderer.Frame arrived = frames.get(moving - 1);
        HdrRenderer.Frame rested = frames.get(frames.size() - 1);
        arrived.save("gi-object-arrived", 0.8f);
        rested.save("gi-object-rested", 0.8f);
        // How much of all that the wall changes is still missing.
        double whole = getDifference(frames.get(0), rested);
        double late = getDifference(arrived, rested) / whole;
        int reaction = 0;
        while (getDifference(frames.get(moving - 1 + reaction), rested) > whole * 0.1) {
            reaction++;
        }
        System.out.printf("object: usual change %.5f, largest %.5f%n", usual, worst);
        System.out.printf("object: %.0f %% of the change %.5f is late, 90 %% done after %d frames%n", late * 100, whole, reaction);
        // A display shows steps of 0.004.
        assertTrue(worst < 0.001, "the picture jumps while an object moves: " + worst);
        assertTrue(late < 0.4, "the light is late: " + late);
        assertTrue(reaction < 60, "the light follows slowly: " + reaction + " frames");
    }

    /** Without bounced light, nothing could flicker or jump. */
    private static void checkHasEffect(HdrRenderer.Frame without, HdrRenderer.Frame with) {
        double difference = getDifference(without, with);
        System.out.printf("effect: %.4f%n", difference);
        assertTrue(difference > 0.05, "there is no bounced light: " + difference);
    }

    /** Returns the mean difference as seen on a display. */
    static double getDifference(HdrRenderer.Frame a, HdrRenderer.Frame b) {
        double sum = 0;
        for (int i = 0; i < a.rgba.length; i++) {
            if (i % 4 < 3) {
                sum += Math.abs(display(a.rgba[i]) - display(b.rgba[i]));
            }
        }
        return sum / (a.width * a.height * 3);
    }

    private static double display(float value) {
        return Math.pow(Math.max(0, Math.min(1, value * 0.8)), 1 / 2.2);
    }
}
