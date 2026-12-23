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
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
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
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.util.SafeArrayList;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Shadows of point and spot lights, for
 * {@link com.jme3.renderer.framegraph.RenderSlots#SHADOWS}:
 * <pre>
 * graph.addTechnique(RenderSlots.SHADOWS, new LampShadows());
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
 * rootNode.setShadowMode(ShadowMode.CastAndReceive);
 * </pre>
 * All point and spot lights with a radius get shadows, up to hundreds of them. It works
 * together with {@link CascadedSunShadows}. Objects cast shadows if their shadow mode is
 * Cast or CastAndReceive, and all lit objects receive them.
 * <p>
 * A shadow map is kept until something in it changes, so lamps in a still room cost
 * little. The maps share one texture. Lamps that are large on the screen get more of it. If
 * more has changed than {@link #setFacesPerFrame(int)} allows, less important maps are
 * rendered some frames later.
 * <p>
 * Things to know:
 * <ul>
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
    /** The filter needs some texels between the borders of a face. */
    private static final int SMALLEST_FACE = 32;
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
    }

    private int mapSize = 4096;
    private int maxFaceSize = 1024;
    private int facesPerFrame = 32;
    private float detail = 1f;
    private float lampRadius = 0.05f;
    private float nearDistance = 0.1f;
    private Predicate<Light> filter;

    private final Map<ViewPort, View> views = new WeakHashMap<>();
    private final Camera faceCamera = new Camera(1, 1);
    private final BoundingSphere sphere = new BoundingSphere();
    private ShadowCasterRenderer casterRenderer;
    private RenderManager renderManager;
    private int renderedFaces;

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

    public LampShadows() {
        for (int i = 0; i < planes.length; i++) {
            planes[i] = new Vector3f();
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
     * Sets the highest resolution of a lamp. A point light has 6 faces of this size, a
     * narrow spot light has one.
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
     * first time do not wait.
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

    public Predicate<Light> getLightFilter() {
        return filter;
    }

    /**
     * Chooses which lights have shadows. The filter is not saved with this technique.
     *
     * @param filter returns true for lights with shadows, or null for all point and spot
     *     lights (default=null, alias created)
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
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        view = views.computeIfAbsent(viewPort, key -> new View());
        this.viewPort = viewPort;
        view.frame++;
        if (view.plannedFaces > 0) {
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
        findLamps();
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
        view.states.clear();
        plan();
        renderedFaces = view.plannedFaces;
        view.records.clear();
        for (LampShadowMap m : view.visible) {
            if (m.isAllocated()) {
                m.updateRecord(mapSize, lampRadius);
                view.records.put(m.light, m.record);
            }
        }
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
            m.release(view.allocator);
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
            if (light.isEnabled() && (light instanceof PointLight || light instanceof SpotLight)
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
        float range = light instanceof PointLight ? ((PointLight) light).getRadius()
                : ((SpotLight) light).getSpotRange();
        if (!(range > 0f) || range > 1e6f) {
            return;
        }
        sphere.setCenter(light instanceof PointLight ? ((PointLight) light).getPosition()
                : ((SpotLight) light).getPosition());
        sphere.setRadius(range);
        camera.setPlaneState(0);
        if (camera.contains(sphere) == Camera.FrustumIntersect.Outside) {
            return;
        }
        if (m == null) {
            m = new LampShadowMap(light);
            view.maps.put(light, m);
        }
        m.visibleFrame = view.frame;
        m.placement.set(light, nearDistance);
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
        double available = (double) mapSize * mapSize * FILL;
        double wanted = 1.0;
        while (getArea(wanted) > available && wanted > 0.01) {
            wanted *= 0.85;
        }
        if (view.texture == null || view.frame == 1) {
            view.detail = wanted;
        } else {
            // Slowly, so that nobody sees it.
            view.detail = wanted < view.detail ? Math.max(wanted, view.detail * 0.97)
                    : Math.min(wanted, view.detail * 1.02);
        }
        for (LampShadowMap m : view.visible) {
            m.wantedSize = getWantedSize(m, view.detail);
        }
    }

    private float getWantedSize(LampShadowMap m, double scale) {
        int smallest = mapSize / TileAllocator.UNITS * 2;
        return FastMath.clamp((float) (m.wantedSize * scale), smallest * 0.25f,
                LampShadowMap.getInnerSize(Math.min(maxFaceSize, mapSize / 4)));
    }

    private double getArea(double scale) {
        double area = 0.0;
        for (LampShadowMap m : view.visible) {
            double size = getFaceSize(getLevel(getWantedSize(m, scale)));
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

    private void add(Geometry geometry, boolean bounded) {
        // Something smaller than half a texel only causes flicker.
        if (bounded && radius < (center.length() - radius) * 0.5f * map.placement.getTangent() / maxFaceSize) {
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
        if (!needed && !canFit(m, level)) {
            return false;
        }
        while (!m.allocate(view.allocator, level)) {
            LampShadowMap oldest = null;
            for (LampShadowMap other : view.maps.values()) {
                if (other.isAllocated() && other.visibleFrame != view.frame
                        && (oldest == null || other.visibleFrame < oldest.visibleFrame)) {
                    oldest = other;
                }
            }
            if (oldest != null) {
                oldest.release(view.allocator);
            } else if (level > getSmallestLevel() && needed) {
                level--;
            } else {
                return false;
            }
        }
        return true;
    }

    /** Tests whether there is enough space for a larger map if all maps out of view are removed. */
    private boolean canFit(LampShadowMap m, int level) {
        int space = TileAllocator.UNITS * TileAllocator.UNITS;
        for (LampShadowMap other : view.visible) {
            space -= other.getArea();
        }
        return space >= m.getFaceCount() << 2 * level;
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
                .onlyIf(() -> v.plannedFaces > 0)
                .execute(context -> render(context, v));
        builder.publish(FrameKeys.LAMP_SHADOWS, new LampShadowMaps(texture, v.records, v.changed));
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
        } finally {
            casterRenderer.end();
            v.plannedFaces = 0;
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        // While it was off, changes of the objects were not seen.
        refresh();
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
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
    }
}
