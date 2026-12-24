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
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.SubsurfaceProfiles;
import com.jme3.renderer.framegraph.SunShadows;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.scene.Geometry;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Shadows of the sun, for {@link com.jme3.renderer.framegraph.RenderSlots#SHADOWS}:
 * <pre>
 * graph.setTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
 * rootNode.setShadowMode(ShadowMode.CastAndReceive);
 * </pre>
 * The edges of the shadows are sharp where an object touches the ground, and get softer
 * with the distance between them, like in nature. They do not crawl when the camera moves,
 * and have no noise.
 * <p>
 * Several shadow maps, the cascades, cover the view up to {@link #setDistance(float)}, so
 * that shadows close to the camera have more detail. Objects cast shadows if their shadow
 * mode is Cast or CastAndReceive. As with {@link com.jme3.shadow.DirectionalLightShadowFilter},
 * all lit objects receive them, whatever their shadow mode.
 * <p>
 * Works with any lighting technique. It publishes {@link FrameKeys#SUN_SHADOWS}, which
 * objects with the materials Lighting, PBRLighting and the terrains read while they are
 * drawn. If there is a G-buffer, it also publishes {@link FrameKeys#SHADOW_MASK}, with
 * contact shadows for details that are too small for the shadow maps.
 * <p>
 * If {@link FrameKeys#SUN_LIGHT_MAP} was published before, for example by
 * {@code com.jme3.atmosphere.CloudShadowTechnique}, the shadows of clouds are included. They
 * do not end at {@link #setDistance(float)}.
 * <p>
 * Things to know:
 * <ul>
 * <li>Only one light can have {@link FrameKeys#SUN_SHADOWS}. With a second instance for
 * another light, both are in the shadow mask, but objects that are drawn forward only
 * have the shadows of the last one.</li>
 * <li>A frame graph that was saved on its own has its own copy of the light when it is
 * loaded. Call {@link #setLight(DirectionalLight)} with the light of the scene.</li>
 * <li>Materials that are drawn forward need a free texture unit. A terrain with
 * TerrainLighting that already uses 16 textures does not work on hardware with 16 texture
 * units.</li>
 * </ul>
 */
public class CascadedSunShadows extends RenderTechnique {

    /** What is known about the shadow maps of a view port. */
    private static final class View {
        final ShadowCascades cascades = new ShadowCascades();
        final ShadowCasters casters = new ShadowCasters();
        final Vector4f[] data = new Vector4f[SunShadows.DATA_LENGTH];
        final Tiles stillTiles = new Tiles();
        final Tiles tiles = new Tiles();
        final boolean[] hadMoving = new boolean[SunShadows.MAX_CASCADES];
        /** The number of rows that are rendered. */
        int height = 1;
        /** Finer parts of the maps where the screen shows something, or null. */
        SunShadowTiles finer;
        VisiblePoints.Reader reader;

        View() {
            for (int i = 0; i < data.length; i++) {
                data[i] = new Vector4f(0f, 0f, 0f, 0f);
            }
        }
    }

    /** The contents of a texture with a tile for each cascade. */
    private static final class Tiles {
        final double[][] placements = new double[SunShadows.MAX_CASCADES][ShadowCascades.PLACEMENT_SIZE];
        final long[] states = new long[SunShadows.MAX_CASCADES];
        final boolean[] outdated = new boolean[SunShadows.MAX_CASCADES];
        Texture texture;

        /** Notices when the texture has lost its contents, for example after a display restart. */
        void checkContents() {
            if (texture == null || texture.getImage().getId() == -1) {
                texture = null;
                Arrays.fill(outdated, true);
            }
        }

        /** Called with the real texture, right before rendering. */
        void setTexture(Texture target) {
            if (texture != target) {
                texture = target;
                Arrays.fill(outdated, true);
            }
        }

        boolean isAnyOutdated(int count) {
            for (int i = 0; i < count; i++) {
                if (outdated[i]) {
                    return true;
                }
            }
            return false;
        }
    }

    private DirectionalLight light;
    /** 0 to choose it by the quality. */
    private int mapSize;
    private int maxTextureSize = 16384;
    private int cascadeCount = SunShadows.MAX_CASCADES;
    private float distance = 200f;
    private float splitLambda = 0.85f;
    private float sunAngle = 0.53f;
    private float maxSoftness = 1f;
    private float contactShadowLength = 0.2f;
    private boolean cachingStaticObjects;
    private boolean creatingMask = true;
    private boolean tiled;

    private final Map<ViewPort, View> views = new WeakHashMap<>();
    private final LightList noLights = new LightList(new Geometry("Sun shadows"));
    private final Matrix4f viewToWorld = new Matrix4f();
    private ShadowCasterRenderer casterRenderer;
    private Material maskMaterial;
    private VisiblePoints points;
    private int renderedTiles;
    private int tileCount;
    private RenderManager renderManager;

    /**
     * Creates shadows for a light.
     *
     * @param light the sun (not null, alias created)
     */
    public CascadedSunShadows(DirectionalLight light) {
        this();
        this.light = Objects.requireNonNull(light, "light");
    }

    /**
     * For serialization only. Do not use.
     */
    protected CascadedSunShadows() {
    }

    public DirectionalLight getLight() {
        return light;
    }

    /**
     * Changes the light that casts the shadows.
     *
     * @param light the sun (not null, alias created)
     */
    public void setLight(DirectionalLight light) {
        this.light = Objects.requireNonNull(light, "light");
        invalidate();
    }

    public int getMapSize() {
        if (mapSize > 0) {
            return mapSize;
        }
        // Not larger than the graphics card can take
        int count = Math.max(ShadowCascades.getColumns(cascadeCount), ShadowCascades.getRows(cascadeCount));
        return Math.min(byQuality(1024, 2048, 3072, 4096), maxTextureSize / count);
    }

    /**
     * Sets the resolution of each cascade.
     * <p>
     * All cascades are in one texture with 4 bytes per texel. Four cascades of 2048 take
     * 64 MB for each view port, and twice as much with
     * {@link #setCachingStaticObjects(boolean)}. With more than one cascade, the graphics
     * hardware must support textures of twice this size.
     *
     * @param mapSize the width and height in pixels, 256 to 8192 (default=2048, or by the quality)
     */
    public void setMapSize(int mapSize) {
        if (mapSize < 256 || mapSize > 8192) {
            throw new IllegalArgumentException("map size must be 256 to 8192: " + mapSize);
        }
        this.mapSize = mapSize;
        invalidate();
    }

    public int getCascadeCount() {
        return cascadeCount;
    }

    /**
     * Sets the number of shadow maps. More show more detail close to the camera, and take
     * longer to render.
     *
     * @param cascadeCount 1 to 4 (default=4)
     */
    public void setCascadeCount(int cascadeCount) {
        if (cascadeCount < 1 || cascadeCount > SunShadows.MAX_CASCADES) {
            throw new IllegalArgumentException("the number of cascades must be 1 to 4: " + cascadeCount);
        }
        this.cascadeCount = cascadeCount;
        invalidate();
    }

    public float getDistance() {
        return distance;
    }

    /**
     * Sets how far from the camera there are shadows. They fade out before that.
     *
     * @param distance the distance in world units (greater than 0, default=200)
     */
    public void setDistance(float distance) {
        if (!(distance > 0f)) {
            throw new IllegalArgumentException("distance must be greater than 0: " + distance);
        }
        this.distance = distance;
    }

    public float getSplitLambda() {
        return splitLambda;
    }

    /**
     * Sets how the cascades share the distance.
     *
     * @param splitLambda 0 for the same length, up to 1 for much more detail close to the
     *     camera (default=0.85)
     */
    public void setSplitLambda(float splitLambda) {
        if (!(splitLambda >= 0f && splitLambda <= 1f)) {
            throw new IllegalArgumentException("lambda must be 0 to 1: " + splitLambda);
        }
        this.splitLambda = splitLambda;
    }

    public float getSunAngle() {
        return sunAngle;
    }

    /**
     * Sets the size of the sun in the sky. A larger one has softer shadows.
     *
     * @param sunAngle the angle across the sun in degrees, 0 to 20 (default=0.53, the real
     *     sun)
     */
    public void setSunAngle(float sunAngle) {
        if (!(sunAngle >= 0f && sunAngle <= 20f)) {
            throw new IllegalArgumentException("sun angle must be 0 to 20 degrees: " + sunAngle);
        }
        this.sunAngle = sunAngle;
    }

    public float getMaxSoftness() {
        return maxSoftness;
    }

    /**
     * Limits how soft the edges of shadows get far from the object that casts them. Lower
     * values keep the shadows of high objects sharper. With 0 all edges are as sharp as the
     * shadow maps and the pixels allow, which takes much less time.
     *
     * @param maxSoftness the distance from the middle of a soft edge to its end, in world
     *     units (at least 0, default=1)
     */
    public void setMaxSoftness(float maxSoftness) {
        if (!(maxSoftness >= 0f)) {
            throw new IllegalArgumentException("softness must be at least 0: " + maxSoftness);
        }
        this.maxSoftness = maxSoftness;
    }

    public float getContactShadowLength() {
        return contactShadowLength;
    }

    /**
     * Sets how far details that are too small for the shadow maps cast shadows. Only
     * objects in the G-buffer have such shadows.
     *
     * @param length the length in world units, or 0 for no contact shadows (default=0.2)
     */
    public void setContactShadowLength(float length) {
        if (!(length >= 0f)) {
            throw new IllegalArgumentException("length must be at least 0: " + length);
        }
        this.contactShadowLength = length;
    }

    public boolean isCachingStaticObjects() {
        return cachingStaticObjects;
    }

    /**
     * Keeps the shadows of objects that do not change, instead of rendering them in every
     * frame. This saves much time in large scenes, takes twice the memory, and makes
     * the shadow maps a little coarser.
     * <p>
     * An object counts as static when its transform, mesh and material have been the same
     * for a while. Animated and instanced objects never do. Objects that are moved by
     * their vertex shader neither, if their material definition has a technique named
     * {@value MotionVectors#TECHNIQUE}. Without it they are not recognized. If you change the
     * parameters of a material that decide its shape, such as its alpha map, call
     * {@link #refreshStaticObjects()}. Also call it after changing the vertices of a mesh
     * that several view ports show, or while the view port of these shadows was off.
     *
     * @param caching true to keep them (default=false)
     */
    public void setCachingStaticObjects(boolean caching) {
        this.cachingStaticObjects = caching;
        invalidate();
    }

    /**
     * Renders the shadows of all static objects again.
     */
    public void refreshStaticObjects() {
        for (View view : views.values()) {
            view.casters.forgetHistory();
        }
    }

    public boolean isCreatingMask() {
        return creatingMask;
    }

    /**
     * Selects whether to publish {@link FrameKeys#SHADOW_MASK} if there is a G-buffer. Turn
     * it off if another technique makes the mask for this light, and these shadows are only
     * for what the mask does not cover.
     *
     * @param creatingMask false to only publish {@link FrameKeys#SUN_SHADOWS} (default=true)
     */
    public void setCreatingMask(boolean creatingMask) {
        this.creatingMask = creatingMask;
        invalidate();
    }

    public boolean isTiled() {
        return tiled;
    }

    /**
     * Renders finer maps for the parts that the screen shows. Shadows are much sharper close to
     * the camera then, and can reach far without getting blurry. Use it for views far across a
     * landscape, together with a large {@link #setDistance distance}.
     * <p>
     * The sun should stand still, or move in steps that are more than a second apart. After each
     * step, all of these parts are rendered again. While the sun moves all the time, there are
     * only the coarser maps. The same holds for objects that change in every frame, except for
     * the most important ones.
     * <p>
     * What an object looks like is kept, as with {@link #setCachingStaticObjects}. So the same
     * rules apply: objects that are moved by their vertex shader need a technique named
     * {@value MotionVectors#TECHNIQUE} in their material definition, and after a change of a
     * material parameter that decides the shape, such as an alpha map, call
     * {@link #refreshStaticObjects()}.
     * <p>
     * It takes another texture of 64 MB for each view port, and some more time per pixel. Only
     * what is in {@link FrameKeys#SHADOW_MASK} gets finer, so it needs deferred lighting. It also
     * needs a renderer with a {@link com.jme3.renderer.PixelReader}, and is ignored otherwise.
     *
     * @param tiled true for finer parts (default=false)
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

    @Override
    public boolean isSupported(Renderer renderer) {
        return renderer.getCaps().contains(Caps.GLSL150) || renderer.getCaps().contains(Caps.OpenGLES30);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        Integer size = renderManager.getRenderer().getLimits().get(Limits.TextureSize);
        maxTextureSize = size == null ? 4096 : size;
        this.renderManager = renderManager;
        casterRenderer = new ShadowCasterRenderer(assetManager, renderManager.getRenderer());
        maskMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/SunShadowMask.j3md");
        maskMaterial.setMatrix4("ViewToWorld", viewToWorld);
        points = new VisiblePoints(assetManager, renderManager.getRenderer());
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        View view = views.computeIfAbsent(viewPort, key -> new View());
        Vector4f[] data = view.data;
        if (!light.isEnabled()) {
            data[3].x = 0f;
            view.casters.clear();
            // Changes of the objects are not seen in the meantime.
            view.casters.forgetHistory();
            if (view.finer != null) {
                view.finer.reset();
            }
            return;
        }
        Camera camera = viewPort.getCamera();
        ShadowCascades cascades = view.cascades;
        cascades.update(camera, light.getDirection(), cascadeCount, getMapSize(), distance, splitLambda,
                cachingStaticObjects);
        float end = Math.min(distance, camera.getFrustumFar());
        float pixelSize = (camera.getFrustumTop() - camera.getFrustumBottom()) / view.height;
        if (camera.isParallelProjection()) {
            data[8].set(maxSoftness, 0f, pixelSize, 0f);
        } else {
            data[8].set(maxSoftness, pixelSize / camera.getFrustumNear(), 0f, 0f);
        }
        SunShadowTiles finer = view.finer;
        if (finer != null) {
            view.reader.use();
            finer.beginFrame(camera, cascades, data[8].y, data[8].z, end);
            while (view.reader.poll()) {
                finer.require(view.reader);
            }
        }
        view.casters.update(viewPort, renderManager, cascades, cachingStaticObjects, finer);
        cascades.setDepthRange(view.casters.nearest);
        cascades.write(data);
        if (finer != null) {
            finer.endFrame();
        }
        renderedTiles = finer == null ? 0 : finer.getPlannedCount();
        tileCount = finer == null ? 0 : finer.getPlacedCount();

        data[0].w = FastMath.tan(sunAngle * 0.5f * FastMath.DEG_TO_RAD);
        data[3].set(cascadeCount, end, 10f / end, getMapSize());
        findOutdatedTiles(view);
    }

    /**
     * Finds the cascades that have to be rendered again.
     */
    private void findOutdatedTiles(View view) {
        view.tiles.checkContents();
        view.stillTiles.checkContents();
        for (int i = 0; i < cascadeCount; i++) {
            Tiles still = view.stillTiles;
            double[] placement = new double[ShadowCascades.PLACEMENT_SIZE];
            view.cascades.getPlacement(i, placement);
            if (!Arrays.equals(placement, still.placements[i]) || still.states[i] != view.casters.stillState[i]) {
                still.placements[i] = placement;
                still.states[i] = view.casters.stillState[i];
                still.outdated[i] = true;
            }
            boolean moving = view.casters.moving[i].size() > 0;
            view.tiles.outdated[i] |= !cachingStaticObjects || still.outdated[i] || moving || view.hadMoving[i];
            view.hadMoving[i] = moving;
        }
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        View view = views.computeIfAbsent(builder.getViewPort(), key -> new View());
        view.height = builder.getHeight();
        TextureDesc desc = TextureDesc.fixed(getDepthFormat(), getMapSize() * ShadowCascades.getColumns(cascadeCount),
                getMapSize() * ShadowCascades.getRows(cascadeCount));
        FrameTexture map = builder.createPersistentTexture("Sun shadow maps", desc);
        FrameTexture still = null;
        if (cachingStaticObjects) {
            still = builder.createPersistentTexture("Static sun shadow maps", desc);
            builder.addPass("Static sun shadow maps").write(still)
                    .onlyIf(() -> light.isEnabled() && view.stillTiles.isAnyOutdated(cascadeCount))
                    .execute(context -> renderTiles(context, view, view.stillTiles, view.casters.still, null));
        }
        FrameTexture background = still;
        FramePass mapPass = builder.addPass("Sun shadow maps").write(map)
                .onlyIf(() -> light.isEnabled() && view.tiles.isAnyOutdated(cascadeCount))
                .execute(context -> renderTiles(context, view, view.tiles, view.casters.moving, background));
        if (background != null) {
            mapPass.read(background);
        }
        SunShadows shadows = new SunShadows(light, map, view.data,
                builder.find(FrameKeys.SUN_LIGHT_MAP));
        builder.publish(FrameKeys.SUN_SHADOWS, shadows);
        if (creatingMask && builder.find(FrameKeys.GBUFFER_OBJECTS) != null) {
            buildMask(builder, shadows, view);
        } else {
            removeFinerParts(view);
        }
    }

    private void removeFinerParts(View view) {
        if (view.finer != null) {
            view.finer.dispose();
            view.finer = null;
        }
        if (view.reader != null) {
            view.reader.close();
        }
    }

    /**
     * Renders finer parts, and finds out which ones the next frames need.
     *
     * @return the map with the parts, or null
     */
    private FrameTexture addFinerParts(FrameGraphBuilder builder, View view) {
        Set<Caps> caps = renderManager.getRenderer().getCaps();
        if (tiled && caps.contains(Caps.FloatTexture) && caps.contains(Caps.FloatColorBufferRGBA)) {
            if (view.reader == null) {
                view.reader = points.new Reader();
            }
            view.reader.observe(builder);
        }
        if (!tiled || view.reader == null || !view.reader.isReading()) {
            removeFinerParts(view);
            return null;
        }
        if (view.finer == null) {
            view.finer = new SunShadowTiles();
        }
        SunShadowTiles finer = view.finer;
        FrameTexture map = builder.createPersistentTexture("Finer sun shadow maps",
                TextureDesc.fixed(getDepthFormat(), SunShadowTiles.MAP_SIZE, SunShadowTiles.MAP_SIZE));
        builder.addPass("Finer sun shadow maps").write(map).onlyIf(() -> finer.getPlannedCount() > 0)
                .execute(context -> {
                    casterRenderer.begin(context);
                    try {
                        finer.render(context.getFrameBuffer().getDepthTarget().getTexture(), casterRenderer);
                    } finally {
                        casterRenderer.end();
                    }
                });
        return map;
    }

    private Format getDepthFormat() {
        return renderManager.getRenderer().getCaps().contains(Caps.FloatDepthBuffer)
                ? Format.Depth32F : Format.Depth24;
    }

    private void buildMask(FrameGraphBuilder builder, SunShadows shadows, View view) {
        FrameTexture previous = builder.find(FrameKeys.SHADOW_MASK);
        Light[] previousLights = previous == null ? new Light[0] : builder.get(FrameKeys.SHADOW_LIGHTS);
        int channel = previousLights.length;
        if (channel > 3) {
            // All channels are taken.
            removeFinerParts(view);
            return;
        }
        FrameTexture finerMap = addFinerParts(builder, view);
        FrameTexture mask = builder.createTexture("Sun shadow mask",
                TextureDesc.screen(Format.RGBA8).withLinearFilter(false));
        FramePass pass = builder.addPass("Sun shadow mask").write(mask).fullscreen(maskMaterial)
                .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH))
                .texture("Normals", builder.get(FrameKeys.NORMALS))
                .param("Channel", channel)
                .lights(this::updateMaskMaterial);
        shadows.bind(pass);
        if (finerMap != null) {
            SunShadowTiles finer = view.finer;
            pass.texture("SunTileMap", finerMap).param("SunTileData", finer.data)
                    .prepare(context -> maskMaterial.setTexture("SunTileTable", finer.table.texture));
        } else {
            maskMaterial.clearParam("SunTileMap");
        }
        if (previous != null) {
            pass.texture("PreviousMask", previous);
        }
        SubsurfaceProfiles subsurface = builder.find(FrameKeys.SUBSURFACE_PROFILES);
        if (subsurface != null) {
            subsurface.bind(pass).texture("GBufferMaterial", builder.get(FrameKeys.GBUFFER_MATERIAL));
        } else {
            maskMaterial.clearParam(SubsurfaceProfiles.DATA_PARAM);
        }
        Light[] lights = Arrays.copyOf(previousLights, channel + 1);
        lights[channel] = light;
        builder.publish(FrameKeys.SHADOW_MASK, mask);
        builder.publish(FrameKeys.SHADOW_LIGHTS, lights);
    }

    private LightList updateMaskMaterial(PassContext context) {
        Camera camera = context.getCamera();
        camera.getViewMatrix().invert(viewToWorld);
        maskMaterial.setMatrix4("ViewToWorld", viewToWorld);
        maskMaterial.setFloat("ContactShadowLength", contactShadowLength);
        noLights.clear();
        return noLights;
    }

    /**
     * Renders the cascades that are outdated.
     *
     * @param background what to draw the objects on, or null for an empty map
     */
    private void renderTiles(PassContext context, View view, Tiles tiles, GeometryList[] casters,
            FrameTexture background) {
        tiles.setTexture(context.getFrameBuffer().getDepthTarget().getTexture());
        if (!light.isEnabled()) {
            // The texture is new, but nothing reads it.
            return;
        }
        Texture backgroundTexture = background == null ? null : context.getTexture(background);
        casterRenderer.begin(context);
        try {
            for (int i = 0; i < cascadeCount; i++) {
                if (tiles.outdated[i]) {
                    casterRenderer.render(view.cascades.cameras[i], casters[i], backgroundTexture);
                    tiles.outdated[i] = false;
                }
            }
        } finally {
            casterRenderer.end();
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        // While it was off, changes of the objects were not seen.
        refreshStaticObjects();
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        views.values().forEach(this::removeFinerParts);
        views.clear();
        points.dispose();
        casterRenderer = null;
        maskMaterial = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(light, "light", null);
        oc.write(mapSize, "mapSize", 0);
        oc.write(cascadeCount, "cascadeCount", SunShadows.MAX_CASCADES);
        oc.write(distance, "distance", 200f);
        oc.write(splitLambda, "splitLambda", 0.85f);
        oc.write(sunAngle, "sunAngle", 0.53f);
        oc.write(maxSoftness, "maxSoftness", 1f);
        oc.write(contactShadowLength, "contactShadowLength", 0.2f);
        oc.write(cachingStaticObjects, "cachingStaticObjects", false);
        oc.write(creatingMask, "creatingMask", true);
        oc.write(tiled, "tiled", false);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        light = (DirectionalLight) ic.readSavable("light", null);
        mapSize = ic.readInt("mapSize", 0);
        cascadeCount = ic.readInt("cascadeCount", SunShadows.MAX_CASCADES);
        distance = ic.readFloat("distance", 200f);
        splitLambda = ic.readFloat("splitLambda", 0.85f);
        sunAngle = ic.readFloat("sunAngle", 0.53f);
        maxSoftness = ic.readFloat("maxSoftness", 1f);
        contactShadowLength = ic.readFloat("contactShadowLength", 0.2f);
        cachingStaticObjects = ic.readBoolean("cachingStaticObjects", false);
        creatingMask = ic.readBoolean("creatingMask", true);
        tiled = ic.readBoolean("tiled", false);
    }
}
