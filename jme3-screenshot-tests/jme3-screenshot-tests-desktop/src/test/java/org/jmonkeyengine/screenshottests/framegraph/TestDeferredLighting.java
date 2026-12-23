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
import com.jme3.anim.crowd.CrowdNode;
import com.jme3.anim.util.AnimMigrationUtils;
import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.shader.VarType;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.util.SkyFactory;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Deferred lighting must look like forward lighting. Both are rendered here and compared
 * with each other, so there are no reference images.
 */
@Tag("integration")
class TestDeferredLighting {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    private static final int VARIANTS = 4;

    FrameGraph graph;

    void setUp(SimpleApplication app) {
        AssetManager assets = app.getAssetManager();
        Node root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White.mult(1.5f)));
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.6f)));
        Node probe = (Node) assets.loadModel("Scenes/defaultProbe.j3o");
        root.addLight(probe.getLocalLightList().get(0));
        root.attachChild(SkyFactory.createSky(assets, "Textures/Sky/Path.hdr", SkyFactory.EnvMapType.EquirectMap));

        root.addLight(new PointLight(new Vector3f(-3f, 1.5f, 2.5f), new ColorRGBA(20f, 4f, 2f, 1f), 5f));
        root.addLight(new PointLight(new Vector3f(3.5f, 1f, 3f), new ColorRGBA(2f, 5f, 20f, 1f), 4f));
        root.addLight(new PointLight(new Vector3f(0f, 5f, -4f), new ColorRGBA(3f, 6f, 3f, 1f)));
        root.addLight(new SpotLight(new Vector3f(0f, 4f, 4f), new Vector3f(0.2f, -1f, -0.3f).normalizeLocal(), 9f,
                new ColorRGBA(30f, 28f, 10f, 1f), 0.2f, 0.45f));
        root.addLight(new SpotLight(new Vector3f(-5f, 1f, -1f), new Vector3f(1f, 0f, 0f), 6f,
                new ColorRGBA(2f, 20f, 18f, 1f), 0.7f, 1.1f));

        Geometry floor = pbr(assets, new Geometry("Floor", new Box(8f, 0.1f, 6f)), new ColorRGBA(0.35f, 0.33f, 0.3f, 1f), 0f, 0.6f);
        place(root, floor, 0f, -0.1f, 0f);

        Geometry tank = (Geometry) assets.loadModel("Models/Tank/tank.j3o");
        MikktspaceTangentGenerator.generate(tank);
        tank.setMaterial(assets.loadMaterial("Models/Tank/tank.j3m"));
        tank.setLocalScale(0.3f);
        place(root, tank, 0f, 0.6f, 0f);

        for (int i = 0; i < 5; i++) {
            place(root, pbr(assets, ball(), new ColorRGBA(1f, 0.7f, 0.3f, 1f), 1f, 0.05f + i * 0.22f), i * 1.1f - 2.2f, 0.45f, 3f);
            place(root, pbr(assets, ball(), new ColorRGBA(0.1f, 0.4f, 0.8f, 1f), 0f, 0.05f + i * 0.22f), i * 1.1f - 2.2f, 1.5f, 3f);
        }

        Geometry gloss = pbr(assets, ball(), new ColorRGBA(0.6f, 0.2f, 0.1f, 1f), 0f, 1f);
        gloss.getMaterial().setBoolean("UseSpecGloss", true);
        gloss.getMaterial().setColor("Specular", new ColorRGBA(0.2f, 0.2f, 0.2f, 1f));
        gloss.getMaterial().setFloat("Glossiness", 0.7f);
        place(root, gloss, -4f, 0.45f, 1f);

        // A gold-like specular color without diffuse color.
        Geometry gold = pbr(assets, ball(), ColorRGBA.Black, 0f, 1f);
        gold.getMaterial().setBoolean("UseSpecGloss", true);
        gold.getMaterial().setColor("Specular", new ColorRGBA(1f, 0.7f, 0.3f, 1f));
        gold.getMaterial().setFloat("Glossiness", 0.6f);
        place(root, gold, -4f, 0.45f, 2f);

        Geometry glow = pbr(assets, ball(), ColorRGBA.Gray, 0f, 0.5f);
        glow.getMaterial().setColor("Emissive", new ColorRGBA(0.5f, 0.1f, 1f, 1f));
        place(root, glow, 4f, 0.45f, 1f);

        Geometry baked = pbr(assets, new Geometry("Baked", new Box(0.6f, 0.6f, 0.6f)), ColorRGBA.White, 0f, 0.8f);
        baked.getMaterial().setTexture("LightMap", assets.loadTexture("Textures/Terrain/BrickWall/BrickWall.jpg"));
        place(root, baked, 3.6f, 0.6f, -1f);

        Geometry leaves = pbr(assets, new Geometry("Leaves", new Quad(1.5f, 1.5f)), ColorRGBA.White, 0f, 0.8f);
        Texture monkey = assets.loadTexture("Interface/Logo/Monkey.png");
        leaves.getMaterial().setTexture("BaseColorMap", monkey);
        leaves.getMaterial().setFloat("AlphaDiscardThreshold", 0.5f);
        place(root, leaves, -5f, 0f, 0f);

        Spatial jaime = AnimMigrationUtils.migrate(assets.loadModel("Models/Jaime/Jaime.j3o"));
        jaime.setMaterial(pbr(assets, ball(), new ColorRGBA(0.5f, 0.35f, 0.2f, 1f), 0f, 0.7f).getMaterial());
        assertTrue(hasSkinning(jaime));
        place(root, (Node) jaime, 1.7f, 0f, 1.2f);

        // Goes into the G-buffer if Slang fills it.
        Geometry moved = pbr(assets, ball(), ColorRGBA.White, 0f, 0.4f);
        moved.getMaterial().setTexture("BaseColorMap", monkey);
        moved.getMaterial().setBoolean("UseTextureTransforms", true);
        moved.getMaterial().setParam("BaseColorMapTransform", VarType.Matrix3,
                new Matrix3f(0f, -3f, 0f, 2f, 0f, 0.3f, 0f, 0f, 1f));
        moved.getMaterial().setFloat("AlphaDiscardThreshold", 0.5f);
        moved.getMaterial().setBoolean("IgnoreAlpha", true);
        place(root, moved, 4f, 0.45f, 2f);
        Acceptance acceptance = new Acceptance();
        acceptance.update(app.getViewPort(), app.getRenderManager());
        boolean slang = app.getRenderer().getCaps().contains(Caps.Slang)
                || Boolean.getBoolean("jme.screenshot.precompiledSlang");
        assertEquals(slang, acceptance.accepts(moved));

        // An object with the older light model, and objects that a G-buffer cannot hold.
        Geometry phong = ball();
        Material lighting = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
        lighting.setBoolean("UseMaterialColors", true);
        lighting.setColor("Diffuse", ColorRGBA.Green);
        phong.setMaterial(lighting);
        place(root, phong, 5f, 0.45f, 2.5f);
        Geometry flat = ball();
        flat.setMaterial(new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md"));
        place(root, flat, 5f, 1.5f, 2.5f);
        Geometry fog = pbr(assets, ball(), ColorRGBA.Red, 0f, 0.5f);
        fog.getMaterial().setBoolean("UseFog", true);
        fog.getMaterial().setColor("FogColor", ColorRGBA.White);
        fog.getMaterial().setVector2("LinearFog", new Vector2f(1f, 20f));
        place(root, fog, 5f, 0.45f, 0.5f);
        // This light must not reach the other objects.
        Node own = new Node("Own light");
        own.addLight(new PointLight(new Vector3f(-1.5f, 1.2f, 4.5f), new ColorRGBA(0f, 40f, 0f, 1f), 6f));
        root.attachChild(own);
        place(own, pbr(assets, ball(), ColorRGBA.White, 0f, 0.5f), -2.8f, 0.45f, 4f);

        // Reaches only a few objects.
        LightProbe large = (LightProbe) probe.getLocalLightList().get(0);
        LightProbe local = new LightProbe();
        local.setPrefilteredMap(large.getPrefilteredEnvMap());
        local.setShCoeffs(large.getShCoeffs());
        local.setNbMipMaps(large.getNbMipMaps());
        local.setReady(true);
        local.setPosition(new Vector3f(5f, 1f, 1.5f));
        local.getArea().setRadius(0.8f);
        root.addLight(local);

        Geometry overridden = pbr(assets, ball(), ColorRGBA.Yellow, 0f, 0.5f);
        overridden.addMatParamOverride(new MatParamOverride(VarType.Boolean, "UseFog", true));
        overridden.addMatParamOverride(new MatParamOverride(VarType.Vector2, "LinearFog", new Vector2f(1f, 15f)));
        overridden.addMatParamOverride(new MatParamOverride(VarType.Vector4, "FogColor", ColorRGBA.Blue));
        place(root, overridden, -5f, 1.8f, 1.5f);

        InstancedNode instanced = new InstancedNode("Instanced");
        Geometry peg = pbr(assets, new Geometry("Peg", new Box(0.1f, 0.3f, 0.1f)), ColorRGBA.Pink, 0f, 0.5f);
        peg.getMaterial().setBoolean("UseInstancing", true);
        for (int i = 0; i < 8; i++) {
            place(instanced, peg.clone(false), i * 1.2f - 4f, 0.3f, 4.6f);
        }
        instanced.instance();
        root.attachChild(instanced);

        for (CrowdNode.PaletteAccess access : new CrowdNode.PaletteAccess[]{
                CrowdNode.PaletteAccess.Auto, CrowdNode.PaletteAccess.Texture}) {
            CrowdNode crowd = new CrowdNode("Crowd");
            crowd.setPaletteAccess(access);
            Spatial oto = assets.loadModel("Models/Oto/Oto.j3o");
            oto.setMaterial(pbr(assets, ball(), new ColorRGBA(0.4f, 0.6f, 0.9f, 1f), 0f, 0.4f).getMaterial());
            smoothHighlights(oto, false);
            oto.setLocalScale(0.15f);
            oto.setLocalTranslation(access == CrowdNode.PaletteAccess.Auto ? -3.3f : 2.7f, 0.75f, -1.5f);
            AnimComposer composer = oto.getControl(AnimComposer.class);
            composer.setCurrentAction("Walk");
            composer.setGlobalSpeed(0f);
            composer.setTime(0.4);
            root.attachChild(crowd);
            assertTrue(crowd.addCharacter(oto));
        }

        graph = new FrameGraph(assets);
        app.getViewPort().setPipeline(graph);
        app.getRenderManager().setSinglePassLightBatchSize(16);
        overview(app);
    }

    private static class Acceptance extends GBufferObjects {
        @Override
        protected boolean accepts(Geometry geometry) {
            return super.accepts(geometry);
        }
    }

    private static boolean hasSkinning(Spatial spatial) {
        boolean[] found = new boolean[1];
        spatial.depthFirstTraversal(s -> found[0] |= s.getControl(SkinningControl.class) != null);
        return found[0];
    }

    static void overview(SimpleApplication app) {
        app.getCamera().setLocation(new Vector3f(0.5f, 3.2f, 8.5f));
        app.getCamera().lookAt(new Vector3f(0f, 0.7f, 1f), Vector3f.UNIT_Y);
    }

    static Geometry ball() {
        return new Geometry("Ball", new Sphere(32, 48, 0.45f));
    }

    static Geometry pbr(AssetManager assets, Geometry geometry, ColorRGBA color, float metallic, float roughness) {
        Material material = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", metallic);
        material.setFloat("Roughness", roughness);
        geometry.setMaterial(material);
        return geometry;
    }

    static void place(Node parent, Spatial spatial, float x, float y, float z) {
        spatial.setLocalTranslation(x, y, z);
        parent.attachChild(spatial);
    }

    static void manyLights(SimpleApplication app) {
        Random random = new Random(1);
        for (int i = 0; i < 200; i++) {
            Vector3f position = new Vector3f(random.nextFloat() * 14f - 7f, random.nextFloat() * 2f, random.nextFloat() * 10f - 5f);
            ColorRGBA color = new ColorRGBA(random.nextFloat(), random.nextFloat(), random.nextFloat(), 1f).multLocal(3f);
            if (i % 3 == 0) {
                Vector3f direction = new Vector3f(random.nextFloat() - 0.5f, -random.nextFloat(), random.nextFloat() - 0.5f);
                app.getRootNode().addLight(new SpotLight(position, direction.normalizeLocal(), 1.5f + random.nextFloat(),
                        color, 0.2f, 0.4f + random.nextFloat()));
            } else {
                app.getRootNode().addLight(new PointLight(position, color, 0.5f + random.nextFloat()));
            }
        }
    }

    /**
     * Deferred lighting also smooths the reflections of light probes, so it only looks the
     * same without this.
     */
    static void smoothHighlights(Spatial scene, boolean smooth) {
        scene.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry && ((Geometry) spatial).getMaterial().getMaterialDef()
                    .getMaterialParam("UseSpecularAA") != null) {
                ((Geometry) spatial).getMaterial().setBoolean("UseSpecularAA", smooth);
            }
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void looksLikeForwardLighting(boolean slang) throws Exception {
        String language = slang ? "" : "glsl-";
        List<String> names = List.of("overview", "close", "orthographic", "distant", "many-lights", "smooth-highlights");
        List<Consumer<SimpleApplication>> views = List.of(
                app -> smoothHighlights(app.getRootNode(), false),
                app -> {
                    app.getCamera().setLocation(new Vector3f(-2.4f, 1f, 4.6f));
                    app.getCamera().lookAt(new Vector3f(0.5f, 0.6f, 0f), Vector3f.UNIT_Y);
                },
                app -> {
                    overview(app);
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
                    overview(app);
                    manyLights(app);
                },
                app -> smoothHighlights(app.getRootNode(), true));
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (Consumer<SimpleApplication> view : views) {
            steps.add(view.andThen(app -> {
                graph.setTechnique(RenderSlots.GEOMETRY, null);
                graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
            }));
            // Without a technique that fills the G-buffer, and with one.
            steps.add(app -> graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting()));
            steps.add(app -> graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry()));
            // The depth of the G-buffer must not hide what forward lighting draws.
            steps.add(app -> graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting()));
        }
        StringBuilder problems = new StringBuilder();
        HdrRenderer.Frame[] forward = new HdrRenderer.Frame[1];
        int[] next = new int[1];
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            if (!slang) {
                app.getRenderer().getCaps().remove(Caps.Slang);
            }
            setUp(app);
        }, steps, frame -> {
            String name = names.get(next[0] / VARIANTS);
            int variant = next[0]++ % VARIANTS;
            if (variant == 0) {
                forward[0] = frame;
                frame.saveUnchecked("lighting-" + language + name + "-forward", 0.6f);
                return;
            }
            if (variant == 1) {
                frame.saveUnchecked("lighting-" + language + name + "-deferred", 0.6f);
            }
            compare(language + name + "-" + variant, forward[0], frame, name.startsWith("smooth") ? 0.03 : 0.005, problems);
        });
        assertTrue(next[0] == names.size() * VARIANTS);
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** Publishes constant values for ambient occlusion and the shadow of a light. */
    static class Constants extends RenderTechnique {
        private static final ColorRGBA OCCLUSION = new ColorRGBA(0f, 0f, 0f, 0f);
        private static final ColorRGBA SHADOW = new ColorRGBA(1f, 0f, 1f, 1f);
        private final Light shadowed;

        Constants(Light shadowed) {
            this.shadowed = shadowed;
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            FrameTexture occlusion = builder.createTexture("Occlusion", TextureDesc.screen(Image.Format.RGBA8));
            builder.addPass("Occlusion").write(occlusion, OCCLUSION).execute(context -> { });
            builder.publish(FrameKeys.AMBIENT_OCCLUSION, occlusion);
            FrameTexture shadow = builder.createTexture("Shadow", TextureDesc.screen(Image.Format.RGBA8));
            builder.addPass("Shadow").write(shadow, SHADOW).execute(context -> { });
            builder.publish(FrameKeys.SHADOW_MASK, shadow);
            // The second channel belongs to the light.
            builder.publish(FrameKeys.SHADOW_LIGHTS, new Light[]{new PointLight(), shadowed});
        }
    }

    @Test
    void occlusionAndShadowMask() throws Exception {
        DirectionalLight sun = new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White);
        PointLight lamp = new PointLight(new Vector3f(0f, 2f, 1f), new ColorRGBA(1f, 3f, 5f, 1f), 6f);
        Consumer<SimpleApplication> setup = app -> {
            AssetManager assets = app.getAssetManager();
            Node probe = (Node) assets.loadModel("Scenes/defaultProbe.j3o");
            app.getRootNode().addLight(probe.getLocalLightList().get(0));
            app.getRootNode().addLight(sun);
            app.getRootNode().addLight(lamp);
            place(app.getRootNode(), pbr(assets, new Geometry("Floor", new Box(5f, 0.1f, 5f)), ColorRGBA.Gray, 0f, 0.5f), 0f, -0.1f, 0f);
            place(app.getRootNode(), pbr(assets, ball(), ColorRGBA.Orange, 0f, 0.4f), 0f, 0.45f, 0f);
            app.getCamera().setLocation(new Vector3f(0f, 2f, 4f));
            app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
            graph = new FrameGraph(assets);
            app.getViewPort().setPipeline(graph);
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        };
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, setup, List.of(
                app -> { },
                app -> {
                    graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
                    graph.setTechnique(RenderSlots.SHADOWS, new Constants(sun));
                },
                app -> {
                    graph.setTechnique(RenderSlots.SHADOWS, null);
                    sun.setEnabled(false);
                    app.getRootNode().getLocalLightList().get(0).setEnabled(false);
                }));
        float brightest = 0f;
        float largest = 0f;
        for (int i = 0; i < frames.get(0).rgba.length; i++) {
            brightest = Math.max(brightest, frames.get(0).rgba[i] - frames.get(1).rgba[i]);
            largest = Math.max(largest, Math.abs(frames.get(2).rgba[i] - frames.get(1).rgba[i]));
        }
        assertTrue(brightest > 0.1f, "the masks have no effect: " + brightest);
        assertTrue(largest < 0.001f, "differs from a scene without these lights by " + largest);
    }

    static void compare(String name, HdrRenderer.Frame expected, HdrRenderer.Frame actual,
            double allowed, StringBuilder problems) {
        HdrRenderer.Frame difference = new HdrRenderer.Frame(expected.width, expected.height);
        double sum = 0;
        int visible = 0;
        for (int i = 0; i < expected.rgba.length; i++) {
            if (i % 4 == 3) {
                continue;
            }
            // As seen on a display.
            double d = Math.abs(display(expected.rgba[i]) - display(actual.rgba[i]));
            difference.rgba[i] = (float) d * 10f;
            sum += d;
            visible += d > 0.03 ? 1 : 0;
        }
        int values = expected.width * expected.height * 3;
        difference.saveUnchecked("lighting-" + name + "-difference", 1f);
        String result = String.format("%s: mean difference %.5f, visible in %.3f%% of the values%n", name,
                sum / values, visible * 100.0 / values);
        System.out.print(result);
        if (sum / values > 0.003 || visible > values * allowed) {
            problems.append(result);
        }
    }

    private static double display(float value) {
        return Math.pow(FastMath.clamp(value, 0f, 1f), 1 / 2.2);
    }
}
