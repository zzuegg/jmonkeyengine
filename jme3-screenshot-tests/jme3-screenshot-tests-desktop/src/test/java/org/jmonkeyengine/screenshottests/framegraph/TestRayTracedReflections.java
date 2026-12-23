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

import com.jme3.anim.AnimComposer;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.util.AnimMigrationUtils;
import com.jme3.app.SimpleApplication;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.RayTracedReflections;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.visibility.VisibilityBuffer;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.system.AppSettings;
import com.jme3.shader.VarType;
import com.jme3.texture.Texture;
import com.jme3.util.SkyFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Checks ray traced reflections against the real thing, a mirrored copy of the scene behind the
 * mirror, and measures noise and blur in motion.
 */
@Tag("integration")
class TestRayTracedReflections {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;

    /** What fills the G-buffer. */
    enum GBuffer {
        RASTER, VISIBILITY_BUFFER
    }

    private Geometry ball;

    @BeforeEach
    void requireVulkan() {
        Assumptions.assumeTrue(AppSettings.LWJGL_VULKAN.equals(System.getProperty("jme.screenshot.renderer")));
    }

    private static void setCamera(SimpleApplication app, float x) {
        app.getCamera().setLocation(new Vector3f(x, 2.5f, 8f));
        app.getCamera().lookAt(new Vector3f(0f, 0.8f, 0f), Vector3f.UNIT_Y);
    }

    private static Geometry add(SimpleApplication app, Node parent, Mesh mesh, ColorRGBA color, float metallic,
            float roughness) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", metallic);
        material.setFloat("Roughness", roughness);
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(material);
        parent.attachChild(geometry);
        return geometry;
    }

    private void setUp(SimpleApplication app, GBuffer source) {
        setCamera(app, 0f);
        Node root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-1f, -1.6f, -0.7f).normalizeLocal(), ColorRGBA.White.mult(2f)));
        Node probe = (Node) app.getAssetManager().loadModel("Scenes/defaultProbe.j3o");
        root.addLight(probe.getLocalLightList().get(0));
        // A glossy floor, rougher from left to right
        for (int i = 0; i < 4; i++) {
            add(app, root, new Box(1.5f, 0.1f, 6f), ColorRGBA.DarkGray, 0.5f, 0.02f + 0.15f * i)
                    .setLocalTranslation(-4.5f + 3f * i, -0.1f, 0f);
        }
        for (int i = 0; i < 4; i++) {
            Geometry pillar = add(app, root, new Box(0.3f, 1f, 0.3f), ColorRGBA.Orange, 0f, 0.8f);
            pillar.setLocalTranslation(-4.5f + 3f * i, 1f, -2f);
        }
        ball = add(app, root, new Sphere(48, 48, 0.8f), ColorRGBA.White, 1f, 0.05f);
        ball.setLocalTranslation(0f, 0.9f, 0f);
        add(app, root, new Sphere(32, 32, 0.4f), ColorRGBA.Green, 0f, 0.4f).setLocalTranslation(-2f, 0.4f, 1f);
        // Behind the camera, only visible in the ball
        add(app, root, new Box(2f, 2f, 0.1f), ColorRGBA.Red, 0f, 1f).setLocalTranslation(0f, 2f, 12f);

        FrameGraph graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.GEOMETRY,
                source == GBuffer.RASTER ? new GBufferGeometry() : new VisibilityBuffer());
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        graph.setTechnique(RenderSlots.REFLECTIONS, new RayTracedReflections());
        app.getViewPort().setPipeline(graph);
    }

    @ParameterizedTest
    @EnumSource
    void sharpAlsoInMotion(GBuffer source) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 140; i++) {
            int frame = i;
            steps.add(app -> {
                if (frame >= 40 && frame < 60) {
                    ball.move(0.05f, 0f, 0f);
                } else if (frame >= 90 && frame < 110) {
                    setCamera(app, (frame - 89) * 0.08f);
                }
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> setUp(app, source), steps);
        String name = "rt-reflections-" + source.name().toLowerCase(Locale.ROOT);
        for (int i : new int[]{0, 39, 59, 89, 109, 139}) {
            frames.get(i).save(name + "-" + i, 1f);
        }
        double flicker = 0;
        for (int i = 30; i < 39; i++) {
            flicker = Math.max(flicker, getDifference(frames.get(i), frames.get(i + 1)));
        }
        double ballError = getDifference(frames.get(59), frames.get(89));
        double cameraError = getDifference(frames.get(109), frames.get(139));
        String values = "still " + flicker + ", ball moving " + ballError + ", camera moving " + cameraError;
        assertTrue(flicker < 0.01, "Noise in a still picture: " + values);
        assertTrue(ballError < 0.03, "A trail or blur behind the ball: " + values);
        assertTrue(cameraError < 0.03, "Blur while the camera moves: " + values);
    }

    /**
     * Looks into a wall-sized mirror, and compares it with an opening to a mirrored copy of the
     * room. Most of what the mirror shows is not in the picture.
     */
    @Test
    void mirrorMatchesMirroredScene() throws Exception {
        List<Frame> pictures = new ArrayList<>();
        for (boolean copy : new boolean[]{false, true}) {
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                steps.add(app -> { });
            }
            List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                app.getCamera().setLocation(new Vector3f(0f, 1.5f, 3f));
                app.getCamera().lookAt(new Vector3f(0f, 1.2f, 0f), Vector3f.UNIT_Y);
                Node root = app.getRootNode();
                addRoom(app, root, 1f);
                // The copy gets its light from the mirrored direction, so there it needs its own.
                root.addLight(new DirectionalLight(new Vector3f(0.6f, -1f, 0f).normalizeLocal(), ColorRGBA.White.mult(3f)));
                if (copy) {
                    addRoom(app, root, -1f);
                } else {
                    Geometry mirror = add(app, root, new Quad(40f, 40f), ColorRGBA.White, 1f, 0f);
                    mirror.setLocalTranslation(-20f, -20f, 0f);
                }
                FrameGraph graph = new FrameGraph(app.getAssetManager());
                graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
                graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
                graph.setTechnique(RenderSlots.REFLECTIONS, new RayTracedReflections());
                app.getViewPort().setPipeline(graph);
            }, steps);
            pictures.add(frames.get(19));
        }
        pictures.get(0).save("rt-reflections-mirror", 1f);
        pictures.get(1).save("rt-reflections-mirror-expected", 1f);
        double difference = getDifference(pictures.get(0), pictures.get(1));
        assertTrue(getAverage(pictures.get(1)) > 0.05, "Nothing to see");
        assertEquals(0, difference, 0.05, "The mirror shows something else");
    }

    /** Adds a floor and some objects in front of the mirror (side = 1) or behind it (-1). */
    private static void addRoom(SimpleApplication app, Node root, float side) {
        Node room = new Node("Room");
        // Without shadows in the direct picture, nothing may block the light here.
        add(app, room, new Box(6f, 0.1f, 4f), ColorRGBA.LightGray, 0f, 1f).setLocalTranslation(0f, -0.1f, 4f * side);
        Geometry box = add(app, room, new Box(0.5f, 0.5f, 0.5f), ColorRGBA.White, 0f, 1f);
        box.getMaterial().setTexture("BaseColorMap", app.getAssetManager().loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg"));
        box.setLocalTranslation(-1.2f, 1.5f, 5f * side);
        box.setLocalRotation(new Quaternion().fromAngles(0f, FastMath.QUARTER_PI * side, 0f));
        Geometry sphere = add(app, room, new Sphere(32, 32, 0.6f), ColorRGBA.Cyan, 0f, 1f);
        sphere.setLocalTranslation(1.2f, 1.5f, 5f * side);
        root.attachChild(room);
    }

    /**
     * Shows an animated model, an instanced sheet with holes, objects with older materials and
     * the sky in a mirror. All of it is behind the camera.
     */
    @Test
    void everythingIsReflected() throws Exception {
        Spatial[] model = new Spatial[1];
        compareWithMirror("everything", (app, root) -> addObjects(app, root, model),
                app -> model[0].getControl(AnimComposer.class).setTime("Default", 0.4));
    }

    /** Textures that lie on the surface in their own way, with the second texture coordinates and holes. */
    @Test
    void movedTexturesAreReflected() throws Exception {
        compareWithMirror("moved-textures", TestRayTracedReflections::addMovedTextures, app -> { });
    }

    private static void addMovedTextures(SimpleApplication app, Node root) {
        Matrix3f turned = new Matrix3f(0.8f, -0.9f, 0.3f, 0.9f, 0.8f, -0.2f, 0f, 0f, 1f);
        Matrix3f larger = new Matrix3f(0.5f, 0f, 0.4f, 0f, 0.5f, 0.1f, 0f, 0f, 1f);
        for (int i = 0; i < 4; i++) {
            Mesh mesh = new Quad(1.1f, 1.1f);
            // Turned by a quarter compared with the first ones
            mesh.setBuffer(VertexBuffer.Type.TexCoord2, 2, new float[]{0f, 1f, 0f, 0f, 1f, 0f, 1f, 1f});
            Geometry sign = add(app, root, mesh, ColorRGBA.White, 0f, 1f);
            sign.rotate(0f, FastMath.PI, 0f);
            sign.setLocalTranslation(-1.5f + 1.4f * i, 0.8f, 4f);
            Material material = sign.getMaterial();
            Texture texture = app.getAssetManager().loadTexture(
                    i < 2 ? "Textures/Terrain/BrickWall/BrickWall.jpg" : "Models/Tree/Leaves.png");
            texture.setWrap(Texture.WrapMode.Repeat);
            material.setBoolean("UseTextureTransforms", true);
            String map = i == 1 ? "EmissiveMap" : "BaseColorMap";
            material.setTexture(map, texture);
            material.setParam(map + "Transform", VarType.Matrix3, i % 2 == 0 ? turned : larger);
            material.setInt(map + "TexCoord", i == 0 ? 0 : 1);
            if (i >= 2) {
                material.setFloat("AlphaDiscardThreshold", 0.5f);
                material.setBoolean("IgnoreAlpha", i == 3);
            }
        }
    }

    /**
     * Shows objects behind the camera in a mirror, and compares that with a direct look at them.
     */
    private static void compareWithMirror(String name, BiConsumer<SimpleApplication, Node> content,
            Consumer<SimpleApplication> step) throws Exception {
        List<Frame> pictures = new ArrayList<>();
        for (boolean mirrored : new boolean[]{true, false}) {
            List<Consumer<SimpleApplication>> steps = Collections.nCopies(30, step);
            List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                // Without a mirror, the camera is where the image of the camera would be.
                app.getCamera().setLocation(new Vector3f(0f, 1.4f, mirrored ? 2f : -2f));
                app.getCamera().lookAtDirection(mirrored ? Vector3f.UNIT_Z.negate() : Vector3f.UNIT_Z.clone(),
                        Vector3f.UNIT_Y);
                Node root = app.getRootNode();
                root.addLight(new DirectionalLight(new Vector3f(-0.5f, -1f, 0.8f).normalizeLocal(),
                        ColorRGBA.White.mult(1.5f)));
                root.addLight(new AmbientLight(ColorRGBA.White.mult(0.3f)));
                Texture sky = app.getAssetManager().loadTexture("Textures/Sky/Bright/BrightSky.dds");
                root.attachChild(SkyFactory.createSky(app.getAssetManager(), sky, SkyFactory.EnvMapType.CubeMap));
                content.accept(app, root);
                if (mirrored) {
                    add(app, root, new Quad(40f, 40f), ColorRGBA.White, 1f, 0f).setLocalTranslation(-20f, -20f, 0f);
                }
                FrameGraph graph = new FrameGraph(app.getAssetManager());
                graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
                graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
                graph.setTechnique(RenderSlots.REFLECTIONS, new RayTracedReflections());
                app.getViewPort().setPipeline(graph);
            }, steps);
            pictures.add(frames.get(29));
        }
        Frame expected = pictures.get(1);
        Frame flipped = new Frame(expected.width, expected.height);
        for (int i = 0; i < flipped.rgba.length; i++) {
            int x = i / 4 % expected.width;
            flipped.rgba[i] = expected.rgba[i + 4 * (expected.width - 1 - 2 * x)];
        }
        pictures.get(0).save("rt-reflections-" + name, 1f);
        flipped.save("rt-reflections-" + name + "-expected", 1f);
        double difference = getDifference(pictures.get(0), flipped);
        assertEquals(0, difference, 0.015, "The mirror shows something else");
    }

    /**
     * A parallel camera in the middle of the scene, whose near plane is behind it, and an object
     * with normals without a length, which must not spread through the picture.
     */
    @Test
    void parallelCameraAndBrokenNormals() throws Exception {
        Vector3f box = new Vector3f();
        Vector3f mirrored = new Vector3f();
        Vector3f emptyFloor = new Vector3f();
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            Camera camera = app.getCamera();
            camera.setParallelProjection(true);
            float width = 3f * WIDTH / HEIGHT;
            camera.setFrustum(-20f, 20f, -width, width, 3f, -3f);
            camera.setLocation(new Vector3f(0f, 0f, 0f));
            camera.lookAtDirection(new Vector3f(0f, -0.5f, -1f).normalizeLocal(), Vector3f.UNIT_Y);
            Node root = app.getRootNode();
            root.addLight(new DirectionalLight(new Vector3f(-0.3f, -1f, -0.6f).normalizeLocal(),
                    ColorRGBA.White.mult(2f)));
            Geometry floor = add(app, root, new Quad(40f, 40f), ColorRGBA.White, 1f, 0.1f);
            floor.rotate(-FastMath.HALF_PI, 0f, 0f);
            floor.setLocalTranslation(-20f, 0f, 20f);
            Geometry red = add(app, root, new Box(1f, 1f, 1f), ColorRGBA.Red, 0f, 1f);
            red.setLocalTranslation(0f, 1f, -1f);
            Mesh broken = new Quad(0.5f, 0.5f);
            broken.setBuffer(VertexBuffer.Type.Normal, 3, new float[12]);
            add(app, root, broken, ColorRGBA.Blue, 1f, 0.2f).setLocalTranslation(3f, 1f, 1f);

            FrameGraph graph = new FrameGraph(app.getAssetManager());
            graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
            graph.setTechnique(RenderSlots.REFLECTIONS, new RayTracedReflections());
            app.getViewPort().setPipeline(graph);
            app.getRootNode().updateGeometricState();
            camera.getScreenCoordinates(new Vector3f(0f, 1.2f, 0f), box);
            camera.getScreenCoordinates(new Vector3f(0f, 0f, 0.8f), mirrored);
            camera.getScreenCoordinates(new Vector3f(-4f, 0f, 0.8f), emptyFloor);
        }, Collections.nCopies(30, app -> { }));
        Frame last = frames.get(29);
        last.save("rt-reflections-parallel", 1f);
        int broken = 0;
        for (float value : last.rgba) {
            if (Float.isNaN(value) || Float.isInfinite(value)) {
                broken++;
            }
        }
        // The quad itself is lit with its broken normals, and nothing around it.
        assertTrue(broken < 4 * 700, broken + " broken values");
        float red = last.get((int) box.x, (int) box.y, 0);
        assertTrue(red > 0.1f, "No box");
        assertTrue(last.get((int) mirrored.x, (int) mirrored.y, 0) > 0.4f * red, "The box is not reflected");
        assertTrue(last.get((int) emptyFloor.x, (int) emptyFloor.y, 0) < 0.1f * red, "The floor should be dark");
    }

    private static void addObjects(SimpleApplication app, Node root, Spatial[] model) {
        Node jaime = (Node) app.getAssetManager().loadModel("Models/Jaime/Jaime.j3o");
        AnimMigrationUtils.migrate(jaime);
        jaime.setLocalTranslation(0f, 0.3f, 5f);
        jaime.rotate(0f, FastMath.PI, 0f);
        jaime.getControl(SkinningControl.class).setHardwareSkinningPreferred(true);
        AnimComposer composer = jaime.getControl(AnimComposer.class);
        composer.setCurrentAction(composer.getAnimClipsNames().contains("Wave") ? "Wave"
                : composer.getAnimClipsNames().iterator().next());
        root.attachChild(jaime);
        model[0] = jaime;

        Material phong = new Material(app.getAssetManager(), "Common/MatDefs/Light/Lighting.j3md");
        phong.setBoolean("UseMaterialColors", true);
        phong.setColor("Diffuse", ColorRGBA.Orange);
        phong.setColor("Ambient", ColorRGBA.Orange);
        Geometry sphere = new Geometry("Phong", new Sphere(32, 32, 0.4f));
        sphere.setMaterial(phong);
        sphere.setLocalTranslation(-1.5f, 1.4f, 5f);
        root.attachChild(sphere);

        Material unshaded = new Material(app.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        unshaded.setTexture("ColorMap", app.getAssetManager().loadTexture("Interface/Logo/Monkey.jpg"));
        Geometry sign = new Geometry("Unshaded", new Quad(0.8f, 0.8f));
        sign.setMaterial(unshaded);
        sign.rotate(0f, FastMath.PI, 0f);
        sign.setLocalTranslation(2.2f, 1f, 5f);
        root.attachChild(sign);

        InstancedNode instances = new InstancedNode("Instances");
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Light/PBRLighting.j3md");
        Texture leaves = app.getAssetManager().loadTexture("Interface/Logo/Monkey.png");
        material.setTexture("BaseColorMap", leaves);
        material.setFloat("AlphaDiscardThreshold", 0.5f);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 1f);
        material.setBoolean("UseInstancing", true);
        Mesh quad = new Quad(0.7f, 0.7f);
        for (int i = 0; i < 3; i++) {
            Geometry leaf = new Geometry("Leaf", quad);
            leaf.setMaterial(material);
            leaf.rotate(0f, FastMath.PI, 0f);
            leaf.setLocalTranslation(-1.7f + 1.9f * i, 2.2f, 5.5f);
            leaf.setLocalScale(1f, 1f - 0.2f * i, 1f);
            instances.attachChild(leaf);
        }
        instances.instance();
        root.attachChild(instances);
    }

    private static double getAverage(Frame frame) {
        double sum = 0;
        for (int i = 1; i < frame.rgba.length; i += 4) {
            sum += frame.rgba[i];
        }
        return sum / (frame.width * frame.height);
    }

    /** Returns the root mean square difference, for colors limited to 1. */
    private static double getDifference(Frame a, Frame b) {
        double sum = 0;
        for (int i = 0; i < a.rgba.length; i++) {
            if (i % 4 != 3) {
                double d = Math.min(1f, a.rgba[i]) - Math.min(1f, b.rgba[i]);
                sum += d * d;
            }
        }
        return Math.sqrt(sum / (3.0 * a.width * a.height));
    }
}
