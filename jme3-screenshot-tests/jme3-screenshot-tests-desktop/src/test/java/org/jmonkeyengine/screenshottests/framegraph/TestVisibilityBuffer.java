/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package org.jmonkeyengine.screenshottests.framegraph;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.MorphControl;
import com.jme3.anim.SkinningControl;
import com.jme3.anim.crowd.BakedClips;
import com.jme3.anim.crowd.CrowdLevel;
import com.jme3.anim.crowd.CrowdNode;
import com.jme3.anim.util.AnimMigrationUtils;
import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.meshopt.ModelOptimizer;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.visibility.VisibilityBuffer;
import com.jme3.renderer.visibility.VisibilityCounters;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.SceneGraphVisitorAdapter;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.control.AbstractControl;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.mesh.MorphTarget;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.scene.shape.Torus;
import com.jme3.shader.VarType;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The visibility buffer must fill the G-buffer like drawing the objects one by one
 * does. Both are rendered here and compared with each other, so there are no
 * reference images.
 */
@Tag("integration")
class TestVisibilityBuffer {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    private static final int FRAMES = 24;
    private static final String CHANGING = "Changing";

    static void requireSupport(SimpleApplication app, RenderTechnique technique) {
        Assumptions.assumeTrue(technique.isSupported(app.getRenderer()), "needs compute shaders and Slang");
    }

    @Test
    void looksLikeRasterizedGBuffer() throws Exception {
        TestDeferredLighting scene = new TestDeferredLighting();
        List<Consumer<SimpleApplication>> steps = List.of(
                app -> {
                    TestDeferredLighting.smoothHighlights(app.getRootNode(), false);
                    scene.graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
                    scene.graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
                },
                app -> {
                    VisibilityBuffer technique = new VisibilityBuffer();
                    requireSupport(app, technique);
                    scene.graph.setTechnique(RenderSlots.GEOMETRY, technique);
                },
                app -> { });
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, scene::setUp, steps);
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < frames.size(); i++) {
            frames.get(i).save("visibility-materials-" + i, 0.6f);
        }
        TestDeferredLighting.compare("visibility-first", frames.get(0), frames.get(1), 0.005, problems);
        TestDeferredLighting.compare("visibility-second", frames.get(0), frames.get(2), 0.005, problems);
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** Creates a town with houses that hide most of the rings behind them. */
    private static void setUpTown(SimpleApplication app, RenderTechnique technique, List<Node> spinning,
            boolean optimize) {
        AssetManager assets = app.getAssetManager();
        Node root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White));
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.5f)));
        Random random = new Random(3);
        Mesh ring = new Torus(48, 80, 0.15f, 0.5f);
        Mesh house = new Box(1f, 2f, 1f);
        TestDeferredLighting.place(root, TestDeferredLighting.pbr(assets,
                new Geometry("Ground", new Box(60f, 0.1f, 60f)), ColorRGBA.Gray, 0f, 0.8f), 0f, -2.1f, 0f);
        if (optimize) {
            assertTrue(new ModelOptimizer().optimize(ring));
        }
        Mesh interleaved = new Box(0.5f, 1f, 0.5f);
        interleaved.setInterleaved();
        TestDeferredLighting.place(root, TestDeferredLighting.pbr(assets,
                new Geometry("Interleaved", interleaved), ColorRGBA.Red, 0f, 0.5f), 2.5f, 3f, 0f);
        TestDeferredLighting.place(root, TestDeferredLighting.pbr(assets,
                new Geometry(CHANGING, new Box(0.5f, 1f, 0.5f)), ColorRGBA.Blue, 0f, 0.5f), -2.5f, 3f, 0f);
        Mesh bright = new Box(0.5f, 1f, 0.5f);
        float[] colors = new float[bright.getVertexCount() * 4];
        Arrays.fill(colors, 3f);
        bright.setBuffer(VertexBuffer.Type.Color, 4, colors);
        Geometry brightBox = TestDeferredLighting.pbr(assets, new Geometry("Bright", bright),
                new ColorRGBA(0.1f, 0.3f, 0.2f, 1f), 0f, 0.5f);
        brightBox.getMaterial().setBoolean("UseVertexColor", true);
        TestDeferredLighting.place(root, brightBox, 0f, 3f, 2.5f);
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) {
                ColorRGBA color = new ColorRGBA(random.nextFloat(), random.nextFloat(), random.nextFloat(), 1f);
                TestDeferredLighting.place(root, TestDeferredLighting.pbr(assets,
                        new Geometry("House", house), color, 0f, 0.7f), x * 5f, 0f, z * 5f);
                Node pivot = new Node("Pivot");
                TestDeferredLighting.place(root, pivot, x * 5f + 2.5f, 0f, z * 5f + 2.5f);
                TestDeferredLighting.place(pivot, TestDeferredLighting.pbr(assets,
                        new Geometry("Ring", ring), color, 0.2f, 0.4f), 0.8f, random.nextFloat(), 0f);
                // Some are mirrored.
                pivot.setLocalScale(x % 3 == 0 ? -1f : 1f, 1f + random.nextFloat(), 1f);
                spinning.add(pivot);
            }
        }
        FrameGraph graph = new FrameGraph(assets);
        app.getViewPort().setPipeline(graph);
        requireSupport(app, technique);
        graph.setTechnique(RenderSlots.GEOMETRY, technique);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
    }

    /** Plants bushes whose leaves are holes in a texture. */
    private static void plantBushes(AssetManager assets, Node root) {
        int size = 64;
        ByteBuffer pixels = BufferUtils.createByteBuffer(size * size * 4);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float distance = FastMath.sqrt(FastMath.sqr(x % 32 - 15.5f) + FastMath.sqr(y % 32 - 15.5f));
                pixels.put((byte) (60 + x)).put((byte) (140 + y)).put((byte) 40)
                        .put((byte) FastMath.clamp(128f + (12f - distance) * 40f, 0f, 255f));
            }
        }
        pixels.flip();
        Texture2D leaves = new Texture2D(new Image(Image.Format.RGBA8, size, size, pixels, ColorSpace.sRGB));
        leaves.setMinFilter(Texture.MinFilter.Trilinear);
        leaves.setWrap(Texture.WrapMode.Repeat);
        Mesh quad = new Quad(3f, 3f);
        quad.scaleTextureCoordinates(new Vector2f(2f, 2f));
        float[] colors = {1f, 1f, 1f, 0.6f, 1f, 1f, 1f, 0.6f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f};
        Mesh fading = quad.clone();
        fading.setBuffer(VertexBuffer.Type.Color, 4, colors);
        for (int i = 0; i < 40; i++) {
            Geometry bush = TestDeferredLighting.pbr(assets, new Geometry("Bush", i % 4 == 0 ? fading : quad),
                    new ColorRGBA(1f, 1f, 1f, i % 3 == 0 ? 0.8f : 1f), 0f, 0.8f);
            Material material = bush.getMaterial();
            material.setTexture("BaseColorMap", leaves);
            material.setFloat("AlphaDiscardThreshold", 0.5f);
            material.setBoolean("UseVertexColor", i % 4 == 0);
            material.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
            bush.setLocalRotation(new Quaternion().fromAngleAxis(i * 1.3f, Vector3f.UNIT_Y));
            TestDeferredLighting.place(root, bush, i % 8 * 5f - 17.5f, -2f, i / 8 * 5f - 7.5f);
        }
    }

    @Test
    void leavesHaveHoles() throws Exception {
        List<List<HdrRenderer.Frame>> results = new ArrayList<>();
        VisibilityBuffer buffer = new VisibilityBuffer();
        VisibilityCounters counters = new VisibilityCounters(buffer);
        for (RenderTechnique technique : List.of(new GBufferGeometry(), buffer)) {
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                float angle = i < 4 ? 0.02f * i : 2f + 0.02f * i;
                boolean count = technique == buffer && i == 6;
                steps.add(app -> {
                    app.getCamera().setLocation(new Vector3f(FastMath.sin(angle) * 22f, 12f,
                            FastMath.cos(angle) * 14f));
                    app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
                    if (count) {
                        ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.FINISHING, counters);
                    }
                });
            }
            results.add(HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUpTown(app, technique, new ArrayList<>(), false);
                plantBushes(app.getAssetManager(), app.getRootNode());
            }, steps));
        }
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i % 5 == 0) {
                results.get(0).get(i).save("visibility-leaves-" + i + "-expected", 1f);
                results.get(1).get(i).save("visibility-leaves-" + i, 1f);
            }
            TestDeferredLighting.compare("visibility-leaves-" + i, results.get(0).get(i), results.get(1).get(i),
                    0.002, problems);
        }
        assertTrue(problems.length() == 0, problems.toString());
        counters.read(x -> results.get(1).get(6).get(x, 0, 0));
        System.out.println("visibility counters with leaves: " + counters);
        if (counters.supportsHoles) {
            assertTrue(counters.trianglesWithHoles > 40, "leaves are drawn as usual: " + counters);
        }
    }

    private static Node loadMonkey(AssetManager assets) {
        Node original = (Node) assets.loadModel("Models/Jaime/Jaime.j3o");
        AnimMigrationUtils.migrate(original);
        original.depthFirstTraversal(new SceneGraphVisitorAdapter() {
            @Override
            public void visit(Geometry geometry) {
                Material old = geometry.getMaterial();
                TestDeferredLighting.pbr(assets, geometry, ColorRGBA.White, 0f, 0.6f);
                geometry.getMaterial().setTexture("BaseColorMap",
                        old.getTextureParam("DiffuseMap").getTextureValue());
                if (old.getTextureParam("NormalMap") != null) {
                    geometry.getMaterial().setTexture("NormalMap",
                            old.getTextureParam("NormalMap").getTextureValue());
                }
            }
        });
        return original;
    }

    /** Lets monkeys wave between walls. Nothing else has more than a few triangles. */
    private static void setUpMonkeys(SimpleApplication app, RenderTechnique technique, List<AnimComposer> composers) {
        AssetManager assets = app.getAssetManager();
        Node root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White));
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.5f)));
        Node original = loadMonkey(assets);
        for (int i = 0; i < 9; i++) {
            Node monkey = (Node) original.clone();
            monkey.getControl(SkinningControl.class).setHardwareSkinningPreferred(true);
            AnimComposer composer = monkey.getControl(AnimComposer.class);
            composer.setCurrentAction(composer.getAnimClipsNames().contains("Wave") ? "Wave"
                    : composer.getAnimClipsNames().iterator().next());
            composer.setGlobalSpeed(0f); // the test sets the time
            composers.add(composer);
            monkey.rotate(0f, i * 0.8f, 0f);
            monkey.setLocalScale(i % 4 == 1 ? -1f : 1f, i % 4 == 2 ? 1.5f : 1f, 1f);
            TestDeferredLighting.place(root, monkey, i % 3 * 1.6f - 1.6f, 0f, i / 3 * 1.6f - 1.6f);
        }
        for (int i = 0; i < 2; i++) {
            TestDeferredLighting.place(root, TestDeferredLighting.pbr(assets, new Geometry("Wall",
                    new Box(0.9f, 1.5f, 0.05f)), ColorRGBA.Gray, 0f, 0.8f), i * 3f - 1.5f, 0.5f, i * 1.6f - 0.8f);
        }
        FrameGraph graph = new FrameGraph(assets);
        app.getViewPort().setPipeline(graph);
        requireSupport(app, technique);
        graph.setTechnique(RenderSlots.GEOMETRY, technique);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
    }

    /** Plants a forest of which some trees move, and compares it with the same trees drawn one by one. */
    private static void setUpForest(SimpleApplication app, RenderTechnique technique, Node trees, boolean optimize) {
        AssetManager assets = app.getAssetManager();
        Node root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White));
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.5f)));
        TestDeferredLighting.place(root, TestDeferredLighting.pbr(assets,
                new Geometry("Ground", new Box(60f, 0.1f, 60f)), ColorRGBA.Gray, 0f, 0.8f), 0f, -0.1f, 0f);
        Mesh trunk = new Cylinder(24, 24, 0.2f, 2f, true);
        Mesh crown = new Sphere(48, 48, 1f);
        if (optimize) {
            assertTrue(new ModelOptimizer().optimize(crown));
        }
        Material bark = TestDeferredLighting.pbr(assets, new Geometry("Bark", trunk),
                new ColorRGBA(0.4f, 0.25f, 0.1f, 1f), 0f, 0.9f).getMaterial();
        Material leaves = TestDeferredLighting.pbr(assets, new Geometry("Leaves", crown),
                new ColorRGBA(0.2f, 0.5f, 0.1f, 1f), 0f, 0.8f).getMaterial();
        bark.setBoolean("UseInstancing", trees instanceof InstancedNode);
        leaves.setBoolean("UseInstancing", trees instanceof InstancedNode);
        root.attachChild(trees);
        Random random = new Random(5);
        for (int x = -12; x <= 12; x++) {
            for (int z = -12; z <= 12; z++) {
                Node tree = new Node("Tree");
                Geometry stem = new Geometry("Trunk", trunk);
                stem.setMaterial(bark);
                stem.rotate(FastMath.HALF_PI, 0f, 0f);
                TestDeferredLighting.place(tree, stem, 0f, 1f, 0f);
                Geometry top = new Geometry("Crown", crown);
                top.setMaterial(leaves);
                TestDeferredLighting.place(tree, top, 0f, 2.6f, 0f);
                // Some are mirrored.
                float size = 0.7f + random.nextFloat() * 0.6f;
                tree.setLocalScale(x % 4 == 0 ? -size : size, size * (1f + random.nextFloat() * 0.3f), size);
                tree.rotate(0f, random.nextFloat() * 6f, 0f);
                TestDeferredLighting.place(trees, tree, x * 3.5f + random.nextFloat(), 0f,
                        z * 3.5f + random.nextFloat());
            }
        }
        if (trees instanceof InstancedNode) {
            ((InstancedNode) trees).instance();
        }
        FrameGraph graph = new FrameGraph(assets);
        app.getViewPort().setPipeline(graph);
        requireSupport(app, technique);
        graph.setTechnique(RenderSlots.GEOMETRY, technique);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
    }

    private static List<HdrRenderer.Frame> renderForest(RenderTechnique technique, Node trees, boolean optimize,
            RenderTechnique counters) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 17; i++) {
            int frame = i;
            steps.add(app -> {
                float angle = frame * 0.05f + (frame < 8 ? 0f : 2f);
                app.getCamera().setLocation(new Vector3f(FastMath.sin(angle) * 20f, 1.7f + frame * 0.3f,
                        FastMath.cos(angle) * 20f));
                app.getCamera().lookAt(new Vector3f(0f, 1.5f, 0f), Vector3f.UNIT_Y);
                int number = 0;
                for (Spatial tree : trees.getChildren()) {
                    if (tree.getName().equals("Tree") && number++ % 7 == 0) {
                        tree.setLocalRotation(new Quaternion().fromAngles(FastMath.sin(frame * 0.4f) * 0.5f,
                                number, 0f));
                    }
                }
                if (frame == 4) {
                    trees.getChild("Tree").removeFromParent();
                }
                if (counters != null && frame == 16) {
                    ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.FINISHING, counters);
                }
            });
        }
        return HdrRenderer.render(WIDTH, HEIGHT, app -> setUpForest(app, technique, trees, optimize), steps);
    }

    @Test
    void instancedForest() throws Exception {
        List<HdrRenderer.Frame> expected = renderForest(new GBufferGeometry(), new Node("Trees"), false, null);
        StringBuilder problems = new StringBuilder();
        for (boolean optimize : new boolean[]{false, true}) {
            VisibilityBuffer buffer = new VisibilityBuffer();
            VisibilityCounters counters = new VisibilityCounters(buffer);
            List<HdrRenderer.Frame> actual = renderForest(buffer, new InstancedNode("Trees"), optimize, counters);
            String name = optimize ? "visibility-forest-detail-" : "visibility-forest-";
            for (int i = 0; i < 16; i++) {
                if (i % 5 == 0) {
                    expected.get(i).save(name + i + "-expected", 1f);
                    actual.get(i).save(name + i, 1f);
                }
                TestDeferredLighting.compare(name + i, expected.get(i), actual.get(i), optimize ? 0.02 : 0.002,
                        problems);
            }
            counters.read(x -> actual.get(16).get(x, 0, 0));
            System.out.println("visibility counters with a forest: " + counters);
            assertTrue(counters.triangles > 5000, "trees are drawn as usual: " + counters);
            assertTrue(counters.hiddenMeshlets > 0, "nothing is hidden: " + counters);
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** Lets three crowds wave, each with another kind of pose. */
    private static void setUpCrowds(SimpleApplication app, RenderTechnique technique, List<AnimComposer> composers) {
        AssetManager assets = app.getAssetManager();
        Node root = app.getRootNode();
        root.addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1.5f).normalizeLocal(), ColorRGBA.White));
        root.addLight(new AmbientLight(ColorRGBA.White.mult(0.5f)));
        Node original = loadMonkey(assets);
        BakedClips clips = BakedClips.bake(original, 30f);
        for (int kind = 0; kind < 3; kind++) {
            CrowdNode crowd = new CrowdNode("Crowd");
            root.attachChild(crowd);
            if (kind == 1) {
                crowd.setLevels(app.getCamera(), new CrowdLevel(0f, 4, false));
            }
            for (int i = 0; i < 12; i++) {
                Node monkey = (Node) CrowdNode.cloneCharacter(original);
                AnimComposer composer = monkey.getControl(AnimComposer.class);
                String[] names = composer.getAnimClipsNames().toArray(new String[0]);
                Arrays.sort(names);
                composer.setCurrentAction(names[i % names.length]);
                composer.setGlobalSpeed(0f); // the test sets the time
                composers.add(composer);
                monkey.rotate(0f, i * 0.8f, 0f);
                monkey.setLocalScale(1f + i % 3 * 0.2f);
                monkey.setLocalTranslation(i % 6 * 1.1f - 2.7f, 0f, kind * 2.2f + i / 6 * 1.1f - 2.7f);
                assertTrue(crowd.addCharacter(monkey));
                if (kind == 2) {
                    assertTrue(crowd.setBakedClips(monkey, clips));
                }
            }
        }
        for (int i = 0; i < 2; i++) {
            TestDeferredLighting.place(root, TestDeferredLighting.pbr(assets, new Geometry("Wall",
                    new Box(0.9f, 1.5f, 0.05f)), ColorRGBA.Gray, 0f, 0.8f), i * 3f - 1.5f, 0.5f, i * 2.2f - 1.1f);
        }
        FrameGraph graph = new FrameGraph(assets);
        app.getViewPort().setPipeline(graph);
        requireSupport(app, technique);
        graph.setTechnique(RenderSlots.GEOMETRY, technique);
        graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
    }

    @Test
    void crowds() throws Exception {
        compareMonkeys("visibility-crowds-", 6f, TestVisibilityBuffer::setUpCrowds, 0.005, 10000);
    }

    /** Sets up a scene with animated models, and adds what plays their clips to a list. */
    private interface MonkeyScene {
        void setUp(SimpleApplication app, RenderTechnique technique, List<AnimComposer> composers);
    }

    @Test
    void animatedModels() throws Exception {
        compareMonkeys("visibility-monkeys-", 4.5f, TestVisibilityBuffer::setUpMonkeys, 0.002, 1000);
    }

    /** Lets the shapes of the monkeys pulsate while they wave, so all of them have morph targets. */
    private static void setUpMorphingMonkeys(SimpleApplication app, RenderTechnique technique,
            List<AnimComposer> composers) {
        setUpMonkeys(app, technique, composers);
        for (AnimComposer composer : composers) {
            List<Geometry> parts = new ArrayList<>();
            composer.getSpatial().depthFirstTraversal(new SceneGraphVisitorAdapter() {
                @Override
                public void visit(Geometry geometry) {
                    parts.add(geometry);
                }
            });
            for (Geometry part : parts) {
                Mesh mesh = part.getMesh();
                if (!mesh.hasMorphTargets()) {
                    mesh.addMorphTarget(createMorphTarget(mesh, 0));
                    mesh.addMorphTarget(createMorphTarget(mesh, 1));
                }
            }
            composer.getSpatial().addControl(new MorphControl());
            composer.getSpatial().addControl(new AbstractControl() {
                @Override
                protected void controlUpdate(float tpf) {
                    float time = (float) composer.getTime(AnimComposer.DEFAULT_LAYER);
                    for (Geometry part : parts) {
                        part.setMorphState(new float[]{0.5f + 0.4f * FastMath.sin(5f * time),
                            0.5f + 0.4f * FastMath.cos(3f * time)});
                    }
                }

                @Override
                protected void controlRender(RenderManager renderManager, ViewPort viewPort) {
                }
            });
        }

        // Applications can also set the buffers themselves, without targets in the mesh.
        Geometry pillar = TestDeferredLighting.pbr(app.getAssetManager(), new Geometry("Pillar",
                new Sphere(16, 16, 0.2f)), ColorRGBA.Orange, 0f, 0.5f);
        float[] offsets = new float[pillar.getVertexCount() * 3];
        for (int i = 1; i < offsets.length; i += 3) {
            offsets[i] = 1f;
        }
        pillar.getMesh().setBuffer(VertexBuffer.Type.MorphTarget0, 3, offsets);
        pillar.getMaterial().setInt("NumberOfMorphTargets", 1);
        pillar.getMaterial().setInt("NumberOfTargetsBuffers", 1);
        pillar.getMaterial().setParam("MorphWeights", VarType.FloatArray, new float[]{1f});
        TestDeferredLighting.place(app.getRootNode(), pillar, 0.8f, 0.5f, 0.8f);
    }

    private static MorphTarget createMorphTarget(Mesh mesh, int index) {
        FloatBuffer positions = mesh.getFloatBuffer(VertexBuffer.Type.Position);
        FloatBuffer normals = mesh.getFloatBuffer(VertexBuffer.Type.Normal);
        float[] moves = new float[mesh.getVertexCount() * 3];
        float[] turns = new float[moves.length];
        for (int i = 0; i < moves.length; i++) {
            float wave = FastMath.sin((index + 1) * 9f * positions.get(i / 3 * 3 + 1));
            moves[i] = 0.06f * wave * normals.get(i);
            turns[i] = i % 3 == 1 ? 0.3f * wave : 0f;
        }
        MorphTarget target = new MorphTarget("Wave" + index);
        target.setBuffer(VertexBuffer.Type.Position, BufferUtils.createFloatBuffer(moves));
        target.setBuffer(VertexBuffer.Type.Normal, BufferUtils.createFloatBuffer(turns));
        return target;
    }

    /** Objects with morph targets are drawn as usual. They must still fit in between the others. */
    @Test
    void morphingModels() throws Exception {
        compareMonkeys("visibility-morphing-", 4.5f, TestVisibilityBuffer::setUpMorphingMonkeys, 0.002, 0);
    }

    private static void compareMonkeys(String name, float distance, MonkeyScene scene, double tolerance,
            int minTriangles) throws Exception {
        List<List<HdrRenderer.Frame>> results = new ArrayList<>();
        VisibilityBuffer buffer = new VisibilityBuffer();
        VisibilityCounters counters = new VisibilityCounters(buffer);
        for (RenderTechnique technique : List.of(new GBufferGeometry(), buffer)) {
            List<AnimComposer> composers = new ArrayList<>();
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int i = 0; i < 17; i++) {
                int frame = i;
                steps.add(app -> {
                    float angle = frame * 0.1f + (frame < 8 ? 0f : 2f);
                    app.getCamera().setLocation(new Vector3f(FastMath.sin(angle) * distance, 1.2f,
                            FastMath.cos(angle) * distance));
                    app.getCamera().lookAt(new Vector3f(0f, 0.7f, 0f), Vector3f.UNIT_Y);
                    for (int k = 0; k < composers.size(); k++) {
                        AnimComposer composer = composers.get(k);
                        composer.setTime(AnimComposer.DEFAULT_LAYER, (k * 0.37 + frame * 0.15)
                                % composer.getCurrentAction().getLength());
                    }
                    if (technique == buffer && frame == 16) {
                        ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.FINISHING, counters);
                    }
                });
            }
            results.add(HdrRenderer.render(WIDTH, HEIGHT, app -> scene.setUp(app, technique, composers), steps));
        }
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            if (i % 5 == 0) {
                results.get(0).get(i).save(name + i + "-expected", 1f);
                results.get(1).get(i).save(name + i, 1f);
            }
            TestDeferredLighting.compare(name + i, results.get(0).get(i), results.get(1).get(i),
                    tolerance, problems);
        }
        assertTrue(problems.length() == 0, problems.toString());
        counters.read(x -> results.get(1).get(16).get(x, 0, 0));
        System.out.println("visibility counters of " + name + ": " + counters);
        if (minTriangles > 0) {
            assertTrue(counters.triangles > minTriangles, "animated models are drawn as usual: " + counters);
            assertTrue(counters.hiddenMeshlets > 0, "nothing is hidden: " + counters);
        }
    }

    /** Renders spinning rings, bushes with holes, and monkeys, some frames with reversed depth. */
    private static List<HdrRenderer.Frame> renderMixedTown(boolean meshShaders, VisibilityCounters[] counters,
            boolean[] supported) throws Exception {
        VisibilityBuffer technique = new VisibilityBuffer();
        technique.setMeshShaders(meshShaders);
        counters[0] = new VisibilityCounters(technique);
        List<Node> spinning = new ArrayList<>();
        List<AnimComposer> composers = new ArrayList<>();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 13; i++) {
            int frame = i;
            steps.add(app -> {
                float angle = frame * 0.06f + (frame < 6 ? 0f : 2f);
                app.getCamera().setLocation(new Vector3f(FastMath.sin(angle) * 18f, 1f + frame * 0.5f,
                        FastMath.cos(angle) * 14f));
                app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
                for (Node pivot : spinning) {
                    pivot.setLocalRotation(new Quaternion().fromAngleAxis(frame * 0.4f, Vector3f.UNIT_Y));
                }
                for (AnimComposer composer : composers) {
                    composer.setTime(AnimComposer.DEFAULT_LAYER, frame * 0.1);
                }
                if (app.getRenderer().getCaps().contains(Caps.ReversedDepth)) {
                    setReversedDepth(app, frame % 8 >= 3);
                }
                if (frame == 12) {
                    ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.FINISHING, counters[0]);
                }
            });
        }
        return HdrRenderer.render(WIDTH, HEIGHT, app -> {
            supported[0] = app.getRenderer().getCaps().contains(Caps.MeshShader);
            setUpMonkeys(app, new GBufferGeometry(), composers); // the town replaces the graph
            setUpTown(app, technique, spinning, true);
            plantBushes(app.getAssetManager(), app.getRootNode());
        }, steps);
    }

    @Test
    void meshShadersDrawTheSame() throws Exception {
        VisibilityCounters[] counters = {null, null};
        VisibilityCounters[] result = {null};
        boolean[] supported = {false};
        List<HdrRenderer.Frame> actual = renderMixedTown(true, result, supported);
        counters[1] = result[0];
        List<HdrRenderer.Frame> expected = renderMixedTown(false, result, supported);
        counters[0] = result[0];
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            if (i % 5 == 0) {
                expected.get(i).save("visibility-mesh-shaders-" + i + "-expected", 1f);
                actual.get(i).save("visibility-mesh-shaders-" + i, 1f);
            }
            TestDeferredLighting.compare("visibility-mesh-shaders-" + i, expected.get(i), actual.get(i), 0.0005,
                    problems);
        }
        assertTrue(problems.length() == 0, problems.toString());
        counters[0].read(x -> expected.get(12).get(x, 0, 0));
        counters[1].read(x -> actual.get(12).get(x, 0, 0));
        System.out.println("visibility counters without mesh shaders: " + counters[0]);
        System.out.println("visibility counters with mesh shaders: " + counters[1]);
        // Without mesh shaders, the same setting must fall back to the list of triangles.
        assertEquals(supported[0], counters[1].triangles == 0, "mesh shaders: " + supported[0] + ", drawn: " + counters[1]);
        assertEquals(counters[0].meshlets, counters[1].meshlets, 5);
        assertEquals(counters[0].hiddenMeshlets, counters[1].hiddenMeshlets, 5);
    }

    private static void setReversedDepth(SimpleApplication app, boolean reversed) {
        Assumptions.assumeTrue(!reversed || app.getRenderer().getCaps().contains(Caps.ReversedDepth),
                "needs reversed depth");
        ((FrameGraph) app.getViewPort().getPipeline()).setReversedDepth(reversed);
    }

    /** Looks at the town from 3 km away, with a depth range that only reversed depth can handle. */
    private static void lookFromFarAway(SimpleApplication app, float angle) {
        app.getCamera().setFrustumPerspective(1f, (float) WIDTH / HEIGHT, 0.1f, 100000f);
        app.getCamera().setLocation(new Vector3f(FastMath.sin(angle) * 3000f, 300f, FastMath.cos(angle) * 3000f));
        app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        setReversedDepth(app, true);
    }

    private static List<HdrRenderer.Frame> renderTown(RenderTechnique technique, boolean optimize)
            throws Exception {
        return renderTown(technique, optimize, (app, frame) -> { });
    }

    private static List<HdrRenderer.Frame> renderTown(RenderTechnique technique, boolean optimize,
            BiConsumer<SimpleApplication, Integer> change) throws Exception {
        List<Node> spinning = new ArrayList<>();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < FRAMES; i++) {
            float time = i / (float) FRAMES;
            boolean jump = i >= FRAMES / 2;
            boolean last = i == FRAMES - 1;
            int frame = i;
            steps.add(app -> {
                float angle = (jump ? 3f : 0f) + time * 1.5f;
                app.getCamera().setLocation(new Vector3f(FastMath.sin(angle) * 14f, 0.5f + time * 3f,
                        FastMath.cos(angle) * 14f));
                app.getCamera().lookAt(new Vector3f(0f, 0f, 0f), Vector3f.UNIT_Y);
                if (last) {
                    // Only the top and bottom of the box are left.
                    Mesh mesh = ((Geometry) app.getRootNode().getChild(CHANGING)).getMesh();
                    VertexBuffer index = new VertexBuffer(VertexBuffer.Type.Index);
                    index.setupData(VertexBuffer.Usage.Static, 3, VertexBuffer.Format.UnsignedShort,
                            BufferUtils.createShortBuffer((short) 16, (short) 17, (short) 18, (short) 16,
                                    (short) 18, (short) 19, (short) 20, (short) 21, (short) 22, (short) 20,
                                    (short) 22, (short) 23));
                    mesh.clearBuffer(VertexBuffer.Type.Index);
                    mesh.setBuffer(index);
                    mesh.updateCounts();
                }
                for (Node pivot : spinning) {
                    pivot.setLocalRotation(new Quaternion().fromAngleAxis(time * 9f, Vector3f.UNIT_Y));
                }
                change.accept(app, frame);
            });
        }
        return HdrRenderer.render(WIDTH, HEIGHT, app -> setUpTown(app, technique, spinning, optimize), steps);
    }

    @Test
    void nothingIsMissingInMotion() throws Exception {
        compareTowns("visibility-town-", renderTown(new GBufferGeometry(), false),
                renderTown(new VisibilityBuffer(), false));
    }

    private static void compareTowns(String name, List<HdrRenderer.Frame> expected, List<HdrRenderer.Frame> actual)
            throws Exception {
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < FRAMES; i++) {
            if (i % 8 == 1 || i == FRAMES - 1) {
                expected.get(i).save(name + i + "-expected", 1f);
                actual.get(i).save(name + i, 1f);
            }
            TestDeferredLighting.compare(name + i, expected.get(i), actual.get(i), 0.002, problems);
        }
        assertTrue(problems.length() == 0, problems.toString());
    }

    /** Also turns it on and off between two frames, which must not use the wrong depths of the last frame. */
    @Test
    void reversedDepthLooksTheSame() throws Exception {
        compareTowns("visibility-reversed-", renderTown(new GBufferGeometry(), false),
                renderTown(new VisibilityBuffer(), false,
                        (app, frame) -> setReversedDepth(app, frame % 8 >= 3)));
    }

    @Test
    void reversedDepthWorksFarAway() throws Exception {
        BiConsumer<SimpleApplication, Integer> look = (app, frame)
                -> lookFromFarAway(app, frame * 0.02f + (frame < FRAMES / 2 ? 0f : 2f));
        compareTowns("visibility-far-", renderTown(new GBufferGeometry(), false, look),
                renderTown(new VisibilityBuffer(), false, look));
    }

    @Test
    void reversedDepthHidesAsMuch() throws Exception {
        VisibilityCounters ordinary = countTown(new VisibilityBuffer(), false);
        VisibilityCounters reversed = countTown(new VisibilityBuffer(), false, app -> {
            lookIntoStreet(app);
            setReversedDepth(app, true);
        });
        assertTrue(Math.abs(reversed.triangles - ordinary.triangles) < ordinary.triangles / 100,
                "ordinary: " + ordinary + ", reversed: " + reversed);
        assertTrue(reversed.revealedMeshlets == 0, "a still picture reveals something: " + reversed);

        VisibilityBuffer everything = new VisibilityBuffer();
        everything.setOcclusionCulling(false);
        VisibilityCounters all = countTown(everything, false, app -> lookFromFarAway(app, 0f));
        VisibilityCounters far = countTown(new VisibilityBuffer(), false, app -> lookFromFarAway(app, 0f));
        assertTrue(far.triangles < all.triangles, "nothing is hidden far away: " + far + ", all: " + all);
        assertTrue(far.revealedMeshlets == 0, "a still picture reveals something: " + far);
    }

    private static void lookIntoStreet(SimpleApplication app) {
        app.getCamera().setLocation(new Vector3f(0f, 0.5f, 14f));
        app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
    }

    private static VisibilityCounters countTown(VisibilityBuffer technique, boolean optimize) throws Exception {
        return countTown(technique, optimize, TestVisibilityBuffer::lookIntoStreet);
    }

    /** Counts what is drawn of the town, with a fixed camera. */
    private static VisibilityCounters countTown(VisibilityBuffer technique, boolean optimize,
            Consumer<SimpleApplication> look) throws Exception {
        VisibilityCounters counters = new VisibilityCounters(technique);
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUpTown(app, technique, new ArrayList<>(), optimize);
            ((FrameGraph) app.getViewPort().getPipeline()).setTechnique(RenderSlots.FINISHING, counters);
        }, List.of(look, look, look));
        counters.read(x -> frames.get(2).get(x, 0, 0));
        System.out.println("visibility counters: " + counters);
        return counters;
    }

    @Test
    void drawsOnlyWhatIsNeeded() throws Exception {
        VisibilityBuffer everything = new VisibilityBuffer();
        everything.setOcclusionCulling(false);
        VisibilityCounters all = countTown(everything, false);
        VisibilityCounters visible = countTown(new VisibilityBuffer(), false);
        VisibilityCounters reduced = countTown(new VisibilityBuffer(), true);
        assertTrue(all.triangles > 100000, "test scene too small: " + all);
        assertTrue(visible.triangles < all.triangles / 3, "hidden objects are drawn: " + visible);
        assertTrue(visible.revealedMeshlets == 0, "a still picture reveals something: " + visible);
        assertTrue(reduced.triangles < visible.triangles * 2 / 3, "the detail is not reduced: " + reduced);
    }

    @Test
    void reducedDetailIsNotVisible() throws Exception {
        List<HdrRenderer.Frame> expected = renderTown(new GBufferGeometry(), false);
        List<HdrRenderer.Frame> actual = renderTown(new VisibilityBuffer(), true);
        StringBuilder problems = new StringBuilder();
        for (int i = 0; i < FRAMES; i++) {
            if (i % 8 == 1) {
                actual.get(i).save("visibility-detail-" + i, 1f);
            }
            TestDeferredLighting.compare("visibility-detail-" + i, expected.get(i), actual.get(i), 0.02, problems);
        }
        assertTrue(problems.length() == 0, problems.toString());
    }
}
