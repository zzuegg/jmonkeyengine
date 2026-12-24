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
import com.jme3.light.AmbientLight;
import com.jme3.light.AreaLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.IlluminationGrid;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Light that bounces from surface to surface, for suns, lamps, skies and objects that can
 * all move. Nothing has to be prepared, and no special hardware is needed. For
 * {@link com.jme3.renderer.framegraph.RenderSlots#GLOBAL_ILLUMINATION}:
 * <pre>
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
 * graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ProbeGlobalIllumination());
 * </pre>
 * <p>
 * It keeps a grid of light probes around the camera, in several sizes. Each probe remembers
 * the surfaces that it sees, and their light is computed again all the time. Objects are
 * only drawn around a few probes per frame: those that are new because the camera has moved,
 * and those that see something move. Reactions to lights are therefore faster than those to
 * objects. There is no noise.
 * <p>
 * What it does:
 * <ul>
 * <li>All opaque objects reflect light, whatever their shadow mode, and also those
 * outside of the view. Materials without a technique named "GBuffer" are simplified to a
 * color and a texture. Transparent objects let all light through.</li>
 * <li>Objects with glowing materials light their surroundings.</li>
 * <li>Where nothing is in the way, the light of the sky arrives. That is what is in the sky
 * bucket, else the light probe of the scene, else the background color. An ambient light
 * dims it, as it dims light probes. It does not reach closed rooms.</li>
 * <li>The brightest directional light and the 64 most important lamps have shadows, whether
 * or not their direct light has. Other directional lights bounce from all surfaces. An area
 * light counts as a lamp, with a shadow as sharp as if it came from its center.</li>
 * <li>Suns, ambient lights and light probes of a node with less than half of the objects are
 * ignored. Lamps light all objects, whatever node they belong to.</li>
 * <li>{@link DeferredLighting}, {@link ForwardLighting}, {@link ForwardPlusLighting} and
 * {@link ForwardTransparency} show the light. What they draw forward needs a material with the
 * parameters in GlobalIllumination.glsllib, like PBRLighting and Lighting, and enough free
 * textures. Other objects look the same as without this technique.</li>
 * </ul>
 * Walls should be at least a fifth as thick as {@link #setSpacing(float)}, or light may come
 * through.
 */
public class ProbeGlobalIllumination extends RenderTechnique {

    private static final int LIGHT_TILE = 8;
    private static final int DISTANCE_TILE = 16;
    private static final int SKY_SIZE = 32;
    /** How many frames pass before the sky is drawn again. */
    private static final int SKY_INTERVAL = 8;
    /** The part of a frame for lamps. */
    private static final int LAMP_SHARE = 4;
    private static final int LAMP_TEXELS = 5;
    private static final int LAMP_VALUES = LAMP_TEXELS * 4;
    private static final ColorRGBA BLACK = new ColorRGBA(0f, 0f, 0f, 0f);

    /** The probes of a view port. */
    private static final class View {
        final ProbeLevels levels;
        final ProbeBatch batch;
        final ProbeLamps lamps;
        final ProbeSunShadows sunShadows;
        final ProbeScene scene = new ProbeScene();
        final float maxDistance;
        /** When the light of a tile was computed, in seconds, or negative. */
        final double[] lightTime;
        /** Which tiles come next. */
        int step;
        int cursor;
        double time;
        long frame;
        Texture texture;
        boolean skyRendered;

        View(ProbeLevels levels, ProbeBatch batch) {
            this.levels = levels;
            this.batch = batch;
            lamps = new ProbeLamps(levels.tilesPerLevel * levels.levels);
            double last = levels.getSpacing(levels.levels - 1);
            int widest = Math.max(levels.countX, Math.max(levels.countY, levels.countZ));
            maxDistance = (float) (last * widest * 2);
            sunShadows = new ProbeSunShadows(levels.levels, levels.getSpacing(0) * widest * 0.5);
            lightTime = new double[levels.tilesPerLevel * levels.levels];
            Arrays.fill(lightTime, -1);
        }

        void reset() {
            levels.reset();
            sunShadows.reset();
            lamps.reset();
            skyRendered = false;
        }
    }

    private int countX = 16;
    private int countY = 8;
    private int countZ = 16;
    private int levelCount = 4;
    private float spacing = 1f;
    private float intensity = 1f;
    private Vector3f center;
    private float reactionTime = 0.1f;
    /** 0 to choose it by the quality. */
    private int probesPerFrame;
    /** 0 to choose it by the quality. */
    private int drawCallsPerFrame;
    /** 0 to choose it by the quality. */
    private int litProbesPerFrame;
    private float smallestObject;
    private Predicate<Geometry> filter;

    private final Map<ViewPort, View> views = new WeakHashMap<>();
    private final TileMesh mesh = new TileMesh();
    private final RasterProbeSource rasterSource = new RasterProbeSource();
    private ProbeSource preferredSource;
    private ProbeSource source;
    private final DataTexture lamps = new DataTexture(Format.RGBA32F, 4, LAMP_TEXELS);
    private final List<Light> foundLamps = new ArrayList<>();
    /** The tiles whose light is computed in this frame. */
    private int[] litTiles = new int[0];
    private int litCount;
    private final List<Light> lights = new ArrayList<>();
    private final LightList noLights = new LightList(new Geometry("Probe sky"));
    private final Camera[] skyCameras = new Camera[6];
    private Material distanceMaterial;
    private Material lightMaterial;
    private Material irradianceMaterial;
    private Material skyMaterial;
    private Material shadowMaterial;
    private RenderManager renderManager;
    private AssetManager assetManager;

    public float getSpacing() {
        return spacing;
    }

    /**
     * Sets the distance between the probes closest to the camera. Each further level doubles
     * it. Choose about half the size of the smallest room.
     *
     * @param spacing the distance in world units (greater than 0, default=1)
     */
    public void setSpacing(float spacing) {
        if (!(spacing > 0f)) {
            throw new IllegalArgumentException("spacing must be greater than 0: " + spacing);
        }
        this.spacing = spacing;
        restart();
    }

    public int getLevels() {
        return levelCount;
    }

    /**
     * Sets how many grids there are. Each one covers twice the distance of the one before,
     * with the same number of probes.
     *
     * @param levels 1 to {@value IlluminationGrid#MAX_LEVELS} (default=4)
     */
    public void setLevels(int levels) {
        if (levels < 1 || levels > IlluminationGrid.MAX_LEVELS) {
            throw new IllegalArgumentException("the number of levels must be 1 to "
                    + IlluminationGrid.MAX_LEVELS + ": " + levels);
        }
        checkSize(countX, countY, countZ, levels);
        this.levelCount = levels;
        restart();
    }

    /**
     * Sets the number of probes of each level. More of them light a larger area with the
     * same detail.
     *
     * @param x the number from west to east (even, at least 4, default=16)
     * @param y the number from bottom to top (even, at least 4, default=8). At most 128
     *     together with x.
     * @param z the number from north to south (even, at least 4, default=16). At most 128
     *     together with the number of levels.
     */
    public void setProbeCount(int x, int y, int z) {
        checkSize(x, y, z, levelCount);
        countX = x;
        countY = y;
        countZ = z;
        restart();
    }

    private static void checkSize(int x, int y, int z, int levels) {
        if (x < 4 || y < 4 || z < 4 || x % 2 + y % 2 + z % 2 > 0) {
            throw new IllegalArgumentException("the numbers of probes must be even and at least 4: "
                    + x + " x " + y + " x " + z);
        }
        // The largest textures that all hardware supports are 2048 wide.
        if (x * y > 128 || z * levels > 128) {
            throw new IllegalArgumentException("too many probes: " + x + " x " + y + " x " + z + " in "
                    + levels + " levels");
        }
    }

    public float getIntensity() {
        return intensity;
    }

    /**
     * Makes the bounced light brighter or darker than it really is.
     *
     * @param intensity the factor (at least 0, default=1)
     */
    public void setIntensity(float intensity) {
        if (!(intensity >= 0f)) {
            throw new IllegalArgumentException("intensity must be at least 0: " + intensity);
        }
        this.intensity = intensity;
    }

    /**
     * Returns the middle of the grid.
     *
     * @return the pre-existing position, or null for the camera
     */
    public Vector3f getCenter() {
        return center;
    }

    /**
     * Moves the grid away from the camera. The grid only lights what is inside of it, so for a
     * camera high above the ground, use the place that it looks at. Move it along in each frame.
     *
     * @param center the position in the world (alias created), or null for the camera
     *     (default=null)
     */
    public void setCenter(Vector3f center) {
        this.center = center;
    }

    public float getReactionTime() {
        return reactionTime;
    }

    /**
     * Sets how fast the bounced light follows when lights change. After this time, about
     * two thirds of a change are visible.
     *
     * @param seconds the time in seconds (at least 0, default=0.1)
     */
    public void setReactionTime(float seconds) {
        if (!(seconds >= 0f)) {
            throw new IllegalArgumentException("time must be at least 0: " + seconds);
        }
        this.reactionTime = seconds;
    }

    @Override
    protected void qualityChanged() {
        if (probesPerFrame == 0) {
            restart();
        }
    }

    public int getProbesPerFrame() {
        return probesPerFrame > 0 ? probesPerFrame : byQuality(16, 32, 48, 64);
    }

    /**
     * Limits around how many probes the scene is drawn in a frame. More react faster to
     * moving objects and a fast camera, for more work. A change starts the bounced light from
     * nothing, also one of the quality if this was not set.
     *
     * @param probes 1 to 320 (default=32, or by the quality)
     * @see #setDrawCallsPerFrame(int)
     */
    public void setProbesPerFrame(int probes) {
        if (probes < 1 || probes > 320) {
            throw new IllegalArgumentException("the number of probes must be 1 to 320: " + probes);
        }
        this.probesPerFrame = probes;
        restart();
    }

    public int getDrawCallsPerFrame() {
        return drawCallsPerFrame > 0 ? drawCallsPerFrame : byQuality(200, 400, 600, 1000);
    }

    /**
     * Limits how many objects are drawn for probes in a frame. If the scene has many
     * objects, fewer probes than {@link #setProbesPerFrame(int)} are drawn, but at
     * least one.
     *
     * @param drawCalls the number of objects (at least 1, default=400, or by the quality)
     */
    public void setDrawCallsPerFrame(int drawCalls) {
        if (drawCalls < 1) {
            throw new IllegalArgumentException("the number of draw calls must be at least 1: " + drawCalls);
        }
        this.drawCallsPerFrame = drawCalls;
    }

    public float getSmallestObject() {
        return smallestObject;
    }

    /**
     * Sets which geometries are too small to reflect light. They still receive it. In scenes
     * with many plants, small props or small moving objects this saves most of the work, so that
     * the light is complete much sooner. Of instanced geometries the largest instance counts.
     * Glowing geometries always give light: those with the material parameters Emissive or
     * EmissiveMap and a brightness of at least 0.5, and unlit ones with a Color.
     * <p>
     * Each geometry is measured alone, so a house of many small parts can disappear as a whole.
     * Join its parts, or choose a smaller radius.
     *
     * @param radius the radius of the bounds in world units (at least 0, default=0)
     */
    public void setSmallestObject(float radius) {
        if (!(radius >= 0f)) {
            throw new IllegalArgumentException("the radius must be at least 0: " + radius);
        }
        this.smallestObject = radius;
    }

    public Predicate<Geometry> getFilter() {
        return filter;
    }

    /**
     * Sets which geometries reflect light. The others only receive it. For example, if there is
     * a detailed and a simple model for the same tree, one of them is enough. Of instanced
     * geometries the filter gets the {@link com.jme3.scene.instancing.InstancedGeometry}. It is
     * asked in each frame, and is not saved with the technique.
     *
     * @param filter returns false for those that are left out, or null for all (default=null)
     */
    public void setFilter(Predicate<Geometry> filter) {
        this.filter = filter;
    }

    public int getLitProbesPerFrame() {
        return litProbesPerFrame > 0 ? litProbesPerFrame : byQuality(1024, 2048, 4096, 8192);
    }

    /**
     * Limits for how many probes the light is computed in a frame, with 256 pixels for each
     * probe. Fewer react slower to changing lights, for less work on the graphics card.
     *
     * @param probes the number of probes (at least 1, default=2048, or by the quality)
     */
    public void setLitProbesPerFrame(int probes) {
        if (probes < 1) {
            throw new IllegalArgumentException("the number of probes must be at least 1: " + probes);
        }
        this.litProbesPerFrame = probes;
    }

    /**
     * Selects how probes find the surfaces around them.
     *
     * @param source the source, or null to draw the scene. That is also what happens if the
     *     hardware does not support the source. (alias created)
     */
    public void setSource(ProbeSource source) {
        this.preferredSource = source;
        if (renderManager != null) {
            chooseSource();
        }
        restart();
    }

    /**
     * Returns how many probes close to objects still have to be drawn, because they are new
     * or something has moved. When it is 0 after loading a level, the light is complete.
     *
     * @param viewPort the view port (not null)
     * @return the number of probes, or -1 if the view port was not rendered yet
     */
    public int getWaitingProbes(ViewPort viewPort) {
        View view = views.get(viewPort);
        return view == null || view.frame == 0 ? -1 : view.levels.countWaiting();
    }

    /**
     * Looks at all surfaces again over the next frames. Not needed when objects move, but
     * for changes that can't be noticed, such as another color of a material. Without
     * this, they take a while.
     */
    public void refresh() {
        for (View view : views.values()) {
            view.levels.refresh();
        }
    }

    private void restart() {
        views.clear();
        invalidate();
    }

    private void chooseSource() {
        ProbeSource old = source;
        ProbeSource next = preferredSource != null && preferredSource.isSupported(renderManager.getRenderer())
                ? preferredSource : rasterSource;
        if (old != next) {
            if (old != null) {
                old.cleanup();
            }
            next.initialize(assetManager, renderManager);
            source = next;
        }
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return GBufferGeometry.isGBufferSupported(renderer)
                && renderer.getCaps().contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.assetManager = assetManager;
        this.renderManager = renderManager;
        distanceMaterial = load("ProbeDistance");
        lightMaterial = load("ProbeLight");
        irradianceMaterial = load("ProbeIrradiance");
        // Mixes new light with that of earlier frames.
        irradianceMaterial.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
        skyMaterial = load("ProbeSky");
        shadowMaterial = new Material(assetManager, "Common/MatDefs/Shadow/PreShadow.j3md");
        for (int i = 0; i < 6; i++) {
            skyCameras[i] = RasterProbeSource.createCamera(i);
            skyCameras[i].setFrustumPerspective(90f, 1f, 0.1f, 1000f);
            skyCameras[i].setViewPort(i / 6f, (i + 1) / 6f, 0f, 1f);
        }
        chooseSource();
    }

    private Material load(String name) {
        Material material = new Material(assetManager, "Common/MatDefs/FrameGraph/" + name + ".j3md");
        RasterProbeSource.disableDepth(material);
        return material;
    }

    private View getView(ViewPort viewPort) {
        return views.computeIfAbsent(viewPort, key -> {
            ProbeLevels levels = new ProbeLevels(countX, countY, countZ, levelCount, spacing, getProbesPerFrame());
            return new View(levels, new ProbeBatch(getProbesPerFrame(), levels.getColumns()));
        });
    }

    private void updateLevels(ProbeLevels levels, ViewPort viewPort) {
        Camera camera = viewPort.getCamera();
        levels.update(camera.getLocation(), camera.getDirection(), getCenter(viewPort));
    }

    private Vector3f getCenter(ViewPort viewPort) {
        return center == null ? viewPort.getCamera().getLocation() : center;
    }

    @Override
    protected void preFrame(ViewPort viewPort, float tpf) {
        getView(viewPort).time += tpf;
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        View view = getView(viewPort);
        if (view.texture != null && view.texture.getImage().getId() == -1) {
            // For example after the display was restarted.
            view.texture = null;
            view.reset();
        }
        view.frame++;
        view.scene.smallestObject = smallestObject;
        view.scene.filter = filter;
        view.scene.update(viewPort);
        updateLevels(view.levels, viewPort);
        view.levels.data[1].w = intensity;
        view.levels.updateRelevant(view.scene);
        view.levels.markOutdated(view.scene.changes);
        view.batch.clear(view.maxDistance);
        lights.clear();
        lights.addAll(view.scene.lights);
        findLamps(viewPort.getCamera().getLocation());
        view.lamps.update(foundLamps, view.scene.changes);
        if (view.frame % 2 == 0) {
            // Not always first, because the draw calls may end after a single one.
            view.lamps.select(view.batch, Math.max(1, getProbesPerFrame() / LAMP_SHARE));
        }
        view.levels.select(view.batch, 1);
        rasterSource.setScene(view.scene);
        rasterSource.setMaxDrawCalls(getDrawCallsPerFrame());
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        View view = getView(builder.getViewPort());
        ProbeLevels levels = view.levels;
        int columns = levels.getColumns();
        int rows = levels.getRows();
        int width = columns * ProbeBatch.TILE_SIZE;
        int height = rows * ProbeBatch.TILE_SIZE;
        FrameTexture color = builder.createPersistentTexture("Probe color", nearest(Format.RGBA8, width, height));
        FrameTexture normal = builder.createPersistentTexture("Probe normal", nearest(Format.RG16F, width, height));
        FrameTexture emission = builder.createPersistentTexture("Probe emission",
                nearest(Format.RGB111110F, width, height));
        FrameTexture surfaceDistance = builder.createPersistentTexture("Probe surface distance",
                nearest(Format.R16F, width, height));
        FrameTexture distance = builder.createPersistentTexture("Probe distance",
                TextureDesc.fixed(Format.RG16F, columns * DISTANCE_TILE, rows * DISTANCE_TILE));
        FrameTexture irradiance = builder.createPersistentTexture("Probe light",
                TextureDesc.fixed(Format.RGBA16F, columns * LIGHT_TILE, rows * LIGHT_TILE));
        FrameTexture sunMap = builder.createPersistentTexture("Probe sun shadows", TextureDesc.fixed(Format.Depth24,
                2 * ProbeSunShadows.MAP_SIZE, ProbeSunShadows.getRows(levels.levels) * ProbeSunShadows.MAP_SIZE));
        FrameTexture sky = builder.createPersistentTexture("Probe sky",
                TextureDesc.fixed(Format.RGB111110F, SKY_SIZE, SKY_SIZE));
        FrameTexture skyViews = builder.createTexture("Probe sky views",
                nearest(Format.RGB111110F, 6 * RasterProbeSource.FACE_SIZE, RasterProbeSource.FACE_SIZE));
        FrameTexture skyDepth = builder.createTexture("Probe sky depth",
                TextureDesc.fixed(Format.Depth24, 6 * RasterProbeSource.FACE_SIZE, RasterProbeSource.FACE_SIZE));
        FrameTexture radiance = builder.createTexture("Probe radiance",
                TextureDesc.fixed(Format.RGB111110F, width, height));

        view.batch.setTargets(color, normal, emission, surfaceDistance);
        source.build(builder, view.batch);

        builder.addPass("Probe distances").modify(distance).read(surfaceDistance).execute(context -> {
            distanceMaterial.setTexture("Distances", context.getTexture(surfaceDistance));
            updateDistances(context, view);
        });
        builder.addPass("Probe sun shadows").modify(sunMap).execute(context -> renderSunShadows(context, view));
        builder.addPass("Probe sky views").write(skyViews, BLACK).clearDepth(skyDepth)
                .execute(context -> renderSky(context, view));
        builder.addPass("Probe sky").modify(sky).read(skyViews).execute(context -> {
            if (isSkyOutdated(view)) {
                skyMaterial.setTexture("Texture", context.getTexture(skyViews));
                context.drawFullscreen(skyMaterial);
                view.skyRendered = true;
            }
        });
        builder.addPass("Clear probe light").modify(irradiance).execute(context -> {
            // Tiles that now belong to another place.
            for (int i = 0; i < levels.movedCount; i++) {
                addTile(levels, levels.moved[i], LIGHT_TILE, -1f);
            }
            mesh.render(irradianceMaterial, context.getRenderManager());
        });
        builder.addPass("Probe radiance").write(radiance)
                .read(color).read(normal).read(emission).read(surfaceDistance)
                .read(distance).read(irradiance).read(sunMap).read(sky)
                .execute(context -> {
                    Material material = lightMaterial;
                    material.setTexture("SurfaceColor", context.getTexture(color));
                    material.setTexture("SurfaceNormal", context.getTexture(normal));
                    material.setTexture("SurfaceEmission", context.getTexture(emission));
                    material.setTexture("SurfaceDistance", context.getTexture(surfaceDistance));
                    material.setTexture(IlluminationGrid.LIGHT_PARAM, context.getTexture(irradiance));
                    material.setTexture(IlluminationGrid.DISTANCE_PARAM, context.getTexture(distance));
                    material.setTexture("SunShadowMap", context.getTexture(sunMap));
                    material.setTexture("SkyMap", context.getTexture(sky));
                    material.setParam(IlluminationGrid.DATA_PARAM, levels.data);
                    chooseLitTiles(view);
                    updateLights(context, view);
                    addLitTiles(view, ProbeBatch.TILE_SIZE);
                    mesh.render(material, context.getRenderManager());
                });
        builder.addPass("Probe light").modify(irradiance).read(radiance).execute(context -> {
            irradianceMaterial.setTexture("Radiance", context.getTexture(radiance));
            irradianceMaterial.setVector2("TexelSize", new Vector2f(1f / width, 1f / height));
            integrateLight(context, view);
        });
        builder.publish(FrameKeys.GLOBAL_ILLUMINATION, new IlluminationGrid(irradiance, distance, levels.data));
    }

    private static TextureDesc nearest(Format format, int width, int height) {
        return TextureDesc.fixed(format, width, height).withLinearFilter(false);
    }

    private void updateDistances(PassContext context, View view) {
        ProbeLevels levels = view.levels;
        Texture target = context.getFrameBuffer().getColorTarget().getTexture();
        if (view.texture != target) {
            if (view.texture != null) {
                // The textures are new, so what was captured in earlier frames is gone.
                view.reset();
                updateLevels(levels, context.getViewPort());
            }
            view.texture = target;
        }
        for (int i = 0; i < levels.movedCount; i++) {
            addTile(levels, levels.moved[i], DISTANCE_TILE, 0f);
            view.lightTime[levels.moved[i]] = -1;
        }
        mesh.render(distanceMaterial, context.getRenderManager());
        levels.markCaptured(view.batch);
        for (int i = 0; i < view.batch.size(); i++) {
            int tile = view.batch.tiles[i];
            float reach;
            if (view.lamps.isLamp(tile)) {
                view.lamps.markCaptured(tile, view.batch.getPosition(i));
                reach = view.lamps.getTileRange(tile);
            } else {
                // Farther than any place that reads it.
                reach = (float) levels.getSpacing(tile / levels.tilesPerLevel) * 2.6f;
            }
            addTile(levels, tile, DISTANCE_TILE, reach);
        }
        mesh.render(distanceMaterial, context.getRenderManager());
    }

    /** Adds a tile whose values are its own column and row. */
    private void addTile(ProbeLevels levels, int tile, int size, float value) {
        int columns = levels.getColumns();
        double width = 1.0 / columns;
        double height = 1.0 / levels.getRows();
        mesh.add(tile % columns * width, tile / columns * height, width, height, size,
                tile % columns, tile / columns, 0f, value);
    }

    private void renderSunShadows(PassContext context, View view) {
        lights.clear();
        lights.addAll(view.scene.lights);
        DirectionalLight sun = findSun();
        if (sun != null) {
            view.sunShadows.render(context, view.scene, sun.getDirection(),
                    getCenter(context.getViewPort()), shadowMaterial);
        }
    }

    private static float getBrightness(Light light) {
        ColorRGBA color = light.getColor();
        return color.r * 0.2126f + color.g * 0.7152f + color.b * 0.0722f;
    }

    private DirectionalLight findSun() {
        DirectionalLight sun = null;
        for (int i = 0; i < lights.size(); i++) {
            Light light = lights.get(i);
            if (light instanceof DirectionalLight && getBrightness(light) > 0f
                    && (sun == null || getBrightness(light) > getBrightness(sun))) {
                sun = (DirectionalLight) light;
            }
        }
        return sun;
    }

    private boolean isSkyOutdated(View view) {
        return !view.scene.sky.isEmpty() && (!view.skyRendered || view.frame % SKY_INTERVAL == 0);
    }

    private void renderSky(PassContext context, View view) {
        if (!isSkyOutdated(view)) {
            return;
        }
        RenderManager rm = context.getRenderManager();
        for (Camera camera : skyCameras) {
            camera.setLocation(context.getViewPort().getCamera().getLocation());
            rm.setCamera(camera, false, context.getWidth(), context.getHeight());
            for (int i = 0; i < view.scene.sky.size(); i++) {
                noLights.clear();
                rm.renderGeometry(view.scene.sky.get(i), noLights);
            }
        }
    }

    private void updateLights(PassContext context, View view) {
        Vector3f camera = context.getViewPort().getCamera().getLocation();
        DirectionalLight sun = findSun();
        Vector3f skyColor = new Vector3f(1f, 1f, 1f);
        LightProbe probe = null;
        boolean ambient = false;
        Vector3f ambientColor = new Vector3f();
        for (int i = 0; i < lights.size(); i++) {
            Light light = lights.get(i);
            if (light instanceof AmbientLight) {
                ambient = true;
                ambientColor.addLocal(light.getColor().r, light.getColor().g, light.getColor().b);
            } else if (light instanceof LightProbe) {
                LightProbe candidate = (LightProbe) light;
                if (candidate.isReady() && (probe == null
                        || candidate.getArea().getRadius() > probe.getArea().getRadius())) {
                    probe = candidate;
                }
            }
        }
        if (ambient) {
            skyColor.set(ambientColor);
        }
        int mode = 0;
        if (!view.scene.sky.isEmpty()) {
            mode = 1;
        } else if (probe != null) {
            mode = 2;
            lightMaterial.setParam("SkyCoefficients", probe.getShCoeffs());
        } else {
            ColorRGBA background = context.getViewPort().getBackgroundColor();
            skyColor.multLocal(background.r, background.g, background.b);
        }
        lightMaterial.setInt("SkyMode", mode);
        lightMaterial.setVector3("SkyColor", skyColor);

        lightMaterial.setVector3("SunDirection", sun == null ? Vector3f.UNIT_Y : sun.getDirection().normalize());
        lightMaterial.setVector3("SunColor", sun == null ? Vector3f.ZERO : toVector(sun.getColor()));
        lightMaterial.setParam("SunShadowAxes", view.sunShadows.getAxes(camera));
        lightMaterial.setVector3("SunShadowTiles", new Vector3f(2f,
                ProbeSunShadows.getRows(view.levels.levels), sun == null ? 0f : view.levels.levels));
        updateLamps(view, camera, sun);
    }

    private static Vector3f toVector(ColorRGBA color) {
        return new Vector3f(color.r, color.g, color.b);
    }

    /** Finds the lamps with a position that matter most. */
    private void findLamps(Vector3f camera) {
        foundLamps.clear();
        for (int i = 0; i < lights.size(); i++) {
            Light light = lights.get(i);
            if (ProbeLamps.isLamp(light) && getBrightness(light) > 0f) {
                foundLamps.add(light);
            }
        }
        if (foundLamps.size() > ProbeLamps.MAX_LAMPS) {
            foundLamps.sort(Comparator.comparingDouble(light -> -getImportance(light, camera)));
            foundLamps.subList(ProbeLamps.MAX_LAMPS, foundLamps.size()).clear();
        }
    }

    private void updateLamps(View view, Vector3f camera, DirectionalLight sun) {
        findLamps(camera);
        List<Light> found = foundLamps;
        for (int i = 0; i < lights.size(); i++) {
            Light light = lights.get(i);
            // Like more suns, without shadows.
            if (light instanceof DirectionalLight && light != sun && getBrightness(light) > 0f) {
                found.add(light);
            }
        }
        lamps.reserve(Math.max(1, found.size()) * LAMP_VALUES);
        float[] data = lamps.data;
        for (int i = 0; i < found.size(); i++) {
            Light light = found.get(i);
            int j = i * LAMP_VALUES;
            data[j] = light.getColor().r;
            data[j + 1] = light.getColor().g;
            data[j + 2] = light.getColor().b;
            data[j + 3] = light.getType().getId();
            Vector3f position;
            float range = 0f;
            Vector3f direction = Vector3f.ZERO;
            float angles = 0f;
            if (light instanceof DirectionalLight) {
                position = ((DirectionalLight) light).getDirection().normalize();
            } else if (light instanceof PointLight) {
                position = ((PointLight) light).getPosition().subtract(camera);
                range = ((PointLight) light).getInvRadius();
            } else if (light instanceof AreaLight) {
                AreaLight area = (AreaLight) light;
                position = area.getPosition().subtract(camera);
                range = area.getRange() > 0f ? 1f / area.getRange() : 0f;
                Vector3f right = area.getHalfWidth(new Vector3f());
                Vector3f up = area.getHalfHeight(new Vector3f());
                boolean isTube = area.getShape() == AreaLight.Shape.Tube;
                direction = isTube ? right.normalize() : right.cross(up).normalizeLocal();
                float size = right.length() * up.length();
                boolean isRound = area.getShape() == AreaLight.Shape.Disk || area.getShape() == AreaLight.Shape.Sphere;
                // The area that it shows to its front.
                angles = isRound ? FastMath.PI * size : 4f * size;
                data[j + 3] = getAreaKind(area);
                boolean isRectangle = area.getShape() == AreaLight.Shape.Rectangle;
                data[j + 16] = isRectangle ? FastMath.sqrt(right.lengthSquared() + up.lengthSquared())
                        : Math.max(right.length(), up.length());
            } else {
                SpotLight spot = (SpotLight) light;
                position = spot.getPosition().subtract(camera);
                range = spot.getInvSpotRange();
                direction = spot.getDirection().normalize();
                angles = spot.getPackedAngleCos();
            }
            data[j + 4] = position.x;
            data[j + 5] = position.y;
            data[j + 6] = position.z;
            data[j + 7] = range;
            data[j + 8] = direction.x;
            data[j + 9] = direction.y;
            data[j + 10] = direction.z;
            data[j + 11] = angles;
            int tile = view.lamps.getTile(light);
            data[j + 12] = tile;
            if (tile >= 0) {
                Vector3f place = view.lamps.getPlace(tile);
                data[j + 13] = place.x - camera.x;
                data[j + 14] = place.y - camera.y;
                data[j + 15] = place.z - camera.z;
                data[j + 17] = view.lamps.getTileRange(tile);
            }
        }
        lamps.upload(found.size() * LAMP_VALUES);
        lightMaterial.setTexture("LampTexture", lamps.texture);
        lightMaterial.setInt("LampCount", found.size());
    }

    /** Returns the number of the shape in the shader. */
    private static int getAreaKind(AreaLight light) {
        switch (light.getShape()) {
            case Sphere:
                return 5;
            case Tube:
                return 6;
            default:
                return light.isTwoSided() ? 4 : 3;
        }
    }

    private static float getImportance(Light light, Vector3f camera) {
        return getBrightness(light) / Math.max(1f, ProbeLamps.getPosition(light).distanceSquared(camera));
    }

    /**
     * Finds the tiles whose light is computed in this frame: all new ones, and the next in
     * turn. The first level is due every second time, the next one every fourth, and so on.
     */
    private void chooseLitTiles(View view) {
        ProbeLevels levels = view.levels;
        if (litTiles.length < view.lightTime.length) {
            litTiles = new int[view.lightTime.length];
        }
        litCount = 0;
        for (int i = 0; i < view.batch.size(); i++) {
            if (!view.lamps.isLamp(view.batch.tiles[i])) {
                litTiles[litCount++] = view.batch.tiles[i];
            }
        }
        int fresh = litCount;
        int visited = 0;
        while (visited < view.lightTime.length && litCount - fresh < getLitProbesPerFrame()) {
            int level = Math.min(Integer.numberOfTrailingZeros(view.step + 1), levels.levels - 1);
            int tile = level * levels.tilesPerLevel + view.cursor;
            visited++;
            if (levels.isCaptured(tile) && view.lightTime[tile] != view.time && !view.batch.contains(tile)) {
                litTiles[litCount++] = tile;
            }
            if (++view.cursor == levels.tilesPerLevel) {
                view.cursor = 0;
                view.step = (view.step + 1) % (1 << levels.levels - 1);
                if (litCount > fresh) {
                    // One level is enough for a frame.
                    break;
                }
            }
        }
    }

    private void addLitTiles(View view, int size) {
        for (int i = 0; i < litCount; i++) {
            view.levels.addTile(mesh, litTiles[i], size, 0f);
        }
    }

    private void integrateLight(PassContext context, View view) {
        for (int i = 0; i < litCount; i++) {
            int tile = litTiles[i];
            double last = view.lightTime[tile];
            float share = last < 0 || reactionTime == 0f ? 1f
                    : (float) (1 - Math.exp((last - view.time) / reactionTime));
            addTile(view.levels, tile, LIGHT_TILE, share);
            view.lightTime[tile] = view.time;
        }
        mesh.render(irradianceMaterial, context.getRenderManager());
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        if (source != null) {
            source.cleanup();
            source = null;
        }
        views.clear();
        lamps.dispose();
        lights.clear();
        distanceMaterial = null;
        lightMaterial = null;
        irradianceMaterial = null;
        skyMaterial = null;
        shadowMaterial = null;
        this.renderManager = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(countX, "countX", 16);
        oc.write(countY, "countY", 8);
        oc.write(countZ, "countZ", 16);
        oc.write(levelCount, "levels", 4);
        oc.write(spacing, "spacing", 1f);
        oc.write(intensity, "intensity", 1f);
        oc.write(center, "center", null);
        oc.write(reactionTime, "reactionTime", 0.1f);
        oc.write(probesPerFrame, "probesPerFrame", 0);
        oc.write(drawCallsPerFrame, "drawCallsPerFrame", 0);
        oc.write(litProbesPerFrame, "litProbesPerFrame", 0);
        oc.write(smallestObject, "smallestObject", 0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        countX = ic.readInt("countX", 16);
        countY = ic.readInt("countY", 8);
        countZ = ic.readInt("countZ", 16);
        levelCount = ic.readInt("levels", 4);
        spacing = ic.readFloat("spacing", 1f);
        intensity = ic.readFloat("intensity", 1f);
        center = (Vector3f) ic.readSavable("center", null);
        reactionTime = ic.readFloat("reactionTime", 0.1f);
        probesPerFrame = ic.readInt("probesPerFrame", 0);
        drawCallsPerFrame = ic.readInt("drawCallsPerFrame", 0);
        litProbesPerFrame = ic.readInt("litProbesPerFrame", 0);
        smallestObject = ic.readFloat("smallestObject", 0f);
    }
}
