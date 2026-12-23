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
package com.jme3.texture;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetRequest;
import com.jme3.effect.ParticleEmitter;
import com.jme3.effect.gpu.GpuParticleEmitter;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.TextureUnitException;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.util.BufferUtils;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Loads the larger mipmap levels of {@link com.jme3.asset.TextureKey#setStreamed(boolean)
 * streamed} textures in the background, when a camera is close enough to see them.
 *
 * <pre>
 * TextureKey key = new TextureKey("Textures/Rock.ktx2");
 * key.setStreamed(true);
 * material.setTexture("BaseColorMap", assetManager.loadTexture(key));
 * stateManager.attach(new TextureStreamer());
 * </pre>
 *
 * <p>The level of detail depends on the distance and size of each geometry, its texture
 * coordinates and the resolution. New levels are sent to the GPU in small portions, and
 * fade in.
 *
 * <p>All levels stay in memory as long as they fit into the memory limit. After that,
 * textures that are no longer visible lose their largest levels first. If the visible
 * textures alone need too much memory, they get less sharp.
 *
 * <p>Use {@link #setLevel(com.jme3.texture.Texture, int)} for textures that are not
 * visible in a scene, such as those of filters, or if a shader needs more detail than the
 * texture coordinates suggest.
 */
public class TextureStreamer extends BaseAppState {

    private static final Logger logger = Logger.getLogger(TextureStreamer.class.getName());

    /** Seconds between two searches for textures in the scenes. */
    private static final float SEARCH_INTERVAL = 0.1f;
    /** How many levels appear each second, if a texture is only a few levels behind. */
    private static final float FADE_SPEED = 4f;
    /** Loads an intermediate level first, if more levels than this are missing. */
    private static final int MAX_LEVEL_STEP = 3;

    /**
     * What is known about one image.
     */
    private static final class Entry {

        private final WeakReference<Image> image;
        /** Any texture that uses the image. */
        private WeakReference<Texture> texture;
        /** The smallest level that can be the first one. */
        private int startLevel;
        /** The level that is needed for the best quality. */
        private int desiredLevel = Integer.MAX_VALUE;
        /** The level that fits into the memory limit. */
        private int targetLevel;
        /** Set by the application, or -1. */
        private int fixedLevel = -1;
        private boolean visible;
        private long lastVisible;

        private AssetRequest<ImageLevels> request;
        private int requestedLevel;
        /** Levels that were loaded, but aren't completely in use yet. */
        private ImageLevels loaded;
        /** Shows whether something else replaced the content of the image. */
        private ArrayList<ByteBuffer> data;
        private boolean failed;

        Entry(Image image) {
            this.image = image.getWeakRef();
        }
    }

    // The references are unique for each image.
    private final Map<WeakReference<Image>, Entry> entries = new HashMap<>();
    private final Map<Mesh, Float> texCoordsPerUnit = new WeakHashMap<>();
    private final List<Entry> sorted = new ArrayList<>();
    private RenderManager renderManager;
    private float timeUntilSearch;
    private long searchCount;
    private long memoryLimit = 512L * 1024L * 1024L;
    private long uploadLimit = 8L * 1024L * 1024L;
    private int maxRequests = 4;

    /**
     * Sets how much memory all streamed textures may use on the GPU. The same amount is
     * used in main memory. The small levels, up to 128 pixels, are always loaded, even if
     * they need more.
     *
     * @param bytes the limit in bytes (&ge;0, default=512 MiB)
     */
    public void setMemoryLimit(long bytes) {
        if (bytes < 0L) {
            throw new IllegalArgumentException("The limit must not be negative");
        }
        memoryLimit = bytes;
    }

    /**
     * Returns how much memory all streamed textures may use on the GPU.
     *
     * @return the limit in bytes
     */
    public long getMemoryLimit() {
        return memoryLimit;
    }

    /**
     * Sets how much data is sent to the GPU in each frame. At least one level is sent, even
     * if it is larger.
     *
     * @param bytes the limit in bytes (&gt;0, default=8 MiB)
     */
    public void setUploadLimit(long bytes) {
        if (bytes < 1L) {
            throw new IllegalArgumentException("The limit must be positive");
        }
        uploadLimit = bytes;
    }

    /**
     * Returns how much data is sent to the GPU in each frame.
     *
     * @return the limit in bytes
     */
    public long getUploadLimit() {
        return uploadLimit;
    }

    /**
     * Chooses the largest mipmap level of a texture, instead of calculating it from the
     * distance to the camera. It is reduced if the memory limit is too low.
     *
     * @param texture the streamed texture (not null). Has no effect on other textures.
     * @param level 0 for the complete texture, 1 for half the size and so on, or -1 to
     * calculate the level again
     */
    public void setLevel(Texture texture, int level) {
        if (level < -1) {
            throw new IllegalArgumentException("Invalid mipmap level: " + level);
        }
        Entry entry = getEntry(texture);
        if (entry != null) {
            entry.fixedLevel = level;
            timeUntilSearch = 0f;
        }
    }

    /**
     * Returns how much memory all streamed textures use on the GPU.
     *
     * @return the size in bytes
     */
    public long getMemoryUsage() {
        long result = 0L;
        for (Entry entry : entries.values()) {
            Image image = entry.image.get();
            if (image != null) {
                result += getSize(image, image.getFirstLevel());
            }
        }
        return result;
    }

    /**
     * Tells whether all textures that were visible recently have the detail they need, as
     * far as the memory limit allows it.
     *
     * @return true if nothing has to be loaded or faded in
     */
    public boolean isFinished() {
        for (Entry entry : entries.values()) {
            Image image = entry.image.get();
            if (image == null || entry.failed) {
                continue;
            }
            if (entry.request != null || entry.loaded != null || image.getMinLod() > image.getFirstLevel()
                    || image.getFirstLevel() > entry.targetLevel) {
                return false;
            }
        }
        return searchCount > 0;
    }

    @Override
    protected void initialize(Application app) {
        renderManager = app.getRenderManager();
    }

    @Override
    protected void cleanup(Application app) {
        for (Entry entry : entries.values()) {
            cancel(entry);
        }
        entries.clear();
        texCoordsPerUnit.clear();
        searchCount = 0L;
        timeUntilSearch = 0f;
    }

    @Override
    protected void onEnable() {
    }

    @Override
    protected void onDisable() {
    }

    @Override
    public void update(float tpf) {
        timeUntilSearch -= tpf;
        fade(tpf);
    }

    @Override
    public void render(RenderManager renderManager) {
        // Comes after the update of the scenes, so the positions are current.
        if (timeUntilSearch <= 0f) {
            timeUntilSearch = SEARCH_INTERVAL;
            search();
            chooseLevels();
            load();
        }
        upload();
    }

    private Entry getEntry(Texture texture) {
        Image image = texture.getImage();
        if (image == null || !image.isStreamed()) {
            return null;
        }
        Entry entry = entries.get(image.<Image>getWeakRef());
        if (entry == null) {
            entry = new Entry(image);
            entries.put(entry.image, entry);
            noticeReload(entry, image);
        }
        if (entry.texture == null || entry.texture.get() == null) {
            entry.texture = new WeakReference<>(texture);
        }
        return entry;
    }

    private void noticeReload(Entry entry, Image image) {
        if (entry.data != image.data) {
            cancel(entry);
            entry.data = image.data;
            entry.failed = false;
            entry.startLevel = ImageLevels.getStartLevel(image.getWidth(), image.getHeight(),
                    image.getMipMapSizes().length);
        }
    }

    /**
     * Finds out which levels the cameras need.
     */
    private void search() {
        searchCount++;
        for (Iterator<Entry> it = entries.values().iterator(); it.hasNext();) {
            Entry entry = it.next();
            Image image = entry.image.get();
            if (image == null || !image.isStreamed()) {
                cancel(entry);
                it.remove();
                continue;
            }
            noticeReload(entry, image);
            entry.visible = false;
            entry.desiredLevel = Integer.MAX_VALUE;
        }
        // They draw reflections and maps into textures, for example.
        for (ViewPort viewPort : renderManager.getPreViews()) {
            search(viewPort);
        }
        for (ViewPort viewPort : renderManager.getMainViews()) {
            search(viewPort);
        }
        for (ViewPort viewPort : renderManager.getPostViews()) {
            search(viewPort);
        }
        for (Entry entry : entries.values()) {
            if (entry.fixedLevel >= 0) {
                entry.desiredLevel = entry.fixedLevel;
                entry.visible = true;
            }
            entry.desiredLevel = Math.min(entry.desiredLevel, entry.startLevel);
            if (entry.visible) {
                entry.lastVisible = searchCount;
            }
        }
    }

    private void search(ViewPort viewPort) {
        if (viewPort.isEnabled()) {
            for (Spatial scene : viewPort.getScenes()) {
                search(scene, viewPort.getCamera());
            }
        }
    }

    private void search(Spatial spatial, Camera camera) {
        if (spatial.getCullHint() == Spatial.CullHint.Always) {
            return;
        }
        if (spatial instanceof Node) {
            List<Spatial> children = ((Node) spatial).getChildren();
            for (int i = 0; i < children.size(); i++) {
                search(children.get(i), camera);
            }
        } else if (spatial instanceof Geometry) {
            Geometry geometry = (Geometry) spatial;
            Material material = geometry.getMaterial();
            if (material == null || geometry.getMesh() == null) {
                return;
            }
            if (geometry instanceof InstancedGeometry && geometry.getParent() instanceof InstancedNode) {
                // The node also has the instances as children, which are more accurate.
                return;
            }
            float pixelsPerUnit = -1f;
            for (MatParam param : material.getParams()) {
                pixelsPerUnit = add(param.getValue(), param.getName(), geometry, camera, pixelsPerUnit);
            }
            for (MatParamOverride override : geometry.getWorldMatParamOverrides()) {
                pixelsPerUnit = add(override.getValue(), override.getName(), geometry, camera, pixelsPerUnit);
            }
        }
    }

    /**
     * Adds a parameter of a material, if it is a streamed texture.
     *
     * @param name the name of the parameter
     * @param pixelsPerUnit from the previous parameter, or -1
     * @return the new value of pixelsPerUnit
     */
    private float add(Object value, String name, Geometry geometry, Camera camera, float pixelsPerUnit) {
        if (!(value instanceof Texture)) {
            return pixelsPerUnit;
        }
        Texture texture = (Texture) value;
        Entry entry = getEntry(texture);
        if (entry == null) {
            return pixelsPerUnit;
        }
        if (pixelsPerUnit < 0f) {
            pixelsPerUnit = TextureDetail.getPixelsPerUnit(geometry, camera);
        }
        int level = 0;
        // Cube maps are not placed with texture coordinates, and particles change their size.
        if (texture.getType() != Texture.Type.CubeMap && !(geometry instanceof ParticleEmitter)
                && !(geometry instanceof GpuParticleEmitter)) {
            Float density = texCoordsPerUnit.get(geometry.getMesh());
            if (density == null) {
                density = TextureDetail.getTexCoordsPerUnit(geometry.getMesh());
                texCoordsPerUnit.put(geometry.getMesh(), density);
            }
            level = TextureDetail.getLevel(texture.getImage(),
                    density * TextureDetail.getScale(geometry.getMaterial(), name), pixelsPerUnit);
        }
        if (isVisible(geometry, camera)) {
            entry.visible = true;
        } else {
            // It may appear soon, for example when the camera turns.
            level++;
        }
        entry.desiredLevel = Math.min(entry.desiredLevel, level);
        return pixelsPerUnit;
    }

    private static boolean isVisible(Geometry geometry, Camera camera) {
        if (geometry.getWorldBound() == null || geometry.getCullHint() == Spatial.CullHint.Never) {
            return true;
        }
        int planeState = camera.getPlaneState();
        camera.setPlaneState(0);
        boolean result = camera.contains(geometry.getWorldBound()) != Camera.FrustumIntersect.Outside;
        camera.setPlaneState(planeState);
        return result;
    }

    /**
     * Reduces the detail until everything fits into the memory limit.
     */
    private void chooseLevels() {
        int reduction = 0;
        long size;
        boolean canReduce;
        do {
            size = 0L;
            canReduce = false;
            for (Entry entry : entries.values()) {
                // Textures outside the screen are the first ones to lose detail.
                int bias = entry.visible ? Math.max(0, reduction - 1) : reduction;
                entry.targetLevel = Math.min(entry.startLevel, entry.desiredLevel + bias);
                canReduce |= entry.targetLevel < entry.startLevel;
                Image image = entry.image.get();
                size += image == null ? 0L : getSize(image, entry.targetLevel);
            }
            reduction++;
        } while (size > memoryLimit && canReduce);
    }

    private void load() {
        long size = 0L;
        int requests = 0;
        sorted.clear();
        for (Entry entry : entries.values()) {
            Image image = entry.image.get();
            if (image == null) {
                continue;
            }
            if (entry.request != null && !entry.visible && image.getFirstLevel() <= entry.targetLevel) {
                cancel(entry);
            }
            int level = image.getFirstLevel();
            if (entry.request != null || entry.loaded != null) {
                level = Math.min(level, entry.requestedLevel);
                requests++;
            }
            size += getSize(image, level);
            sorted.add(entry);
        }
        // Those that matter most come first.
        sorted.sort(Comparator.comparing((Entry entry) -> !entry.visible)
                .thenComparingLong(entry -> -entry.lastVisible)
                .thenComparingInt(entry -> -getMissingLevels(entry)));

        int last = sorted.size() - 1;
        if (size > memoryLimit) {
            size -= release(size - memoryLimit, last);
        }
        for (int i = 0; i < sorted.size() && requests < maxRequests; i++) {
            Entry entry = sorted.get(i);
            Image image = entry.image.get();
            if (image == null || entry.request != null || entry.loaded != null || entry.failed
                    || image.getFirstLevel() <= entry.targetLevel) {
                continue;
            }
            int level = entry.targetLevel;
            if (image.getFirstLevel() - level > MAX_LEVEL_STEP) {
                // Needs little time, and already looks much better.
                level += 2;
            }
            long added = getSize(image, level) - getSize(image, image.getFirstLevel());
            if (size + added > memoryLimit) {
                size -= release(size + added - memoryLimit, last);
                if (size + added > memoryLimit) {
                    continue;
                }
            }
            size += added;
            requests++;
            request(entry, image, level);
        }
        sorted.clear();
    }

    private static int getMissingLevels(Entry entry) {
        Image image = entry.image.get();
        return image == null ? 0 : image.getFirstLevel() - entry.targetLevel;
    }

    /**
     * Removes levels that are not needed, starting with the texture that matters least.
     *
     * @return the number of bytes that were released
     */
    private long release(long bytes, int last) {
        long released = 0L;
        for (int i = last; i >= 0 && released < bytes; i--) {
            Entry entry = sorted.get(i);
            Image image = entry.image.get();
            if (image == null || image.getFirstLevel() >= entry.targetLevel || entry.request != null
                    || entry.loaded != null) {
                continue;
            }
            int level = image.getFirstLevel();
            while (level < entry.targetLevel && released < bytes) {
                released += getSize(image, level) - getSize(image, level + 1);
                level++;
            }
            ArrayList<ByteBuffer> copies = new ArrayList<>();
            for (ByteBuffer rest : ImageLevels.slice(image, level)) {
                ByteBuffer copy = BufferUtils.createByteBuffer(rest.remaining()).order(rest.order());
                copy.put(rest);
                copy.flip();
                copies.add(copy);
            }
            setLevels(entry, image, level, copies);
        }
        return released;
    }

    private void request(Entry entry, Image image, int level) {
        entry.requestedLevel = level;
        // Textures on the screen come first, then those with the least detail.
        float priority = (entry.visible ? 100f : 0f) + image.getFirstLevel() - entry.targetLevel;
        AssetRequest<ImageLevels> request
                = image.getLevelsManager().loadAssetAsync(image.createLevelsKey(level), priority);
        entry.request = request;
        request.onReady(levels -> {
            if (entry.request == request) {
                entry.request = null;
                entry.loaded = levels;
            }
        });
        request.onFailed(error -> {
            if (entry.request == request) {
                entry.request = null;
                entry.failed = true;
                logger.log(Level.WARNING, "The texture stays blurred, because the larger mipmap levels can't be"
                        + " loaded: " + request.getKey(), error);
            }
        });
    }

    private void cancel(Entry entry) {
        if (entry.request != null) {
            AssetRequest<ImageLevels> request = entry.request;
            entry.request = null;
            request.cancel();
        }
        entry.loaded = null;
    }

    /**
     * Sends levels to the GPU, one after another.
     */
    private void upload() {
        long uploaded = 0L;
        for (Entry entry : entries.values()) {
            if (entry.loaded == null) {
                continue;
            }
            Image image = entry.image.get();
            if (image == null || image.data != entry.data) {
                // The image was loaded again. Its levels are requested in the next search.
                entry.loaded = null;
                continue;
            }
            if (!entry.loaded.fits(image)) {
                entry.loaded = null;
                entry.failed = true;
                logger.log(Level.WARNING, "The texture stays blurred, because its file has changed: {0}",
                        entry.texture.get());
                continue;
            }
            int level = image.getFirstLevel();
            int end = entry.loaded.getFirstLevel();
            long size = 0L;
            while (level > end) {
                long next = getSize(image, level - 1) - getSize(image, level);
                if (uploaded > 0L && uploaded + next > uploadLimit) {
                    break;
                }
                uploaded += next;
                size += next;
                level--;
            }
            if (size > 0L) {
                float minLod = Math.max(image.getMinLod(), image.getFirstLevel());
                setLevels(entry, image, level, entry.loaded.slice(level));
                image.setMinLod(minLod);
            }
            if (level <= end) {
                entry.loaded = null;
            }
            if (uploaded >= uploadLimit) {
                return;
            }
        }
    }

    private void setLevels(Entry entry, Image image, int level, ArrayList<ByteBuffer> data) {
        image.setLevels(level, data);
        entry.data = data;
        Texture texture = entry.texture.get();
        if (texture == null || texture.getImage() != image || image.getId() == -1) {
            return; // The GPU gets them when the image is used.
        }
        Renderer renderer = renderManager.getRenderer();
        try {
            renderer.setTexture(0, texture);
        } catch (TextureUnitException ex) {
            // There always is a first texture unit
            throw new IllegalStateException(ex);
        }
    }

    private void fade(float tpf) {
        for (Entry entry : entries.values()) {
            Image image = entry.image.get();
            if (image == null) {
                continue;
            }
            float missing = image.getMinLod() - image.getFirstLevel();
            if (missing > 0f) {
                float step = tpf * Math.max(FADE_SPEED, 2f * missing);
                image.setMinLod(image.getFirstLevel() + Math.max(0f, missing - step));
            }
        }
    }

    /**
     * Returns the size in bytes of a level and all smaller ones.
     */
    private static long getSize(Image image, int firstLevel) {
        long size = 0L;
        int[] sizes = image.getMipMapSizes();
        for (int i = firstLevel; i < sizes.length; i++) {
            size += sizes[i];
        }
        return size * image.getData().size();
    }
}
