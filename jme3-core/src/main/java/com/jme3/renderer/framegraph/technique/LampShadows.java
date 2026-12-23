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
package com.jme3.renderer.framegraph.technique;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.bounding.BoundingVolume;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.light.AreaLight;
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.PixelReader;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.LampShadowMaps;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.OpaqueComparator;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.shader.VarType;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.util.BufferUtils;
import com.jme3.util.SafeArrayList;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Shadows of point, spot and area lights, for
 * {@link com.jme3.renderer.framegraph.RenderSlots#SHADOWS}:
 * <pre>
 * graph.addTechnique(RenderSlots.SHADOWS, new LampShadows());
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
 * rootNode.setShadowMode(ShadowMode.CastAndReceive);
 * </pre>
 * All point and spot lights with a radius get shadows, up to hundreds of them, and all area
 * lights. It works together with {@link CascadedSunShadows}. Objects cast shadows if their
 * shadow mode is Cast or CastAndReceive, and all lit objects receive them.
 * <p>
 * A shadow map is kept until something in it changes, so lamps in a still room cost
 * little. The maps share one texture. Lamps that are large on the screen get more of it. If
 * more has changed than {@link #setFacesPerFrame(int)} allows, less important maps are
 * rendered some frames later.
 * <p>
 * Besides these maps of whole lamps, the parts that the screen shows get finer maps, as fine
 * as its pixels need if there is enough space. So the shadow of a large lamp stays sharp close
 * to the camera. See {@link #setTiled(boolean)}.
 * <p>
 * The shadows of an {@link AreaLight} are as soft as the light is large. They follow its shape,
 * so they are softer along a tube than across it, and get sharp where an object touches the
 * ground. A mesh that shows the light itself has no shadow if it is not larger than the light.
 * <p>
 * Things to know:
 * <ul>
 * <li>Finer parts appear about half a second after a lamp has come into view or has stopped
 * moving. Lamps that move all the time and area lights do not have them.</li>
 * <li>The map of an area light shows what its center sees. Things that only other parts of the
 * light see, for example under a table right below it, can be too bright.</li>
 * <li>For each pixel, an area light takes about five times as long as the shadow of a point
 * light. A few large ones are fine, hundreds are not.</li>
 * <li>It needs {@link DeferredLighting} or {@link ForwardPlusLighting}. Lights that
 * {@link ClusteredLights} passes on as usual have no shadows on objects that are drawn
 * forward. These are lights that belong to only some of the objects, and all lights of
 * materials without clustered lights, such as terrains.</li>
 * <li>Animated and instanced objects count as changed in every frame.</li>
 * <li>Objects that are only moved by their vertex shader are not recognized. Neither are
 * changes of material parameters that decide the shape, such as an alpha map. Call
 * {@link #refresh()} after that.</li>
 * </ul>
 */
public class LampShadows extends RenderTechnique {

    /** Objects are forgotten after this many frames away from all visible lamps. */
    private static final int KEPT_FRAMES = 600;
    /** How much of the texture the visible lamps may take. The rest is for changes. */
    private static final double FILL = 0.7;
    /** The same if there are tiles too. */
    private static final double TILED_FILL = 0.25;
    /** The filter needs some texels between the borders of a face. */
    private static final int SMALLEST_FACE = 32;
    /** The largest faces of lamps with tiles. The tiles are finer. */
    private static final int TILED_FACE = 256;
    /** For how many frames tiles can be missing until the faces grow again. */
    private static final int MISSING_FRAMES = 30;
    /** After that, the faces stay large for this many frames. */
    private static final int SMALL_DELAY = 240;
    /** After how many frames without a change of the light its tiles are rendered. */
    private static final int TILE_DELAY = 5;
    /** The part of the texture for all tiles, if all lamps have them. */
    private static final float TILED_SPACE = 0.65f;
    /** Within how many frames shadows get sharper, before its faces get smaller. */
    private static final int BLEND_FRAMES = 30;
    /** The size of the picture of visible points. Its places change in every frame. */
    private static final int POINT_COLUMNS = 96;
    private static final int POINT_ROWS = 54;
    /** Neighboring points are looked at together. */
    private static final int POINT_BLOCK = 6;
    /** How many points to look up in a frame. With more, only a part of them is used. */
    private static final int MAX_LOOKUPS = 12000;
    private static final int MAX_PARTS = 4;
    /** After how many frames a map looks for more space again. */
    private static final int RETRY_FRAMES = 60;
    /** A map gets smaller when it has less than this part of its resolution to show. */
    private static final float SHRINK = 0.455f;

    /** What is known about the lamps of a view port. */
    private static final class View {
        final Map<Light, LampShadowMap> maps = new IdentityHashMap<>();
        final List<LampShadowMap> visible = new ArrayList<>();
        final Map<Light, float[]> records = new IdentityHashMap<>();
        /** The lights whose shadows look different than in the last frame. */
        final Set<Light> changed = Collections.newSetFromMap(new IdentityHashMap<>());
        final TileAllocator allocator = new TileAllocator();
        final CasterHistory history = new CasterHistory(KEPT_FRAMES);
        /** The states of the objects in this frame. */
        final Map<Geometry, Long> states = new IdentityHashMap<>();
        Texture texture;
        int mapSize;
        long frame;
        /** Lowers all resolutions if the texture is too small. */
        double detail = 1.0;
        /** The number of rows that are rendered. */
        int height = 1;
        int plannedFaces;

        /** Finer parts of the maps where the screen shows something, or null. */
        ShadowTiles tiles;
        final Map<Light, float[]> tileRecords = new IdentityHashMap<>();
        int plannedTiles;
        PixelReader reader;
        /** Where the camera was for each read. */
        final ArrayDeque<Vector3f> readLocations = new ArrayDeque<>();
        /** Of the last frame that this view was drawn in. */
        long call;
        /** How many blocks of points there are for each one that is used, and which ones. */
        int parts = 1;
        int part;
        /** Lowers the resolution of the faces of lamps with tiles. */
        double tiledDetail = 1.0;
    }

    private int mapSize = 4096;
    private int maxFaceSize = 1024;
    private int facesPerFrame = 32;
    private float detail = 1f;
    private float lampRadius = 0.05f;
    private float nearDistance = 0.1f;
    private Predicate<Light> filter;
    private boolean tiled = true;

    private final ByteBuffer points = BufferUtils.createByteBuffer(POINT_COLUMNS * POINT_ROWS * 16);
    // Some visible points next to each other, and their bounds.
    private final Vector3f[] block = new Vector3f[POINT_BLOCK * POINT_BLOCK];
    private final Vector3f blockMin = new Vector3f();
    private final Vector3f blockMax = new Vector3f();
    private int blockCount;
    private final GeometryList tileCasters = new GeometryList(new OpaqueComparator());
    private Material pointMaterial;
    private final Map<ViewPort, View> views = new WeakHashMap<>();
    private final Camera faceCamera = new Camera(1, 1);
    private final BoundingSphere sphere = new BoundingSphere();
    private ShadowCasterRenderer casterRenderer;
    private RenderManager renderManager;
    /** Counts the frames of all views. */
    private long calls;
    /** The views with a reader, also those whose view port is gone. */
    private final List<View> readingViews = new ArrayList<>();
    private int renderedFaces;
    private int renderedTiles;
    private int tileCount;

    // The faces of the light whose casters are searched, as 4 planes through the light for
    // each, with a length of 1 and pointing inwards.
    private final Vector3f[] planes = new Vector3f[LampShadowMap.FACES * 4];
    private final boolean[] usedFaces = new boolean[LampShadowMap.FACES];
    private View view;
    private ViewPort viewPort;
    private LampShadowMap map;
    // The bounds of the object that is being looked at, relative to the light.
    private final Vector3f center = new Vector3f();
    private final Vector3f extent = new Vector3f();
    private float radius;
    private boolean isBox;
    private final Vector3f corner = new Vector3f();

    public LampShadows() {
        for (int i = 0; i < planes.length; i++) {
            planes[i] = new Vector3f();
        }
        for (int i = 0; i < block.length; i++) {
            block[i] = new Vector3f();
        }
    }

    public int getMapSize() {
        return mapSize;
    }

    /**
     * Sets the size of the texture that all lamps share. It has 4 bytes per texel, which is
     * 64 MB for 4096, for each view port.
     * <p>
     * All visible lamps share it, so shadows get blurry if it is too small. 1024 is enough
     * for about a dozen lamps. With a hundred point lights, it leaves hardly any shadows.
     *
     * @param mapSize the width and height, a power of two from 1024 to 16384 (default=4096)
     */
    public void setMapSize(int mapSize) {
        if (mapSize < 1024 || mapSize > 16384 || !FastMath.isPowerOfTwo(mapSize)) {
            throw new IllegalArgumentException("map size must be a power of two from 1024 to 16384: " + mapSize);
        }
        this.mapSize = mapSize;
        invalidate();
    }

    public int getMaxFaceSize() {
        return maxFaceSize;
    }

    /**
     * Sets the highest resolution of the whole maps of a lamp. A point light has 6 faces of
     * this size, a narrow spot light has one. Finer parts can have a higher resolution, see
     * {@link #setTiled(boolean)}.
     *
     * @param maxFaceSize the width and height, a power of two from 128 to 4096 (default=1024)
     */
    public void setMaxFaceSize(int maxFaceSize) {
        if (maxFaceSize < 128 || maxFaceSize > 4096 || !FastMath.isPowerOfTwo(maxFaceSize)) {
            throw new IllegalArgumentException("face size must be a power of two from 128 to 4096: " + maxFaceSize);
        }
        this.maxFaceSize = maxFaceSize;
    }

    public int getFacesPerFrame() {
        return facesPerFrame;
    }

    /**
     * Limits how many faces are rendered again in a frame. With more changes than that, the
     * shadows of less important lamps move at a lower rate. Lamps that come into view for the
     * first time do not wait. Up to 4 finer parts can be rendered for each of these faces.
     * Of the parts in which something changes in every frame, only this many are kept.
     *
     * @param facesPerFrame at least 1 (default=32)
     */
    public void setFacesPerFrame(int facesPerFrame) {
        if (facesPerFrame < 1) {
            throw new IllegalArgumentException("must be at least 1: " + facesPerFrame);
        }
        this.facesPerFrame = facesPerFrame;
    }

    public float getDetail() {
        return detail;
    }

    /**
     * Sets how fine shadows are compared to the pixels of the screen.
     *
     * @param detail greater than 0. At 1, a texel is about as large as a pixel in the middle
     *     of the light. (default=1)
     */
    public void setDetail(float detail) {
        if (!(detail > 0f)) {
            throw new IllegalArgumentException("detail must be greater than 0: " + detail);
        }
        this.detail = detail;
    }

    public float getLampRadius() {
        return lampRadius;
    }

    /**
     * Sets the size of the lamps. The edges of shadows get softer with the distance to the
     * object that casts them, and larger lamps have softer shadows.
     *
     * Shadows of objects that are close to the lamp are sharper than in reality.
     *
     * @param lampRadius the radius in world units, 0 for hard shadows (default=0.05)
     */
    public void setLampRadius(float lampRadius) {
        if (!(lampRadius >= 0f)) {
            throw new IllegalArgumentException("radius must be at least 0: " + lampRadius);
        }
        this.lampRadius = lampRadius;
    }

    public float getNearDistance() {
        return nearDistance;
    }

    /**
     * Sets how close to a lamp objects start to cast shadows. That keeps the glass around a
     * light bulb from hiding all light. It is never more than a tenth of the range of a light.
     *
     * @param nearDistance the distance in world units (greater than 0, default=0.1)
     */
    public void setNearDistance(float nearDistance) {
        if (!(nearDistance > 0f)) {
            throw new IllegalArgumentException("distance must be greater than 0: " + nearDistance);
        }
        this.nearDistance = nearDistance;
    }

    public boolean isTiled() {
        return tiled;
    }

    /**
     * Renders finer maps for the parts that the screen shows. Shadows are much sharper close to
     * the camera then, above all those of large lamps. Lamps that move use only the coarse
     * maps. It needs a renderer with a {@link com.jme3.renderer.PixelReader}, and is ignored
     * otherwise.
     * <p>
     * It takes some more time per pixel. Only lamps whose maps are much too coarse get finer
     * parts, so many small lamps cost nothing extra.
     *
     * @param tiled true for finer parts (default=true)
     */
    public void setTiled(boolean tiled) {
        this.tiled = tiled;
        invalidate();
    }

    /**
     * Returns how many finer parts were drawn, for finding out what costs time.
     *
     * @return the number of parts of 128x128 texels that were rendered in the last frame, for
     *     the view port that was drawn last
     */
    public int getRenderedTiles() {
        return renderedTiles;
    }

    /**
     * Returns how many finer parts are kept.
     *
     * @return the number of parts for the view port that was drawn last
     */
    public int getTileCount() {
        return tileCount;
    }

    public Predicate<Light> getLightFilter() {
        return filter;
    }

    /**
     * Chooses which lights have shadows. The filter is not saved with this technique.
     *
     * @param filter returns true for lights with shadows, or null for all point, spot
     *     and area lights (default=null, alias created)
     */
    public void setLightFilter(Predicate<Light> filter) {
        this.filter = filter;
    }

    /**
     * Returns how much was drawn, for finding out what costs time.
     *
     * @return the number of faces that were rendered in the last frame, for the view port
     *     that was drawn last
     */
    public int getRenderedFaces() {
        return renderedFaces;
    }

    /**
     * Renders all shadows again.
     */
    public void refresh() {
        for (View v : views.values()) {
            v.history.clear();
        }
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return ClusteredLights.isSupported(renderer);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.renderManager = renderManager;
        casterRenderer = new ShadowCasterRenderer(assetManager);
        pointMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/VisiblePoints.j3md");
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        view = views.computeIfAbsent(viewPort, key -> new View());
        this.viewPort = viewPort;
        view.frame++;
        view.call = ++calls;
        if (view.plannedFaces > 0 || view.plannedTiles > 0) {
            // The last pass did not run.
            view.texture = null;
        }
        if (view.mapSize != mapSize || view.texture == null || view.texture.getImage().getId() == -1) {
            // The texture is new, or has lost its contents after a display restart.
            view.mapSize = mapSize;
            view.texture = null;
            view.allocator.clear();
            for (LampShadowMap m : view.maps.values()) {
                m.forget();
            }
        }
        if (view.texture == null) {
            view.tiles = null;
        }
        disposeReaders();
        findLamps();
        updateTiles();
        chooseSizes();
        view.history.beginFrame();
        view.states.clear();
        List<Spatial> scenes = viewPort.getScenes();
        for (LampShadowMap m : view.visible) {
            beginLamp(m);
            for (int i = 0; i < scenes.size(); i++) {
                collect(scenes.get(i));
            }
        }
        map = null;
        view.history.endFrame();
        plan();
        planTiles();
        view.states.clear();
        renderedFaces = view.plannedFaces;
        renderedTiles = view.plannedTiles;
        tileCount = view.tiles == null ? 0 : view.tiles.getPlaced().size();
        view.records.clear();
        for (LampShadowMap m : view.visible) {
            if (m.isAllocated()) {
                m.updateRecord(mapSize, lampRadius);
                view.records.put(m.light, m.record);
            }
        }
        updateTileRecords();
        view = null;
        this.viewPort = null;
    }

    /** Finds the lights that reach something in the view. */
    private void findLamps() {
        view.visible.clear();
        Camera camera = viewPort.getCamera();
        int planeState = camera.getPlaneState();
        List<Spatial> scenes = viewPort.getScenes();
        for (int i = 0; i < scenes.size(); i++) {
            findLamps(scenes.get(i), camera);
        }
        camera.setPlaneState(planeState);
        // Lights that are gone.
        view.maps.values().removeIf(m -> {
            if (view.frame - m.visibleFrame < KEPT_FRAMES) {
                return false;
            }
            release(m);
            return true;
        });
        view.visible.sort(Comparator.comparingDouble(m -> -m.importance));
    }

    private void findLamps(Spatial spatial, Camera camera) {
        if (spatial.getCullHint() == Spatial.CullHint.Always) {
            return;
        }
        LightList lights = spatial.getLocalLightList();
        for (int i = 0; i < lights.size(); i++) {
            Light light = lights.get(i);
            if (light.isEnabled() && (light instanceof PointLight || light instanceof SpotLight
                    || light instanceof AreaLight)
                    && (filter == null || filter.test(light))) {
                addLamp(light, camera);
            }
        }
        if (spatial instanceof Node) {
            for (Spatial child : ((SafeArrayList<Spatial>) ((Node) spatial).getChildren()).getArray()) {
                findLamps(child, camera);
            }
        }
    }

    private void addLamp(Light light, Camera camera) {
        LampShadowMap m = view.maps.get(light);
        if (m != null && m.visibleFrame == view.frame) {
            return;
        }
        float range;
        if (light instanceof AreaLight) {
            AreaLight area = (AreaLight) light;
            range = area.getRange();
            sphere.setCenter(area.getPosition());
        } else {
            range = light instanceof PointLight ? ((PointLight) light).getRadius()
                    : ((SpotLight) light).getSpotRange();
            if (!(range > 0f) || range > 1e6f) {
                return;
            }
            sphere.setCenter(light instanceof PointLight ? ((PointLight) light).getPosition()
                    : ((SpotLight) light).getPosition());
        }
        if (range > 0f) {
            sphere.setRadius(range);
            camera.setPlaneState(0);
            if (camera.contains(sphere) == Camera.FrustumIntersect.Outside) {
                return;
            }
        }
        if (m == null) {
            m = new LampShadowMap(light);
            view.maps.put(light, m);
        }
        m.visibleFrame = view.frame;
        m.placement.set(light, nearDistance);
        range = m.placement.reach;
        // The size of a pixel, where the light is.
        float pixel = (camera.getFrustumTop() - camera.getFrustumBottom()) / view.height;
        if (!camera.isParallelProjection()) {
            pixel *= Math.max(camera.getLocation().distance(sphere.getCenter()), range * 0.25f)
                    / camera.getFrustumNear();
        }
        m.importance = range / pixel;
        // At half of the range, the side of a face is as long as the range.
        m.wantedSize = m.importance * m.placement.getTangent() * detail;
        view.visible.add(m);
    }

    /** Lowers the resolutions until all maps fit into the texture. */
    private void chooseSizes() {
        boolean first = view.texture == null || view.frame == 1;
        view.detail = approach(view.detail, findDetail(false), first);
        boolean anyTiled = view.visible.stream().anyMatch(this::isTiled);
        view.tiledDetail = anyTiled ? approach(view.tiledDetail, findDetail(true), first) : view.detail;
        for (LampShadowMap m : view.visible) {
            m.wholeTexels = getWantedSize(m, view.detail, false);
            m.wantedSize = isTiled(m) ? getWantedSize(m, Math.min(view.detail, view.tiledDetail), true) : m.wholeTexels;
        }
    }

    /** Changes the resolution slowly, so that nobody sees it. */
    private static double approach(double detail, double wanted, boolean first) {
        if (first) {
            return wanted;
        }
        return wanted < detail ? Math.max(wanted, detail * 0.97) : Math.min(wanted, detail * 1.02);
    }

    /**
     * Finds the highest resolution that fits.
     *
     * @param tiles true for the faces of lamps with tiles, false for whole maps of all lamps
     */
    private double findDetail(boolean tiles) {
        double available = (double) mapSize * mapSize * (tiles ? TILED_FILL : FILL);
        double wanted = 1.0;
        while (getArea(wanted, tiles) > available && wanted > 0.01) {
            wanted *= 0.85;
        }
        return wanted;
    }

    private float getWantedSize(LampShadowMap m, double scale, boolean tiles) {
        int smallest = mapSize / TileAllocator.UNITS * 2;
        int largest = Math.min(tiles ? Math.min(maxFaceSize, TILED_FACE) : maxFaceSize, mapSize / 4);
        return FastMath.clamp((float) (m.wantedSize * scale), smallest * 0.25f, LampShadowMap.getInnerSize(largest));
    }

    private double getArea(double scale, boolean tiles) {
        double area = 0.0;
        for (LampShadowMap m : view.visible) {
            if (tiles && !isTiled(m)) {
                continue;
            }
            double size = getFaceSize(getLevel(getWantedSize(m, scale, tiles)));
            area += size * size * (m.placement.isCone() ? 1 : LampShadowMap.FACES);
        }
        return area;
    }

    private int getFaceSize(int level) {
        return mapSize / TileAllocator.UNITS << level;
    }

    /** Returns the smallest level with enough texels between the borders. */
    private int getLevel(float wantedSize) {
        int level = getSmallestLevel();
        while (level < TileAllocator.LEVELS - 1 && LampShadowMap.getInnerSize(getFaceSize(level)) < wantedSize) {
            level++;
        }
        return level;
    }

    private int getSmallestLevel() {
        return getFaceSize(0) < SMALLEST_FACE ? 1 : 0;
    }

    /** Returns the level that a map should have, which avoids changing back and forth. */
    private int getLevel(LampShadowMap m) {
        int level = getLevel(m.wantedSize);
        if (m.isAllocated() && level == m.getLevel() - 1
                && m.wantedSize > LampShadowMap.getInnerSize(getFaceSize(m.getLevel())) * SHRINK) {
            return m.getLevel();
        }
        return level;
    }

    private void beginLamp(LampShadowMap m) {
        map = m;
        // The border also shows objects. It takes less of larger faces, but the same objects
        // should be found when the size changes.
        int size = getFaceSize(getLevel(m.wantedSize));
        if (m.isAllocated()) {
            size = Math.min(size, getFaceSize(m.getLevel()));
        }
        size = Math.min(Math.max(size, 32), 128);
        float tangent = m.placement.getTangent() * size / LampShadowMap.getInnerSize(size);
        float scale = 1f / FastMath.sqrt(1f + tangent * tangent);
        for (int i = 0; i < LampShadowMap.FACES; i++) {
            m.casters[i].clear();
            m.states[i] = 0;
            m.planned[i] = false;
            usedFaces[i] = m.placement.usesFace(i);
            if (usedFaces[i]) {
                m.setAxes(i);
                for (int j = 0; j < 4; j++) {
                    planes[i * 4 + j].set(j < 2 ? m.right : m.up).multLocal(j % 2 == 0 ? 1f : -1f)
                            .scaleAdd(tangent, m.direction, planes[i * 4 + j]).multLocal(scale);
                }
            }
        }
    }

    private void collect(Spatial spatial) {
        BoundingVolume bound = spatial.getWorldBound();
        if (bound == null || spatial.getCullHint() == Spatial.CullHint.Always) {
            return;
        }
        boolean bounded = measure(bound);
        if (bounded && !isInRange()) {
            return;
        }
        if (spatial instanceof Node) {
            for (Spatial child : ((SafeArrayList<Spatial>) ((Node) spatial).getChildren()).getArray()) {
                collect(child);
            }
        } else if (spatial instanceof Geometry) {
            Geometry geometry = (Geometry) spatial;
            ShadowMode mode = geometry.getShadowMode();
            if ((mode == ShadowMode.Cast || mode == ShadowMode.CastAndReceive) && !geometry.isGrouped()) {
                add(geometry, bounded);
            }
        }
    }

    /** Tests whether an object is not larger than the area light, because it shows the light. */
    private boolean showsLight(Geometry geometry) {
        if (!(map.light instanceof AreaLight)) {
            return false;
        }
        AreaLight light = (AreaLight) map.light;
        float x = light.getWidth() * 0.55f;
        float y = light.getShape() == AreaLight.Shape.Sphere ? x : light.getHeight() * 0.55f;
        if (center.lengthSquared() > x * x + y * y || !(geometry.getModelBound() instanceof BoundingBox)) {
            return false;
        }
        boolean isRound = light.getShape() == AreaLight.Shape.Sphere || light.getShape() == AreaLight.Shape.Tube;
        float z = isRound ? y : Math.min(x, y) * 0.1f;
        BoundingBox box = (BoundingBox) geometry.getModelBound();
        for (int i = 0; i < 8; i++) {
            corner.set(i % 2 * 2 - 1, i / 2 % 2 * 2 - 1, i / 4 * 2 - 1)
                    .multLocal(box.getXExtent(), box.getYExtent(), box.getZExtent()).addLocal(box.getCenter());
            geometry.getWorldTransform().transformVector(corner, corner).subtractLocal(light.getPosition());
            light.getRotation().inverse().multLocal(corner);
            if (Math.abs(corner.x) > x || Math.abs(corner.y) > y || Math.abs(corner.z) > z) {
                return false;
            }
        }
        return true;
    }

    private void add(Geometry geometry, boolean bounded) {
        // Something smaller than half a texel only causes flicker.
        if (bounded && radius < (center.length() - radius) * 0.5f * map.placement.getTangent() / maxFaceSize) {
            return;
        }
        if (bounded && showsLight(geometry)) {
            return;
        }
        long state = 0;
        for (int i = 0; i < LampShadowMap.FACES; i++) {
            if (usedFaces[i] && (!bounded || isInFace(i))) {
                if (state == 0) {
                    state = getState(geometry);
                }
                map.casters[i].add(geometry);
                map.states[i] += state;
            }
        }
    }

    /** Returns a number for how an object looks in this frame. */
    private long getState(Geometry geometry) {
        Long known = view.states.get(geometry);
        if (known == null) {
            CasterHistory.updateDeformation(geometry, renderManager, viewPort);
            CasterHistory.Entry entry = view.history.update(geometry);
            known = CasterHistory.scramble(entry == null ? view.history.createState() : entry.state);
            view.states.put(geometry, known);
        }
        return known;
    }

    /**
     * Finds the bounds relative to the light.
     *
     * @return false if the volume has no useful bounds
     */
    private boolean measure(BoundingVolume bound) {
        center.set(bound.getCenter()).subtractLocal(map.placement.position);
        if (bound instanceof BoundingBox) {
            isBox = true;
            ((BoundingBox) bound).getExtent(extent);
            radius = extent.length();
        } else if (bound instanceof BoundingSphere) {
            isBox = false;
            radius = ((BoundingSphere) bound).getRadius();
        } else {
            return false;
        }
        return Float.isFinite(center.x + center.y + center.z + radius);
    }

    private boolean isInRange() {
        float range = map.placement.range;
        if (!isBox) {
            return center.lengthSquared() <= (range + radius) * (range + radius);
        }
        float x = Math.max(0f, Math.abs(center.x) - extent.x);
        float y = Math.max(0f, Math.abs(center.y) - extent.y);
        float z = Math.max(0f, Math.abs(center.z) - extent.z);
        return x * x + y * y + z * z <= range * range;
    }

    private boolean isInFace(int face) {
        for (int i = face * 4; i < face * 4 + 4; i++) {
            Vector3f plane = planes[i];
            float reach = isBox ? Math.abs(plane.x) * extent.x + Math.abs(plane.y) * extent.y
                    + Math.abs(plane.z) * extent.z : radius;
            if (plane.dot(center) < -reach) {
                return false;
            }
        }
        return true;
    }

    /** Decides what to render in this frame. */
    private void plan() {
        view.plannedFaces = 0;
        view.changed.clear();
        List<LampShadowMap> outdated = new ArrayList<>();
        for (LampShadowMap m : view.visible) {
            int level = getLevel(m);
            if (!m.isAllocated()) {
                // Light without shadows would shine through walls, so this can't wait.
                if (allocate(m, level)) {
                    view.plannedFaces += m.planAll();
                    view.changed.add(m.light);
                }
                m.waiting = 0;
            } else if (m.hasMoved() || m.hasOtherFaces() || isAnyOutdated(m)
                    || level != m.getLevel() && view.frame >= m.retryFrame) {
                m.waiting++;
                outdated.add(m);
            } else {
                m.waiting = 0;
            }
        }
        // Who waited longer comes first, so that all get their turn. Without a new map, a
        // light that has turned is dark where it did not shine before.
        outdated.sort(Comparator.comparingDouble(m -> -m.importance * m.waiting * (m.hasTurned() ? 4f : 1f)));
        for (LampShadowMap m : outdated) {
            if (view.plannedFaces >= facesPerFrame) {
                return;
            }
            int level = getLevel(m);
            boolean moved = m.hasMoved();
            boolean changed = moved || m.hasOtherFaces() || isAnyOutdated(m);
            if (m.hasOtherFaces() || level != m.getLevel() && view.frame >= m.retryFrame) {
                // Without space, the old map stays.
                if (allocate(m, level)) {
                    moved = true;
                } else {
                    m.retryFrame = view.frame + RETRY_FRAMES;
                }
            }
            if (moved) {
                if (m.hasOtherFaces()) {
                    continue;
                }
                view.plannedFaces += m.planAll();
            } else {
                for (int i = 0; i < LampShadowMap.FACES; i++) {
                    if (m.isOutdated(i)) {
                        m.plan(i);
                        view.plannedFaces++;
                    }
                }
            }
            m.waiting = 0;
            if (changed) {
                view.changed.add(m.light);
            }
        }
    }

    private void release(LampShadowMap m) {
        m.release(view.allocator);
        removeTiles(m);
    }

    private void removeTiles(LampShadowMap m) {
        if (view.tiles != null) {
            view.tiles.remove(m);
        }
    }

    /** Tests whether the tiles of a light are there and used, so that its faces can be small. */
    private boolean isTiled(LampShadowMap m) {
        return view.tiles != null && m.small;
    }

    /**
     * Decides whether the faces of a lamp can be small. Small faces need other tiles than
     * large ones, so nearly all of these have to be there before. Otherwise the faces would
     * have to grow again at once.
     */
    private void updateSmall(LampShadowMap m) {
        boolean active = view.tiles.isActive(m);
        int size = Math.min(TILED_FACE, m.isAllocated() ? getFaceSize(m.getLevel()) : TILED_FACE);
        if (active && view.tiles.isCovered(m, view.tiles.getFirstLevel(size), view.frame)) {
            m.missingFrames = 0;
            m.small |= m.tiledFrames >= BLEND_FRAMES && view.frame >= m.smallFrame;
        } else if (m.small && (!active || ++m.missingFrames > MISSING_FRAMES)) {
            m.small = false;
            m.missingFrames = 0;
            m.smallFrame = view.frame + SMALL_DELAY;
        }
    }

    /** Finds out which tiles are needed. */
    private void updateTiles() {
        if (!tiled || view.reader == null) {
            view.maps.values().forEach(this::removeTiles);
            view.tiles = null;
            return;
        }
        if (view.tiles == null) {
            view.tiles = new ShadowTiles(view.allocator, mapSize);
        }
        List<LampShadowMap> still = new ArrayList<>();
        int area = 0;
        for (LampShadowMap m : view.visible) {
            area += m.getArea();
            if (m.light instanceof AreaLight) {
                // The filter for area lights reads only whole maps.
                continue;
            }
            if (!m.isAllocated() || m.hasMoved() || m.hasOtherFaces()) {
                // Not worth it for lamps that move all the time.
                m.stillFrames = 0;
                view.tiles.remove(m);
            } else if (++m.stillFrames > TILE_DELAY && m.wholeTexels > 0f) {
                still.add(m);
            }
        }
        while (view.readLocations.size() > view.reader.getPendingReads()) {
            view.readLocations.removeFirst();
        }
        while (view.reader.poll(points)) {
            requireTiles(still, view.readLocations.removeFirst());
        }
        int units = TileAllocator.UNITS * TileAllocator.UNITS;
        view.tiles.update(view.frame, (int) (units * 0.92f - area) >> 2 * view.tiles.unitLevel,
                (int) (units * TILED_SPACE) >> 2 * view.tiles.unitLevel);
        for (LampShadowMap m : view.visible) {
            view.tiles.choose(m, m.wholeTexels);
            if (!view.tiles.hasTiles(m)) {
                m.tiledFrames = 0;
            }
            updateSmall(m);
        }
    }

    /**
     * Requests the tiles that the visible points need.
     *
     * @param location where the camera was
     */
    private void requireTiles(List<LampShadowMap> lamps, Vector3f location) {
        Vector3f now = viewPort.getCamera().getLocation();
        float resolution = getResolution();
        view.part++;
        int lookups = 0;
        for (int row = 0; row < POINT_ROWS; row += POINT_BLOCK) {
            for (int column = 0; column < POINT_COLUMNS; column += POINT_BLOCK) {
                if (((row * 3 + column) / POINT_BLOCK + view.part) % view.parts != 0 || !readBlock(row, column, location)) {
                    continue;
                }
                for (int i = 0; i < lamps.size(); i++) {
                    LampShadowMap m = lamps.get(i);
                    Vector3f position = m.placement.position;
                    float range = m.placement.range * m.placement.range;
                    if (getDistanceSquared(position, blockMin, blockMax) > range) {
                        continue;
                    }
                    lookups += blockCount;
                    int size = Math.min(getFaceSize(m.getLevel()), TILED_FACE);
                    for (int j = 0; j < blockCount; j++) {
                        Vector3f point = block[j];
                        if (point.distanceSquared(position) <= range) {
                            float wanted = resolution < 0f ? -resolution
                                    : resolution / Math.max(now.distance(point), 1e-3f);
                            view.tiles.require(m, size, point.x - position.x, point.y - position.y,
                                    point.z - position.z, wanted, view.frame);
                        }
                    }
                }
            }
        }
        // For the next picture. The points of all parts together come within a few frames.
        view.parts = Math.max(1, Math.min(MAX_PARTS, lookups * view.parts / MAX_LOOKUPS + 1));
    }

    /** Returns false if nothing is visible there. */
    private boolean readBlock(int row, int column, Vector3f location) {
        blockCount = 0;
        blockMin.set(Vector3f.POSITIVE_INFINITY);
        blockMax.set(Vector3f.NEGATIVE_INFINITY);
        for (int i = 0; i < POINT_BLOCK * POINT_BLOCK; i++) {
            int index = ((row + i / POINT_BLOCK) * POINT_COLUMNS + column + i % POINT_BLOCK) * 16;
            if (points.getFloat(index + 12) > 0.5f) {
                Vector3f point = block[blockCount++];
                point.set(points.getFloat(index), points.getFloat(index + 4), points.getFloat(index + 8))
                        .addLocal(location);
                blockMin.minLocal(point);
                blockMax.maxLocal(point);
            }
        }
        return blockCount > 0;
    }

    private static float getDistanceSquared(Vector3f point, Vector3f min, Vector3f max) {
        float x = Math.max(0f, Math.max(min.x - point.x, point.x - max.x));
        float y = Math.max(0f, Math.max(min.y - point.y, point.y - max.y));
        float z = Math.max(0f, Math.max(min.z - point.z, point.z - max.z));
        return x * x + y * y + z * z;
    }

    /**
     * Returns how many texels one unit should have at a distance of 1 from the camera, or
     * negative at all distances. Too little space for the tiles lowers it.
     */
    private float getResolution() {
        Camera camera = viewPort.getCamera();
        float pixel = (camera.getFrustumTop() - camera.getFrustumBottom()) / view.height;
        return camera.isParallelProjection() ? -detail / pixel : detail * camera.getFrustumNear() / pixel;
    }

    /** Decides which tiles to render in this frame. */
    private void planTiles() {
        view.plannedTiles = 0;
        if (view.tiles == null) {
            return;
        }
        ShadowTiles tiles = view.tiles;
        for (ShadowTiles.Tile tile : tiles.getTracked()) {
            if (tile.map.visibleFrame == view.frame) {
                long before = tile.state;
                updateState(tile);
                tile.updateChanges(tile.state != before);
            }
        }
        tiles.selectBusy(view.frame, facesPerFrame);
        List<ShadowTiles.Tile> outdated = new ArrayList<>();
        for (ShadowTiles.Tile tile : tiles.getPlaced()) {
            if (tile.map.visibleFrame == view.frame) {
                tile.valid = tile.state == tile.renderedState;
                if (!tile.valid) {
                    outdated.add(tile);
                }
            }
        }
        tiles.sort(outdated, view.frame);
        for (ShadowTiles.Tile tile : outdated) {
            if (view.plannedTiles < facesPerFrame * 3) {
                plan(tile);
            } else {
                tiles.hide(tile);
            }
        }
        for (ShadowTiles.Tile tile : tiles.placeMissing(view.frame, facesPerFrame, this::releaseOldest)) {
            updateState(tile);
            plan(tile);
        }
    }

    private void plan(ShadowTiles.Tile tile) {
        tile.renderedState = tile.state;
        tile.valid = true;
        tile.planned = true;
        view.plannedTiles++;
    }

    /** Finds out whether something in a tile has changed. */
    private void updateState(ShadowTiles.Tile tile) {
        long faceState = tile.map.states[tile.face];
        if (tile.faceState == faceState && faceState != 0) {
            return;
        }
        tile.faceState = faceState;
        tile.state = 1;
        GeometryList casters = tile.map.casters[tile.face];
        setPlanes(tile);
        for (int i = 0; i < casters.size(); i++) {
            Geometry geometry = casters.get(i);
            if (isInTile(geometry)) {
                tile.state += getState(geometry);
            }
        }
    }

    /** Uses the first planes for a tile. */
    private void setPlanes(ShadowTiles.Tile tile) {
        map = tile.map;
        map.setAxes(tile.face);
        float tangent = map.placement.getTangent();
        for (int i = 0; i < 4; i++) {
            int place = i < 2 ? tile.x : tile.y;
            float side = tangent * (i % 2 == 0 ? view.tiles.getStart(place, tile.level)
                    : view.tiles.getEnd(place, tile.level));
            float sign = i % 2 == 0 ? 1f : -1f;
            planes[i].set(map.direction).multLocal(-side).addLocal(i < 2 ? map.right : map.up).multLocal(sign)
                    .normalizeLocal();
        }
    }

    private boolean isInTile(Geometry geometry) {
        BoundingVolume bound = geometry.getWorldBound();
        return bound == null || !measure(bound) || isInFace(0);
    }

    /** Describes the tiles for shaders. */
    private void updateTileRecords() {
        if (view.tiles == null) {
            view.tileRecords.clear();
            return;
        }
        Camera camera = viewPort.getCamera();
        view.tileRecords.keySet().retainAll(view.records.keySet());
        for (LampShadowMap m : view.visible) {
            int level = m.isAllocated() ? view.tiles.getFirstLevel(getFaceSize(m.getLevel())) : 0;
            view.tiles.updateWeights(m, level);
            float[] roots = m.isAllocated() ? view.tiles.getRoots(m, level) : null;
            if (roots == null) {
                view.tileRecords.remove(m.light);
                m.tiledFrames = 0;
                continue;
            }
            float[] record = new float[12 + (roots.length + 11) / 12 * 12];
            record[0] = camera.getLocation().x - m.placement.position.x;
            record[1] = camera.getLocation().y - m.placement.position.y;
            record[2] = camera.getLocation().z - m.placement.position.z;
            record[3] = getResolution() * view.tiles.detail;
            // The next two are set where the record is copied to.
            record[6] = level;
            record[7] = view.tiles.size;
            record[8] = view.tiles.columns;
            // Without need for the tiles, the whole map takes over faster.
            m.tiledFrames = view.tiles.isActive(m) ? Math.min(m.tiledFrames + 1, BLEND_FRAMES)
                    : Math.max(m.tiledFrames - 3, 0);
            float progress = (float) m.tiledFrames / BLEND_FRAMES;
            record[9] = progress * progress;
            System.arraycopy(roots, 0, record, 12, roots.length);
            view.tileRecords.put(m.light, record);
            // Tells that there is more to read.
            m.record[3] = -m.record[3];
        }
        view.tiles.updateTable();
    }

    private static boolean isAnyOutdated(LampShadowMap m) {
        for (int i = 0; i < LampShadowMap.FACES; i++) {
            if (m.isOutdated(i)) {
                return true;
            }
        }
        return false;
    }

    /** Finds space for a map. Maps out of view make room if needed. */
    private boolean allocate(LampShadowMap m, int level) {
        boolean needed = !m.isAllocated() || m.hasOtherFaces();
        while (!canFit(m, level)) {
            if (!needed || level <= getSmallestLevel()) {
                return false;
            }
            level--;
        }
        while (!m.allocate(view.allocator, level)) {
            if (!releaseOldest() && (view.tiles == null || !view.tiles.releaseSquare(level, view.frame))) {
                return false;
            }
        }
        return true;
    }

    /** Gives back the space of the map that was out of view for the longest time. */
    private boolean releaseOldest() {
        LampShadowMap oldest = null;
        for (LampShadowMap other : view.maps.values()) {
            if (other.isAllocated() && other.visibleFrame != view.frame
                    && (oldest == null || other.visibleFrame < oldest.visibleFrame)) {
                oldest = other;
            }
        }
        if (oldest == null) {
            return false;
        }
        release(oldest);
        return true;
    }

    /**
     * Tests whether there are enough squares for a map if all maps out of view and all tiles
     * are removed. Otherwise they would be removed for nothing.
     */
    private boolean canFit(LampShadowMap m, int level) {
        BitSet squares = new BitSet();
        for (LampShadowMap other : view.visible) {
            other.markSquares(squares, level);
        }
        int count = TileAllocator.UNITS >> level;
        int free = count * count - squares.cardinality();
        for (int i = 0; i < LampShadowMap.FACES; i++) {
            free -= m.placement.usesFace(i) ? 1 : 0;
        }
        return free >= 0;
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        View v = views.computeIfAbsent(builder.getViewPort(), key -> new View());
        v.height = builder.getHeight();
        Format format = renderManager.getRenderer().getCaps().contains(Caps.FloatDepthBuffer)
                ? Format.Depth32F : Format.Depth24;
        FrameTexture texture = builder.createPersistentTexture("Lamp shadow maps",
                TextureDesc.fixed(format, mapSize, mapSize));
        builder.addPass("Lamp shadow maps").write(texture)
                .onlyIf(() -> v.plannedFaces > 0 || v.plannedTiles > 0)
                .execute(context -> render(context, v));
        LampShadowMaps maps = new LampShadowMaps(texture, v.records, v.changed);
        if (tiled && renderManager.getRenderer().getCaps().contains(Caps.FloatColorBufferRGBA)) {
            maps.setTiles(v.tileRecords, () -> v.tiles == null ? null : v.tiles.table, b -> observe(b, v));
        }
        builder.publish(FrameKeys.LAMP_SHADOWS, maps);
    }

    private boolean createReader(View v) {
        if (v.reader == null) {
            v.reader = renderManager.getRenderer().createPixelReader();
            if (v.reader == null) {
                return false;
            }
            readingViews.add(v);
        }
        return true;
    }

    /** Gives back the buffers of views that are not drawn any more. */
    private void disposeReaders() {
        readingViews.removeIf(v -> {
            if (calls - v.call < KEPT_FRAMES) {
                return false;
            }
            v.reader.dispose();
            v.reader = null;
            v.readLocations.clear();
            return true;
        });
    }

    /** Adds passes that find some visible points, and read them without waiting. */
    private void observe(FrameGraphBuilder builder, View v) {
        if (!createReader(v)) {
            return;
        }
        FrameTexture visible = builder.createTexture("Visible points",
                TextureDesc.fixed(Format.RGBA32F, POINT_COLUMNS, POINT_ROWS));
        builder.addPass("Visible points").write(visible).fullscreen(pointMaterial)
                .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH))
                .prepare(context -> {
                    pointMaterial.setParam("ViewToWorld", VarType.Matrix3,
                            context.getCamera().getViewMatrix().toRotationMatrix().transposeLocal());
                    // Other places in each frame, so that nothing is missed for long.
                    int index = (int) (context.getFrame() % 64);
                    pointMaterial.setVector2("Offset", new Vector2f((index * 0.7548777f) % 1f,
                            (index * 0.5698403f) % 1f));
                });
        builder.addPass("Read visible points").modify(visible).keep().execute(context -> {
            if (createReader(v) && v.reader.start(context.getFrameBuffer(), Format.RGBA32F)) {
                v.readLocations.addLast(context.getCamera().getLocation().clone());
            }
        });
    }

    private void render(PassContext context, View v) {
        Texture target = context.getFrameBuffer().getDepthTarget().getTexture();
        boolean isNew = v.texture != target;
        v.texture = target;
        casterRenderer.begin(context);
        try {
            for (LampShadowMap m : v.maps.values()) {
                if (!m.isAllocated()) {
                    continue;
                }
                if (isNew && v.tiles != null) {
                    v.tiles.remove(m);
                    v.tileRecords.remove(m.light);
                }
                if (isNew && m.visibleFrame != v.frame) {
                    m.release(v.allocator);
                    continue;
                }
                if (isNew) {
                    m.planAll();
                    m.updateRecord(mapSize, lampRadius);
                }
                for (int i = 0; i < LampShadowMap.FACES; i++) {
                    if (m.planned[i]) {
                        m.setCamera(faceCamera, i, mapSize);
                        casterRenderer.render(faceCamera, m.casters[i], null);
                        m.planned[i] = false;
                    }
                }
            }
            if (v.tiles != null) {
                view = v;
                for (ShadowTiles.Tile tile : v.tiles.getPlaced()) {
                    if (tile.planned) {
                        renderTile(tile);
                        tile.planned = false;
                    }
                }
            }
        } finally {
            view = null;
            map = null;
            casterRenderer.end();
            v.plannedFaces = 0;
            v.plannedTiles = 0;
        }
    }

    private void renderTile(ShadowTiles.Tile tile) {
        GeometryList casters = tile.map.casters[tile.face];
        setPlanes(tile);
        tileCasters.clear();
        for (int i = 0; i < casters.size(); i++) {
            if (isInTile(casters.get(i))) {
                tileCasters.add(casters.get(i));
            }
        }
        tile.map.setCamera(faceCamera, tile, view.tiles, mapSize);
        casterRenderer.render(faceCamera, tileCasters, null);
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        // While it was off, changes of the objects were not seen.
        refresh();
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        readingViews.forEach(v -> v.reader.dispose());
        readingViews.clear();
        views.clear();
        casterRenderer = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(mapSize, "mapSize", 4096);
        oc.write(maxFaceSize, "maxFaceSize", 1024);
        oc.write(facesPerFrame, "facesPerFrame", 32);
        oc.write(detail, "detail", 1f);
        oc.write(lampRadius, "lampRadius", 0.05f);
        oc.write(nearDistance, "nearDistance", 0.1f);
        oc.write(tiled, "tiled", true);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        mapSize = ic.readInt("mapSize", 4096);
        maxFaceSize = ic.readInt("maxFaceSize", 1024);
        facesPerFrame = ic.readInt("facesPerFrame", 32);
        detail = ic.readFloat("detail", 1f);
        lampRadius = ic.readFloat("lampRadius", 0.05f);
        nearDistance = ic.readFloat("nearDistance", 0.1f);
        tiled = ic.readBoolean("tiled", true);
    }
}
