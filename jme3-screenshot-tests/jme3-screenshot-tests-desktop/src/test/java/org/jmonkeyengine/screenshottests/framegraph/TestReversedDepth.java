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

import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.decal.Decal;
import com.jme3.decal.DecalLayers;
import com.jme3.decal.DecalTechnique;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Plane;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.SceneProcessor;
import com.jme3.post.filters.FogFilter;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.RayTracedReflections;
import com.jme3.post.technique.ScreenSpaceReflections;
import com.jme3.post.technique.VolumetricLight;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.renderer.framegraph.technique.ProcessorTechnique;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.system.AppSettings;
import com.jme3.terrain.vegetation.ImpostorBaker;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.terrain.vegetation.VegetationGround;
import com.jme3.terrain.vegetation.VegetationType;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture2D;
import com.jme3.util.SkyFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Reversed depth must look the same as ordinary depth nearby, and stay precise far away.
 */
@Tag("integration")
class TestReversedDepth {

    private static final int WIDTH = 320;
    private static final int HEIGHT = 180;
    private static final int FRAMES = 24;

    private FrameGraph graph;
    private boolean supported;

    private void createGraph(SimpleApplication app) {
        graph = new FrameGraph(app.getAssetManager());
        app.getViewPort().setPipeline(graph);
        supported = app.getRenderer().getCaps().contains(Caps.ReversedDepth);
    }

    private static Geometry unshaded(AssetManager assets, Geometry geometry, ColorRGBA color) {
        Material material = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", color);
        geometry.setMaterial(material);
        return geometry;
    }

    private static Geometry pbr(AssetManager assets, Geometry geometry, ColorRGBA color) {
        Material material = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
        material.setColor("BaseColor", color);
        material.setFloat("Metallic", 0f);
        material.setFloat("Roughness", 0.6f);
        geometry.setMaterial(material);
        return geometry;
    }

    // ------------------------------------------------------------------- far away

    /** Green land that rises one meter for every 5 km out of a red sea, 10 km away. */
    private void coast(SimpleApplication app, float near, float far) {
        createGraph(app);
        AssetManager assets = app.getAssetManager();
        app.getCamera().setFrustumPerspective(1f, (float) WIDTH / HEIGHT, near, far);
        Geometry sea = unshaded(assets, new Geometry("Sea", new Quad(40000f, 40000f)), ColorRGBA.Red);
        sea.rotate(-FastMath.HALF_PI, 0f, 0f);
        sea.setLocalTranslation(-20000f, 0f, 1000f);
        app.getRootNode().attachChild(sea);
        Geometry land = unshaded(assets, new Geometry("Land", new Quad(40000f, 28000f)), ColorRGBA.Green);
        land.rotate(-FastMath.HALF_PI + 0.0002f, 0f, 0f);
        land.setLocalTranslation(-20000f, 0f, -10000f);
        app.getRootNode().attachChild(land);
    }

    private static void moveAlongCoast(SimpleApplication app, int frame) {
        // Slowly, like a ship
        app.getCamera().setLocation(new Vector3f(frame * 0.31f, 200f, frame * 0.17f));
        app.getCamera().lookAt(new Vector3f(frame * 0.31f, 0f, -10000f), Vector3f.UNIT_Y);
    }

    /**
     * Counts the pixels with the wrong surface. The camera looks at the coast, so it is
     * the horizontal line in the middle of the picture.
     */
    private static int countWrong(Frame frame) {
        int wrong = 0;
        for (int y = 0; y < frame.height; y++) {
            if (Math.abs(y - frame.height / 2) <= 2) {
                continue;
            }
            for (int x = 0; x < frame.width; x++) {
                boolean land = frame.get(x, y, 1) > 0.5f;
                if (land != y > frame.height / 2) {
                    wrong++;
                }
            }
        }
        return wrong;
    }

    private static int countChanges(Frame before, Frame after) {
        int changes = 0;
        for (int i = 0; i < before.rgba.length; i += 4) {
            if (Math.abs(before.rgba[i] - after.rgba[i]) > 0.1f) {
                changes++;
            }
        }
        return changes;
    }

    @Test
    void distantCoastDoesNotFlicker() throws Exception {
        checkCoast("coast", 1f, 60000f);
    }

    /** One view from the cockpit to the horizon. */
    @Test
    void distantCoastDoesNotFlickerWithCloseNearPlane() throws Exception {
        checkCoast("coast-close", 0.1f, 100000f);
    }

    private void checkCoast(String name, float near, float far) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 2 * FRAMES; i++) {
            int frame = i;
            steps.add(app -> {
                graph.setReversedDepth(frame >= FRAMES);
                moveAlongCoast(app, frame % FRAMES);
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> coast(app, near, far), steps);
        int[] wrong = new int[2];
        int[] changes = new int[2];
        for (int i = 0; i < 2 * FRAMES; i++) {
            wrong[i / FRAMES] += countWrong(frames.get(i));
            if (i % FRAMES > 0) {
                changes[i / FRAMES] += countChanges(frames.get(i - 1), frames.get(i));
            }
        }
        // The frame in which ordinary depth is worst
        int worst = 0;
        for (int i = 1; i < FRAMES; i++) {
            if (countWrong(frames.get(i)) > countWrong(frames.get(worst))) {
                worst = i;
            }
        }
        frames.get(worst).save(name + "-ordinary", 1f);
        frames.get(worst + FRAMES).save(name + "-reversed", 1f);
        System.out.println("Coast: near " + near + ", far " + far + ", wrong pixels per frame " + (double) wrong[0] / FRAMES + " ordinary, "
                + (double) wrong[1] / FRAMES + " reversed; changing pixels per frame "
                + (double) changes[0] / (FRAMES - 1) + " ordinary, " + (double) changes[1] / (FRAMES - 1)
                + " reversed; supported: " + supported);
        assertTrue(wrong[0] > 100 * FRAMES, "ordinary depth must fail here, or this tests nothing");
        Assumptions.assumeTrue(supported);
        assertEquals(0, wrong[1]);
        // Only the line itself may move, by one pixel.
        assertTrue(changes[1] <= WIDTH * (FRAMES - 1) / 4, changes[1] + " pixels changed");
    }

    // ------------------------------------------------------------- reading the depth

    /** Shows positions that were calculated from the depth. */
    private static final class ShowPositions extends RenderTechnique {
        private Material material;

        @Override
        protected void initialize(AssetManager assetManager, com.jme3.renderer.RenderManager renderManager) {
            material = new Material(assetManager, "TestMatDefs/DepthToDistance.j3md");
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            FrameTexture out = builder.createTexture("Positions", TextureDesc.screen(Format.RGBA32F));
            builder.addPass("Positions").write(out).fullscreen(material)
                    .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH));
            builder.publish(FrameKeys.SCENE_COLOR, out);
        }
    }

    private void wall(SimpleApplication app) {
        createGraph(app);
        graph.setTechnique(RenderSlots.EFFECTS, new ShowPositions());
        Geometry wall = unshaded(app.getAssetManager(), new Geometry("Wall", new Quad(1f, 1f)), ColorRGBA.White);
        app.getRootNode().attachChild(wall);
        app.getCamera().lookAtDirection(Vector3f.UNIT_Z.negate(), Vector3f.UNIT_Y);
        app.getCamera().setLocation(Vector3f.ZERO);
    }

    private static void placeWall(SimpleApplication app, float distance, boolean parallel) {
        Camera camera = app.getCamera();
        camera.setParallelProjection(parallel);
        if (parallel) {
            camera.setFrustum(1f, 60000f, -16f, 16f, 9f, -9f);
        } else {
            camera.setFrustumPerspective(45f, (float) WIDTH / HEIGHT, 1f, 60000f);
        }
        Geometry wall = (Geometry) app.getRootNode().getChild("Wall");
        // Covers the right half
        wall.setLocalScale(distance * 2f + 100f);
        wall.setLocalTranslation(0f, -distance - 50f, -distance);
    }

    @Test
    void positionsArePreciseFarAway() throws Exception {
        float[] distances = {2f, 100f, 10000f, 50000f};
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < distances.length * 4; i++) {
            float distance = distances[i % distances.length];
            boolean reversed = i % (2 * distances.length) >= distances.length;
            boolean parallel = i >= 2 * distances.length;
            steps.add(app -> {
                graph.setReversedDepth(reversed);
                placeWall(app, distance, parallel);
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::wall, steps);
        for (int i = 0; i < steps.size(); i++) {
            float distance = distances[i % distances.length];
            boolean reversed = i % (2 * distances.length) >= distances.length;
            boolean parallel = i >= 2 * distances.length;
            Frame frame = frames.get(i);
            int x = WIDTH * 3 / 4;
            int y = HEIGHT / 4;
            double error = Math.abs(frame.get(x, y, 2) + distance);
            String name = (parallel ? "parallel" : "perspective") + (reversed ? ", reversed" : ", ordinary")
                    + " at " + distance;
            System.out.println("Error of the distance, " + name + ": " + error);
            assertEquals(0f, frame.get(WIDTH / 4, y, 2), name + " must see the background");
            double scale = parallel ? 1 : Math.tan(Math.toRadians(22.5)) * distance / 9;
            double expectedX = ((x + 0.5) / WIDTH * 2 - 1) * 16 * scale;
            double expectedY = ((y + 0.5) / HEIGHT * 2 - 1) * 9 * scale;
            // Parallel projection spreads the precision evenly.
            double allowed = reversed && supported && !parallel ? distance * 1e-6 + 1e-6
                    : parallel ? 0.02 : distance * (1e-5 + distance * 2e-7);
            assertEquals(0, error, allowed, name);
            double sideways = Math.max(1e-3, allowed) + distance * 1e-5;
            assertEquals(expectedX, frame.get(x, y, 0), sideways, name);
            assertEquals(expectedY, frame.get(x, y, 1), sideways, name);
            assertEquals(distance, frame.get(x, y, 3), 2 * allowed, name + ", written and read again");
        }
    }

    /** Reflections are drawn with a near plane that lies on the surface that reflects. */
    @Test
    void positionsAreRightBehindATiltedNearPlane() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (boolean reversed : new boolean[]{false, true}) {
            steps.add(app -> {
                graph.setReversedDepth(reversed);
                placeWall(app, 20f, false);
                Vector3f normal = new Vector3f(0.4f, 0.2f, -1f).normalizeLocal();
                Plane plane = new Plane(normal, normal.dot(new Vector3f(0f, 0f, -5f)));
                app.getCamera().setClipPlane(plane, Plane.Side.Positive);
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::wall, steps);
        double scale = Math.tan(Math.toRadians(22.5)) * 20 / 9;
        for (int i = 0; i < 2; i++) {
            for (int x = WIDTH / 2 + 10; x < WIDTH; x += 40) {
                for (int y = 5; y < HEIGHT; y += 40) {
                    String name = (i == 0 ? "ordinary " : "reversed ") + x + ", " + y;
                    assertEquals(((x + 0.5) / WIDTH * 2 - 1) * 16 * scale, frames.get(i).get(x, y, 0), 1e-2, name);
                    assertEquals(((y + 0.5) / HEIGHT * 2 - 1) * 9 * scale, frames.get(i).get(x, y, 1), 1e-2, name);
                    assertEquals(-20, frames.get(i).get(x, y, 2), 1e-2, name);
                }
            }
        }
    }

    // --------------------------------------------------------------------- nearby

    private void scene(SimpleApplication app) {
        createGraph(app);
        AssetManager assets = app.getAssetManager();
        app.getRootNode().addLight(new DirectionalLight(new Vector3f(-1f, -2f, -1f).normalizeLocal(),
                ColorRGBA.White.mult(1.5f)));
        app.getRootNode().addLight(new AmbientLight(ColorRGBA.White.mult(0.4f)));
        app.getRootNode().attachChild(SkyFactory.createSky(assets, "Textures/Sky/Path.hdr",
                SkyFactory.EnvMapType.EquirectMap));
        add(app, pbr(assets, new Geometry("Floor", new Box(8f, 0.1f, 8f)), ColorRGBA.Gray), 0f, -0.1f, 0f);
        for (int i = 0; i < 5; i++) {
            add(app, pbr(assets, new Geometry("Ball", new Sphere(24, 32, 0.7f)),
                    new ColorRGBA(0.2f * i, 0.5f, 1f - 0.2f * i, 1f)), i * 1.1f - 2.2f, 0.5f, i % 2);
        }
        // Lies exactly on the floor, and wins because of its offset.
        Geometry mark = unshaded(assets, new Geometry("Mark", new Quad(5f, 1.5f)), ColorRGBA.Yellow);
        mark.rotate(-FastMath.HALF_PI, 0f, 0f);
        mark.getMaterial().getAdditionalRenderState().setPolyOffset(-2f, -2f);
        add(app, mark, -2.5f, 0f, 4f);
        // The same with an offset to the back, which must stay hidden.
        Geometry hidden = unshaded(assets, new Geometry("Hidden", new Quad(5f, 1f)), ColorRGBA.Magenta);
        hidden.rotate(-FastMath.HALF_PI, 0f, 0f);
        hidden.getMaterial().getAdditionalRenderState().setPolyOffset(2f, 2f);
        add(app, hidden, -2.5f, 0f, 5.2f);
        Geometry glass = unshaded(assets, new Geometry("Glass", new Quad(2f, 2f)), new ColorRGBA(0f, 1f, 1f, 0.4f));
        glass.getMaterial().getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
        glass.setQueueBucket(RenderQueue.Bucket.Transparent);
        add(app, glass, -1f, 0f, 0.5f);
        // Only visible through other objects
        Geometry xRay = unshaded(assets, new Geometry("X-ray", new Sphere(16, 16, 0.3f)), ColorRGBA.Red);
        xRay.getMaterial().getAdditionalRenderState().setDepthFunc(RenderState.TestFunction.Greater);
        xRay.getMaterial().getAdditionalRenderState().setDepthWrite(false);
        xRay.setQueueBucket(RenderQueue.Bucket.Transparent);
        add(app, xRay, 2f, 0.6f, -1.5f);
        Geometry translucent = unshaded(assets, new Geometry("Translucent", new Quad(1f, 1f)),
                new ColorRGBA(1f, 0f, 1f, 0.5f));
        translucent.getMaterial().getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
        translucent.setQueueBucket(RenderQueue.Bucket.Translucent);
        add(app, translucent, 1f, 0.2f, 0.3f);
        app.getCamera().setLocation(new Vector3f(0.5f, 2.5f, 8f));
        app.getCamera().lookAt(new Vector3f(0f, 0.7f, 0f), Vector3f.UNIT_Y);
    }

    private static void add(SimpleApplication app, Geometry geometry, float x, float y, float z) {
        geometry.setLocalTranslation(x, y, z);
        app.getRootNode().attachChild(geometry);
    }

    private static void addFog(SimpleApplication app) {
        FilterPostProcessor fpp = new FilterPostProcessor(app.getAssetManager());
        fpp.addFilter(new FogFilter(ColorRGBA.White, 1.5f, 30f));
        app.getViewPort().addProcessor(fpp);
    }

    @Test
    void looksTheSameNearby() throws Exception {
        List<String> names = List.of("forward", "deferred", "parallel", "fog filter", "low resolution",
                "without shadows", "shadows",
                "sun shadows", "without occlusion", "ambient occlusion",
                "deferred without decals", "deferred decals", "forward without decals", "forward decals",
                "without lamp shadows", "lamp shadows");
        List<Consumer<SimpleApplication>> changes = List.of(
                app -> graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting()),
                app -> graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting()),
                app -> {
                    app.getCamera().setParallelProjection(true);
                    app.getCamera().setFrustum(-20f, 50f, -8f, 8f, 4.5f, -4.5f);
                },
                app -> {
                    app.getCamera().setParallelProjection(false);
                    app.getCamera().setFrustumPerspective(45f, 16f / 9f, 0.1f, 1000f);
                    addFog(app);
                },
                app -> {
                    app.getViewPort().clearProcessors();
                    graph.setRenderScale(0.5f);
                },
                app -> graph.setRenderScale(1f),
                app -> {
                    app.getRootNode().setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
                    DirectionalLightShadowRenderer shadows
                            = new DirectionalLightShadowRenderer(app.getAssetManager(), 512, 3);
                    shadows.setLight((DirectionalLight) app.getRootNode().getLocalLightList().get(0));
                    // So that the scene needs all shadow maps, and fades out behind it
                    shadows.setShadowZExtend(13f);
                    shadows.setShadowZFadeLength(3f);
                    graph.setTechnique(RenderSlots.EFFECTS, new ProcessorTechnique(shadows));
                },
                app -> {
                    graph.setTechnique(RenderSlots.EFFECTS, null);
                    CascadedSunShadows shadows = new CascadedSunShadows(
                            (DirectionalLight) app.getRootNode().getLocalLightList().get(0));
                    graph.setTechnique(RenderSlots.SHADOWS, shadows);
                },
                app -> {
                    // There is no ambient light here, but this darkens the whole image.
                    graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
                },
                app -> {
                    GroundTruthAmbientOcclusion occlusion = new GroundTruthAmbientOcclusion();
                    occlusion.setTemporal(false);
                    graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, occlusion);
                },
                app -> {
                    graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, null);
                    graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
                    addDecals(app);
                },
                app -> graph.setTechnique(RenderSlots.DECALS, new DecalTechnique()),
                app -> {
                    graph.setTechnique(RenderSlots.DECALS, null);
                    graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
                },
                app -> graph.setTechnique(RenderSlots.DECALS, new DecalTechnique()),
                app -> {
                    graph.setTechnique(RenderSlots.DECALS, null);
                    graph.setTechnique(RenderSlots.SHADOWS, null);
                    graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
                    app.getRootNode().addLight(new PointLight(new Vector3f(2.5f, 3f, 3f),
                            ColorRGBA.White.mult(20f), 15f));
                },
                app -> graph.setTechnique(RenderSlots.SHADOWS, new LampShadows()));
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (Consumer<SimpleApplication> change : changes) {
            steps.add(app -> {
                graph.setReversedDepth(false);
                change.accept(app);
            });
            steps.add(app -> graph.setReversedDepth(true));
        }
        List<Frame> frames = HdrRenderer.render(WIDTH * 2, HEIGHT * 2, this::scene, steps);
        for (int i = 0; i < names.size(); i++) {
            compare(names.get(i), frames.get(2 * i), frames.get(2 * i + 1));
        }
        checkVisible(frames, names, "without shadows", "shadows");
        checkVisible(frames, names, "without shadows", "sun shadows");
        checkVisible(frames, names, "without occlusion", "ambient occlusion");
        checkVisible(frames, names, "deferred without decals", "deferred decals");
        checkVisible(frames, names, "forward without decals", "forward decals");
        checkVisible(frames, names, "without lamp shadows", "lamp shadows");
    }

    /**
     * A shadow renderer on the view port draws the objects again after the graph, on the depth
     * that the graph hands over. Rounding must not let parts of them lose. The wall faces the
     * camera exactly, where offsets by the slope have no effect.
     */
    @Test
    void oldShadowsAfterTheGraphHaveNoHoles() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            float distance = 1.5f * (float) Math.pow(1.08, i);
            for (boolean reversed : new boolean[] {false, true}) {
                steps.add(app -> {
                    graph.setReversedDepth(reversed);
                    app.getCamera().setLocation(new Vector3f(0f, 0f, distance));
                });
            }
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            createGraph(app);
            DirectionalLight sun = new DirectionalLight(new Vector3f(-1f, 0f, -0.25f).normalizeLocal());
            app.getRootNode().addLight(sun);
            app.getRootNode().setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
            add(app, pbr(app.getAssetManager(), new Geometry("Wall", new Box(100f, 100f, 0.1f)), ColorRGBA.Gray),
                    0f, 0f, -0.1f);
            // Thin fins with long shadows, which cover more than half of the wall
            for (int i = -30; i <= 30; i++) {
                add(app, pbr(app.getAssetManager(), new Geometry("Fin", new Box(0.01f, 100f, 0.15f)),
                        ColorRGBA.Gray), 2f * i + 0.5f, 0f, 0.15f);
            }
            DirectionalLightShadowRenderer shadows
                    = new DirectionalLightShadowRenderer(app.getAssetManager(), 1024, 3);
            shadows.setLight(sun);
            app.getViewPort().addProcessor(shadows);
            app.getCamera().lookAtDirection(Vector3f.UNIT_Z.negate(), Vector3f.UNIT_Y);
        }, steps);
        int total = 0;
        int worst = 0;
        for (int i = 0; i < frames.size(); i += 2) {
            int different = countDifferent(frames.get(i), frames.get(i + 1));
            total += different;
            if (different > worst || i == 20) {
                frames.get(i).save("old-shadows-ordinary", 1f);
                frames.get(i + 1).save("old-shadows-reversed", 1f);
                worst = Math.max(worst, different);
            }
        }
        System.out.println("Nearby, old shadows: " + total + " values differ in all, at most " + worst + " in a frame");
        assertTrue(worst < frames.get(0).rgba.length / 2000, "holes in shadows: " + worst);
    }

    /** Renders an ordinary view port in the middle of a pass that draws the scene. */
    private static final class ShowOtherView extends RenderTechnique {
        private final ViewPort other;
        private final Texture2D picture;
        private Material copy;

        ShowOtherView(ViewPort other, Texture2D picture) {
            this.other = other;
            this.picture = picture;
        }

        @Override
        protected void initialize(AssetManager assetManager, com.jme3.renderer.RenderManager renderManager) {
            copy = new Material(assetManager, "Common/MatDefs/Blit/Blit.j3md");
            copy.setTexture("Texture", picture);
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            FrameTexture color = builder.get(FrameKeys.SCENE_COLOR);
            builder.addPass("Other view").modify(color).modify(builder.get(FrameKeys.SCENE_DEPTH))
                    .execute(context -> context.getRenderManager().renderViewPort(other, 0f));
            FrameTexture out = builder.createTexture("Other view", TextureDesc.screen(Format.RGBA32F));
            builder.addPass("Show other view").write(out).read(color).execute(context -> context.drawFullscreen(copy));
            builder.publish(FrameKeys.SCENE_COLOR, out);
        }
    }

    @Test
    void otherViewPortInAPassLooksTheSame() throws Exception {
        List<Frame> frames = HdrRenderer.render(WIDTH * 2, HEIGHT * 2, app -> {
            scene(app);
            addFog(app);
            // The fog reads the depth of the inner view port, which is ordinary.
            SceneProcessor fog = app.getViewPort().getProcessors().get(0);
            app.getViewPort().removeProcessor(fog);
            ViewPort other = new ViewPort("Other", app.getCamera().clone());
            other.setClearFlags(true, true, true);
            other.attachScene(app.getRootNode());
            Texture2D picture = new Texture2D(WIDTH * 2, HEIGHT * 2, Format.RGBA32F);
            FrameBuffer target = new FrameBuffer(WIDTH * 2, HEIGHT * 2, 1);
            target.addColorTarget(FrameBuffer.FrameBufferTarget.newTarget(picture));
            target.setDepthTarget(FrameBuffer.FrameBufferTarget.newTarget(Format.Depth));
            other.setOutputFrameBuffer(target);
            other.addProcessor(fog);
            graph.setTechnique(RenderSlots.EFFECTS, new ShowOtherView(other, picture));
        }, List.of(app -> { }, app -> graph.setReversedDepth(true)));
        compare("other view port", frames.get(0), frames.get(1));
        assertTrue(countDifferent(frames.get(0), new Frame(WIDTH * 2, HEIGHT * 2)) > 100000, "nothing visible");
    }

    private static void addDecals(SimpleApplication app) {
        Material material = new Material(app.getAssetManager(), "Common/MatDefs/Decal/Decal.j3md");
        material.setColor("Color", new ColorRGBA(0.9f, 0.1f, 0.1f, 0.8f));
        Decal floor = new Decal("Floor decal", material, 3f, 2f, 1f);
        floor.placeOn(new Vector3f(3f, 0f, 3f), Vector3f.UNIT_Y, 0.3f);
        app.getRootNode().attachChild(floor);
        // Wraps around a ball, and its box reaches behind the camera.
        Decal ball = new Decal("Ball decal", material, 0.8f, 0.8f, 30f);
        ball.placeOn(new Vector3f(-2.2f, 0.5f, 0f), Vector3f.UNIT_Z, 0f);
        app.getRootNode().attachChild(ball);
    }

    private static void checkVisible(List<Frame> frames, List<String> names, String without, String with) {
        int changed = countDifferent(frames.get(2 * names.indexOf(without)), frames.get(2 * names.indexOf(with)));
        assertTrue(changed > 2000, with + " only change " + changed + " values");
    }

    /** Frames that depend on the ones before, with a moving camera and a moving object. */
    @Test
    void temporalAntiAliasingLooksTheSame() throws Exception {
        List<List<Frame>> results = new ArrayList<>();
        for (boolean reversed : new boolean[]{false, true}) {
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                float t = i * 0.05f;
                steps.add(app -> {
                    app.getCamera().setLocation(new Vector3f(0.5f + t, 2.5f, 8f));
                    app.getRootNode().getChild("Ball").setLocalTranslation(-2.2f, 0.5f + t, 0f);
                });
            }
            results.add(HdrRenderer.render(WIDTH * 2, HEIGHT * 2, app -> {
                scene(app);
                graph.setReversedDepth(reversed);
                graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
                graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
            }, steps));
        }
        for (int i = 0; i < results.get(0).size(); i++) {
            compare("anti-aliasing " + i, results.get(0).get(i), results.get(1).get(i));
        }
    }

    /** Effects that average random rays or places over the last frames. */
    enum Averaged {
        RAY_TRACED_REFLECTIONS, SCREEN_SPACE_REFLECTIONS, VOLUMETRIC_LIGHT;

        void addTo(FrameGraph target) {
            if (this == VOLUMETRIC_LIGHT) {
                VolumetricLight fog = new VolumetricLight();
                fog.setDensity(0.05f);
                target.setTechnique(RenderSlots.VOLUMETRICS, fog);
            } else {
                target.setTechnique(RenderSlots.REFLECTIONS, this == RAY_TRACED_REFLECTIONS
                        ? new RayTracedReflections() : new ScreenSpaceReflections());
            }
        }
    }

    /** The random numbers are the same in both pictures. */
    @ParameterizedTest
    @CsvSource({"RAY_TRACED_REFLECTIONS, false", "SCREEN_SPACE_REFLECTIONS, false", "SCREEN_SPACE_REFLECTIONS, true",
        "VOLUMETRIC_LIGHT, false", "VOLUMETRIC_LIGHT, true"})
    void averagedEffectsLookTheSame(Averaged effect, boolean parallel) throws Exception {
        Assumptions.assumeTrue(effect != Averaged.RAY_TRACED_REFLECTIONS
                || AppSettings.LWJGL_VULKAN.equals(System.getProperty("jme.screenshot.renderer")));
        List<Frame> results = new ArrayList<>();
        // The last one is without the effect.
        for (int mode = 0; mode < 3; mode++) {
            boolean reversed = mode == 1;
            boolean hasEffect = mode < 2;
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                float x = 0.5f + 0.05f * i;
                steps.add(app -> app.getCamera().setLocation(new Vector3f(x, 2.5f, 8f)));
            }
            List<Frame> frames = HdrRenderer.render(WIDTH * 2, HEIGHT * 2, app -> {
                scene(app);
                Node probe = (Node) app.getAssetManager().loadModel("Scenes/defaultProbe.j3o");
                app.getRootNode().addLight(probe.getLocalLightList().get(0));
                ((Geometry) app.getRootNode().getChild("Floor")).getMaterial().setFloat("Roughness", 0.1f);
                if (parallel) {
                    // The near plane is behind the location.
                    app.getCamera().setParallelProjection(true);
                    app.getCamera().setFrustum(-20f, 50f, -8f, 8f, 4.5f, -4.5f);
                }
                graph.setReversedDepth(reversed);
                graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
                if (hasEffect) {
                    effect.addTo(graph);
                }
            }, steps);
            results.add(frames.get(frames.size() - 1));
        }
        assertTrue(countDifferent(results.get(0), results.get(2)) > 2000, effect + " is not visible");
        compare(effect + (parallel ? " parallel" : ""), results.get(0), results.get(1));
    }

    /** Flat pictures of trees write their own depth, also into shadow maps. */
    @Test
    void flatTreesLookTheSame() throws Exception {
        List<Consumer<SimpleApplication>> steps = List.of(
                app -> { },
                app -> graph.setReversedDepth(true),
                app -> {
                    graph.setReversedDepth(false);
                    graph.setTechnique(RenderSlots.EFFECTS, null);
                },
                app -> {
                    // Its box reaches through the trees, which do not receive it.
                    Material material = new Material(app.getAssetManager(), "Common/MatDefs/Decal/Decal.j3md");
                    material.setColor("Color", ColorRGBA.Blue);
                    Decal decal = new Decal("Decal", material, 100f, 100f, 20f);
                    decal.placeOn(Vector3f.ZERO, Vector3f.UNIT_Y, 0f);
                    app.getRootNode().attachChild(decal);
                    DecalLayers.receiveNone(app.getRootNode().getChild("Trees"));
                    graph.setTechnique(RenderSlots.DECALS, new DecalTechnique());
                },
                app -> graph.setReversedDepth(true),
                app -> {
                    graph.setReversedDepth(false);
                    graph.setTechnique(RenderSlots.DECALS, null);
                    app.getRootNode().getChild("Trees").removeFromParent();
                });
        List<Frame> frames = HdrRenderer.render(WIDTH * 2, HEIGHT * 2, this::forest, steps);
        frames.get(2).save("near-flat trees-without shadows", 1f);
        compare("flat trees", frames.get(0), frames.get(1));
        compare("flat trees without decals", frames.get(3), frames.get(4));
        assertTrue(countDifferent(frames.get(2), frames.get(3)) > 10000, "no decal");
        assertTrue(countDifferent(frames.get(2), frames.get(5)) > 10000, "no trees");
        assertTrue(countDifferent(frames.get(0), frames.get(2)) > 5000, "no shadows");
    }

    private void forest(SimpleApplication app) {
        createGraph(app);
        AssetManager assets = app.getAssetManager();
        DirectionalLight sun = new DirectionalLight(new Vector3f(-1f, -1.5f, -0.6f).normalizeLocal(),
                ColorRGBA.White.mult(1.5f));
        app.getRootNode().addLight(sun);
        app.getRootNode().addLight(new AmbientLight(ColorRGBA.White.mult(0.4f)));
        Geometry floor = pbr(assets, new Geometry("Floor", new Box(60f, 0.1f, 60f)), ColorRGBA.Gray);
        floor.setLocalTranslation(0f, -0.1f, 0f);
        floor.setShadowMode(RenderQueue.ShadowMode.Receive);
        app.getRootNode().attachChild(floor);
        // Stands in the middle of trees
        Geometry wall = pbr(assets, new Geometry("Wall", new Box(60f, 3f, 0.1f)), ColorRGBA.Orange);
        wall.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
        app.getRootNode().attachChild(wall);

        VegetationType trees = new VegetationType("Trees");
        trees.setImpostor(new ImpostorBaker(assets).bake(app.getRenderManager(),
                assets.loadModel("Models/Tree/Tree.mesh.j3o")), 100f);
        trees.setDensity(0.02f);
        trees.setWindResponse(0f, 0f, 0f);
        trees.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
        Vegetation vegetation = new Vegetation("Trees", assets, new VegetationGround() {
            @Override
            public float getSampleDistance() {
                return 1f;
            }

            @Override
            public Reader createReader() {
                return (x, z) -> 0f;
            }
        });
        vegetation.addType(trees);
        vegetation.setCamera(app.getCamera());
        vegetation.setFadeTime(0f);
        app.getRootNode().attachChild(vegetation);
        app.getCamera().setLocation(new Vector3f(2f, 9f, 32f));
        app.getCamera().lookAt(new Vector3f(0f, 2f, 0f), Vector3f.UNIT_Y);
        vegetation.loadNow();

        DirectionalLightShadowRenderer shadows = new DirectionalLightShadowRenderer(assets, 1024, 3);
        shadows.setLight(sun);
        shadows.setShadowZExtend(60f);
        graph.setTechnique(RenderSlots.EFFECTS, new ProcessorTechnique(shadows));
    }

    private static void compare(String name, Frame ordinary, Frame reversed) throws Exception {
        ordinary.save("near-" + name + "-ordinary", 1f);
        reversed.save("near-" + name + "-reversed", 1f);
        int different = countDifferent(ordinary, reversed);
        System.out.println("Nearby, " + name + ": " + different + " values differ");
        // Single pixels along lines where objects cross can flip.
        assertTrue(different < ordinary.rgba.length / 2000, name + ": " + different);
    }

    private static int countDifferent(Frame a, Frame b) {
        int different = 0;
        for (int i = 0; i < a.rgba.length; i++) {
            if (Math.abs(a.rgba[i] - b.rgba[i]) > 0.01 * (1 + Math.abs(a.rgba[i]))) {
                different++;
            }
        }
        return different;
    }
}
