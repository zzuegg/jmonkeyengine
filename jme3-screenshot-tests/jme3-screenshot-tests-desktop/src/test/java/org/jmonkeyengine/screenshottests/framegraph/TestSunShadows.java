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
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.material.TechniqueDef;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.SunLightMap;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.shadow.EdgeFilteringMode;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.TextureArray;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import com.jme3.util.TangentBinormalGenerator;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.testframework.ShaderLanguage;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Measures {@link CascadedSunShadows}: where the shadows are, how soft their edges are, and
 * whether they stay calm while the camera or the sun moves.
 */
@Tag("integration")
class TestSunShadows {
    private static final int WIDTH = 640;
    private static final int HEIGHT = 360;
    /** After this many frames all finer parts of the maps are there. */
    private static final int SETTLE = 50;
    private static final String PHONG = "Common/MatDefs/Light/Lighting.j3md";
    private static final String PBR = "Common/MatDefs/Light/PBRLighting.j3md";

    private FrameGraph graph;
    private CascadedSunShadows shadows;
    private DirectionalLight sun;
    private Camera camera;
    private Node root;
    private String matDef = PHONG;

    /** Light that gets through clouds: none on the left, and more to the right. */
    static final class TestClouds extends RenderTechnique {
        private final Vector4f[] data = {new Vector4f(), new Vector4f(), new Vector4f(0f, -1f, 0f, 0f)};
        private Texture2D texture;

        @Override
        protected void initialize(AssetManager assetManager, RenderManager renderManager) {
            ByteBuffer pixels = BufferUtils.createByteBuffer(2);
            pixels.put((byte) 0).put((byte) 255).flip();
            texture = new Texture2D(new Image(Image.Format.Luminance8, 2, 1, pixels, ColorSpace.Linear));
            texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        }

        @Override
        protected void postQueue(ViewPort viewPort) {
            data[0].set(1f / 40f, 0f, 0f, viewPort.getCamera().getLocation().x / 40f + 0.5f);
            data[1].set(0f, 0f, 0f, 0.5f);
        }

        @Override
        protected void build(FrameGraphBuilder builder) {
            builder.publish(FrameKeys.SUN_LIGHT_MAP,
                    new SunLightMap(builder.importTexture("Test clouds", texture), data));
        }

        @Override
        protected void cleanup(RenderManager renderManager) {
        }
    }

    private void turnShadowsOn(boolean clouds) {
        if (clouds) {
            graph.setTechnique(RenderSlots.SHADOWS, new TestClouds());
            graph.addTechnique(RenderSlots.SHADOWS, shadows);
        } else {
            graph.setTechnique(RenderSlots.SHADOWS, shadows);
        }
    }

    private Material createMaterial(SimpleApplication app, ColorRGBA color) {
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
        return material;
    }

    private Geometry add(SimpleApplication app, Mesh mesh, ColorRGBA color, float x, float y, float z) {
        Geometry geometry = new Geometry("object", mesh);
        geometry.setMaterial(createMaterial(app, color));
        geometry.setLocalTranslation(x, y, z);
        root.attachChild(geometry);
        return geometry;
    }

    /** Sets up the shadows and a ground at height 0, without ambient light. */
    private void setUp(SimpleApplication app) {
        root = app.getRootNode();
        camera = app.getCamera();
        sun = new DirectionalLight(new Vector3f(-1f, -1.2f, -0.5f).normalizeLocal(), ColorRGBA.White.mult(2f));
        root.addLight(sun);
        root.setShadowMode(ShadowMode.CastAndReceive);
        camera.setFrustumPerspective(50f, (float) WIDTH / HEIGHT, 0.1f, 500f);
        graph = new FrameGraph(app.getAssetManager());
        shadows = new CascadedSunShadows(sun);
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        app.getViewPort().setPipeline(graph);
    }

    private void addGround(SimpleApplication app) {
        add(app, new Box(300f, 0.1f, 300f), ColorRGBA.White, 0f, -0.1f, 0f);
    }

    private void look(float x, float y, float z, float targetX, float targetY, float targetZ) {
        camera.setLocation(new Vector3f(x, y, z));
        camera.lookAt(new Vector3f(targetX, targetY, targetZ), Vector3f.UNIT_Y);
    }

    /** Different objects above the view, so that only their shadows are visible. */
    private void setUpHighObjects(SimpleApplication app) {
        setUp(app);
        addGround(app);
        for (int i = 0; i < 60; i++) {
            float height = 5f + i % 4;
            Mesh mesh = i % 3 == 0 ? new Sphere(24, 32, 0.5f)
                    : i % 3 == 1 ? new Box(0.15f, 0.15f, 1.5f) : new Box(0.6f, 0.05f, 0.6f);
            Geometry geometry = add(app, mesh, ColorRGBA.White, (i % 6 - 2) * 2f + height * 0.8f, height,
                    6f - i / 6 * 3f);
            geometry.rotate(i, 0.7f * i, 0f);
        }
        look(0f, 3f, 8f, 0f, 0f, 1f);
    }

    /** Replaces the frame graph with the shadows that the engine had before. */
    private void useOldShadows(SimpleApplication app) {
        app.getViewPort().setPipeline(null);
        DirectionalLightShadowRenderer old = new DirectionalLightShadowRenderer(app.getAssetManager(), 2048, 4);
        old.setLight(sun);
        old.setShadowIntensity(1f);
        old.setShadowZExtend(200f);
        old.setEdgeFilteringMode(EdgeFilteringMode.PCFPOISSON);
        app.getViewPort().addProcessor(old);
    }

    /** Draws typical scenes for a visual review. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shadowsLookTheSameInForwardAndDeferredLighting(boolean clouds) throws Exception {
        matDef = PBR;
        List<HdrRenderer.Frame> frames = HdrRenderer.render(960, 540, app -> {
            setUp(app);
            turnShadowsOn(clouds);
            root.addLight(new AmbientLight(ColorRGBA.White.mult(0.3f)));
            add(app, new Box(200f, 0.1f, 200f), ColorRGBA.LightGray, 0f, -0.1f, 0f);
            for (int i = 0; i < 12; i++) {
                add(app, new Box(0.3f, 4f, 0.3f), ColorRGBA.Orange, i % 2 * 6f - 3f, 4f, -i * 8f);
                add(app, new Sphere(32, 32, 0.6f), ColorRGBA.Cyan, i % 2 * 6f - 1f, 0.6f, -i * 8f + 2f);
                add(app, new Box(0.02f, 1f, 0.02f), ColorRGBA.Red, i % 2 * 5f - 2f, 1f, -i * 7f + 3f);
            }
            add(app, new Box(1.5f, 0.05f, 1.5f), ColorRGBA.Green, 2f, 5f, 2f);
            add(app, new Box(1f, 0.2f, 0.3f), ColorRGBA.Brown, 0f, 0.2f, 4f);
            add(app, new Cylinder(8, 32, 0.5f, 2f, true), ColorRGBA.Pink, 2f, 1f, 4f)
                    .rotate(FastMath.HALF_PI, 0f, 0f);
            look(1f, 3f, 10f, 0f, 1f, 0f);
            // Forward lighting has none.
            shadows.setContactShadowLength(0f);
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        }, List.of(app -> { },
                app -> graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting()),
                app -> look(1f, 0.8f, 6f, 0f, 0.2f, 3f),
                app -> {
                    shadows.setContactShadowLength(0.2f);
                    graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
                }));
        String[] names = {"deferred", "forward", "forward-close", "contact-close"};
        for (int i = 0; i < names.length; i++) {
            frames.get(i).save("sun-shadows-" + names[i] + (clouds ? "-clouds" : ""), 0.7f);
        }
        double sum = 0;
        int different = 0;
        float[] a = frames.get(0).rgba;
        float[] b = frames.get(1).rgba;
        for (int i = 1; i < a.length; i += 4) {
            float difference = Math.abs(a[i] - b[i]);
            sum += difference;
            different += difference > 0.05f ? 1 : 0;
        }
        double average = sum / (a.length / 4);
        double part = different / (a.length / 4.0);
        System.out.printf("measure forward and deferred: average difference %.5f, different pixels %.4f%n",
                average, part);
        assertTrue(average < 0.004, "average difference " + average);
        assertTrue(part < 0.004, "different pixels " + part);
    }

    private void setUpSeparateObjects(SimpleApplication app) {
        setUp(app);
        Random random = new Random(3);
        for (int i = 0; i < 60; i++) {
            float z = 6f - i * 1.6f - i * i * 0.02f;
            float width = (10f - z) * 0.45f;
            Mesh mesh = i % 3 == 0 ? new Sphere(24, 32, 0.4f)
                    : i % 3 == 1 ? new Box(0.4f, 0.4f, 0.4f) : new Cylinder(4, 24, 0.3f, 0.8f, true);
            add(app, mesh, ColorRGBA.White, ((i * 7) % 11 - 5) / 5f * width,
                    3f + ((i * 5) % 7 - 3) / 3f * width * 0.5f, z)
                    .rotate(random.nextFloat() * 6f, random.nextFloat() * 6f, random.nextFloat() * 6f);
        }
        look(0f, 3f, 10f, 0f, 3f, 0f);
    }

    /** Returns whether no object of the scene is in the shadow of another one. */
    private boolean areAllInTheSun(Vector3f direction) {
        for (int i = 0; i < root.getQuantity(); i++) {
            for (int j = 0; j < i; j++) {
                Vector3f between = root.getChild(i).getLocalTranslation()
                        .subtract(root.getChild(j).getLocalTranslation());
                if (between.cross(direction).length() < 1.5f) {
                    return false;
                }
            }
        }
        return true;
    }

    @Test
    void surfacesDoNotShadowThemselves() throws Exception {
        measureSelfShadows("", 6, new Vector3f(), false);
    }

    @Test
    void surfacesDoNotShadowThemselvesInFinerParts() throws Exception {
        measureSelfShadows("finer ", 3, new Vector3f(), true);
        measureSelfShadows("finer far ", 2, new Vector3f(20000f, 100f, -15000f), true);
    }

    /** Numbers with 32 bits are only exact to millimeters there. */
    @Test
    void surfacesFarFromTheOriginDoNotShadowThemselves() throws Exception {
        measureSelfShadows("far ", 3, new Vector3f(20000f, 100f, -15000f), false);
    }

    private void measureSelfShadows(String place, int directions, Vector3f origin, boolean tiled) throws Exception {
        matDef = PBR;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        float[] angle = {0f};
        for (int i = 0; i < directions; i++) {
            steps.add(app -> {
                Vector3f direction = new Vector3f();
                do {
                    angle[0] += 0.05f;
                    assertTrue(angle[0] < 100f, "no direction without shadows");
                    direction.set(FastMath.sin(angle[0]), -0.4f - angle[0] % 0.7f, -0.8f * FastMath.cos(angle[0]))
                            .normalizeLocal();
                } while (!areAllInTheSun(direction));
                angle[0] += 0.8f;
                sun.setDirection(direction);
                graph.setTechnique(RenderSlots.SHADOWS, null);
                graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
            });
            for (int k = 0; k < (tiled ? SETTLE : 1); k++) {
                steps.add(app -> turnShadowsOn(false));
            }
            steps.add(app -> {
                assertEquals(tiled, shadows.getTileCount() > 10, "finer parts: " + shadows.getTileCount());
                graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
            });
        }
        List<HdrRenderer.Frame> frames = new ArrayList<>();
        int[] next = {0};
        int perDirection = steps.size() / directions;
        HdrRenderer.render(960, 540, app -> {
            setUpSeparateObjects(app);
            shadows.setTiled(tiled);
            root.setLocalTranslation(origin);
            camera.setLocation(camera.getLocation().add(origin));
        }, steps, frame -> {
            int index = next[0]++ % perDirection;
            if (index == 0 || index >= perDirection - 2) {
                frames.add(frame);
            }
        });
        for (int i = 0; i < frames.size(); i++) {
            HdrRenderer.Frame expected = frames.get(i / 3 * 3);
            HdrRenderer.Frame frame = frames.get(i);
            if (frame == expected) {
                continue;
            }
            HdrRenderer.Frame picture = new HdrRenderer.Frame(frame.width, frame.height);
            double light = 0;
            double missing = 0;
            int dark = 0;
            for (int k = 1; k < frame.rgba.length; k += 4) {
                float difference = expected.rgba[k] - frame.rgba[k];
                light += expected.rgba[k];
                missing += Math.max(difference, 0f);
                dark += difference > 0.05f ? 1 : 0;
                picture.rgba[k - 1] = difference * 4f;
                picture.rgba[k] = frame.rgba[k] * 0.3f;
            }
            String name = place + (i % 3 == 1 ? "deferred" : "forward") + " " + i / 3;
            picture.save("sun-shadows-self-" + name.replace(' ', '-'), 1f);
            System.out.printf("measure self-shadows %s: part of the light %.5f, dark pixels %d%n", name,
                    missing / light, dark);
            assertTrue(missing / light < 0.004, name + " misses light: " + missing / light);
            assertTrue(dark < 150, name + " has dark pixels: " + dark);
        }
    }

    /** Compares all pixels with where the shadow of a long plate must be, in all cascades, also with sharp edges. */
    @Test
    void shadowsAreAtTheRightPlace() throws Exception {
        compareWithPlate(false);
    }

    @Test
    void finerPartsAreAtTheRightPlace() throws Exception {
        compareWithPlate(true);
    }

    private void compareWithPlate(boolean tiled) throws Exception {
        Vector3f direction = new Vector3f(1f, -1.5f, 0.3f).normalizeLocal();
        float height = 3f;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        int repeat = tiled ? SETTLE : 1;
        for (int i = 0; i < 4 * repeat; i++) {
            int view = i / repeat;
            steps.add(app -> {
                shadows.setMaxSoftness(view < 2 ? 1f : 0f);
                if (view % 2 == 0) {
                    look(2f, 2f, 5f, 2f, -4f, -20f);
                } else {
                    look(12f, 2.4f, -30f, 2f, 0f, -50f);
                }
            });
        }
        List<HdrRenderer.Frame> frames = new ArrayList<>();
        int[] next = {0};
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            addGround(app);
            if (tiled) {
                graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
                shadows.setTiled(true);
                // Without finer parts, the edges would be far too soft.
                shadows.setDistance(1000f);
            }
            sun.setDirection(direction);
            // Above the view.
            add(app, new Box(1.5f, 0.001f, 100f), ColorRGBA.White, 0f, height, -100f);
        }, steps, frame -> {
            if (++next[0] % repeat == 0) {
                frames.add(frame);
            }
        });
        Vector3f shift = direction.mult(height / -direction.y);
        Vector3f[][] views = {{new Vector3f(2f, 2f, 5f), new Vector3f(2f, -4f, -20f)},
            {new Vector3f(12f, 2.4f, -30f), new Vector3f(2f, 0f, -50f)}};
        for (int i = 0; i < frames.size(); i++) {
            HdrRenderer.Frame frame = frames.get(i);
            frame.save("sun-shadows-plate-" + (tiled ? "finer-" : "") + i, 1f);
            Vector3f[] view = views[i % 2];
            look(view[0].x, view[0].y, view[0].z, view[1].x, view[1].y, view[1].z);
            camera.update();
            float max = 0f;
            for (int k = 1; k < frame.rgba.length; k += 4) {
                max = Math.max(max, frame.rgba[k]);
            }
            int inShadow = 0;
            int inSun = 0;
            int wrong = 0;
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    Vector3f start = camera.getWorldCoordinates(new Vector2f(x + 0.5f, y + 0.5f), 0f);
                    Vector3f ray = camera.getWorldCoordinates(new Vector2f(x + 0.5f, y + 0.5f), 0.9f)
                            .subtractLocal(start).normalizeLocal();
                    float distance = -start.y / ray.y;
                    if (ray.y >= 0f || distance > 170f) {
                        continue;
                    }
                    Vector3f point = start.add(ray.mult(distance));
                    float toEdge = 1.5f - Math.abs(point.x - shift.x);
                    float toEnd = -Math.abs(point.z - shift.z + 100f) + 100f;
                    float inside = Math.min(toEdge, toEnd);
                    // Around the edge it may be soft, depending on the size of texels and pixels.
                    // Finer parts have texels in steps of two, so their filter can be a bit wider.
                    float edge = 0.04f + distance * (tiled ? 0.015f : 0.014f);
                    float light = frame.get(x, y, 1) / max;
                    if (inside > edge) {
                        inShadow++;
                        wrong += light > 0.01f ? 1 : 0;
                    } else if (inside < -edge) {
                        inSun++;
                        wrong += light < 0.99f ? 1 : 0;
                    }
                }
            }
            System.out.printf("measure place " + (tiled ? "finer " : "") + "%d: shadow %d, sun %d, wrong %d%n", i, inShadow, inSun, wrong);
            assertTrue(inShadow > 5000 && inSun > 50000, "wrong view: " + inShadow + ", " + inSun);
            assertEquals(0, wrong, "wrong pixels in view " + i);
        }
    }

    /** The width of a soft edge follows from the size of the sun and the height of the edge. */
    @Test
    void edgesGetSofterWithDistance() throws Exception {
        float[] heights = {0.5f, 1f, 2f, 4f};
        float tilt = 0.4f;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        Geometry[] plate = new Geometry[1];
        for (float height : heights) {
            steps.add(app -> plate[0].setLocalTranslation(-5f - height * tilt, height + 0.0005f, 0f));
        }
        float viewWidth = 1f;
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            addGround(app);
            sun.setDirection(new Vector3f(tilt, -1f, 0f).normalizeLocal());
            shadows.setSunAngle(3f);
            shadows.setDistance(40f);
            plate[0] = add(app, new Box(5f, 0.0005f, 5f), ColorRGBA.White, 0f, 1f, 0f);
            camera.setLocation(new Vector3f(0f, 0.4f, 0f));
            camera.lookAtDirection(new Vector3f(0f, -1f, 0f), Vector3f.UNIT_Z);
            camera.setParallelProjection(true);
            float half = viewWidth / 2f;
            camera.setFrustum(0f, 30f, -half, half, half * HEIGHT / WIDTH, -half * HEIGHT / WIDTH);
        }, steps);
        for (int i = 0; i < heights.length; i++) {
            HdrRenderer.Frame frame = frames.get(i);
            float left = frame.get(5, HEIGHT / 2, 1);
            float right = frame.get(WIDTH - 5, HEIGHT / 2, 1);
            float lit = Math.max(left, right);
            int soft = 0;
            for (int x = 0; x < WIDTH; x++) {
                float light = frame.get(x, HEIGHT / 2, 1) / lit;
                soft += light > 0.1f && light < 0.9f ? 1 : 0;
            }
            double half = Math.toRadians(1.5);
            double center = Math.atan(tilt);
            double full = heights[i] * (Math.tan(center + half) - Math.tan(center - half));
            // 80% of the light of a round sun comes through this part of the edge.
            double expected = full * 0.687;
            double width = soft * viewWidth / WIDTH;
            System.out.printf("measure softness at height %.1f: %.4f, expected %.4f, ends %.3f %.3f%n",
                    heights[i], width, expected, left, right);
            assertEquals(0f, Math.min(left, right) / lit, 0.01f, "no shadow at height " + heights[i]);
            assertEquals(expected, width, expected * 0.15 + 0.004, "softness at height " + heights[i]);
        }
    }

    /** How much the light at fixed places changed in a sequence of frames. */
    private static final class Calmness {
        double changes;
        double largest;
        int edges;
        final List<float[]> samples = new ArrayList<>();

        void compute() {
            int count = samples.get(0).length;
            for (int i = 0; i < count; i++) {
                float min = Float.MAX_VALUE;
                float max = 0f;
                double sum = 0;
                double jump = 0;
                for (int f = 0; f < samples.size(); f++) {
                    float v = samples.get(f)[i];
                    min = Math.min(min, v);
                    max = Math.max(max, v);
                    if (f > 0) {
                        double change = Math.abs(v - samples.get(f - 1)[i]);
                        sum += change;
                        jump = Math.max(jump, change);
                    }
                }
                // What a steady change from the first to the last frame would be.
                double steady = Math.abs(samples.get(samples.size() - 1)[i] - samples.get(0)[i]);
                if (max > 0.02f && min < 0.98f) {
                    edges++;
                    changes += sum - steady;
                    largest = Math.max(largest, jump);
                }
            }
            changes /= edges;
        }
    }

    /** Averages about two pixels, because pixels move over the places too. */
    private static float[] average(float[] samples, int width) {
        int height = samples.length / width;
        float[] result = new float[(width - 2) * (height - 2)];
        for (int i = 0; i < result.length; i++) {
            int start = i / (width - 2) * width + i % (width - 2);
            float sum = 0f;
            for (int k = 0; k < 9; k++) {
                sum += samples[start + k % 3 + k / 3 * width];
            }
            result[i] = sum / 9f;
        }
        return result;
    }

    private Calmness measureMotion(String name, boolean old, Consumer<Integer> motion) throws Exception {
        return measureMotion(name, old, false, 40, motion);
    }

    private Calmness measureMotion(String name, boolean old, boolean tiled, int frames, Consumer<Integer> motion)
            throws Exception {
        Calmness result = new Calmness();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        // The first frame shows the brightness without shadows.
        steps.add(app -> root.setShadowMode(ShadowMode.Off));
        int settle = tiled ? SETTLE : 0;
        for (int i = -settle; i < frames; i++) {
            int frame = Math.max(i, 0);
            steps.add(app -> {
                root.setShadowMode(ShadowMode.CastAndReceive);
                motion.accept(frame);
            });
        }
        int[] next = {0};
        float[] lit = {0f};
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUpHighObjects(app);
            if (old) {
                useOldShadows(app);
            }
            if (tiled) {
                graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
                shadows.setTiled(true);
                shadows.setDistance(1000f);
            }
        }, steps, frame -> {
            int index = next[0]++;
            if (index == 0) {
                lit[0] = frame.get(WIDTH / 2, HEIGHT / 3, 1);
                return;
            }
            index -= settle;
            if (index < 1) {
                return;
            }
            if (index == 1 || index == frames) {
                frame.saveUnchecked("sun-shadows-" + name + "-" + index, 0.5f);
            }
            float[] samples = new float[160 * 120];
            for (int i = 0; i < samples.length; i++) {
                Vector3f screen = camera.getScreenCoordinates(
                        new Vector3f((i % 160 - 80) * 0.03f + 0.007f, 0f, 4.5f - i / 160 * 0.05f));
                float x = screen.x - 0.5f;
                float y = screen.y - 0.5f;
                int left = (int) x;
                int bottom = (int) y;
                float low = FastMath.interpolateLinear(x - left, frame.get(left, bottom, 1),
                        frame.get(left + 1, bottom, 1));
                float high = FastMath.interpolateLinear(x - left, frame.get(left, bottom + 1, 1),
                        frame.get(left + 1, bottom + 1, 1));
                samples[i] = FastMath.interpolateLinear(y - bottom, low, high) / lit[0];
            }
            result.samples.add(average(samples, 160));
        });
        result.compute();
        System.out.printf("measure %s: %d places at edges, flicker %.4f, largest change %.3f%n", name,
                result.edges, result.changes, result.largest);
        return result;
    }

    private void compareMotion(String name, Consumer<Integer> motion, double maxFlicker, double maxChange,
            double maxOfOld)
            throws Exception {
        Calmness calm = measureMotion(name, false, motion);
        Calmness old = measureMotion("old-" + name, true, motion);
        assertTrue(calm.edges > 1000, "no shadows in the view");
        assertTrue(calm.changes < maxFlicker, "flicker " + calm.changes);
        assertTrue(calm.largest < maxChange, "largest change between frames " + calm.largest);
        assertTrue(calm.changes < old.changes * maxOfOld, "flicker " + calm.changes + ", old shadows " + old.changes);
    }

    @Test
    void edgesDoNotCrawlWhenTheCameraMoves() throws Exception {
        compareMotion("moving-camera", frame -> camera.setLocation(
                new Vector3f(frame * 0.0037f, 3f + frame * 0.0011f, 8f - frame * 0.0053f)), 0.2, 0.07, 0.7);
    }

    @Test
    void edgesDoNotCrawlWhenTheCameraTurns() throws Exception {
        compareMotion("turning-camera", frame -> camera.setRotation(new Quaternion().fromAngles(0.35f,
                FastMath.PI + frame * 0.0007f, 0f)), 0.06, 0.04, 0.5);
    }

    @Test
    void edgesMoveSteadilyWithTheSun() throws Exception {
        compareMotion("moving-sun", frame -> {
            float angle = frame * 0.0002f;
            sun.setDirection(new Vector3f(-1f - angle, -1.2f + angle, -0.5f + angle * 0.3f).normalizeLocal());
        }, 0.025, 0.12, 1.1);
    }

    private void checkFinerMotion(String name, int frames, double maxFlicker, double maxChange,
            Consumer<Integer> motion) throws Exception {
        int[] rendered = {0};
        Calmness calm = measureMotion("finer-" + name, false, true, frames, frame -> {
            rendered[0] += frame > 1 ? shadows.getRenderedTiles() : 0;
            assertTrue(frame < 1 || shadows.getTileCount() > 40, "finer parts: " + shadows.getTileCount());
            motion.accept(frame);
        });
        System.out.printf("measure finer-%s: %d parts rendered%n", name, rendered[0]);
        assertTrue(calm.edges > 1000, "no shadows in the view");
        assertTrue(calm.changes < maxFlicker, "flicker " + calm.changes);
        assertTrue(calm.largest < maxChange, "largest change between frames " + calm.largest);
    }

    @Test
    void finerPartsStayCalmWhenTheCameraMoves() throws Exception {
        checkFinerMotion("moving-camera", 80, 0.4, 0.07, frame -> camera.setLocation(
                new Vector3f(frame * 0.0037f, 3f + frame * 0.0011f, 8f - frame * 0.0053f)));
        checkFinerMotion("turning-camera", 80, 0.25, 0.05, frame -> camera.setRotation(new Quaternion().fromAngles(
                0.35f, FastMath.PI + frame * 0.0007f, 0f)));
    }

    /** A sun that turns only now and then, and an object that moves all the time. */
    @Test
    void finerPartsStayCalmWhenTheSunTurnsInSteps() throws Exception {
        checkFinerMotion("stepping-sun", 80, 0.03, 0.15, frame -> {
            float angle = frame < 10 ? 0f : 0.0002f;
            sun.setDirection(new Vector3f(-1f - angle, -1.2f + angle, -0.5f + angle * 0.3f).normalizeLocal());
        });
        checkFinerMotion("moving-object", 80, 0.03, 0.12, frame -> root.getChild(20).setLocalTranslation(
                4f + frame * 0.001f, 5f, 3.6f));
    }

    /** Parts that are kept must give exactly the same picture as new ones. */
    @Test
    void keptFinerPartsHaveTheSameShadows() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 4 * SETTLE; i++) {
            int frame = i;
            steps.add(app -> {
                if (frame == SETTLE) {
                    root.getChild(20).move(0.5f, 0f, 0f);
                    root.getChild(21).removeFromParent();
                } else if (frame == 2 * SETTLE) {
                    assertEquals(0, shadows.getRenderedTiles(), "still rendering");
                    shadows.refreshStaticObjects();
                } else if (frame > 3 * SETTLE) {
                    sun.setDirection(sun.getDirection().add(1e-4f, 0f, 0f).normalizeLocal());
                }
            });
        }
        steps.add(app -> assertEquals(0, shadows.getTileCount(), "finer parts for a sun that moves"));
        List<HdrRenderer.Frame> frames = new ArrayList<>();
        int[] next = {0};
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUpHighObjects(app);
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
            shadows.setTiled(true);
        }, steps, frame -> {
            int index = next[0]++;
            if (index % SETTLE == SETTLE - 1 || index == 2 * SETTLE - 2) {
                frames.add(frame);
            }
        });
        assertTrue(getDifference(frames.get(0), frames.get(2)) > 0.001, "the change is not visible");
        assertEquals(0.0, getDifference(frames.get(1), frames.get(2)), "a still picture changes");
        assertEquals(0.0, getDifference(frames.get(2), frames.get(3)), "kept parts differ from new ones");
    }

    /** With a low sun, both the objects and the depths differ a lot between the two views. */
    @Test
    void finerPartsStayWhenTheCameraTurnsBack() throws Exception {
        int pause = 20;
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        int[] most = {0};
        for (int i = 0; i < SETTLE + 6 * pause; i++) {
            int turn = Math.max(0, i - SETTLE) / pause;
            boolean known = i > SETTLE + 3 * pause;
            steps.add(app -> {
                camera.setRotation(new Quaternion().fromAngles(0.35f, turn % 2 == 0 ? FastMath.PI : 0f, 0f));
                if (known) {
                    most[0] = Math.max(most[0], shadows.getRenderedTiles());
                }
            });
        }
        List<HdrRenderer.Frame> frames = new ArrayList<>();
        int[] next = {0};
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUpHighObjects(app);
            sun.setDirection(new Vector3f(-0.3f, -0.55f, -0.8f).normalizeLocal());
            for (int i = 0; i < 40; i++) {
                // Around the camera, also where only one of the views has shadows.
                add(app, new Box(1f, 6f, 1f), ColorRGBA.White, FastMath.sin(i) * (20f + i * 4f), 6f,
                        FastMath.cos(i) * (20f + i * 4f));
            }
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
            shadows.setTiled(true);
        }, steps, frame -> {
            int index = next[0]++ - SETTLE - 4 * pause;
            // The first ones after the camera is back, and the last one before it turns away again.
            if (index >= 0 && index < 4 || index == pause - 1) {
                frames.add(frame);
            }
        });
        System.out.printf("measure turning back: at most %d parts rendered%n", most[0]);
        assertTrue(most[0] <= 48, "all parts were rendered again: " + most[0]);
        HdrRenderer.Frame settled = frames.get(frames.size() - 1);
        for (int i = 0; i < frames.size() - 1; i++) {
            double difference = getDifference(frames.get(i), settled);
            System.out.printf("measure turning back: frame %d differs by %.6f%n", i, difference);
            assertTrue(difference < 1e-4, "shadows change after turning back: " + difference);
        }
    }

    /** Static objects from the cache must give exactly the same picture as drawing them. */
    @Test
    void cachedObjectsHaveTheSameShadows() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            int frame = i;
            steps.add(app -> {
                // One object keeps moving.
                root.getChild(7).move(0.02f, 0f, 0f);
                camera.setLocation(new Vector3f(frame * 0.05f, 3f, 8f));
            });
        }
        // The same view without the cache.
        steps.add(app -> shadows.refreshStaticObjects());
        for (int i = 0; i < 30; i++) {
            steps.add(app -> { });
        }
        int detached = steps.size();
        steps.add(app -> {
            for (int i = 0; i < 20; i++) {
                root.detachChildAt(10);
            }
        });
        steps.add(app -> shadows.refreshStaticObjects());
        List<HdrRenderer.Frame> kept = new ArrayList<>();
        int[] next = {0};
        HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUpHighObjects(app);
            shadows.setCachingStaticObjects(true);
        }, steps, frame -> {
            int index = next[0]++;
            if (index == 39 || index == 40 || index >= detached - 1) {
                kept.add(frame);
            }
        });
        assertArrayEquals(kept.get(1).rgba, kept.get(0).rgba, "cached and drawn shadows");
        assertArrayEquals(kept.get(1).rgba, kept.get(2).rgba, "shadows after 30 more frames");
        assertArrayEquals(kept.get(4).rgba, kept.get(3).rgba, "shadows of removed objects");
        assertTrue(getDifference(kept.get(2), kept.get(3)) > 0.005, "removing objects changed nothing");
    }

    /** While the light is off, nobody notices changes of cached objects. */
    @Test
    void cachedObjectsCanChangeWhileTheLightIsOff() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            steps.add(app -> { });
        }
        steps.add(app -> sun.setEnabled(false));
        steps.add(app -> {
            Geometry geometry = (Geometry) root.getChild(7);
            VertexBuffer positions = geometry.getMesh().getBuffer(VertexBuffer.Type.Position);
            FloatBuffer data = (FloatBuffer) positions.getData();
            for (int i = 0; i < data.limit(); i++) {
                data.put(i, data.get(i) * 2f);
            }
            positions.updateData(data);
            // Another view port would upload it now.
            app.getRenderer().updateBufferData(positions);
            positions.clearUpdateNeeded();
        });
        steps.add(app -> sun.setEnabled(true));
        steps.add(app -> shadows.refreshStaticObjects());
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUpHighObjects(app);
            shadows.setCachingStaticObjects(true);
        }, steps);
        assertArrayEquals(frames.get(33).rgba, frames.get(32).rgba, "old shadow of a changed object");
        assertTrue(getDifference(frames.get(29), frames.get(32)) > 0.001, "the change is not visible");
    }

    /** DirectionalLight accepts directions with a length that is not exactly 1. */
    @Test
    void roundedDirectionsHaveShadows() throws Exception {
        Vector3f direction = new Vector3f(-0.577f, -0.577f, -0.577f);
        float[] distance = new float[2];
        List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUpHighObjects(app);
            sun.setDirection(direction);
            Spatial ground = root.getChild(0);
            app.getRenderManager().setRenderFilter(geometry -> {
                if (geometry == ground && ground.queueDistance != Float.NEGATIVE_INFINITY) {
                    distance[1] = ground.queueDistance;
                }
                return true;
            });
        }, List.of(app -> { }, app -> {
            distance[0] = root.getChild(0).getWorldBound().getCenter().subtract(camera.getLocation())
                    .dot(camera.getDirection());
            sun.setDirection(direction.normalize());
        }, app -> graph.setTechnique(RenderSlots.SHADOWS, null)));
        assertTrue(getDifference(frames.get(0), frames.get(2)) > 0.02, "no shadows");
        assertTrue(getDifference(frames.get(0), frames.get(1)) < 0.002, "other shadows");
        // The shadow maps must not decide the order in which the view draws the objects.
        assertEquals(distance[0], distance[1], 0.01f, "distance for sorting");
    }

    private static double getDifference(HdrRenderer.Frame a, HdrRenderer.Frame b) {
        double sum = 0;
        for (int i = 1; i < a.rgba.length; i += 4) {
            sum += Math.abs(a.rgba[i] - b.rgba[i]);
        }
        return sum / (a.rgba.length / 4);
    }

    /** The bones move a model that the camera does not see, but its shadow. */
    @Test
    void modelsOutsideOfTheViewKeepAnimating() throws Exception {
        for (boolean hardware : new boolean[]{false, true}) {
            Joint[] joint = new Joint[1];
            Geometry[] plain = new Geometry[1];
            Node[] model = new Node[1];
            List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app);
                addGround(app);
                look(0f, 3f, 8f, 0f, 0f, 1f);
                plain[0] = add(app, new Box(0.5f, 0.5f, 0.5f), ColorRGBA.White, 5f, 6f, 5f);
                plain[0].removeFromParent();
                Mesh mesh = new Box(0.5f, 0.5f, 0.5f);
                int vertices = mesh.getVertexCount();
                float[] weights = new float[vertices * 4];
                for (int i = 0; i < vertices; i++) {
                    weights[i * 4] = 1f;
                }
                mesh.setBuffer(VertexBuffer.Type.BoneIndex, 4, new byte[vertices * 4]);
                mesh.setBuffer(VertexBuffer.Type.BoneWeight, 4, weights);
                mesh.getBuffer(VertexBuffer.Type.BoneIndex).setUsage(VertexBuffer.Usage.CpuOnly);
                mesh.getBuffer(VertexBuffer.Type.BoneWeight).setUsage(VertexBuffer.Usage.CpuOnly);
                for (VertexBuffer.Type type : new VertexBuffer.Type[]{VertexBuffer.Type.HWBoneIndex,
                    VertexBuffer.Type.HWBoneWeight}) {
                    VertexBuffer buffer = new VertexBuffer(type);
                    buffer.setUsage(VertexBuffer.Usage.CpuOnly);
                    mesh.setBuffer(buffer);
                }
                mesh.setMaxNumWeights(1);
                mesh.generateBindPose();
                model[0] = new Node("model");
                Geometry geometry = add(app, mesh, ColorRGBA.White, 0f, 0f, 0f);
                model[0].attachChild(geometry);
                model[0].setLocalTranslation(5f, 6f, 5f);
                joint[0] = new Joint("joint");
                Armature armature = new Armature(new Joint[]{joint[0]});
                armature.saveBindPose();
                armature.saveInitialPose();
                SkinningControl control = new SkinningControl(armature);
                control.setHardwareSkinningPreferred(hardware);
                model[0].addControl(control);
                root.attachChild(model[0]);
            }, List.of(app -> { },
                    app -> { },
                    app -> joint[0].setLocalTranslation(new Vector3f(-1f, 0f, -1.5f)),
                    app -> {
                        model[0].removeFromParent();
                        root.attachChild(plain[0]);
                        plain[0].setLocalTranslation(4f, 6f, 3.5f);
                    }));
            String name = hardware ? "hardware" : "software";
            frames.get(2).save("sun-shadows-animated-" + name, 0.5f);
            double moved = getDifference(frames.get(1), frames.get(2));
            double wrong = getDifference(frames.get(2), frames.get(3));
            System.out.printf("measure animation %s: moved %.5f, wrong %.6f%n", name, moved, wrong);
            assertTrue(moved > 0.005, name + ": the shadow did not move");
            assertTrue(wrong < 0.0001, name + ": the shadow is not at the new place, " + wrong);
        }
    }

    /** Instances outside of the view are left out there, but still cast shadows. */
    @Test
    void instancesOutsideOfTheViewCastShadows() throws Exception {
        List<HdrRenderer.Frame> frames = new ArrayList<>();
        for (boolean instanced : new boolean[]{true, false}) {
            frames.addAll(HdrRenderer.render(WIDTH, HEIGHT, app -> {
                setUp(app);
                addGround(app);
                look(0f, 3f, 8f, 0f, 0f, 1f);
                InstancedNode instances = new InstancedNode("instances");
                Mesh mesh = new Box(0.3f, 0.3f, 0.3f);
                Material material = createMaterial(app, ColorRGBA.White);
                material.setBoolean("UseInstancing", instanced);
                for (int i = 0; i < 40; i++) {
                    Geometry geometry = new Geometry("instance", mesh);
                    geometry.setMaterial(material);
                    // Every other one is in the view, on the ground.
                    geometry.setLocalTranslation(i % 8 * 1.5f - 4f + i % 2 * 5f, i % 2 * 6f + 0.3f,
                            5f - i / 8 * 1.7f);
                    instances.attachChild(geometry);
                }
                root.attachChild(instances);
                if (instanced) {
                    instances.instance();
                }
            }, List.of(app -> { }, app -> graph.setTechnique(RenderSlots.SHADOWS, null))));
        }
        frames.get(0).save("sun-shadows-instances", 0.5f);
        double shadow = getDifference(frames.get(0), frames.get(1));
        double wrong = getDifference(frames.get(0), frames.get(2));
        System.out.printf("measure instances: shadows %.5f, wrong %.6f%n", shadow, wrong);
        assertTrue(shadow > 0.02, "no shadows");
        assertTrue(wrong < 0.0001, "instances have other shadows than single objects: " + wrong);
    }

    /** All materials with lighting read the same shadow maps. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void allMaterialsReceiveShadows(boolean clouds) throws Exception {
        String terrain = "Common/MatDefs/Terrain/";
        String[] matDefs = {PHONG, PBR, terrain + "TerrainLighting.j3md", terrain + "PBRTerrain.j3md",
            terrain + "AdvancedPBRTerrain.j3md"};
        float[] expected = null;
        for (boolean slang : new boolean[]{false, true}) {
            List<Consumer<SimpleApplication>> steps = new ArrayList<>();
            List<String> names = new ArrayList<>();
            Geometry[] ground = new Geometry[1];
            for (String def : matDefs) {
                for (TechniqueDef.LightMode mode : new TechniqueDef.LightMode[]{TechniqueDef.LightMode.MultiPass,
                    TechniqueDef.LightMode.SinglePass}) {
                    names.add(def.substring(def.lastIndexOf('/') + 1).replace(".j3md", "") + " " + mode
                            + (slang ? " Slang" : " GLSL"));
                    steps.add(app -> {
                        app.getRenderManager().setPreferredLightMode(mode);
                        ground[0].setMaterial(createGroundMaterial(app, def));
                        graph.setTechnique(RenderSlots.SHADOWS, null);
                    });
                    steps.add(app -> turnShadowsOn(clouds));
                }
            }
            List<HdrRenderer.Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
                if (!slang) {
                    ShaderLanguage.useGlsl(app);
                }
                setUpHighObjects(app);
                ground[0] = (Geometry) root.getChild(0);
                // The terrains have no normals from below, and need texture coordinates.
                ground[0].setMesh(new Quad(100f, 100f));
                ground[0].rotate(-FastMath.HALF_PI, 0f, 0f);
                ground[0].setLocalTranslation(-50f, 0f, 50f);
                TangentBinormalGenerator.generate(ground[0].getMesh());
                // Another light, to tell them apart.
                DirectionalLight other = new DirectionalLight(new Vector3f(0.4f, -1f, 0.2f).normalizeLocal(),
                        ColorRGBA.Blue);
                root.addLight(other);
                graph.setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
            }, steps);
            for (int i = 0; i < names.size(); i++) {
                HdrRenderer.Frame without = frames.get(i * 2);
                HdrRenderer.Frame with = frames.get(i * 2 + 1);
                if (!slang && i % 2 == 0) {
                    with.save("sun-shadows-" + (clouds ? "clouds-" : "")
                            + names.get(i).replace(' ', '-'), 1f);
                }
                // The part of the red light that is left, on the ground.
                float[] light = new float[WIDTH * HEIGHT * 2 / 3];
                double blueChange = 0;
                double difference = 0;
                double largest = 0;
                for (int k = 0; k < light.length; k++) {
                    assertTrue(without.rgba[k * 4] > 0.01f, names.get(i) + " is dark");
                    light[k] = with.rgba[k * 4] / without.rgba[k * 4];
                    double blue = without.rgba[k * 4 + 2] - without.rgba[k * 4];
                    blueChange = Math.max(blueChange,
                            Math.abs(blue - with.rgba[k * 4 + 2] + with.rgba[k * 4]) / blue);
                    if (expected != null) {
                        difference += Math.abs(light[k] - expected[k]) / light.length;
                        largest = Math.max(largest, Math.abs(light[k] - expected[k]));
                    }
                }
                if (expected == null) {
                    expected = light;
                    // The nearest row, in front of the objects
                    assertEquals(clouds ? 0.3f : 1f, light[WIDTH / 3], clouds ? 0.2f : 0.01f);
                }
                System.out.printf("measure %s: difference %.6f, largest %.4f, other light %.4f%n",
                        names.get(i), difference, largest, blueChange);
                assertTrue(difference < 0.0005, names.get(i) + " has other shadows: " + difference);
                // Casters that are drawn by other shaders can cover single other texels.
                assertTrue(largest < 0.2, names.get(i) + " has other shadows: " + largest);
                assertTrue(blueChange < 0.01, names.get(i) + " has shadows of the other light");
            }
        }
    }

    private Material createGroundMaterial(SimpleApplication app, String def) {
        String previous = matDef;
        matDef = def;
        try {
            if (!def.contains("Terrain")) {
                return createMaterial(app, ColorRGBA.White);
            }
        } finally {
            matDef = previous;
        }
        Material material = new Material(app.getAssetManager(), def);
        if (def.contains("PBR")) {
            material.setTexture("AlphaMap", createTexture(ColorRGBA.Red));
            material.setFloat("Roughness_0", 1f);
            material.setFloat("Metallic_0", 0f);
        }
        if (def.contains("Advanced")) {
            TextureArray array = new TextureArray(List.of(createTexture(ColorRGBA.White).getImage()));
            material.setTexture("AlbedoTextureArray", array);
            material.setInt("AlbedoMap_0", 0);
            material.setFloat("AlbedoMap_0_scale", 1f);
        } else if (def.contains("PBR")) {
            material.setTexture("AlbedoMap_0", createTexture(ColorRGBA.White));
            material.setFloat("AlbedoMap_0_scale", 1f);
        }
        return material;
    }

    private static Texture createTexture(ColorRGBA color) {
        ByteBuffer data = BufferUtils.createByteBuffer(4 * 4 * 4);
        for (int i = 0; i < 16; i++) {
            data.putInt(color.asIntRGBA());
        }
        data.flip();
        return new Texture2D(new Image(Image.Format.RGBA8, 4, 4, data, ColorSpace.Linear));
    }
}
