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
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.RayTracedShadows;
import com.jme3.renderer.Caps;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.framegraph.technique.ProcessorTechnique;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.renderer.visibility.VisibilityBuffer;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.system.AppSettings;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import org.jmonkeyengine.screenshottests.framegraph.HdrRenderer.Frame;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Checks ray traced shadows by measuring them: where they are, how much noise is left, and
 * whether they follow what moves. Also saves pictures for a visual review.
 */
@Tag("integration")
class TestRayTracedShadows {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;

    private RayTracedShadows shadows;
    private FrameGraph graph;
    private Geometry ball;
    private Spatial model;
    private boolean supported = true;
    /** How the scene is lit, and what fills the G-buffer. */
    enum Lighting {
        FORWARD, DEFERRED, VISIBILITY_BUFFER
    }

    private Lighting lighting = Lighting.FORWARD;

    @BeforeEach
    void requireVulkan() {
        Assumptions.assumeTrue(AppSettings.LWJGL_VULKAN.equals(System.getProperty("jme.screenshot.renderer")));
    }

    private void setUp(SimpleApplication app) {
        app.getCamera().setLocation(new Vector3f(0f, 4f, 10f));
        app.getCamera().lookAt(new Vector3f(0f, 0.8f, 0f), Vector3f.UNIT_Y);
        DirectionalLight sun = new DirectionalLight(new Vector3f(-1f, -1.6f, -0.7f).normalizeLocal(),
                ColorRGBA.White.mult(0.7f));
        app.getRootNode().addLight(sun);
        app.getRootNode().addLight(new AmbientLight(ColorRGBA.White.mult(0.2f)));
        app.getRootNode().setShadowMode(ShadowMode.CastAndReceive);
        add(app, new Box(20f, 0.1f, 20f), ColorRGBA.LightGray).setLocalTranslation(0f, -0.1f, 0f);
        add(app, new Box(0.1f, 2f, 0.1f), ColorRGBA.Orange).setLocalTranslation(3f, 2f, 0f);
        ball = add(app, new Sphere(32, 32, 0.7f), ColorRGBA.Cyan);
        ball.setLocalTranslation(-1.5f, 2f, 1f);

        model = app.getAssetManager().loadModel("Models/Jaime/Jaime.j3o");
        AnimMigrationUtils.migrate(model);
        model.setLocalScale(2f);
        app.getRootNode().attachChild(model);
        model.getControl(SkinningControl.class).setHardwareSkinningPreferred(true);

        supported = app.getRenderer().getCaps().contains(Caps.RayQuery);
        shadows = new RayTracedShadows(sun);
        graph = new FrameGraph(app.getAssetManager());
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        if (lighting != Lighting.FORWARD) {
            graph.setTechnique(RenderSlots.GEOMETRY, lighting == Lighting.DEFERRED
                    ? new GBufferGeometry() : new VisibilityBuffer());
            graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
        }
        app.getViewPort().setPipeline(graph);
    }

    private Material createMaterial(SimpleApplication app, ColorRGBA color) {
        // Only PBR materials go into the G-buffer.
        Material material = new Material(app.getAssetManager(), lighting != Lighting.FORWARD ? "Common/MatDefs/Light/PBRLighting.j3md"
                : "Common/MatDefs/Light/Lighting.j3md");
        if (lighting != Lighting.FORWARD) {
            material.setColor("BaseColor", color);
            material.setFloat("Metallic", 0f);
            material.setFloat("Roughness", 1f);
        } else {
            material.setBoolean("UseMaterialColors", true);
            material.setColor("Diffuse", color);
            material.setColor("Ambient", color);
        }
        return material;
    }

    private Geometry add(SimpleApplication app, Mesh mesh, ColorRGBA color) {
        Geometry geometry = new Geometry("Object", mesh);
        geometry.setMaterial(createMaterial(app, color));
        app.getRootNode().attachChild(geometry);
        return geometry;
    }

    @Test
    void shadowsInMotion() throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 90; i++) {
            int frame = i;
            steps.add(app -> {
                shadows.setSunAngle(3f);
                if (frame == 0) {
                    AnimComposer composer = model.getControl(AnimComposer.class);
                    composer.setCurrentAction(composer.getAnimClipsNames().contains("Wave") ? "Wave"
                            : composer.getAnimClipsNames().iterator().next());
                }
                if (frame >= 30 && frame < 60) {
                    ball.move(0.06f, 0f, 0f);
                } else if (frame >= 60) {
                    app.getCamera().setLocation(new Vector3f((frame - 59) * 0.08f, 4f, 10f));
                    app.getCamera().lookAt(new Vector3f(0f, 0.8f, 0f), Vector3f.UNIT_Y);
                }
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        assertTrue(supported, "The driver can't trace rays");
        for (int i : new int[]{0, 1, 3, 8, 29, 31, 40, 59, 62, 75, 89}) {
            frames.get(i).save("rt-shadows-" + String.format("%02d", i), 1f);
        }
        assertEquals(90, frames.size());
    }

    /**
     * Moves the ball, then the camera, and compares each last moving frame with the same view
     * after it had time to settle.
     */
    @ParameterizedTest
    @EnumSource
    void movingShadowsMatchSettledOnes(Lighting lighting) throws Exception {
        this.lighting = lighting;
        String name = "rt-shadows-" + lighting.name().toLowerCase(Locale.ROOT);
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        Vector3f shadow = new Vector3f();
        for (int i = 0; i < 130; i++) {
            int frame = i;
            steps.add(app -> {
                if (frame == 79) {
                    // The sun shines along (-1, -1.6, -0.7).
                    Vector3f center = ball.getWorldTranslation();
                    app.getCamera().getScreenCoordinates(new Vector3f(center.x - center.y / 1.6f, 0f,
                            center.z - center.y * 0.7f / 1.6f), shadow);
                }
                shadows.setSunAngle(3f);
                model.removeFromParent(); // its animation depends on the time
                if (frame >= 30 && frame < 50) {
                    ball.move(0.06f, 0f, 0f);
                } else if (frame >= 80 && frame < 100) {
                    app.getCamera().setLocation(new Vector3f((frame - 79) * 0.08f, 4f, 10f));
                    app.getCamera().lookAt(new Vector3f(0f, 0.8f, 0f), Vector3f.UNIT_Y);
                }
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, this::setUp, steps);
        assertTrue(supported, "The driver can't trace rays");
        frames.get(49).save(name + "-ball-moving", 1f);
        frames.get(79).save(name + "-ball-settled", 1f);
        frames.get(99).save(name + "-camera-moving", 1f);
        frames.get(129).save(name + "-camera-settled", 1f);
        saveDifference(frames.get(49), frames.get(79), name + "-ball-difference");
        saveDifference(frames.get(99), frames.get(129), name + "-camera-difference");

        assertTrue(get(frames.get(79), shadow) < 0.8f * frames.get(79).get(10, 10, 1), "No shadow: " + name);
        double flicker = 0;
        for (int i = 70; i < 79; i++) {
            flicker = Math.max(flicker, getDifference(frames.get(i), frames.get(i + 1)));
        }
        double ballError = getDifference(frames.get(49), frames.get(79));
        double cameraError = getDifference(frames.get(99), frames.get(129));
        String values = "still " + flicker + ", ball moving " + ballError + ", camera moving " + cameraError;
        assertTrue(flicker < 0.01, "Noise in a still picture: " + values);
        assertTrue(ballError < 0.09, "A moving shadow trails or is blurred: " + values);
        assertTrue(cameraError < 0.07, "Shadows blur while the camera moves: " + values);
    }

    /** A sun, a lamp and a spot light at the same time, with instanced boxes that cast the shadows. */
    @ParameterizedTest
    @EnumSource
    void lampsAndInstances(Lighting lighting) throws Exception {
        this.lighting = lighting;
        // PBR materials get less light with the distance.
        ColorRGBA color = ColorRGBA.White.mult(lighting != Lighting.FORWARD ? 30f : 0.5f);
        PointLight lamp = new PointLight(new Vector3f(-4f, 4f, 0f), color, 30f);
        SpotLight spot = new SpotLight(new Vector3f(4f, 5f, 0f), Vector3f.UNIT_Y.negate(), 30f,
                color, FastMath.PI / 8f, FastMath.PI / 6f);
        Vector3f lampShadow = new Vector3f();
        Vector3f spotShadow = new Vector3f();
        Vector3f unshadowed = new Vector3f();
        Vector3f behindLamp = new Vector3f();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            steps.add(app -> {
                app.getCamera().getScreenCoordinates(new Vector3f(-3f, 0f, 0f), lampShadow);
                app.getCamera().getScreenCoordinates(new Vector3f(-5f, 0f, 0f), unshadowed);
                app.getCamera().getScreenCoordinates(new Vector3f(4f, 0f, 0.6f), spotShadow);
                app.getCamera().getScreenCoordinates(new Vector3f(4f, 0f, -1.4f), behindLamp);
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            app.getRootNode().addLight(lamp);
            app.getRootNode().addLight(spot);
            shadows.setLights(lamp, spot);
            if (lighting != Lighting.FORWARD) {
                // Two techniques share the shadow mask.
                shadows.setLights(lamp);
                graph.addTechnique(RenderSlots.SHADOWS, new RayTracedShadows(spot));
            }
            shadows.setIntensity(1f);
            model.removeFromParent();
            ball.removeFromParent();
            InstancedNode boxes = new InstancedNode("Boxes");
            Mesh mesh = new Box(0.3f, 0.3f, 0.3f);
            Material material = createMaterial(app, ColorRGBA.White);
            material.setBoolean("UseInstancing", true);
            // Halfway between the lights and the places on the floor
            for (Vector3f place : new Vector3f[]{new Vector3f(-3.5f, 2f, 0f), new Vector3f(4f, 2.5f, 0.3f)}) {
                Geometry box = new Geometry("Box", mesh);
                box.setMaterial(material);
                box.setLocalTranslation(place);
                boxes.attachChild(box);
            }
            boxes.instance();
            app.getRootNode().attachChild(boxes);
        }, steps);
        assertTrue(supported, "The driver can't trace rays");
        Frame last = frames.get(frames.size() - 1);
        last.save("rt-shadows-lamps-" + lighting.name().toLowerCase(Locale.ROOT), 1f);
        assertTrue(get(last, lampShadow) < 0.8f * get(last, unshadowed), "No shadow from the lamp");
        assertTrue(get(last, spotShadow) < 0.8f * get(last, behindLamp), "No shadow from the spot light");
    }

    /** The sun shines through a sheet of round leaves, once directly and once as an instance. */
    @ParameterizedTest
    @EnumSource
    void lightPassesThroughHoles(Lighting lighting) throws Exception {
        this.lighting = lighting;
        List<Vector3f> leaves = new ArrayList<>();
        List<Vector3f> gaps = new ArrayList<>();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            int frame = i;
            steps.add(app -> {
                for (float x = -2f; frame == 0 && x < 3f; x += 4f) {
                    leaves.add(findShadow(app, x + 0.25f, 1.5f, 1.25f));
                    gaps.add(findShadow(app, x, 1.5f, 1f));
                }
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            shadows.setIntensity(1f);
            model.removeFromParent();
            ball.removeFromParent();
            Mesh mesh = new Quad(2f, 2f);
            mesh.scaleTextureCoordinates(new Vector2f(4f, 4f));
            Material material = createMaterial(app, ColorRGBA.Green);
            Texture2D texture = new Texture2D(createLeaf());
            texture.setWrap(Texture.WrapMode.Repeat);
            texture.setMinFilter(Texture.MinFilter.Trilinear);
            material.setTexture(lighting == Lighting.FORWARD ? "DiffuseMap" : "BaseColorMap", texture);
            material.setFloat("AlphaDiscardThreshold", 0.5f);
            material.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
            Geometry sheet = new Geometry("Leaves", mesh);
            sheet.setMaterial(material);
            sheet.rotate(-FastMath.HALF_PI, 0f, 0f);
            sheet.setLocalTranslation(-3f, 1.5f, 2f);
            app.getRootNode().attachChild(sheet);

            InstancedNode instances = new InstancedNode("More leaves");
            Geometry instance = sheet.clone(true);
            instance.getMaterial().setBoolean("UseInstancing", true);
            instance.setLocalTranslation(1f, 1.5f, 2f);
            instances.attachChild(instance);
            instances.instance();
            app.getRootNode().attachChild(instances);
        }, steps);
        assertTrue(supported, "The driver can't trace rays");
        Frame last = frames.get(frames.size() - 1);
        last.save("rt-shadows-leaves-" + lighting.name().toLowerCase(Locale.ROOT), 1f);
        float lit = last.get(10, 10, 1);
        for (int i = 0; i < 2; i++) {
            assertTrue(get(last, leaves.get(i)) < 0.6f * lit, "No shadow from the leaves " + i);
            assertTrue(get(last, gaps.get(i)) > 0.9f * lit, "No light between the leaves " + i);
        }
    }

    /** A model with windows is in the transparent bucket, but still has a shadow, unlike pure glass. */
    @Test
    void modelsWithWindowsCastShadows() throws Exception {
        lighting = Lighting.DEFERRED;
        List<Vector3f> places = new ArrayList<>();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            int frame = i;
            steps.add(app -> {
                if (frame == 0) {
                    places.add(findShadow(app, -2f, 1.5f, 1f));
                    places.add(findShadow(app, 2f, 1.5f, 1f));
                }
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            shadows.setIntensity(1f);
            model.removeFromParent();
            ball.removeFromParent();
            for (int i = 0; i < 2; i++) {
                Geometry box = add(app, new Box(0.7f, 0.1f, 0.7f), ColorRGBA.White);
                box.setLocalTranslation(-2f + 4f * i, 1.5f, 1f);
                box.setQueueBucket(Bucket.Transparent);
                Material material = box.getMaterial();
                material.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.PremultAlpha);
                material.setFloat("Transmission", 1f);
                if (i == 0) {
                    material.setTexture("TransmissionMap", new Texture2D(createLeaf()));
                }
            }
        }, steps);
        assertTrue(supported, "The driver can't trace rays");
        Frame last = frames.get(frames.size() - 1);
        last.save("rt-shadows-windows", 1f);
        float lit = last.get(10, 10, 1);
        assertTrue(get(last, places.get(0)) < 0.6f * lit, "No shadow from the model with windows");
        assertTrue(get(last, places.get(1)) > 0.9f * lit, "The glass has a shadow");
    }

    /** Returns where the sun puts the shadow of a point, in pixels. */
    private static Vector3f findShadow(SimpleApplication app, float x, float y, float z) {
        return app.getCamera().getScreenCoordinates(new Vector3f(x - y / 1.6f, 0f, z - y * 0.7f / 1.6f));
    }

    /** A white disk in a transparent square. */
    private static Image createLeaf() {
        int size = 64;
        ByteBuffer data = BufferUtils.createByteBuffer(size * size * 4);
        for (int i = 0; i < size * size; i++) {
            float x = (i % size + 0.5f) / size - 0.5f;
            float y = (i / size + 0.5f) / size - 0.5f;
            boolean solid = x * x + y * y < 0.35f * 0.35f;
            data.put((byte) 255).put((byte) 255).put((byte) 255).put((byte) (solid ? 255 : 0));
        }
        data.flip();
        return new Image(Image.Format.RGBA8, size, size, data, ColorSpace.sRGB);
    }

    private static float get(Frame frame, Vector3f place) {
        return frame.get((int) place.x, (int) place.y, 1);
    }

    /** Without ray tracing, the graph uses the next technique, here shadow maps. */
    @Test
    void shadowMapsReplaceRays() throws Exception {
        Vector3f center = new Vector3f();
        List<Consumer<SimpleApplication>> steps = new ArrayList<>();
        // Where the sun puts the center of the ball
        Vector3f shadow = new Vector3f(-1.5f - 2f / 1.6f, 0f, 1f - 2f * 0.7f / 1.6f);
        for (int i = 0; i < 3; i++) {
            steps.add(app -> {
                app.getRenderer().getCaps().remove(Caps.RayQuery);
                app.getCamera().getScreenCoordinates(shadow, center);
            });
        }
        List<Frame> frames = HdrRenderer.render(WIDTH, HEIGHT, app -> {
            setUp(app);
            DirectionalLightShadowRenderer maps = new DirectionalLightShadowRenderer(app.getAssetManager(), 1024, 3);
            maps.setLight((DirectionalLight) shadows.getLights()[0]);
            graph.setTechnique(RenderSlots.SHADOWS, shadows, new ProcessorTechnique(maps));
        }, steps);
        Frame last = frames.get(2);
        last.save("rt-shadows-fallback", 1f);
        assertTrue(get(last, center) < 0.8f * last.get(10, 10, 1), "No shadow map");
    }

    /** Returns the root mean square difference of the pixels in shadow, relative to the floor in the light. */
    private static double getDifference(Frame a, Frame b) {
        float lit = b.get(10, 10, 1);
        double sum = 0;
        int count = 0;
        for (int y = 0; y < a.height; y++) {
            for (int x = 0; x < a.width; x++) {
                float va = a.get(x, y, 1);
                float vb = b.get(x, y, 1);
                if (isShadow(va / lit) || isShadow(vb / lit)) {
                    sum += (va - vb) * (va - vb);
                    count++;
                }
            }
        }
        return Math.sqrt(sum / Math.max(1, count)) / lit;
    }

    private static boolean isShadow(float value) {
        return value > 0.2f && value < 0.97f;
    }

    private static void saveDifference(Frame a, Frame b, String name) throws Exception {
        Frame result = new Frame(a.width, a.height);
        for (int i = 0; i < result.rgba.length; i++) {
            result.rgba[i] = Math.abs(a.rgba[i] - b.rgba[i]);
        }
        result.save(name, 2f);
    }
}
