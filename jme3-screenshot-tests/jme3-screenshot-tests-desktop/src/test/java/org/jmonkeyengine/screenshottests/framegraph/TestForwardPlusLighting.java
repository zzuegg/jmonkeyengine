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
import com.jme3.asset.AssetManager;
import com.jme3.light.BasicProbeBlendingStrategy;
import com.jme3.light.DefaultLightFilter;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.TechniqueDef.LightMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.shader.VarType;
import com.jme3.texture.Texture;
import com.jme3.texture.TextureArray;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.testframework.ShaderLanguage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Forward+ lighting must look like forward lighting, with all kinds of objects. Both are
 * rendered here and compared with each other, so there are no reference images.
 */
@Tag("integration")
class TestForwardPlusLighting {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    private static final int VARIANTS = 3;

    private final TestDeferredLighting scene = new TestDeferredLighting();

    private static Geometry phong(AssetManager assets, Geometry geometry, ColorRGBA color) {
        Material material = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", color);
        material.setColor("Ambient", color);
        material.setColor("Specular", ColorRGBA.White);
        material.setFloat("Shininess", 40f);
        geometry.setMaterial(material);
        return geometry;
    }

    private static void makeTransparent(Geometry geometry) {
        geometry.getMaterial().getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        geometry.setQueueBucket(Bucket.Transparent);
    }

    /** Adds a slope for each terrain material with lighting. */
    private static void addTerrain(AssetManager assets, Node root) {
        String[] names = {"TerrainLighting", "PBRTerrain", "AdvancedPBRTerrain"};
        for (int i = 0; i < names.length; i++) {
            Material material = new Material(assets, "Common/MatDefs/Terrain/" + names[i] + ".j3md");
            Texture rock = loadRepeated(assets, "Textures/Terrain/Rock2/rock.jpg");
            Texture bricks = loadRepeated(assets, "Textures/Terrain/BrickWall/BrickWall.jpg");
            Texture normals = loadRepeated(assets, "Textures/Terrain/BrickWall/BrickWall_normal.jpg");
            material.setTexture("AlphaMap", assets.loadTexture("Textures/Terrain/splat/alphamap.png"));
            if (names[i].equals("AdvancedPBRTerrain")) {
                material.setTexture("AlbedoTextureArray", new TextureArray(
                        List.of(rock.getImage(), bricks.getImage())));
                material.setInt("AlbedoMap_0", 0);
                material.setInt("AlbedoMap_1", 1);
            } else {
                boolean isPbr = names[i].equals("PBRTerrain");
                material.setTexture(isPbr ? "AlbedoMap_0" : "DiffuseMap", rock);
                material.setTexture(isPbr ? "AlbedoMap_1" : "DiffuseMap_1", bricks);
                material.setTexture("NormalMap_1", normals);
            }
            if (names[i].equals("TerrainLighting")) {
                material.setFloat("Shininess", 20f);
                material.setFloat("DiffuseMap_0_scale", 1f);
                material.setFloat("DiffuseMap_1_scale", 1f);
            }
            Geometry slope = new Geometry(names[i], new Box(1f, 0.05f, 0.8f));
            MikktspaceTangentGenerator.generate(slope);
            slope.setMaterial(material);
            slope.rotate(0.9f, 0f, 0f);
            TestDeferredLighting.place(root, slope, i * 2.3f - 2.3f, 2.8f, -1f);
        }
    }

    private static Texture loadRepeated(AssetManager assets, String name) {
        Texture texture = assets.loadTexture(name);
        texture.setWrap(Texture.WrapMode.Repeat);
        return texture;
    }

    private void setUp(SimpleApplication app) {
        scene.setUp(app);
        AssetManager assets = app.getAssetManager();
        Node root = app.getRootNode();

        Geometry wall = phong(assets, new Geometry("Wall", new Box(3f, 0.6f, 0.1f)), ColorRGBA.White);
        MikktspaceTangentGenerator.generate(wall);
        Texture bricks = assets.loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg");
        wall.getMaterial().setTexture("DiffuseMap", bricks);
        wall.getMaterial().setTexture("NormalMap",
                assets.loadTexture("Textures/Terrain/BrickWall/BrickWall_normal.jpg"));
        TestDeferredLighting.place(root, wall, -2.5f, 0.6f, -2.5f);

        Geometry mirror = phong(assets, TestDeferredLighting.ball(), ColorRGBA.Gray);
        mirror.getMaterial().setTexture("EnvMap",
                assets.loadTexture("Textures/Sky/Bright/BrightSky.dds"));
        mirror.getMaterial().setVector3("FresnelParams", new Vector3f(0.2f, 0.4f, 2f));
        TestDeferredLighting.place(root, mirror, 5f, 2.5f, 2.5f);

        Geometry ramp = phong(assets, TestDeferredLighting.ball(), ColorRGBA.White);
        ramp.getMaterial().setTexture("ColorRamp", assets.loadTexture("Textures/ColorRamp/toon.png"));
        TestDeferredLighting.place(root, ramp, 5f, 3.3f, 1f);

        // Vertices cannot use the clusters.
        Geometry vertexLit = phong(assets, TestDeferredLighting.ball(), ColorRGBA.Cyan);
        vertexLit.getMaterial().setBoolean("VertexLighting", true);
        TestDeferredLighting.place(root, vertexLit, -5f, 2.8f, 1.5f);

        // Needs a pass for each light.
        Geometry multiPass = phong(assets, TestDeferredLighting.ball(), ColorRGBA.Magenta);
        LightMode mode = app.getRenderManager().getPreferredLightMode();
        app.getRenderManager().setPreferredLightMode(LightMode.MultiPass);
        multiPass.getMaterial().selectTechnique("Default", app.getRenderManager());
        app.getRenderManager().setPreferredLightMode(mode);
        TestDeferredLighting.place(root, multiPass, -4f, 2.8f, 0f);

        Geometry fog = phong(assets, TestDeferredLighting.ball(), ColorRGBA.Red);
        fog.getMaterial().setBoolean("UseFog", true);
        fog.getMaterial().setColor("FogColor", ColorRGBA.Blue);
        fog.getMaterial().setVector2("LinearFog", new Vector2f(1f, 20f));
        TestDeferredLighting.place(root, fog, -1f, 2.5f, 1f);

        Geometry glass = TestDeferredLighting.pbr(assets, new Geometry("Glass", new Box(0.8f, 0.8f, 0.05f)),
                new ColorRGBA(0.2f, 0.9f, 0.9f, 0.4f), 0f, 0.3f);
        makeTransparent(glass);
        TestDeferredLighting.place(root, glass, -1.5f, 1f, 4f);
        Geometry foil = phong(assets, new Geometry("Foil", new Box(0.8f, 0.8f, 0.05f)),
                new ColorRGBA(0.9f, 0.9f, 0.2f, 0.4f));
        makeTransparent(foil);
        TestDeferredLighting.place(root, foil, 1.8f, 1f, 4f);
        TestDeferredLighting.smoothHighlights(root, false);

        addTerrain(assets, root);

        // Shares no lights with the rest.
        Node other = new Node("Other scene");
        other.addLight(new PointLight(new Vector3f(1f, 4f, 2f), new ColorRGBA(5f, 0f, 10f, 1f), 4f));
        TestDeferredLighting.place(other, TestDeferredLighting.pbr(assets, TestDeferredLighting.ball(),
                ColorRGBA.White, 0f, 0.5f), 1f, 3f, 1f);
        other.updateGeometricState();
        app.getViewPort().attachScene(other);
    }

    private static void addSpecialLights(SimpleApplication app) {
        Node root = app.getRootNode();
        // Shines on one object twice.
        PointLight twice = new PointLight(new Vector3f(1.5f, 2f, 4.5f), new ColorRGBA(8f, 1f, 1f, 1f), 4f);
        root.addLight(twice);
        root.getChild("Ball").addLight(twice);
        // Belongs to a node, but reaches the whole scene.
        root.getChild("Floor").addLight(new PointLight(new Vector3f(-2f, 1f, 5f), new ColorRGBA(1f, 1f, 9f, 1f), 3f, true));
        // Wider than its angle says.
        Vector3f direction = new Vector3f(-1f, -0.15f, 0f).normalizeLocal();
        root.addLight(new SpotLight(new Vector3f(9f, 1.5f, 3.4f), direction, 200f,
                new ColorRGBA(400f, 400f, 100f, 1f), 0.02f, 0.02f));
        // Takes the first light probe, so their order matters.
        LightProbe first = null;
        for (Light light : root.getLocalLightList()) {
            if (light instanceof LightProbe && first == null) {
                first = (LightProbe) light;
            }
        }
        LightProbe dark = new LightProbe();
        dark.setPrefilteredMap(first.getPrefilteredEnvMap());
        dark.setNbMipMaps(first.getNbMipMaps());
        Vector3f[] coefficients = new Vector3f[9];
        for (int i = 0; i < 9; i++) {
            coefficients[i] = first.getShCoeffs()[i].mult(0.2f);
        }
        dark.setShCoeffs(coefficients);
        dark.setReady(true);
        dark.setPosition(new Vector3f(-4f, 1f, 2f));
        dark.getArea().setRadius(2f);
        root.addLight(dark);
        app.getRenderManager().setLightFilter(new DefaultLightFilter(new BasicProbeBlendingStrategy()));
        app.getRenderManager().addForcedMatParam(new MatParamOverride(VarType.Boolean, "VertexLighting", true));
    }

    /** Remembers how many objects were drawn. */
    private static int countDrawCalls(SimpleApplication app) {
        String[] labels = app.getRenderer().getStatistics().getLabels();
        int[] data = new int[labels.length];
        app.getRenderer().getStatistics().getData(data);
        for (int i = 0; i < labels.length; i++) {
            if (labels[i].equals("Objects")) {
                return data[i];
            }
        }
        throw new AssertionError("no statistics");
    }

    private void compareWithForward(String language) throws Exception {
        List<String> names = List.of("overview", "close", "orthographic", "distant", "many-lights", "low", "sun-shadows", "special-lights");
        List<Consumer<SimpleApplication>> views = List.of(
                app -> { },
                app -> {
                    app.getCamera().setLocation(new Vector3f(-2.4f, 1f, 4.6f));
                    app.getCamera().lookAt(new Vector3f(0.5f, 0.6f, 0f), Vector3f.UNIT_Y);
                },
                app -> {
                    TestDeferredLighting.overview(app);
                    app.getCamera().setParallelProjection(true);
                    app.getCamera().setFrustum(-20f, 50f, -6f, 6f, 3.4f, -3.4f);
                },
                app -> {
                    app.getCamera().setParallelProjection(false);
                    app.getCamera().setFrustumPerspective(8f, (float) WIDTH / HEIGHT, 0.5f, 5000f);
                    app.getCamera().setLocation(new Vector3f(5f, 20f, 60f));
                    app.getCamera().lookAt(new Vector3f(0f, 0.7f, 0f), Vector3f.UNIT_Y);
                },
                app -> {
                    app.getCamera().setFrustumPerspective(45f, (float) WIDTH / HEIGHT, 0.1f, 1000f);
                    TestDeferredLighting.overview(app);
                    TestDeferredLighting.manyLights(app);
                },
                app -> {
                    app.getCamera().setLocation(new Vector3f(-7f, 0.2f, 5f));
                    app.getCamera().lookAt(new Vector3f(3f, 0f, -2f), new Vector3f(0.3f, 1f, 0f));
                },
                app -> {
                    TestDeferredLighting.overview(app);
                    app.getRootNode().setShadowMode(ShadowMode.CastAndReceive);
                    for (Light light : app.getRootNode().getLocalLightList()) {
                        if (light instanceof DirectionalLight) {
                            scene.graph.setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows((DirectionalLight) light));
                        }
                    }
                },
                TestForwardPlusLighting::addSpecialLights);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        Map<Integer, Integer> drawCalls = new HashMap<>();
        for (Consumer<SimpleApplication> view : views) {
            // Forward lighting, Forward+, and transparent objects after deferred lighting.
            steps.add(view.andThen(app -> scene.graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting())));
            steps.add(app -> {
                drawCalls.put(drawCalls.size(), countDrawCalls(app));
                scene.graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting());
            });
            steps.add(app -> {
                drawCalls.put(drawCalls.size(), countDrawCalls(app));
                scene.graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
            });
        }
        StringBuilder problems = new StringBuilder();
        HdrRenderer.Frame[] forward = new HdrRenderer.Frame[1];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            if (language.equals("glsl")) {
                ShaderLanguage.useGlsl(app);
            } else {
                Assumptions.assumeTrue(ShaderLanguage.hasSlang(app));
            }
            app.getRenderer().getStatistics().setEnabled(true);
            setUp(app);
        }, steps, frame -> {
            String name = "plus-" + language + "-" + names.get(next[0] / VARIANTS);
            int variant = next[0]++ % VARIANTS;
            if (variant == 0) {
                forward[0] = frame;
                frame.saveUnchecked("lighting-" + name + "-forward", 0.6f);
            } else if (variant == 1) {
                frame.saveUnchecked("lighting-" + name, 0.6f);
                TestDeferredLighting.compare(name, forward[0], frame, 0.0005, problems);
            } else {
                // It does not choose light probes for each object.
                if (!name.endsWith("special-lights")) {
                    TestDeferredLighting.compare(name + "-deferred", forward[0], frame, 0.005, problems);
                }
            }
        });
        assertTrue(next[0] == names.size() * VARIANTS);
        assertTrue(problems.length() == 0, problems.toString());
        System.out.println("Draw calls: " + drawCalls);
        int last = 2 * names.indexOf("low");
        assertTrue(drawCalls.get(last + 1) < drawCalls.get(last) * 0.7, "the clusters are not used: " + drawCalls);
    }

    @Test
    void looksLikeForwardLightingInGlsl() throws Exception {
        compareWithForward("glsl");
    }

    @Test
    void looksLikeForwardLightingInSlang() throws Exception {
        compareWithForward("slang");
    }
}
