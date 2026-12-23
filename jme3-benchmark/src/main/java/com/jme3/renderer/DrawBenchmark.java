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
package com.jme3.renderer;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.shape.Quad;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;

/**
 * Measures the CPU time that the render thread needs to draw many small objects.
 * <p>
 * Time spent on other threads, such as those of a software driver, does not count.
 * Run it with {@code ./gradlew :jme3-benchmark:draw -PdrawArgs="scene renderer"}.
 * The renderer {@code none} measures the engine's own code alone. To leave out the
 * vertex processing that Mesa's software OpenGL does on the render thread, set the
 * environment variable {@code GALLIUM_NOOP=true}.
 */
public final class DrawBenchmark extends SimpleApplication {

    /** What the objects have in common. */
    enum Scene {
        /** One mesh and one unshaded material. */
        same,
        /** 100 meshes and 100 unshaded materials with a texture each. */
        unshaded,
        /** 100 meshes and 100 lit materials with a texture each, and 4 lights. */
        lit,
        /** The same with shadow maps. */
        shadows,
        /** 100 meshes and 100 physically based materials. */
        pbr,
        /** 2000 objects whose mesh is changed in every frame. */
        dynamic
    }

    private static final int VARIANTS = 100;

    private final Scene scene;
    private final int frames;
    private final CountDownLatch finished = new CountDownLatch(1);
    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    private final long[] cpuTimes;
    private final long[] wallTimes;
    private final ByteBuffer pixels = BufferUtils.createByteBuffer(64 * 64 * 4);
    private long allocated;
    private int objects;
    private int frame;
    private float angle;
    private Mesh[] meshes;
    private Throwable failure;

    private DrawBenchmark(Scene scene, int frames) {
        super(new AppState[0]);
        this.scene = scene;
        this.frames = frames;
        this.cpuTimes = new long[frames];
        this.wallTimes = new long[frames];
    }

    /**
     * Runs the benchmark.
     *
     * @param args the names of a scene and of a renderer, and optionally the numbers of measured frames and
     *     of frames before those
     */
    public static void main(String[] args) throws InterruptedException {
        Scene scene = Scene.valueOf(args.length > 0 ? args[0] : "lit");
        String renderer = args.length > 1 ? args[1] : AppSettings.LWJGL_VULKAN;
        DrawBenchmark app = new DrawBenchmark(scene, args.length > 2 ? Integer.parseInt(args[2]) : 300);
        app.frame = args.length > 3 ? -Integer.parseInt(args[3]) : -300;
        AppSettings settings = new AppSettings(true);
        boolean draws = !renderer.equals("none");
        settings.setRenderer(draws ? renderer : "CUSTOMorg.jmonkeyengine.quality.IdleContext");
        settings.setResolution(64, 64);
        settings.setAudioRenderer(null);
        settings.setVSync(false);
        settings.setFrameRate(draws ? -1 : 1_000_000);
        settings.setUseInput(false);
        app.setSettings(settings);
        app.setShowSettings(false);
        app.setPauseOnLostFocus(false);
        app.start(JmeContext.Type.OffscreenSurface, false);
        app.finished.await();
        if (app.failure != null) {
            app.failure.printStackTrace();
            System.exit(1);
        }
        Arrays.sort(app.cpuTimes);
        Arrays.sort(app.wallTimes);
        double median = app.cpuTimes[app.frames / 2] / 1e6;
        System.out.printf(Locale.ROOT, "%-9s %-15s %6d draws  %7.3f ms CPU per frame, %7.3f ms elapsed  %6.3f us CPU per draw"
                + "  %7d bytes garbage per frame,  %.0f ms for the first frame%n", scene, renderer, app.objects, median,
                app.wallTimes[app.frames / 2] / 1e6, median * 1000 / app.objects, app.allocated / app.frames, app.firstFrame / 1e6);
        app.stop(true);
    }

    @Override
    public void handleError(String message, Throwable error) {
        failure = error == null ? new IllegalStateException(message) : error;
        finished.countDown();
    }

    @Override
    public void simpleInitApp() {
        guiViewPort.setEnabled(false);
        if (context.getSettings().getRenderer().startsWith("CUSTOM")) {
            renderer.getCaps().remove(Caps.Slang); // there is no compiler on the class path
        }
        cam.setLocation(new Vector3f(0, 0, 60));
        cam.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);

        int count = scene == Scene.dynamic ? 2000 : 10_000;
        int variants = scene == Scene.same ? 1 : scene == Scene.dynamic ? count : VARIANTS;
        meshes = new Mesh[variants];
        Material[] materials = new Material[Math.min(variants, VARIANTS)];
        for (int i = 0; i < variants; i++) {
            meshes[i] = new Quad(0.3f, 0.3f);
            if (scene == Scene.dynamic) {
                meshes[i].getBuffer(VertexBuffer.Type.Position).setUsage(VertexBuffer.Usage.Stream);
            }
        }
        for (int i = 0; i < materials.length; i++) {
            materials[i] = createMaterial(assetManager, i);
        }
        Node group = null;
        int columns = 100;
        for (int i = 0; i < count; i++) {
            if (i % 100 == 0) {
                group = new Node("Group " + i);
                rootNode.attachChild(group);
            }
            Geometry geometry = new Geometry("Object " + i, meshes[i % variants]);
            geometry.setMaterial(materials[i % materials.length]);
            geometry.setLocalTranslation((i % columns - 50) * 0.4f, (i / columns - 50) * 0.4f, 0);
            geometry.setCullHint(CullHint.Never);
            group.attachChild(geometry);
        }
        rootNode.setQueueBucket(Bucket.Opaque);
        startWall = System.nanoTime();

        if (scene == Scene.lit || scene == Scene.shadows || scene == Scene.pbr) {
            DirectionalLight sun = new DirectionalLight(new Vector3f(-0.3f, -0.4f, -1f).normalizeLocal());
            rootNode.addLight(sun);
            rootNode.addLight(new AmbientLight(ColorRGBA.White.mult(0.2f)));
            for (int i = 0; i < 2; i++) {
                rootNode.addLight(new PointLight(new Vector3f(i * 20 - 10, 0, 10), ColorRGBA.Orange, 100));
            }
            if (scene == Scene.shadows) {
                rootNode.setShadowMode(com.jme3.renderer.queue.RenderQueue.ShadowMode.CastAndReceive);
                DirectionalLightShadowRenderer shadows = new DirectionalLightShadowRenderer(assetManager, 256, 2);
                shadows.setLight(sun);
                viewPort.addProcessor(shadows);
            }
        }
    }

    private Material createMaterial(AssetManager assets, int index) {
        ColorRGBA color = new ColorRGBA(index % 10 / 10f, index / 100f, 0.5f, 1f);
        ByteBuffer pixels = BufferUtils.createByteBuffer(4 * 4 * 4);
        for (int i = 0; i < 64; i++) {
            pixels.put(i, (byte) (i * index));
        }
        Image image = new Image(Image.Format.RGBA8, 4, 4, pixels, ColorSpace.sRGB);
        if (context.getSettings().getRenderer().startsWith("CUSTOM")) {
            image.setId(index + 1); // renderers do this, and objects are sorted by it
        }
        Texture2D texture = new Texture2D(image);
        Material material;
        switch (scene) {
            case lit:
            case shadows:
                material = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
                material.setBoolean("UseMaterialColors", true);
                material.setColor("Diffuse", color);
                material.setColor("Ambient", color);
                material.setTexture("DiffuseMap", texture);
                break;
            case pbr:
                material = new Material(assets, "Common/MatDefs/Light/PBRLighting.j3md");
                material.setColor("BaseColor", color);
                material.setTexture("BaseColorMap", texture);
                material.setFloat("Metallic", 0.1f);
                material.setFloat("Roughness", 0.5f);
                break;
            default:
                material = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
                material.setColor("Color", color);
                if (scene == Scene.unshaded) {
                    material.setTexture("ColorMap", texture);
                }
        }
        return material;
    }

    @Override
    public void simpleUpdate(float tpf) {
        angle += 0.001f;
        cam.setLocation(new Vector3f((float) Math.sin(angle), 0, 60));
        if (scene == Scene.dynamic) {
            for (Mesh mesh : meshes) {
                mesh.getBuffer(VertexBuffer.Type.Position).setUpdateNeeded();
            }
        }
    }

    @Override
    public void update() {
        if (finished.getCount() == 0) {
            return;
        }
        super.update();
    }

    private long firstFrame;
    private long startCpu;
    private long startWall;
    private long startAllocated;

    @Override
    public void simpleRender(RenderManager manager) {
        // The scene was drawn since the last call.
        if (firstFrame == 0) {
            firstFrame = System.nanoTime() - startWall;
        }
        if (frame >= 0 && frame < frames) {
            cpuTimes[frame] = threads.getCurrentThreadCpuTime() - startCpu;
            wallTimes[frame] = System.nanoTime() - startWall;
            allocated += allocatedBytes() - startAllocated;
            objects = Math.max(objects, rootNode.getTriangleCount() / 2);
        }
        frame++;
        if (frame == frames) {
            finished.countDown();
        }
        // Wait for the driver, so that its threads don't compete for the processor.
        renderer.setFrameBuffer(null);
        renderer.readFrameBuffer(null, pixels);
        startAllocated = allocatedBytes();
        startWall = System.nanoTime();
        startCpu = threads.getCurrentThreadCpuTime();
    }

    private long allocatedBytes() {
        return ((com.sun.management.ThreadMXBean) threads).getThreadAllocatedBytes(Thread.currentThread().getId());
    }
}
