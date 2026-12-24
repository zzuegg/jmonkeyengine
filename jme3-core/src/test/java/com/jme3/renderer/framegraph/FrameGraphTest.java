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
package com.jme3.renderer.framegraph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.state.ScreenshotAppState;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.AreaLight;
import com.jme3.light.LightList;
import com.jme3.light.PointLight;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.post.Filter;
import com.jme3.post.FilterPostProcessor;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.technique.BucketSky;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.ForwardTransparency;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.renderer.framegraph.technique.ProcessorTechnique;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Quad;
import com.jme3.shader.VarType;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.system.NullRenderer;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FrameGraphTest {

    private static final TextureDesc COLOR = TextureDesc.screen(Format.RGBA16F);

    private final AssetManager assetManager = new DesktopAssetManager(true);
    private final List<String> log = new ArrayList<>();
    private final RecordingRenderer renderer = new RecordingRenderer();
    private RenderManager renderManager;
    private ViewPort viewPort;
    private FrameGraph graph;

    private static final class RecordingRenderer extends NullRenderer {
        private FrameBuffer bound;
        private boolean reversedDepth;
        private float textureLodBias;
        private EnumSet<Caps> missing = EnumSet.of(Caps.Slang);
        private final List<int[]> viewPorts = new ArrayList<>();
        private Consumer<Mesh> meshListener = mesh -> { };

        @Override
        public EnumSet<Caps> getCaps() {
            // There is no Slang compiler here.
            return EnumSet.complementOf(missing);
        }

        @Override
        public void setReversedDepth(boolean reversed) {
            reversedDepth = reversed;
        }

        @Override
        public void setTextureLodBias(float bias) {
            textureLodBias = bias;
        }

        @Override
        public float getTextureLodBias() {
            return textureLodBias;
        }

        @Override
        public void setFrameBuffer(FrameBuffer fb) {
            bound = fb;
        }

        @Override
        public void renderMesh(Mesh mesh, int lod, int count, VertexBuffer[] instanceData) {
            meshListener.accept(mesh);
        }

        @Override
        public void setViewPort(int x, int y, int width, int height) {
            viewPorts.add(new int[]{x, y, width, height});
        }
    }

    /** A technique whose passes are given by the test. */
    private static class TestTechnique extends RenderTechnique {
        private final Consumer<FrameGraphBuilder> passes;
        private int builds;
        private int initialized;
        private int cleaned;

        TestTechnique(Consumer<FrameGraphBuilder> passes) {
            this.passes = passes;
        }

        @Override
        protected void initialize(AssetManager assetManager, RenderManager renderManager) {
            initialized++;
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            builds++;
            passes.accept(builder);
        }

        @Override
        protected void cleanup(RenderManager renderManager) {
            cleaned++;
        }
    }

    @BeforeEach
    void setUp() {
        renderManager = new RenderManager(renderer);
        viewPort = renderManager.createMainView("main", new Camera(320, 240));
        viewPort.setClearFlags(true, true, true);
        renderManager.notifyReshape(320, 240);
        graph = new FrameGraph(assetManager);
        viewPort.setPipeline(graph);
    }

    private void render() {
        renderManager.renderViewPort(viewPort, 0.1f);
    }

    /** Reads the scene color and publishes a new one, like a typical effect. */
    private TestTechnique effect(String name) {
        return new TestTechnique(b -> {
            FrameTexture in = b.get(FrameKeys.SCENE_COLOR);
            FrameTexture out = b.createTexture(name, COLOR);
            b.addPass(name).read(in).write(out).execute(ctx -> {
                assertNotSame(ctx.getTexture(in), ctx.getFrameBuffer().getColorTarget().getTexture());
                log.add(name);
            });
            b.publish(FrameKeys.SCENE_COLOR, out);
        });
    }

    /** Which effects fit into the texture units of an object must not depend on what was drawn before. */
    @Test
    void forwardEffectsDoNotDependOnTheOrder() {
        Texture2D texture = new Texture2D(1, 1, Format.RGBA8);
        renderer.getLimits().put(Limits.FragmentTextureUnits, 16);
        graph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting());
        graph.setTechnique(RenderSlots.TRANSPARENCY, new ForwardTransparency());
        graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, new TestTechnique(b -> {
            FrameTexture[] textures = new FrameTexture[3];
            for (int i = 0; i < textures.length; i++) {
                FrameTexture result = b.createTexture("Grid " + i, COLOR);
                b.addPass("Grid " + i).write(result).execute(context -> { });
                textures[i] = result;
            }
            b.publish(FrameKeys.GLOBAL_ILLUMINATION, new IlluminationGrid(textures[0], textures[1],
                    createVectors(IlluminationGrid.DATA_LENGTH)));
            b.publish(FrameKeys.FOG_GRID, new FogGrid(textures[2], createVectors(FogGrid.DATA_LENGTH)));
        }));
        String[] maps = {"BaseColorMap", "MetallicMap", "RoughnessMap", "NormalMap", "EmissiveMap", "ParallaxMap",
            "LightMap", "ClearcoatMap", "ClearcoatRoughnessMap", "ClearcoatNormalMap", "SheenColorMap",
            "SheenRoughnessMap", "AnisotropyMap", "IridescenceMap", "IridescenceThicknessMap"};
        Node scene = new Node("Scene");
        scene.addLight(new PointLight(new Vector3f(0f, 0f, 2f), ColorRGBA.White, 50f));
        scene.addLight(new AreaLight());
        Geometry[] objects = new Geometry[2];
        for (int i = 0; i < 2; i++) {
            objects[i] = new Geometry("Object " + i, new Quad(1f, 1f));
            objects[i].setQueueBucket(RenderQueue.Bucket.Transparent);
            scene.attachChild(objects[i]);
        }
        viewPort.getCamera().setFrustumPerspective(45f, 320f / 240f, 0.1f, 100f);
        viewPort.getCamera().setLocation(new Vector3f(0f, 0f, 10f));
        viewPort.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        viewPort.attachScene(scene);
        Map<Mesh, Set<String>> enabled = new HashMap<>();
        renderer.meshListener = mesh -> {
            Set<String> names = new TreeSet<>();
            for (MatParamOverride override : renderManager.getForcedMatParams()) {
                if (override.isEnabled() && override.getVarType() == VarType.Texture2D) {
                    names.add(override.getName());
                }
            }
            enabled.put(mesh, names);
        };

        for (int first = 0; first <= maps.length; first++) {
            for (int second = 0; second <= maps.length; second++) {
                int[] counts = {first, second};
                for (int i = 0; i < 2; i++) {
                    Material material = new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md");
                    for (int k = 0; k < counts[i]; k++) {
                        material.setTexture(maps[k], texture);
                    }
                    objects[i].setMaterial(material);
                }
                List<Map<Mesh, Set<String>>> results = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    // The distant one is drawn first.
                    objects[i].setLocalTranslation(0f, 0f, -1f);
                    objects[1 - i].setLocalTranslation(0f, 0f, 0f);
                    scene.updateGeometricState();
                    enabled.clear();
                    render();
                    results.add(new HashMap<>(enabled));
                }
                assertEquals(results.get(0), results.get(1), first + " and " + second + " textures");
                Set<String> names = enabled.get(objects[0].getMesh());
                assertTrue(first + names.size() <= 16, "too many textures: " + first + " and " + names);
                if (first == 0) {
                    assertEquals(Set.of("ClusterLights", "ClusterIndices", "AreaLightTable", "FogGrid",
                            "IlluminationMap", "IlluminationDistance"), names);
                } else if (first == 12) {
                    // Fog is more important than bounced light.
                    assertEquals(Set.of("ClusterLights", "ClusterIndices", "AreaLightTable", "FogGrid"), names);
                }
            }
        }
    }

    private static Vector4f[] createVectors(int count) {
        Vector4f[] result = new Vector4f[count];
        Arrays.setAll(result, i -> new Vector4f());
        return result;
    }

    private Material blitMaterial() {
        return new Material(assetManager, "Common/MatDefs/Blit/Blit.j3md");
    }

    private List<String> passNames() {
        List<String> names = new ArrayList<>();
        for (FramePass pass : graph.findInstance(viewPort).getPasses()) {
            names.add(pass.getName());
        }
        return names;
    }

    private int textureCount() {
        return graph.findInstance(viewPort).getPool().size();
    }

    @Test
    void defaultGraphRendersStraightToTheOutput() {
        render();
        assertEquals(Arrays.asList("Opaque", "Sky", "Transparent"), passNames());
        assertEquals(0, textureCount());
        assertNull(renderer.bound);
    }

    @Test
    void lastFullscreenPassRendersStraightToTheOutput() {
        Material material = blitMaterial();
        graph.setTechnique(RenderSlots.TONE_MAPPING, new TestTechnique(b -> {
            FrameTexture out = b.createTexture("Out", COLOR);
            b.addPass("ToneMap").write(out).fullscreen(material)
                    .texture("Texture", b.get(FrameKeys.SCENE_COLOR));
            b.publish(FrameKeys.SCENE_COLOR, out);
        }));
        render();
        assertEquals(Arrays.asList("Opaque", "Sky", "Transparent", "ToneMap"), passNames());
        assertEquals(2, textureCount(), "scene color and depth");
    }

    @Test
    void samplesAreResolvedAfterAllObjects() {
        graph.setSamples(4);
        render();
        assertEquals(Arrays.asList("Opaque", "Sky", "Transparent", "Resolve SceneColor"), passNames());
        assertEquals(2, textureCount(), "samples of color and depth");
        assertNull(renderer.bound);

        graph.setSamples(1);
        render();
        assertEquals(Arrays.asList("Opaque", "Sky", "Transparent"), passNames());
    }

    @Test
    void samplesAreResolvedWhereATechniqueReadsThem() {
        graph.setSamples(4);
        List<Integer> samples = new ArrayList<>();
        // Reads the depth, but does not touch the image.
        graph.setTechnique(RenderSlots.SUBSURFACE_SCATTERING, new TestTechnique(b -> {
            FrameTexture out = b.createTexture("Out", COLOR);
            FramePass pass = b.addPass("Measure").write(out).keep();
            FrameTexture depth = b.get(FrameKeys.SCENE_DEPTH);
            samples.add(depth.getDesc().getSamples());
            pass.read(depth).execute(context -> { });
        }));
        render();
        assertEquals(Arrays.asList("Opaque", "Sky", "Resolve SceneDepth", "Measure", "Transparent",
                "Resolve SceneColor"), passNames());

        // Transparent objects have to be drawn over the result of this one.
        graph.setTechnique(RenderSlots.ATMOSPHERE, effect("Fog"));
        samples.clear();
        render();
        assertEquals(Arrays.asList("Opaque", "Sky", "Resolve SceneColor", "Resolve SceneDepth", "Measure", "Fog",
                "Transparent", "Present"), passNames());
        assertEquals(Arrays.asList(1), samples);
    }

    @Test
    void depthIsResolvedAgainAfterMoreObjects() {
        graph.setSamples(4);
        List<FrameTexture> depths = new ArrayList<>();
        for (RenderSlot slot : Arrays.asList(RenderSlots.SUBSURFACE_SCATTERING, RenderSlots.EFFECTS)) {
            graph.setTechnique(slot, new TestTechnique(b -> {
                FrameTexture depth = b.get(FrameKeys.SCENE_DEPTH);
                depths.add(depth);
                b.addPass("Measure").read(depth).keep().execute(context -> { });
            }));
        }
        render();
        assertEquals(Arrays.asList("Opaque", "Sky", "Resolve SceneDepth", "Measure", "Transparent",
                "Resolve SceneColor", "Resolve SceneDepth", "Measure"), passNames());
        assertNotSame(depths.get(0), depths.get(1));
    }

    @Test
    void skyIsPartOfTheFirstImageThatIsRead() {
        graph.setSamples(4);
        graph.setTechnique(RenderSlots.SUBSURFACE_SCATTERING, effect("Early"));
        render();
        assertEquals(Arrays.asList("Opaque", "Sky", "Resolve SceneColor", "Early", "Transparent", "Present"),
                passNames().stream().filter(name -> !name.equals("Resolve SceneDepth"))
                        .collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void samplesDependOnTheHardware() {
        graph.setSamples(16);
        renderer.getLimits().put(Limits.DepthTextureSamples, 8);
        int[] samples = {0};
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> samples[0] = b.getSamples()));
        render();
        assertEquals(8, samples[0]);
        renderer.missing.add(Caps.TextureMultisample);
        graph.setSamples(4);
        render();
        assertEquals(1, samples[0]);
        assertEquals(4, graph.getSamples());
        assertThrows(IllegalArgumentException.class, () -> graph.setSamples(3));
    }

    @Test
    void overlayViewPortIsBlendedWithTheOutput() {
        Material material = blitMaterial();
        graph.setTechnique(RenderSlots.TONE_MAPPING, new TestTechnique(b -> {
            FrameTexture out = b.createTexture("Out", COLOR);
            b.addPass("ToneMap").write(out).fullscreen(material)
                    .texture("Texture", b.get(FrameKeys.SCENE_COLOR));
            b.publish(FrameKeys.SCENE_COLOR, out);
        }));
        viewPort.setClearColor(false);
        render();
        assertEquals("Present", passNames().get(4));
    }

    @Test
    void unusedPassesAreSkipped() {
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> {
            FrameTexture a = b.createTexture("A", COLOR);
            FrameTexture c = b.createTexture("C", COLOR);
            b.addPass("A").write(a).execute(ctx -> log.add("A"));
            b.addPass("C").read(a).write(c).execute(ctx -> log.add("C"));
            b.addPass("Kept").keep().execute(ctx -> log.add("Kept"));
        }));
        render();
        assertEquals(Arrays.asList("Kept"), log);
        assertTrue(graph.describe(viewPort).contains("(skipped, not used) A"));
    }

    @Test
    void texturesAreSharedWhenTheirUseDoesNotOverlap() {
        for (int i = 0; i < 6; i++) {
            graph.addTechnique(RenderSlots.EFFECTS, effect("E" + i));
        }
        render();
        assertEquals(Arrays.asList("E0", "E1", "E2", "E3", "E4", "E5"), log);
        assertEquals(3, textureCount(), "depth and two color textures");
    }

    @Test
    void techniquesAreOnlyBuiltWhenSomethingChanged() {
        TestTechnique technique = effect("E");
        graph.setTechnique(RenderSlots.EFFECTS, technique);
        render();
        render();
        assertEquals(1, technique.builds);
        technique.invalidate();
        render();
        assertEquals(2, technique.builds);
        renderManager.notifyReshape(640, 480);
        render();
        assertEquals(3, technique.builds);
        assertEquals(1, technique.initialized);
    }

    @Test
    void replacingATechniqueNeedsNoOtherChange() {
        TestTechnique first = effect("First");
        TestTechnique second = effect("Second");
        graph.setTechnique(RenderSlots.EFFECTS, effect("Before"));
        graph.setTechnique(RenderSlots.BLOOM, first);
        graph.setTechnique(RenderSlots.TONE_MAPPING, effect("After"));
        render();
        graph.setTechnique(RenderSlots.BLOOM, second);
        render();
        first.setEnabled(true);
        second.setEnabled(false);
        render();
        assertEquals(Arrays.asList("Before", "First", "After", "Before", "Second", "After", "Before", "After"), log);
        assertEquals(1, first.cleaned);
        assertEquals(0, second.cleaned);
    }

    @Test
    void unsupportedTechniqueFallsBackToTheAlternative() {
        TestTechnique unsupported = new TestTechnique(b -> {
            throw new AssertionError("must not be used");
        }) {
            @Override
            public boolean isSupported(Renderer renderer) {
                return false;
            }
        };
        TestTechnique alternative = effect("Alternative");
        graph.setTechnique(RenderSlots.REFLECTIONS, unsupported, alternative);
        render();
        assertEquals(Arrays.asList("Alternative"), log);
        assertSame(alternative, graph.getTechnique(RenderSlots.REFLECTIONS));
        assertEquals(0, unsupported.initialized);
    }

    @Test
    void theLogTellsOnceWhichTechniquesCannotRun() {
        class Unsupported extends TestTechnique {
            Unsupported() {
                super(b -> { });
            }

            @Override
            public boolean isSupported(Renderer renderer) {
                return false;
            }
        }
        List<LogRecord> records = new ArrayList<>();
        Logger logger = Logger.getLogger(FrameGraph.class.getName());
        logger.setFilter(record -> {
            records.add(record);
            return false;
        });
        try {
            graph.setTechnique(RenderSlots.REFLECTIONS, new Unsupported(), effect("Alternative"));
            render();
            graph.setTechnique(RenderSlots.EFFECTS, new Unsupported());
            render();
            render();
        } finally {
            logger.setFilter(null);
        }
        assertEquals(2, records.size());
        assertEquals(Level.INFO, records.get(0).getLevel());
        assertEquals(Level.WARNING, records.get(1).getLevel());
        String text = new SimpleFormatter().formatMessage(records.get(0));
        assertTrue(text.startsWith("Unsupported can't run here, TestTechnique is used for "), text);
    }

    @Test
    void lightingFallsBackToForwardLighting() {
        graph.setTechnique(RenderSlots.LIGHTING, new TestTechnique(b -> { }) {
            @Override
            public boolean isSupported(Renderer renderer) {
                return false;
            }
        });
        render();
        assertSame(ForwardLighting.class, graph.getTechnique(RenderSlots.LIGHTING).getClass());
        graph.setTechnique(RenderSlots.LIGHTING, null);
        assertNull(graph.getTechnique(RenderSlots.LIGHTING));
    }

    @Test
    void techniqueCanAddPassesToOtherSlots() {
        graph.setTechnique(RenderSlots.TONE_MAPPING, effect("ToneMap"));
        graph.setTechnique(RenderSlots.ANTI_ALIASING, new RenderTechnique() {
            @Override
            protected void declare(Requirements requirements) {
                requirements.needs(FrameKeys.VELOCITY);
                requirements.before(RenderSlots.LIGHTING, b -> {
                    assertTrue(b.isNeeded(FrameKeys.VELOCITY));
                    b.addPass("First").keep().execute(ctx -> log.add("First"));
                });
                requirements.after(RenderSlots.TONE_MAPPING, b -> effect("Last").build(b));
            }

            @Override
            protected void build(FrameGraphBuilder builder) {
            }
        });
        render();
        assertEquals(Arrays.asList("First", "ToneMap", "Last"), log);
    }

    @Test
    void historyHoldsThePreviousFrame() {
        List<Texture2D> written = new ArrayList<>();
        List<Boolean> valid = new ArrayList<>();
        TestTechnique technique = new TestTechnique(b -> {
            FrameHistory history = b.createHistory("History", COLOR);
            b.addPass("Accumulate").read(history.previous()).write(history.current()).execute(ctx -> {
                if (ctx.isHistoryValid(history)) {
                    assertSame(written.get(written.size() - 1), ctx.getTexture(history.previous()));
                }
                valid.add(ctx.isHistoryValid(history));
                written.add((Texture2D) ctx.getFrameBuffer().getColorTarget().getTexture());
            });
            b.publish(FrameKeys.SCENE_COLOR, history.current());
        });
        graph.setTechnique(RenderSlots.ANTI_ALIASING, technique);
        render();
        render();
        technique.invalidate();
        render();
        technique.setEnabled(false);
        render();
        technique.setEnabled(true);
        render();
        render();
        assertEquals(Arrays.asList(false, true, true, false, true), valid);
        assertNotSame(written.get(0), written.get(1));
        assertSame(written.get(0), written.get(2));
    }

    @Test
    void historyKeepsThePassThatWritesItAlive() {
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> {
            FrameHistory history = b.createHistory("Exposure", TextureDesc.fixed(Format.R16F, 1, 1));
            FrameTexture out = b.createTexture("Out", COLOR);
            b.addPass("Apply").read(history.previous()).read(b.get(FrameKeys.SCENE_COLOR)).write(out)
                    .execute(ctx -> log.add("Apply"));
            b.addPass("Measure").read(b.get(FrameKeys.SCENE_COLOR)).write(history.current())
                    .execute(ctx -> log.add("Measure"));
            b.publish(FrameKeys.SCENE_COLOR, out);
        }));
        render();
        assertEquals(Arrays.asList("Apply", "Measure"), log);
    }

    @Test
    void conditionalPassKeepsItsResult() {
        boolean[] dirty = {false};
        TestTechnique technique = new TestTechnique(b -> {
            FrameTexture table = b.createPersistentTexture("Table", TextureDesc.fixed(Format.RGBA16F, 64, 16));
            FrameTexture out = b.createTexture("Out", COLOR);
            b.addPass("Table").write(table).onlyIf(() -> dirty[0]).execute(ctx -> log.add("Table"));
            b.addPass("Use").read(table).write(out).execute(ctx -> log.add("Use"));
            b.publish(FrameKeys.SCENE_COLOR, out);
        });
        graph.setTechnique(RenderSlots.EFFECTS, technique);
        render();
        render();
        technique.invalidate();
        render();
        dirty[0] = true;
        render();
        assertEquals(Arrays.asList("Table", "Use", "Use", "Use", "Table", "Use"), log);
    }

    @Test
    void persistentTextureCanBeReadBeforeItIsChanged() {
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> {
            FrameTexture table = b.createPersistentTexture("Table", TextureDesc.fixed(Format.RGBA16F, 64, 16));
            FrameTexture next = b.createTexture("Next", TextureDesc.fixed(Format.RGBA16F, 64, 16));
            FrameTexture out = b.createTexture("Out", COLOR);
            b.addPass("Compute").read(table).write(next).execute(ctx -> log.add("Compute"));
            b.addPass("Change").read(next).modify(table).execute(ctx -> log.add("Change"));
            b.addPass("Use").read(table).write(out).execute(ctx -> log.add("Use"));
            b.publish(FrameKeys.SCENE_COLOR, out);
        }));
        render();
        assertEquals(Arrays.asList("Compute", "Change", "Use"), log);
    }

    @Test
    void persistentTextureNeedsAPassThatWritesIt() {
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> {
            FrameTexture table = b.createPersistentTexture("Table", TextureDesc.fixed(Format.RGBA16F, 64, 16));
            FrameTexture out = b.createTexture("Out", COLOR);
            b.addPass("Use").read(table).write(out).execute(ctx -> log.add("Use"));
            b.publish(FrameKeys.SCENE_COLOR, out);
        }));
        FrameGraphException e = assertThrows(FrameGraphException.class, this::render);
        assertTrue(e.getMessage().contains("which no pass writes"), e.getMessage());
    }

    @Test
    void conditionalPassCannotRenderToATransientTexture() {
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> {
            FrameTexture out = b.createTexture("Out", COLOR);
            b.addPass("Wrong").write(out).onlyIf(() -> true).execute(ctx -> { });
            b.publish(FrameKeys.SCENE_COLOR, out);
        }));
        assertMessage("does not keep its contents");
    }

    @Test
    void errorsNameTheTechniqueAndTheMissingResource() {
        graph.setTechnique(RenderSlots.LIGHTING, null);
        assertMessage("BucketSky (slot Sky) needs 'SceneColor'");
        assertMessage("BucketSky (slot Sky) needs 'SceneColor'");
        graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
        render();
    }

    @Test
    void readingATextureThatWasNeverWrittenIsAnError() {
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> {
            FrameTexture out = b.createTexture("Out", COLOR);
            b.addPass("P").read(b.createTexture("Empty", COLOR)).write(out).execute(ctx -> { });
            b.publish(FrameKeys.SCENE_COLOR, out);
        }));
        assertMessage("'Empty', which no earlier pass has written");
    }

    @Test
    void undeclaredReadIsAnError() {
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> {
            FrameTexture color = b.get(FrameKeys.SCENE_COLOR);
            b.addPass("P").keep().execute(ctx -> ctx.getTexture(color));
        }));
        assertMessage("without declaring it");
    }

    private void assertMessage(String expected) {
        String message = assertThrows(FrameGraphException.class, this::render).getMessage();
        assertTrue(message.contains(expected), message);
    }

    @Test
    void sizesFollowTheAreaOfTheViewPortAndTheScale() {
        viewPort.getCamera().setViewPort(0.5f, 1f, 0f, 1f);
        graph.setRenderScale(0.5f);
        int[] size = new int[4];
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> {
            FrameTexture out = b.createTexture("Half", TextureDesc.screen(Format.RGBA16F, 0.5f));
            b.addPass("P").write(out).keep().execute(ctx -> {
                size[0] = ctx.getWidth();
                size[1] = ctx.getHeight();
                size[2] = ctx.getFrameBuffer().getWidth();
                size[3] = ctx.getCamera().getWidth();
            });
        }));
        render();
        assertEquals("[40, 60, 40, 160]", Arrays.toString(size));
        assertEquals("Present", passNames().get(passNames().size() - 1));
        assertEquals("[160, 0, 160, 240]",
                Arrays.toString(renderer.viewPorts.get(renderer.viewPorts.size() - 1)));
        assertEquals(320, viewPort.getCamera().getWidth());
    }

    @Test
    void viewPortsShareTheTexturesOfOneGraph() {
        graph.setTechnique(RenderSlots.EFFECTS, effect("E"));
        render();
        int count = textureCount();
        ViewPort second = renderManager.createMainView("second", new Camera(320, 240));
        renderManager.notifyReshape(320, 240);
        second.setClearFlags(true, true, true);
        second.setPipeline(graph);
        renderManager.renderViewPort(second, 0.1f);
        assertEquals(count, textureCount());
        assertEquals(2, log.size());
    }

    @Test
    void customSlots() {
        RenderSlot custom = new RenderSlot("Custom");
        graph.addSlotAfter(RenderSlots.BLOOM, custom);
        graph.setTechnique(custom, effect("Custom"));
        graph.setTechnique(RenderSlots.BLOOM, effect("Bloom"));
        graph.setTechnique(RenderSlots.TONE_MAPPING, effect("ToneMap"));
        render();
        assertEquals(Arrays.asList("Bloom", "Custom", "ToneMap"), log);
        assertThrows(IllegalArgumentException.class, () -> graph.addSlotAfter(custom, RenderSlots.BLOOM));
    }

    @Test
    void techniqueBelongsToOneSlot() {
        TestTechnique technique = effect("E");
        graph.setTechnique(RenderSlots.BLOOM, technique);
        graph.setTechnique(RenderSlots.BLOOM, technique);
        assertThrows(IllegalArgumentException.class, () -> graph.setTechnique(RenderSlots.EFFECTS, technique));
        assertThrows(IllegalArgumentException.class,
                () -> new FrameGraph(assetManager).setTechnique(RenderSlots.BLOOM, technique));
        graph.removeTechnique(technique);
        graph.setTechnique(RenderSlots.EFFECTS, technique);
        render();
        assertEquals(0, technique.cleaned);
    }

    @Test
    void techniquesUseTheQualityOfTheGraph() {
        List<Quality> changes = new ArrayList<>();
        class Listening extends TestTechnique {
            Listening() {
                super(builder -> { });
            }

            @Override
            protected void qualityChanged() {
                changes.add(getQuality());
            }

            int choose() {
                return byQuality(1, 2, 3, 4);
            }
        }
        FrameGraph graph = new FrameGraph(new DesktopAssetManager());
        graph.setQuality(Quality.HIGH);
        Listening used = new Listening();
        Listening fallback = new Listening();
        assertEquals(2, used.choose());
        graph.setTechnique(RenderSlots.BLOOM, used, fallback);
        assertEquals(Arrays.asList(Quality.HIGH, Quality.HIGH), changes);
        assertEquals(3, fallback.choose());

        changes.clear();
        used.setQuality(Quality.HIGH);
        assertTrue(used.hasOwnQuality());
        graph.setQuality(Quality.ULTRA);
        assertEquals(Arrays.asList(Quality.ULTRA), changes);
        assertEquals(3, used.choose());
        assertEquals(4, fallback.choose());
        used.setQuality(null);
        assertEquals(4, used.choose());
        used.setQuality(Quality.LOW);
        assertEquals(1, used.choose());

        changes.clear();
        graph.setTechnique(RenderSlots.BLOOM, null);
        // Its resources are released later, so it hears nothing yet.
        assertTrue(changes.isEmpty());
        assertEquals(Quality.LOW, used.getQuality());
        assertEquals(Quality.MEDIUM, fallback.getQuality());
        new FrameGraph(new DesktopAssetManager()).setTechnique(RenderSlots.BLOOM, fallback);
        assertEquals(Arrays.asList(Quality.MEDIUM), changes);
    }

    @Test
    void savedQualityIsKept() {
        AssetManager assetManager = new DesktopAssetManager();
        FrameGraph graph = new FrameGraph(assetManager);
        graph.setQuality(Quality.HIGH);
        LampShadows own = new LampShadows();
        own.setQuality(Quality.MEDIUM);
        own.setFacesPerFrame(7);
        graph.setTechnique(RenderSlots.SHADOWS, own);
        graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ProbeGlobalIllumination());

        FrameGraph loaded = BinaryExporter.saveAndLoad(assetManager, graph);
        assertEquals(Quality.HIGH, loaded.getQuality());
        LampShadows shadows = loaded.getTechnique(LampShadows.class);
        assertEquals(Quality.MEDIUM, shadows.getQuality());
        assertTrue(shadows.hasOwnQuality());
        assertEquals(7, shadows.getFacesPerFrame());
        assertEquals(1024, shadows.getMaxFaceSize());
        ProbeGlobalIllumination illumination = loaded.getTechnique(ProbeGlobalIllumination.class);
        assertFalse(illumination.hasOwnQuality());
        assertEquals(48, illumination.getProbesPerFrame());
    }

    @Test
    void savedGraphKeepsItsSetup() {
        graph.setRenderScale(0.75f);
        graph.setSamples(4);
        graph.addSlotBefore(RenderSlots.BLOOM, new RenderSlot("Custom"));
        graph.getTechnique(RenderSlots.SKY).setEnabled(false);
        graph.setTechnique(RenderSlots.TRANSPARENCY, null);
        FrameGraph loaded = BinaryExporter.saveAndLoad(assetManager, graph);
        assertEquals(0.75f, loaded.getRenderScale());
        assertEquals(4, loaded.getSamples());
        assertEquals(graph.getSlots(), loaded.getSlots());
        assertEquals(ForwardLighting.class, loaded.getTechnique(RenderSlots.LIGHTING).getClass());
        assertFalse(loaded.getTechnique(BucketSky.class).isEnabled());
        assertNull(loaded.getTechnique(RenderSlots.TRANSPARENCY));
        viewPort.setPipeline(loaded);
        render();
    }

    @Test
    void slotsThatAreMissingInAnOldFileAreAdded() {
        List<RenderSlot> slots = new ArrayList<>(RenderSlots.STANDARD);
        slots.removeAll(Arrays.asList(RenderSlots.GEOMETRY, RenderSlots.EXPOSURE, RenderSlots.BLOOM));
        slots.add(slots.indexOf(RenderSlots.TONE_MAPPING), new RenderSlot("Custom"));
        for (RenderSlot slot : RenderSlots.STANDARD) {
            if (!slots.contains(slot)) {
                slots.add(FrameGraph.findPlace(slots, slot), slot);
            }
        }
        assertEquals(slots.indexOf(RenderSlots.EXPOSURE) + 1, slots.indexOf(RenderSlots.BLOOM));
        slots.remove(new RenderSlot("Custom"));
        assertEquals(RenderSlots.STANDARD, slots);
    }

    @Test
    void cleanupFreesEverythingAndTheGraphStaysUsable() {
        TestTechnique technique = effect("E");
        graph.setTechnique(RenderSlots.EFFECTS, technique);
        render();
        TransientPool pool = graph.findInstance(viewPort).getPool();
        graph.cleanup(renderManager);
        assertEquals(0, pool.size());
        assertEquals(1, technique.cleaned);
        render();
        assertEquals(2, technique.initialized);
    }

    @Test
    void clearingTargetsToDifferentColorsIsAnError() {
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> b.addPass("P")
                .write(b.createTexture("A", COLOR), ColorRGBA.Red)
                .write(b.createTexture("B", COLOR), ColorRGBA.Blue)
                .execute(ctx -> { })));
        assertMessage("different colors");
    }

    @Test
    void techniqueSwappedDuringAFrameIsUsedInTheNextOne() {
        TestTechnique second = effect("Second");
        TestTechnique first = new TestTechnique(effect("First")::build) {
            @Override
            protected void preFrame(ViewPort viewPort, float tpf) {
                graph.setTechnique(RenderSlots.BLOOM, second);
            }
        };
        graph.setTechnique(RenderSlots.BLOOM, first);
        render();
        render();
        assertEquals(Arrays.asList("First", "Second"), log);
        assertEquals(1, first.cleaned);
    }

    @Test
    void passesThatShareAMaterialDoNotSeeEachOthersTextures() {
        Material material = new Material(assetManager, "Common/MatDefs/FrameGraph/Present.j3md");
        boolean[] bindDepth = {true};
        TestTechnique technique = new TestTechnique(b -> {
            FrameTexture out = b.createTexture("Out", COLOR);
            FramePass pass = b.addPass("P").write(out).fullscreen(material)
                    .texture("Texture", b.get(FrameKeys.SCENE_COLOR));
            if (bindDepth[0]) {
                pass.texture("DepthTexture", b.get(FrameKeys.SCENE_DEPTH));
            }
            b.publish(FrameKeys.SCENE_COLOR, out);
        });
        graph.setTechnique(RenderSlots.EFFECTS, technique);
        render();
        assertTrue(material.getParam("DepthTexture") != null);
        bindDepth[0] = false;
        technique.invalidate();
        render();
        assertNull(material.getParam("DepthTexture"));
    }

    /** Draws the scene with a texture and a number for its materials. */
    private TestTechnique sceneParams(Consumer<PassContext> check) {
        return new TestTechnique(b -> {
            FrameTexture color = b.get(FrameKeys.SCENE_COLOR);
            FrameTexture table = b.createTexture("Table", COLOR);
            b.addPass("Table").write(table).execute(ctx -> { });
            b.addPass("Objects").modify(color).modify(b.get(FrameKeys.SCENE_DEPTH))
                    .sceneTexture("ColorMap", table)
                    .sceneParam("AlphaDiscardThreshold", VarType.Float, 0.5f)
                    .execute(ctx -> {
                        assertEquals(ctx.getTexture(table), forced("ColorMap"));
                        check.accept(ctx);
                    });
        });
    }

    private Object forced(String name) {
        Object value = null;
        for (MatParamOverride override : renderManager.getForcedMatParams()) {
            if (override.getName().equals(name)) {
                value = override.getValue();
            }
        }
        return value;
    }

    @Test
    void sceneParametersOnlyExistDuringThePass() {
        List<Object> thresholds = new ArrayList<>();
        List<MatParamOverride> before = new ArrayList<>(renderManager.getForcedMatParams());
        graph.setTechnique(RenderSlots.EFFECTS, sceneParams(ctx -> thresholds.add(forced("AlphaDiscardThreshold"))));
        render();
        assertEquals(before, renderManager.getForcedMatParams());

        // An equal parameter of the application stays the same object.
        MatParamOverride own = new MatParamOverride(VarType.Float, "AlphaDiscardThreshold", 0.5f);
        renderManager.addForcedMatParam(own);
        render();
        assertEquals(before.size() + 1, renderManager.getForcedMatParams().size());
        assertSame(own, renderManager.getForcedMatParams().get(before.size()));
        // Another value of the application is used.
        own.setValue(0.25f);
        render();
        assertEquals(Arrays.asList(0.5f, 0.5f, 0.25f), thresholds);
    }

    @Test
    void sceneParametersAreRemovedWhenAPassFails() {
        List<MatParamOverride> before = new ArrayList<>(renderManager.getForcedMatParams());
        graph.setTechnique(RenderSlots.EFFECTS, sceneParams(ctx -> {
            throw new IllegalStateException();
        }));
        assertThrows(IllegalStateException.class, this::render);
        assertEquals(before, renderManager.getForcedMatParams());
    }

    @Test
    void sceneParametersOnlyAffectMaterialsThatHaveThem() {
        Geometry[] objects = new Geometry[2];
        String[] materials = {"Common/MatDefs/Misc/Unshaded.j3md", "Common/MatDefs/Misc/ShowNormals.j3md"};
        for (int i = 0; i < 2; i++) {
            objects[i] = new Geometry(materials[i], new Quad(1f, 1f));
            objects[i].setMaterial(new Material(assetManager, materials[i]));
            objects[i].updateGeometricState();
        }
        List<String> defines = new ArrayList<>();
        Runnable draw = () -> {
            for (Geometry object : objects) {
                renderManager.renderGeometry(object);
                defines.add(object.getMaterial().getActiveTechnique().getDynamicDefines().toString());
            }
        };
        graph.setTechnique(RenderSlots.EFFECTS, sceneParams(ctx -> draw.run()));
        draw.run();
        render();
        assertNotEquals(defines.get(0), defines.get(2));
        assertEquals(defines.get(1), defines.get(3));
    }

    @Test
    void keptTexturesAreRenderedAgainAfterADisplayRestart() {
        FrameTexture[] table = new FrameTexture[1];
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> {
            table[0] = b.createPersistentTexture("Table", TextureDesc.fixed(Format.RGBA16F, 64, 16));
            b.addPass("Table").write(table[0]).keep().onlyIf(() -> false).execute(ctx -> log.add("Table"));
        }));
        render();
        table[0].physical[0].getImage().setId(7);
        render();
        assertEquals(1, log.size());
        table[0].physical[0].getImage().resetObject();
        render();
        render();
        assertEquals(2, log.size());
    }

    @Test
    void conditionalPassDoesNotMakeAnEarlierOneUnused() {
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> {
            FrameTexture table = b.createPersistentTexture("Table", TextureDesc.fixed(Format.RGBA16F, 64, 16));
            FrameTexture out = b.createTexture("Out", COLOR);
            b.addPass("Day").write(table).execute(ctx -> log.add("Day"));
            b.addPass("Night").write(table).onlyIf(() -> false).execute(ctx -> log.add("Night"));
            b.addPass("Use").read(table).write(out).execute(ctx -> log.add("Use"));
            b.publish(FrameKeys.SCENE_COLOR, out);
        }));
        render();
        render();
        assertEquals(Arrays.asList("Day", "Night", "Use", "Day", "Use"), log);
    }

    @Test
    void ownClearColorIsNotReplacedByTheOneOfTheViewPort() {
        graph.setTechnique(RenderSlots.SKY, null);
        graph.setTechnique(RenderSlots.TRANSPARENCY, null);
        graph.setTechnique(RenderSlots.LIGHTING, new TestTechnique(b -> {
            FrameTexture out = b.createTexture("Out", COLOR);
            FrameTexture depth = b.createTexture("Depth", TextureDesc.screen(Format.Depth));
            b.addPass("P").write(out, ColorRGBA.Red).clearDepth(depth).execute(ctx -> { });
            b.publish(FrameKeys.SCENE_COLOR, out);
        }));
        render();
        assertEquals(Arrays.asList("P", "Present"), passNames());
    }

    @Test
    void depthOutputIsCopiedOnRequest() {
        graph.setTechnique(RenderSlots.EFFECTS, effect("E"));
        render();
        FramePass present = graph.findInstance(viewPort).getPasses().get(4);
        assertEquals(1, present.getAccesses().size());
        graph.setDepthOutput(true);
        render();
        present = graph.findInstance(viewPort).getPasses().get(4);
        assertEquals(2, present.getAccesses().size());
    }

    @Test
    void techniqueCanMoveToAnotherGraph() {
        TestTechnique technique = effect("E");
        graph.setTechnique(RenderSlots.EFFECTS, technique);
        render();
        FrameGraph other = new FrameGraph(assetManager);
        graph.removeTechnique(technique);
        other.setTechnique(RenderSlots.EFFECTS, technique);
        render();
        assertEquals(0, technique.cleaned);
        assertEquals(1, technique.initialized);
    }

    @Test
    void filterPostProcessorIsRejectedInASlot() {
        FilterPostProcessor fpp = new FilterPostProcessor(assetManager);
        fpp.addFilter(new ComposeLikeFilter());
        graph.setTechnique(RenderSlots.EFFECTS, new ProcessorTechnique(fpp));
        String message = assertThrows(IllegalStateException.class, this::render).getMessage();
        assertTrue(message.contains("Add it to the view port instead"), message);
    }

    @Test
    void translucentBucketIsLastOnlyWithProcessorsThatDrawOverThePicture() {
        Geometry glass = new Geometry("glass", new Quad(1f, 1f));
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md") {
            @Override
            public void render(Geometry geometry, LightList lights, RenderManager rm) {
                super.render(geometry, lights, rm);
                log.add("glass");
            }
        };
        glass.setMaterial(material);
        glass.setQueueBucket(RenderQueue.Bucket.Translucent);
        glass.setCullHint(Spatial.CullHint.Never);
        viewPort.attachScene(glass);
        glass.updateGeometricState();
        graph.setTechnique(RenderSlots.TONE_MAPPING, effect("ToneMap"));

        // One that doesn't change the picture, like AtmosphereState has.
        viewPort.addProcessor(new ScreenshotAppState());
        render();
        assertEquals(Arrays.asList("glass", "ToneMap"), log);

        log.clear();
        viewPort.addProcessor(new FilterPostProcessor(assetManager));
        render();
        assertEquals(Arrays.asList("ToneMap", "glass"), log);

        viewPort.clearProcessors();
        assertFalse(FrameGraph.isTranslucentLast(viewPort));
        viewPort.addProcessor(new DirectionalLightShadowRenderer(assetManager, 512, 1));
        assertTrue(FrameGraph.isTranslucentLast(viewPort));
    }

    private static class ComposeLikeFilter extends Filter {
        @Override
        protected void initFilter(AssetManager manager, RenderManager rm, ViewPort vp, int w, int h) {
        }

        @Override
        protected Material getMaterial() {
            return null;
        }
    }

    private void recordDepth(String name) {
        log.add(name + (renderer.reversedDepth ? " draws reversed" : " draws ordinary")
                + (renderManager.isReversedDepthTexture() ? ", reads reversed" : ", reads ordinary"));
    }

    @Test
    void onlyPassesThatDrawTheSceneUseReversedDepth() {
        graph.setReversedDepth(true);
        Material material = blitMaterial();
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> {
            FrameTexture color = b.get(FrameKeys.SCENE_COLOR);
            FrameTexture depth = b.get(FrameKeys.SCENE_DEPTH);
            FrameTexture shadowMap = b.createTexture("ShadowMap", TextureDesc.fixed(Format.Depth16, 64, 64));
            assertEquals(Format.Depth32F, depth.getDesc().getFormat());
            b.addPass("Scene").modify(color).modify(depth).execute(ctx -> {
                recordDepth("Scene");
                ctx.drawFullscreen(material);
                recordDepth("Scene after");
            });
            b.addPass("Shadows").read(depth).clearDepth(shadowMap).keep().execute(ctx -> recordDepth("Shadows"));
            b.addPass("Compare").modify(color).read(depth).execute(ctx -> recordDepth("Compare"));
            b.addPass("Simulate").read(depth).keep().execute(ctx -> recordDepth("Simulate"));
            b.addPass("Fullscreen").modify(color).read(depth).fullscreen(material)
                    .prepare(ctx -> recordDepth("Fullscreen"));
        }));
        render();
        recordDepth("Outside");
        assertEquals(Arrays.asList(
                "Scene draws reversed, reads reversed",
                "Scene after draws reversed, reads reversed",
                "Shadows draws ordinary, reads reversed",
                "Compare draws reversed, reads reversed",
                "Simulate draws ordinary, reads reversed",
                "Fullscreen draws ordinary, reads reversed",
                "Outside draws ordinary, reads ordinary"), log);
        assertTrue(passNames().contains("Present"), "the output has ordinary depth");
    }

    @Test
    void reversedDepthEndsWithAFailedPass() {
        graph.setReversedDepth(true);
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> b.addPass("Fails")
                .modify(b.get(FrameKeys.SCENE_COLOR)).modify(b.get(FrameKeys.SCENE_DEPTH)).execute(ctx -> {
                    throw new IllegalStateException("failed");
                })));
        assertThrows(IllegalStateException.class, this::render);
        assertFalse(renderer.reversedDepth);
        assertFalse(renderManager.isReversedDepthTexture());
    }

    @Test
    void upscalingChangesTheResolutionAndTheTexturesOnlyWithinTheGraph() {
        graph.setRenderScale(0.5f);
        graph.setTechnique(RenderSlots.EFFECTS, new TestTechnique(b -> b.addPass("Before").keep()
                .execute(ctx -> log.add("Before " + renderer.textureLodBias))));
        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TestTechnique(b -> {
            b.setTextureLodBias(-1f);
            b.setResolution(b.getOutputWidth(), b.getOutputHeight());
        }));
        graph.setTechnique(RenderSlots.BLOOM, new TestTechnique(b -> log.add("Bloom at " + b.getWidth())));
        render();
        assertEquals(Arrays.asList("Bloom at 320", "Before -1.0"), log);
        assertEquals(0f, renderer.textureLodBias);
        graph.setTechnique(RenderSlots.ANTI_ALIASING, new TestTechnique(b -> b.addPass("Fails").keep()
                .execute(ctx -> {
                    throw new IllegalStateException("failed");
                })));
        renderer.textureLodBias = 0.5f;
        assertThrows(IllegalStateException.class, this::render);
        assertEquals(0.5f, renderer.textureLodBias);
    }

    @Test
    void reversedDepthNeedsSupport() {
        renderer.missing.add(Caps.ReversedDepth);
        graph.setReversedDepth(true);
        render();
        assertEquals(Arrays.asList("Opaque", "Sky", "Transparent"), passNames());
        assertFalse(renderer.reversedDepth);
    }

    @Test
    void tellsWhetherAResultIsUsed() {
        FrameTexture[] result = new FrameTexture[1];
        List<Boolean> used = new ArrayList<>();
        graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, new TestTechnique(b -> {
            result[0] = b.createTexture("Result", COLOR);
            b.addPass("Result").write(result[0]).execute(ctx -> { });
            used.add(b.isRead(result[0]));
        }));
        graph.setTechnique(RenderSlots.BLOOM, new TestTechnique(b -> {
            used.add(b.isRead(result[0]));
            FrameTexture color = b.createTexture("Color", COLOR);
            b.addPass("Uses it").read(result[0]).write(color).execute(ctx -> { });
            b.publish(FrameKeys.SCENE_COLOR, color);
            used.add(b.isRead(result[0]));
        }));
        render();
        assertEquals(Arrays.asList(false, false, true), used);
    }
}
