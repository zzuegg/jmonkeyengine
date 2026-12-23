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
package com.jme3.ui.editor;

import com.jme3.asset.AssetManager;
import com.jme3.asset.MaterialKey;
import com.jme3.asset.ModelKey;
import com.jme3.asset.TextureKey;
import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.bounding.BoundingVolume;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.SceneProcessor;
import com.jme3.profile.AppProfiler;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Quad;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture2D;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ColorSpace;
import com.jme3.ui.Painter;
import com.jme3.util.NativeObject;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Draws small pictures of assets. All of them are in one texture, so that a
 * page full of them is still one draw call. A thread loads the assets, and at
 * most one picture is drawn in each frame.
 */
final class ThumbnailCache {

    private static final Logger LOGGER = Logger.getLogger(ThumbnailCache.class.getName());
    private static final int SIZE = 128;
    private static final int FEW = 16;
    /** Enough for a large screen that is full of the smallest pictures. */
    private static final int MANY = 32;
    private static final float HALF_ANGLE = 15;
    private static final ColorRGBA BACK = new ColorRGBA(0.035f, 0.039f, 0.05f, 1);

    private static final class Entry {
        private final Asset asset;
        /** The place in the texture, or -1. */
        private int slot = -1;
        private int version;
        private long used;
        private boolean failed;
        private boolean loading;

        private Entry(Asset asset) {
            this.asset = asset;
        }
    }

    /**
     * Loads an image that nothing else uses, because the graphics card converts
     * its colors for this. The cache compares the classes of the keys too.
     */
    private static final class OwnTextureKey extends TextureKey {
        OwnTextureKey(String name) {
            super(name, true);
        }
    }

    private static final class Loaded {
        private final Entry entry;
        private final Object content;

        private Loaded(Entry entry, Object content) {
            this.entry = entry;
            this.content = content;
        }
    }

    private final AssetManager assets;
    private final RenderManager renderManager;
    private final Map<Asset, Entry> entries = new HashMap<>();
    /** How many pictures are beside each other in the texture. */
    private int columns = FEW;
    private Entry[] slots = new Entry[FEW * FEW];
    /** All pictures are needed at the moment, so there is no room for others. */
    private boolean full;
    private boolean sent;
    private final ConcurrentLinkedQueue<Loaded> loaded = new ConcurrentLinkedQueue<>();
    private ThreadPoolExecutor loader;
    private ViewPort host;
    private boolean linear;
    private int version;
    private long frame;

    private Texture2D atlas;
    private FrameBuffer atlasBuffer;
    private ViewPort atlasView;
    private Node atlasScene;
    /** Models are drawn larger first, so that their edges are smooth. */
    private Texture2D large;
    private FrameBuffer largeBuffer;
    private ViewPort largeView;

    ThumbnailCache(AssetManager assets, RenderManager renderManager) {
        this.assets = assets;
        this.renderManager = renderManager;
    }

    private static boolean hasPicture(Asset asset) {
        return asset.getKind() == Asset.Kind.IMAGE || asset.getKind() == Asset.Kind.MATERIAL
                || asset.getKind() == Asset.Kind.MODEL;
    }

    int request(Asset asset, boolean linearOutput) {
        if (!hasPicture(asset)) {
            return 0;
        }
        linear = linearOutput;
        Entry entry = entries.computeIfAbsent(asset, Entry::new);
        entry.used = frame;
        if (entry.slot < 0 && !entry.failed && !entry.loading && !full) {
            start();
            entry.loading = true;
            loader.execute(() -> load(entry));
        }
        return entry.version;
    }

    boolean paint(Painter painter, Asset asset, float x, float y, float size, float[] radii) {
        Entry entry = entries.get(asset);
        if (entry == null || entry.slot < 0) {
            return false;
        }
        float edge = 0.5f / (SIZE * columns);
        float u = entry.slot % columns / (float) columns;
        float v = entry.slot / columns / (float) columns;
        float step = 1f / columns;
        painter.image(atlas, x, y, size, size, u + edge, v + step - edge, u + step - edge, v + edge, radii,
                ColorRGBA.White);
        return true;
    }

    /** Draws everything again from the files. */
    void refresh() {
        for (Asset asset : entries.keySet()) {
            String name = asset.getName();
            if (asset.getKind() == Asset.Kind.IMAGE) {
                assets.deleteFromCache(new TextureKey(name, true));
                assets.deleteFromCache(new TextureKey(name, false));
            } else if (asset.getKind() == Asset.Kind.MODEL) {
                assets.deleteFromCache(new ModelKey(name));
            } else if (asset.getKind() == Asset.Kind.MATERIAL) {
                assets.deleteFromCache(new MaterialKey(name));
            }
        }
        clear();
    }

    private void clear() {
        full = false;
        for (Entry entry : entries.values()) {
            // Work that has begun is thrown away, because it can be about an old file.
            entry.failed = true;
        }
        entries.clear();
        Arrays.fill(slots, null);
    }

    void dispose() {
        clear();
        loaded.clear();
        if (host != null) {
            renderManager.removePreView(host);
            host = null;
            loader.shutdownNow();
            loader = null;
        }
        disposeTextures();
    }

    private void disposeTextures() {
        if (atlas != null) {
            atlasBuffer.dispose();
            largeBuffer.dispose();
            atlas.getImage().dispose();
            large.getImage().dispose();
            atlas = null;
            sent = false;
        }
    }

    // --------------------------------------------------------------- loading

    private void start() {
        if (host != null) {
            return;
        }
        // What was asked for last is what the user looks at now.
        loader = new ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, new LinkedBlockingDeque<>() {
            private static final long serialVersionUID = 1;

            @Override
            public boolean offer(Runnable job) {
                return offerFirst(job);
            }
        }, job -> {
            Thread thread = new Thread(job, "asset thumbnails");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        });
        loader.allowCoreThreadTimeOut(true);
        host = renderManager.createPreView("UI thumbnails", new Camera(1, 1));
        host.setClearFlags(false, false, false);
        host.addProcessor(new Host());
    }

    private void load(Entry entry) {
        Object content = null;
        String name = entry.asset.getName();
        try {
            if (entry.asset.getKind() == Asset.Kind.IMAGE) {
                TextureKey key = new OwnTextureKey(name);
                content = assets.loadTexture(key);
                assets.deleteFromCache(key);
            } else if (entry.asset.getKind() == Asset.Kind.MATERIAL) {
                Geometry ball = new Geometry("ball", new Sphere(48, 64, 1));
                ball.rotate(-FastMath.HALF_PI, 0, 0);
                MikktspaceTangentGenerator.generate(ball);
                ball.setMaterial(assets.loadMaterial(name));
                content = ball;
            } else {
                content = assets.loadModel(new ModelKey(name));
            }
        } catch (RuntimeException | LinkageError ex) {
            LOGGER.log(Level.WARNING, "There is no picture of {0}: {1}", new Object[]{name, ex});
        }
        loaded.add(new Loaded(entry, content));
    }

    // --------------------------------------------------------------- drawing

    private Texture2D target(int size) {
        Texture2D texture = new Texture2D(size, size, Format.RGBA8);
        texture.getImage().setColorSpace(linear ? ColorSpace.sRGB : ColorSpace.Linear);
        texture.setMagFilter(Texture.MagFilter.Bilinear);
        texture.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        return texture;
    }

    private FrameBuffer buffer(Texture2D texture, boolean depth) {
        FrameBuffer buffer = new FrameBuffer(texture.getImage().getWidth(), texture.getImage().getHeight(), 1);
        buffer.addColorTarget(FrameBufferTarget.newTarget(texture));
        if (depth) {
            buffer.setDepthTarget(FrameBufferTarget.newTarget(Format.Depth));
        }
        buffer.setSrgb(linear);
        return buffer;
    }

    private void prepare() {
        if (atlas != null) {
            return;
        }
        int size = SIZE * columns;
        atlas = target(size);
        atlasBuffer = buffer(atlas, false);
        atlasView = new ViewPort("UI thumbnail copy", new Camera(size, size));
        atlasView.setClearFlags(false, false, false);
        atlasView.setOutputFrameBuffer(atlasBuffer);
        atlasScene = new Node("thumbnail");
        atlasScene.setQueueBucket(Bucket.Gui);
        atlasScene.setCullHint(CullHint.Never);
        atlasView.attachScene(atlasScene);

        large = target(SIZE * 2);
        largeBuffer = buffer(large, true);
        Camera camera = new Camera(SIZE * 2, SIZE * 2);
        largeView = new ViewPort("UI thumbnail", camera);
        largeView.setClearFlags(true, true, true);
        largeView.setBackgroundColor(BACK);
        largeView.setOutputFrameBuffer(largeBuffer);
    }

    private void draw(Loaded job) {
        prepare();
        Texture picture;
        if (job.content instanceof Texture2D) {
            picture = (Texture) job.content;
        } else if (job.content instanceof Spatial && drawLarge((Spatial) job.content)) {
            picture = large;
        } else {
            job.entry.failed = true;
            return;
        }
        int slot = freeSlot();
        if (slot < 0) {
            return;
        }
        if (slots[slot] != null) {
            slots[slot].slot = -1;
            slots[slot].version = 0;
        }
        slots[slot] = job.entry;
        float w = picture.getImage().getWidth();
        float h = picture.getImage().getHeight();
        float whole = SIZE * columns;
        float fit = whole / Math.max(w, h);
        atlasScene.detachAllChildren();
        atlasScene.attachChild(quad(null, whole, whole));
        atlasScene.attachChild(quad(picture, w * fit, h * fit));
        atlasScene.updateGeometricState();
        float step = 1f / columns;
        float left = slot % columns * step;
        float bottom = slot / columns * step;
        atlasView.getCamera().setViewPort(left, left + step, bottom, bottom + step);
        atlasView.getCamera().update();
        renderManager.renderViewPort(atlasView, 0);
        atlasScene.detachAllChildren();
        if (picture != large) {
            picture.getImage().dispose();
        }
        sent |= atlas.getImage().getId() != NativeObject.INVALID_ID;
        job.entry.slot = slot;
        job.entry.version = ++version;
    }

    private Geometry quad(Texture texture, float width, float height) {
        Geometry quad = new Geometry("quad", new Quad(width, height));
        Material material = new Material(assets, "Common/MatDefs/Gui/Gui.j3md");
        if (texture == null) {
            material.setColor("Color", BACK);
        } else {
            material.setColor("Color", ColorRGBA.White);
            material.setTexture("Texture", texture);
            material.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        }
        material.getAdditionalRenderState().setDepthTest(false);
        material.getAdditionalRenderState().setDepthWrite(false);
        quad.setMaterial(material);
        float whole = SIZE * columns;
        quad.setLocalTranslation((whole - width) / 2, (whole - height) / 2, texture == null ? 0 : 1);
        return quad;
    }

    private boolean drawLarge(Spatial content) {
        // Bones would move the model out of its bound.
        content.depthFirstTraversal(s -> {
            while (s.getNumControls() > 0) {
                s.removeControl(s.getControl(0));
            }
        });
        Node scene = new Node("thumbnail");
        scene.attachChild(content);
        scene.addLight(new DirectionalLight(new Vector3f(-0.4f, -0.8f, -0.6f).normalizeLocal(),
                ColorRGBA.White.mult(1.5f)));
        scene.addLight(new DirectionalLight(new Vector3f(0.8f, 0.1f, -0.3f).normalizeLocal(),
                new ColorRGBA(0.3f, 0.35f, 0.45f, 1)));
        scene.addLight(new AmbientLight(new ColorRGBA(0.25f, 0.27f, 0.3f, 1)));
        scene.updateGeometricState();
        BoundingVolume bound = scene.getWorldBound();
        float radius = bound instanceof BoundingBox ? ((BoundingBox) bound).getExtent(null).length()
                : bound instanceof BoundingSphere ? ((BoundingSphere) bound).getRadius() : 0;
        if (!(radius > 0) || Float.isInfinite(radius)) {
            return false;
        }
        Camera camera = largeView.getCamera();
        Vector3f back = content instanceof Geometry ? new Vector3f(0, 0, 1) : new Vector3f(0.55f, 0.45f, 0.8f);
        camera.setLocation(bound.getCenter().add(back.normalizeLocal()));
        camera.lookAt(bound.getCenter(), Vector3f.UNIT_Y);
        float distance = distance(camera, bound, radius) * 1.06f;
        camera.setFrustumPerspective(2 * HALF_ANGLE, 1, distance * 0.01f, distance + radius * 2);
        camera.setLocation(bound.getCenter().add(back.multLocal(distance)));
        largeView.attachScene(scene);
        try {
            renderManager.renderViewPort(largeView, 0);
        } finally {
            // After an exception, the broken model would still be in there.
            largeView.getQueue().clear();
            largeView.detachScene(scene);
        }
        return true;
    }

    /** Finds how far away the camera has to be so that everything just fits. */
    private static float distance(Camera camera, BoundingVolume bound, float radius) {
        if (!(bound instanceof BoundingBox)) {
            return radius / FastMath.sin(HALF_ANGLE * FastMath.DEG_TO_RAD);
        }
        Vector3f half = ((BoundingBox) bound).getExtent(null);
        float slope = FastMath.tan(HALF_ANGLE * FastMath.DEG_TO_RAD);
        float distance = 0;
        for (int i = 0; i < 8; i++) {
            Vector3f p = new Vector3f((i & 1) == 0 ? half.x : -half.x, (i & 2) == 0 ? half.y : -half.y,
                    (i & 4) == 0 ? half.z : -half.z);
            float aside = Math.max(Math.abs(p.dot(camera.getLeft())), Math.abs(p.dot(camera.getUp())));
            distance = Math.max(distance, aside / slope - p.dot(camera.getDirection()));
        }
        return distance;
    }

    /** Finds the place that was not needed for the longest time, or -1 if all are needed now. */
    private int freeSlot() {
        int best = 0;
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] == null) {
                return i;
            }
            best = slots[i].used < slots[best].used ? i : best;
        }
        return slots[best].used < frame - 2 ? best : -1;
    }

    /** Checks what the graphics card and the user need before the next picture is drawn. */
    private void checkAtlas() {
        if (sent && atlas.getImage().getId() == NativeObject.INVALID_ID) {
            // The graphics context is a new one, for example after changing the resolution.
            clear();
            sent = false;
        }
        full = freeSlot() < 0;
        if (full && columns < MANY) {
            disposeTextures();
            columns = MANY;
            slots = new Entry[MANY * MANY];
            clear();
        }
    }

    private final class Host implements SceneProcessor {
        private boolean initialized;

        @Override
        public void initialize(RenderManager rm, ViewPort vp) {
            initialized = true;
        }

        @Override
        public void reshape(ViewPort vp, int w, int h) {
        }

        @Override
        public boolean isInitialized() {
            return initialized;
        }

        @Override
        public void preFrame(float tpf) {
            frame++;
            checkAtlas();
            Loaded job = loaded.poll();
            while (job != null && entries.get(job.entry.asset) != job.entry) {
                job = loaded.poll();
            }
            if (job == null) {
                return;
            }
            job.entry.loading = false;
            // The user has scrolled on, so it is loaded again when it is needed.
            if (job.entry.used < frame - 2) {
                return;
            }
            try {
                draw(job);
            } catch (RuntimeException ex) {
                job.entry.failed = true;
                LOGGER.log(Level.WARNING, "There is no picture of " + job.entry.asset, ex);
            }
        }

        @Override
        public void postQueue(RenderQueue rq) {
        }

        @Override
        public void postFrame(FrameBuffer out) {
        }

        @Override
        public void cleanup() {
        }

        @Override
        public void setProfiler(AppProfiler profiler) {
        }
    }
}
