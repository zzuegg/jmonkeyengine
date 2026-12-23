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

import com.jme3.anim.util.AnimMigrationUtils;
import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.material.TechniqueDef.LightMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.visibility.VisibilityBuffer;
import com.jme3.renderer.visibility.VisibilityCounters;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Texture;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Compares forward and deferred lighting of objects with the material Lighting.
 */
@Tag("integration")
public class TestDeferredPhongLighting {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 480;
    private static final int COLUMNS = 8;

    private AssetManager assets;
    private FrameGraph graph;
    private Node root;
    private final List<Geometry> deferred = new ArrayList<>();
    private final List<Geometry> forward = new ArrayList<>();
    private GBufferObjects gBufferObjects;
    private int count;

    /** Only looks which objects are in the G-buffer. */
    private class Spy extends RenderTechnique {
        @Override
        protected void build(FrameGraphBuilder builder) {
            gBufferObjects = builder.find(FrameKeys.GBUFFER_OBJECTS);
        }
    }

    private Texture load(String name) {
        Texture texture = assets.loadTexture(new TextureKey(name, true));
        texture.setWrap(Texture.WrapMode.Repeat);
        return texture;
    }

    private Material add(List<Geometry> list, Mesh mesh) {
        Geometry geometry = new Geometry("Object " + count, mesh);
        Material material = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        ColorRGBA diffuse = new ColorRGBA(0.9f, 0.7f, 0.5f, 1f);
        material.setColor("Diffuse", diffuse);
        material.setColor("Ambient", diffuse.mult(0.7f));
        material.setColor("Specular", new ColorRGBA(0.5f, 0.6f, 0.4f, 1f));
        material.setFloat("Shininess", 20f);
        geometry.setMaterial(material);
        geometry.rotate(0.3f, 0.5f, 0f);
        geometry.setLocalTranslation(count % COLUMNS - 3.5f, 2.5f - count / COLUMNS * 1f, 0f);
        count++;
        root.attachChild(geometry);
        list.add(geometry);
        return material;
    }

    private Material addBox() {
        Box box = new Box(0.33f, 0.33f, 0.33f);
        MikktspaceTangentGenerator.generate(new Geometry("Box", box));
        return add(deferred, box);
    }

    private Material addBall() {
        return add(deferred, new Sphere(32, 48, 0.42f));
    }

    private void setUp(SimpleApplication app) {
        assets = app.getAssetManager();
        root = app.getRootNode();
        app.getRenderManager().setPreferredLightMode(LightMode.SinglePass);
        app.getRenderManager().setSinglePassLightBatchSize(16);
        root.addLight(new AmbientLight(new ColorRGBA(0.2f, 0.25f, 0.4f, 1f)));
        root.addLight(new AmbientLight(new ColorRGBA(0.1f, 0f, 0f, 1f)));
        root.addLight(new DirectionalLight(new Vector3f(-1f, -1.5f, -1.5f).normalizeLocal(), ColorRGBA.White.mult(0.8f)));
        root.addLight(new PointLight(new Vector3f(-2f, 1f, 1.5f), new ColorRGBA(3f, 0.5f, 0.3f, 1f), 5f));
        root.addLight(new PointLight(new Vector3f(3f, -5f, 4f), new ColorRGBA(0.1f, 0.4f, 0.1f, 1f)));
        root.addLight(new SpotLight(new Vector3f(2f, 0f, 4f), new Vector3f(0.1f, 0f, -1f).normalizeLocal(), 9f,
                new ColorRGBA(0.4f, 0.8f, 3f, 1f), 0.2f, 0.45f));

        Texture bricks = load("Textures/Terrain/BrickWall/BrickWall.jpg");
        Texture normals = load("Textures/Terrain/BrickWall/BrickWall_normal.jpg");
        Texture heights = load("Textures/Terrain/BrickWall/BrickWall_height.jpg");
        Texture packed = load("Textures/Terrain/BrickWall/BrickWall_normal_parallax.dds");
        Texture monkey = load("Interface/Logo/Monkey.jpg");

        // From rough to smooth, the first one without a highlight.
        for (float shininess : new float[]{1f, 2f, 5f, 20f, 60f, 200f, 1000f}) {
            addBall().setFloat("Shininess", shininess);
        }
        addBall().clearParam("Ambient");
        // Without colors of its own.
        addBall().setBoolean("UseMaterialColors", false);
        Material black = addBall();
        black.setColor("Diffuse", ColorRGBA.Black);
        black.setColor("Ambient", ColorRGBA.Black);

        addBox().setTexture("DiffuseMap", bricks);
        Material mapped = addBox();
        mapped.setTexture("DiffuseMap", bricks);
        mapped.setTexture("NormalMap", normals);
        mapped.setTexture("SpecularMap", monkey);
        Material otherNormals = addBox();
        otherNormals.setTexture("NormalMap", normals);
        otherNormals.setFloat("NormalType", 1f);
        Material parallax = addBox();
        parallax.setTexture("DiffuseMap", bricks);
        parallax.setTexture("ParallaxMap", heights);
        Material packedParallax = addBox();
        packedParallax.setTexture("DiffuseMap", bricks);
        packedParallax.setTexture("NormalMap", packed);
        packedParallax.setBoolean("PackedNormalParallax", true);
        Material steep = addBox();
        steep.setTexture("DiffuseMap", bricks);
        steep.setTexture("NormalMap", normals);
        steep.setTexture("ParallaxMap", heights);
        steep.setBoolean("SteepParallax", true);

        addBox().setTexture("LightMap", monkey);
        Material hsv = addBox();
        hsv.setTexture("DiffuseMap", monkey);
        hsv.setVector3("HSVOffset", new Vector3f(0.4f, 0.1f, 0.1f));
        Material discard = addBox();
        discard.setTexture("DiffuseMap", load("Interface/Logo/Monkey.png"));
        discard.setTexture("NormalMap", normals);
        discard.setFloat("AlphaDiscardThreshold", 0.5f);
        discard.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
        Material holes = addBall();
        holes.setTexture("DiffuseMap", load("Interface/Logo/Monkey.png"));
        holes.setFloat("AlphaDiscardThreshold", 0.5f);
        holes.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
        Material colors = addBox();
        colors.setBoolean("UseVertexColor", true);
        Mesh mesh = deferred.get(deferred.size() - 1).getMesh();
        float[] values = new float[mesh.getVertexCount() * 4];
        for (int i = 0; i < values.length; i++) {
            values[i] = i % 4 == 3 ? 1f : (i * 7 % 11) / 10f;
        }
        mesh.setBuffer(Type.Color, 4, values);
        // Without tangents.
        add(deferred, new Box(0.33f, 0.33f, 0.33f)).setTexture("DiffuseMap", bricks);

        // The G-buffer can't hold these.
        add(forward, new Sphere(32, 48, 0.42f)).setColor("Ambient", ColorRGBA.Blue);
        add(forward, new Sphere(32, 48, 0.42f)).setColor("Diffuse", ColorRGBA.White.mult(2f));
        add(forward, new Sphere(32, 48, 0.42f)).setBoolean("VertexLighting", true);
        add(forward, new Sphere(32, 48, 0.42f)).setTexture("ColorRamp", assets.loadTexture("Textures/ColorRamp/toon.png"));
        Material fog = add(forward, new Sphere(32, 48, 0.42f));
        fog.setBoolean("UseFog", true);
        fog.setColor("FogColor", ColorRGBA.Gray);
        fog.setFloat("ExpFog", 0.05f);

        Spatial jaime = AnimMigrationUtils.migrate(assets.loadModel("Models/Jaime/Jaime.j3o"));
        Material skin = addBall();
        jaime.setMaterial(skin);
        deferred.remove(deferred.size() - 1).removeFromParent();
        jaime.setLocalScale(0.6f);
        jaime.setLocalTranslation(-2f, -2.9f, 0.5f);
        root.attachChild(jaime);

        InstancedNode instanced = new InstancedNode("Instanced");
        Geometry peg = new Geometry("Peg", new Box(0.1f, 0.3f, 0.1f));
        peg.setMaterial(skin.clone());
        peg.getMaterial().setBoolean("UseInstancing", true);
        for (int i = 0; i < 8; i++) {
            Geometry copy = peg.clone(false);
            copy.setLocalTranslation(i * 0.5f, -2.6f, 0f);
            copy.rotate(0f, i * 0.2f, 0f);
            instanced.attachChild(copy);
        }
        instanced.instance();
        root.attachChild(instanced);

        // A material of the other kind. The light probe reaches only this object, but as it does
        // not matter for the others, all are still lit together.
        Geometry floor = TestDeferredLighting.pbr(assets, new Geometry("Floor", new Box(5f, 0.1f, 2f)),
                ColorRGBA.Gray, 0f, 0.5f);
        TestDeferredLighting.place(root, floor, 0f, -3f, 0f);
        TestDeferredLighting.smoothHighlights(floor, false);
        deferred.add(floor);
        Node probeScene = (Node) assets.loadModel("Scenes/defaultProbe.j3o");
        LightProbe probe = (LightProbe) probeScene.getLocalLightList().get(0);
        probe.setPosition(new Vector3f(4f, -4f, 0f));
        probe.getArea().setRadius(1.2f);
        root.addLight(probe);

        graph = new FrameGraph(assets);
        app.getViewPort().setPipeline(graph);
        app.getCamera().setLocation(new Vector3f(0f, 0f, 8.2f));
        app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
    }

    @Test
    void looksLikeForwardLighting() throws Exception {
        List<Consumer<SimpleApplication>> steps = List.of(
                app -> graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting()),
                app -> {
                    graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
                    graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
                    graph.setTechnique(RenderSlots.TRANSPARENCY, new Spy());
                },
                app -> {
                    graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
                    app.getCamera().setParallelProjection(true);
                    app.getCamera().setFrustum(-20f, 50f, -4f, 4f, 3f, -3f);
                    app.getCamera().setLocation(new Vector3f(3f, 2f, 8f));
                    app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
                },
                app -> graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting()));
        String[] names = {"phong-perspective", "phong-parallel"};
        StringBuilder problems = new StringBuilder();
        HdrRenderer.Frame[] expected = new HdrRenderer.Frame[1];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps, frame -> {
            String name = names[next[0] / 2];
            boolean isForward = next[0]++ % 2 == 0;
            frame.saveUnchecked("lighting-" + name + (isForward ? "-forward" : "-deferred"), 1f);
            if (isForward) {
                expected[0] = frame;
                return;
            }
            for (Geometry geometry : deferred) {
                assertTrue(gBufferObjects.test(geometry), geometry + " is not in the G-buffer");
            }
            for (Geometry geometry : forward) {
                assertTrue(!gBufferObjects.test(geometry), geometry + " is in the G-buffer");
            }
            TestDeferredLighting.compare(name, expected[0], frame, 0.005, problems);
        });
        assertEquals(steps.size(), next[0]);
        assertEquals("", problems.toString());
    }

    /** The visibility buffer must fill the G-buffer like drawing the objects one by one does. */
    @Test
    void visibilityBufferLooksTheSame() throws Exception {
        VisibilityBuffer buffer = new VisibilityBuffer();
        VisibilityCounters counters = new VisibilityCounters(buffer);
        Consumer<SimpleApplication> useBuffer = app -> {
            Assumptions.assumeTrue(buffer.isSupported(app.getRenderer()), "needs compute shaders and Slang");
            graph.setTechnique(RenderSlots.GEOMETRY, buffer);
        };
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            // Seen from behind, and mirrored
            Geometry sheet = new Geometry("Sheet", new Quad(0.7f, 0.7f));
            sheet.setMaterial(addBox());
            sheet.getMaterial().getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
            sheet.rotate(0.3f, FastMath.PI - 0.4f, 0f);
            sheet.setLocalTranslation(1.6f, -1.8f, 0f);
            root.attachChild(sheet);
            addBox().setTexture("DiffuseMap", load("Interface/Logo/Monkey.jpg"));
            deferred.get(deferred.size() - 1).setLocalScale(-1f, 1f, 1f);
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        }, List.of(
                app -> graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry()),
                useBuffer,
                app -> {
                    graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
                    app.getCamera().setParallelProjection(true);
                    app.getCamera().setFrustum(-20f, 50f, -4f, 4f, 3f, -3f);
                    app.getCamera().setLocation(new Vector3f(3f, 2f, 8f));
                    app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
                },
                useBuffer,
                app -> graph.setTechnique(RenderSlots.FINISHING, counters)));
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < 2; i++) {
            String name = i == 0 ? "phong-visibility-perspective" : "phong-visibility-parallel";
            frames.get(i * 2).save("lighting-" + name + "-expected", 1f);
            frames.get(i * 2 + 1).save("lighting-" + name, 1f);
            TestDeferredLighting.compare(name, frames.get(i * 2), frames.get(i * 2 + 1), 0.002, problems);
        }
        assertEquals("", problems.toString());
        counters.read(x -> frames.get(4).get(x, 0, 0));
        System.out.println("visibility counters with Lighting: " + counters);
        assertTrue(counters.triangles > 5000, "drawn as usual: " + counters);
        if (counters.supportsHoles) {
            assertTrue(counters.trianglesWithHoles > 0, "holes are drawn as usual: " + counters);
        }
    }

    /** The colors must also be right in a scene without ambient light, and far from white. */
    @Test
    void ambientOcclusionDimsOnlyAmbientLight() throws Exception {
        PointLight lamp = new PointLight(new Vector3f(0f, 1f, 2f), ColorRGBA.White, 8f);
        AmbientLight ambient = new AmbientLight(ColorRGBA.White.mult(0.5f));
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH / 2, HEIGHT / 2, app -> {
            assets = app.getAssetManager();
            root = app.getRootNode();
            root.addLight(lamp);
            root.addLight(ambient);
            addBall();
            deferred.get(0).setLocalTranslation(0f, 0f, 0f);
            app.getCamera().setLocation(new Vector3f(0f, 0f, 1.5f));
            app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
            graph = new FrameGraph(assets);
            app.getViewPort().setPipeline(graph);
            graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        }, List.of(app -> { }, app -> ambient.setEnabled(false), app -> {
            ambient.setEnabled(true);
            graph.setTechnique(RenderSlots.SHADOWS, new TestDeferredLighting.Constants(new PointLight()));
        }));
        float brightest = 0f;
        float largest = 0f;
        for (int i = 0; i < frames.get(0).rgba.length; i++) {
            brightest = Math.max(brightest, frames.get(0).rgba[i] - frames.get(1).rgba[i]);
            largest = Math.max(largest, FastMath.abs(frames.get(2).rgba[i] - frames.get(1).rgba[i]));
        }
        assertTrue(brightest > 0.05f, "ambient light has no effect: " + brightest);
        assertTrue(largest < 0.001f, "differs from a scene without ambient light by " + largest);
    }
}
