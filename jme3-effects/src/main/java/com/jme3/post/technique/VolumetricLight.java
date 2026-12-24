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
package com.jme3.post.technique;

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.light.AmbientLight;
import com.jme3.light.AreaLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FogGrid;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.LampShadowMaps;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.SunShadows;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.ClusteredLights;
import com.jme3.shader.VarType;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.stream.Stream;

/**
 * Fog that the lights of the scene shine through, with beams of light where something casts
 * a shadow. Goes into {@link RenderSlots#VOLUMETRICS}:
 * <pre>
 * graph.setTechnique(RenderSlots.VOLUMETRICS, new VolumetricLight());
 * </pre>
 * The lights cast shadows into the fog if the graph has techniques for that in
 * {@link RenderSlots#SHADOWS}: one that publishes {@link FrameKeys#SUN_SHADOWS} for the sun, and
 * one that publishes {@link FrameKeys#LAMP_SHADOWS} for point, spot and area lights. All of these
 * lights, ambient light and light probes light it, wherever they are attached in the
 * scene. If there are light probes, ambient light changes their brightness, as in the material
 * PBRLighting.
 * <p>
 * The fog is the same everywhere ({@link #setDensity}), lies on the ground
 * ({@link #setHeightFog}), or is in some places of the scene ({@link FogVolume}). It ends at a
 * distance from the camera ({@link #setDistance}), and what is farther away looks as if it
 * was there. Transparent objects have fog too if their material supports it: Unshaded,
 * Lighting, PBRLighting and Particle do, except for glass that shows the scene behind it
 * ({@link com.jme3.renderer.framegraph.technique.OpaqueScene}). With scene processors in the
 * view port, objects in the translucent bucket have none. It is separate from the air of an atmosphere, so both can be used together.
 * <p>
 * The passes run right before {@link RenderSlots#TRANSPARENCY}, after the haze and the shadows
 * of an atmosphere. Clouds that are in the VOLUMETRICS slot cover the fog. Needs OpenGL 3.3 or OpenGL
 * ES 3.0 with floating point render targets.
 */
public class VolumetricLight extends RenderTechnique {

    /**
     * How fine the grid is that the fog is computed in.
     */
    public enum Quality {
        /** For slow or mobile hardware. */
        LOW(54, 32, 8, 2),
        /** The default. */
        MEDIUM(90, 64, 8, 4),
        /** For fast hardware. */
        HIGH(135, 128, 16, 4);

        private final int rows;
        private final int slices;
        private final int slicesPerRow;
        private final int shadowSamples;

        Quality(int rows, int slices, int slicesPerRow, int shadowSamples) {
            this.rows = rows;
            this.slices = slices;
            this.slicesPerRow = slicesPerRow;
            this.shadowSamples = shadowSamples;
        }
    }

    /** How a lamp was in the last frame. */
    private static final class LampState {
        final Vector3f position = new Vector3f();
        final Vector3f direction = new Vector3f();
        final ColorRGBA color = new ColorRGBA();
        /** Of a light with a size, from its center to the side and to the top. */
        final Vector3f halfWidth = new Vector3f();
        final Vector3f halfHeight = new Vector3f();
        AreaLight.Shape shape;
        boolean twoSided;
        float range;
        float angle;
        long frame;

        void set(Light light, long frame) {
            this.frame = frame;
            color.set(light.getColor());
            if (light instanceof SpotLight) {
                SpotLight spot = (SpotLight) light;
                position.set(spot.getPosition());
                direction.set(spot.getDirection());
                range = spot.getSpotRange();
                angle = spot.getPackedAngleCos();
            } else if (light instanceof AreaLight) {
                AreaLight area = (AreaLight) light;
                position.set(area.getPosition());
                area.getHalfWidth(halfWidth);
                area.getHalfHeight(halfHeight);
                shape = area.getShape();
                twoSided = area.isTwoSided();
                range = area.getRange();
                if (range <= 0f) {
                    // It has no end, but this far away fog gets less than a thousandth of the light.
                    float size = 4f * halfWidth.length() * halfHeight.length();
                    range = FastMath.sqrt(80f * size * Math.max(color.r, Math.max(color.g, color.b)));
                }
            } else {
                position.set(((PointLight) light).getPosition());
                range = ((PointLight) light).getRadius();
            }
        }

        boolean isSame(LampState other) {
            return position.equals(other.position) && direction.equals(other.direction)
                    && color.equals(other.color) && range == other.range && angle == other.angle
                    && halfWidth.equals(other.halfWidth) && halfHeight.equals(other.halfHeight)
                    && shape == other.shape && twoSided == other.twoSided;
        }
    }

    /** What is known about a view port. */
    private static final class View {
        final Vector4f[] data = Stream.generate(Vector4f::new).limit(FogGrid.DATA_LENGTH).toArray(Vector4f[]::new);
        final SceneLights sceneLights = new SceneLights();
        final List<Light> lights = new ArrayList<>();
        final List<FogVolume> volumes = new ArrayList<>();
        final Vector4f viewScaleOffset = new Vector4f();
        final Matrix3f worldToView = new Matrix3f();
        final Vector3f location = new Vector3f();
        // The last frame
        final Vector4f previousMapping = new Vector4f();
        final Vector4f previousViewScaleOffset = new Vector4f();
        final Matrix3f previousWorldToView = new Matrix3f();
        final Vector3f previousLocation = new Vector3f();
        final Matrix4f viewToPreviousView = new Matrix4f();
        final Map<Light, LampState> lamps = new IdentityHashMap<>();
        /**
         * Centers and radii of what changed lamps reach, in view space. The radius is negative
         * if only the shadows have changed.
         */
        final List<Vector4f> changes = new ArrayList<>();
        boolean known;
    }

    /** The last slice is about 90 times as deep as the first one. */
    private static final float GROWTH = 4.5f;
    private static final int MAX_VOLUMES = 64;
    /** Must match FogLight.frag. */
    private static final int VOLUME_ROWS = 5;
    private static final int MAX_SLICES = 128;
    /**
     * More changes than this are only followed as well as the history allows. Must match
     * FogCells.glsllib.
     */
    private static final int MAX_CHANGES = 16;
    /** How many frames it takes until the places in the cells repeat. */
    private static final int OFFSETS = 16;

    private final ColorRGBA color = new ColorRGBA(ColorRGBA.White);
    private float density = 0.01f;
    private float heightDensity;
    private float groundHeight;
    private float falloff = 5f;
    private float anisotropy = 0.5f;
    private float distance = 100f;
    private float seaLevel = Float.NEGATIVE_INFINITY;
    private Quality quality = Quality.MEDIUM;

    private Material lightMaterial;
    private Material blendMaterial;
    private Material sumMaterial;
    private Material applyMaterial;
    private ClusteredLights clusters;
    private Texture2D volumeTexture;
    private int maxTextureSize;
    private final Map<ViewPort, View> views = new WeakHashMap<>();
    private final Vector3f[] ambient = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
    private final Vector4f fog = new Vector4f();
    private final Vector3f heightFog = new Vector3f();
    private final Vector3f offset = new Vector3f();
    private final Matrix3f viewToWorld = new Matrix3f();

    /**
     * Returns the color of the fog.
     *
     * @return the part of the light that it scatters (a new color)
     */
    public ColorRGBA getColor() {
        return color.clone();
    }

    /**
     * Sets how much of the light that hits the fog is scattered, for each color. The rest is
     * lost.
     *
     * @param color the color, from 0 to 1. Alpha is ignored. (not null, unaffected, default
     *     white)
     */
    public void setColor(ColorRGBA color) {
        this.color.set(color);
    }

    public float getDensity() {
        return density;
    }

    /**
     * Sets how thick the fog is that is everywhere. The light of an object gets down to 37% on
     * a way of 1 / density world units.
     *
     * @param density the density, or 0 for none (not negative, default 0.01)
     */
    public void setDensity(float density) {
        this.density = requireNotNegative(density, "density");
    }

    /**
     * Adds fog that lies on the ground. It gets thinner with the height above it, and stays
     * the same below it.
     *
     * @param density the density at the ground, or 0 for none (not negative, default 0)
     * @param groundHeight the Y coordinate of the ground in the world (default 0)
     * @param falloff the height above the ground at which 37% of the density are left, in
     *     world units (greater than 0, default 5)
     */
    public void setHeightFog(float density, float groundHeight, float falloff) {
        requireNotNegative(density, "density");
        if (!(falloff > 0f)) {
            throw new IllegalArgumentException("falloff must be greater than 0: " + falloff);
        }
        if (Float.isNaN(groundHeight) || Float.isInfinite(groundHeight)) {
            throw new IllegalArgumentException("groundHeight must be a number: " + groundHeight);
        }
        this.heightDensity = density;
        this.groundHeight = groundHeight;
        this.falloff = falloff;
    }

    public float getHeightFogDensity() {
        return heightDensity;
    }

    public float getHeightFogGround() {
        return groundHeight;
    }

    public float getHeightFogFalloff() {
        return falloff;
    }

    public float getAnisotropy() {
        return anisotropy;
    }

    /**
     * Sets in which direction the fog scatters light. With values above 0, fog is brighter
     * when looking towards a light, as in reality.
     *
     * @param anisotropy from -0.95 for back where it came from, over 0 for all directions, to
     *     0.95 for straight ahead (default 0.5)
     */
    public void setAnisotropy(float anisotropy) {
        if (!(anisotropy >= -0.95f && anisotropy <= 0.95f)) {
            throw new IllegalArgumentException("anisotropy must be between -0.95 and 0.95: " + anisotropy);
        }
        this.anisotropy = anisotropy;
    }

    public float getDistance() {
        return distance;
    }

    /**
     * Sets how far from the camera the fog ends. A larger distance leaves less detail for what
     * is close. With a parallel projection, this is the size of a space around the camera
     * instead.
     *
     * @param distance the distance along the view direction in world units (greater than 0,
     *     default 100)
     */
    public void setDistance(float distance) {
        if (!(distance > 0f) || Float.isInfinite(distance)) {
            throw new IllegalArgumentException("distance must be greater than 0: " + distance);
        }
        this.distance = distance;
    }

    public float getSeaLevel() {
        return seaLevel;
    }

    /**
     * Sets the height of the surface of the water, if there is water that shades the view on
     * its own while the camera is in it. There is no fog then.
     *
     * @param height the Y coordinate in the world, or negative infinity for no water (default)
     */
    public void setSeaLevel(float height) {
        if (Float.isNaN(height) || height == Float.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("The height must be a number: " + height);
        }
        this.seaLevel = height;
    }

    public Quality getQuality() {
        return quality;
    }

    /**
     * Sets how fine the grid is.
     *
     * @param quality the quality (not null, default MEDIUM)
     */
    public void setQuality(Quality quality) {
        if (this.quality != Objects.requireNonNull(quality, "quality")) {
            this.quality = quality;
            invalidate();
        }
    }

    private static float requireNotNegative(float value, String name) {
        if (!(value >= 0f) || Float.isInfinite(value)) {
            throw new IllegalArgumentException(name + " must not be negative: " + value);
        }
        return value;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return (caps.contains(Caps.GLSL330) || caps.contains(Caps.OpenGLES30))
                && caps.contains(Caps.HalfFloatColorBufferRGBA) && ClusteredLights.isSupported(renderer);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        lightMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/FogLight.j3md");
        blendMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/FogBlend.j3md");
        sumMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/FogSum.j3md");
        applyMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/FogApply.j3md");
        clusters = new ClusteredLights();
        Integer limit = renderManager.getRenderer().getLimits().get(Limits.TextureSize);
        // What OpenGL ES 3.0 guarantees
        maxTextureSize = limit == null ? 2048 : limit;
        int width = MAX_VOLUMES + 1;
        int height = VOLUME_ROWS + MAX_SLICES;
        volumeTexture = new Texture2D(new Image(Format.RGBA32F, width, height,
                BufferUtils.createByteBuffer(width * height * 16), null, ColorSpace.Linear));
        volumeTexture.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        volumeTexture.setMagFilter(Texture.MagFilter.Nearest);
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.before(RenderSlots.TRANSPARENCY, this::addPasses);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        // Transparent objects need the fog, so everything happens before them.
    }

    // -------------------------------------------------------------------- scene

    @Override
    protected void preFrame(ViewPort viewPort, float tpf) {
        FogVolume.collect(viewPort);
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        View view = views.computeIfAbsent(viewPort, key -> new View());
        view.volumes.clear();
        view.volumes.addAll(FogVolume.take(viewPort));
        view.volumes.removeIf(volume -> !hasSize(volume));
        if (view.volumes.size() > MAX_VOLUMES) {
            Vector3f camera = viewPort.getCamera().getLocation();
            view.volumes.sort((a, b) -> Float.compare(a.getWorldBound().distanceToEdge(camera),
                    b.getWorldBound().distanceToEdge(camera)));
            view.volumes.subList(MAX_VOLUMES, view.volumes.size()).clear();
        }
        view.lights.clear();
        view.sceneLights.collect(viewPort.getScenes(), view.lights);
    }

    /** Tests whether a volume is not flat, as there is no way back into the local space of flat ones. */
    private static boolean hasSize(FogVolume volume) {
        Vector3f scale = volume.getWorldScale();
        float size = scale.x * scale.y * scale.z;
        return size != 0f && Float.isFinite(size) && Float.isFinite(1f / size);
    }

    // ------------------------------------------------------------------- passes

    private void addPasses(FrameGraphBuilder builder) {
        View view = views.computeIfAbsent(builder.getViewPort(), key -> new View());
        // Square cells, and about as many as in a view of 16:9.
        float size = FastMath.sqrt((float) builder.getWidth() * builder.getHeight() / (quality.rows * quality.rows * 16f / 9f));
        int columns = Math.max(2, (int) Math.ceil(builder.getWidth() / size));
        int rows = Math.max(2, (int) Math.ceil(builder.getHeight() / size));
        // Very wide or high views need another arrangement of the slices to fit into a texture.
        int slicesPerRow = quality.slicesPerRow;
        while (slicesPerRow > 1 && columns * slicesPerRow > maxTextureSize) {
            slicesPerRow /= 2;
        }
        while (slicesPerRow < quality.slices && rows * (quality.slices / slicesPerRow) > maxTextureSize) {
            slicesPerRow *= 2;
        }
        columns = Math.min(columns, maxTextureSize / slicesPerRow);
        rows = Math.min(rows, maxTextureSize / (quality.slices / slicesPerRow));
        view.data[0].set(columns, rows, quality.slices, slicesPerRow);
        TextureDesc desc = TextureDesc.fixed(Format.RGBA16F, columns * slicesPerRow,
                rows * (quality.slices / slicesPerRow));

        FrameHistory history = builder.createHistory("Fog cells", desc);
        FrameTexture light = builder.createTexture("Fog light", desc);
        LampShadowMaps lampShadows = builder.find(FrameKeys.LAMP_SHADOWS);
        FramePass lightPass = builder.addPass("Fog light").write(light).fullscreen(lightMaterial)
                .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH))
                .prepare(context -> updateLight(context, view, history, lampShadows));
        if (lampShadows != null) {
            lampShadows.bind(lightPass);
        }
        SunShadows shadows = builder.find(FrameKeys.SUN_SHADOWS);
        if (shadows != null) {
            shadows.bind(lightPass);
        }
        builder.addPass("Fog blend").write(history.current()).fullscreen(blendMaterial)
                .texture("Texture", light)
                .texture("History", history.previous())
                .prepare(context -> updateGrid(blendMaterial, context, view, history));

        FrameTexture sum = history.current();
        for (int stride = 1; stride < quality.slices; stride *= 4) {
            FrameTexture next = builder.createTexture("Fog sum " + stride, desc);
            builder.addPass("Fog sum " + stride).write(next).fullscreen(sumMaterial)
                    .texture("Texture", sum)
                    .param("Stride", stride)
                    .param("FromCells", stride == 1)
                    .prepare(context -> updateGrid(sumMaterial, context, view, null));
            sum = next;
        }
        FogGrid grid = new FogGrid(sum, view.data);
        builder.publish(FrameKeys.FOG_GRID, grid);

        FrameTexture result = builder.createTexture("Scene with fog", TextureDesc.screen(builder.getColorFormat()));
        grid.bind(builder.addPass("Fog apply").write(result).fullscreen(applyMaterial)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH)));
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    // -------------------------------------------------------------- every frame

    /** Finds out where the grid is. Runs once per frame, before all passes. */
    private void updateView(PassContext context, View view, boolean historyValid, LampShadowMaps lampShadows) {
        view.previousMapping.set(view.data[1]);
        view.previousViewScaleOffset.set(view.viewScaleOffset);
        view.previousWorldToView.set(view.worldToView);
        view.previousLocation.set(view.location);

        // The camera of the view port has no jitter, which would move the cells.
        Camera camera = context.getViewPort().getCamera();
        Matrix4f projection = camera.getProjectionMatrix();
        float near = camera.getFrustumNear();
        float far = camera.getFrustumFar();
        if (camera.isParallelProjection()) {
            view.viewScaleOffset.set(2f / projection.m00, 2f / projection.m11,
                    (-1f - projection.m03) / projection.m00, (-1f - projection.m13) / projection.m11);
            // The camera can be anywhere, often in the middle of the scene.
            float start = Math.min(Math.max(near, -0.5f * distance), far - 1e-3f);
            view.data[1].set(1f / (Math.min(far, start + distance) - start), start, 0f, 1f);
        } else {
            view.viewScaleOffset.set(2f / projection.m00, 2f / projection.m11,
                    (projection.m02 - 1f) / projection.m00, (projection.m12 - 1f) / projection.m11);
            view.data[1].set((float) Math.expm1(GROWTH) / Math.min(distance, far), 1f / GROWTH, 0f, 0f);
        }
        camera.getViewMatrix().toRotationMatrix(view.worldToView);
        view.location.set(camera.getLocation());
        viewToWorld.set(view.worldToView).transposeLocal();

        view.known = historyValid && view.previousMapping.w == view.data[1].w;
        if (view.known) {
            // Relative to the camera, to stay precise far from the origin of the world.
            Matrix3f rotation = view.previousWorldToView.mult(viewToWorld);
            Vector3f translation = view.previousWorldToView.mult(view.location.subtract(view.previousLocation));
            view.viewToPreviousView.setTransform(translation, Vector3f.UNIT_XYZ, rotation);
        }
        findChanges(view, context.getFrame(), lampShadows);
    }

    /** Finds the lamps that have changed since the last frame, or have other shadows. */
    private void findChanges(View view, long frame, LampShadowMaps lampShadows) {
        view.changes.clear();
        LampState now = new LampState();
        for (Light light : view.lights) {
            if (!(light instanceof PointLight || light instanceof SpotLight || light instanceof AreaLight)) {
                continue;
            }
            now.set(light, frame);
            LampState before = view.lamps.get(light);
            if (before == null) {
                before = new LampState();
                view.lamps.put(light, before);
                addChange(view, now, false);
            } else if (!before.isSame(now)) {
                addChange(view, before, false);
                addChange(view, now, false);
            } else if (lampShadows != null && lampShadows.isChanged(light)) {
                addChange(view, now, true);
            }
            before.set(light, frame);
        }
        view.lamps.values().removeIf(lamp -> {
            if (lamp.frame != frame) {
                addChange(view, lamp, false);
            }
            return lamp.frame != frame;
        });
        if (view.changes.size() > MAX_CHANGES) {
            // The closest ones
            view.changes.sort((a, b) -> Float.compare(getDistance(a), getDistance(b)));
            view.changes.subList(MAX_CHANGES, view.changes.size()).clear();
        }
    }

    private static float getDistance(Vector4f sphere) {
        return FastMath.sqrt(sphere.x * sphere.x + sphere.y * sphere.y + sphere.z * sphere.z) - Math.abs(sphere.w);
    }

    private void addChange(View view, LampState lamp, boolean onlyShadows) {
        Vector3f center = view.worldToView.mult(lamp.position.subtract(view.location));
        // A range of 0 has no end.
        float range = lamp.range > 0f ? lamp.range : 1e6f;
        view.changes.add(new Vector4f(center.x, center.y, center.z, onlyShadows ? -range : range));
    }

    private void updateGrid(Material material, PassContext context, View view, FrameHistory history) {
        material.setParam(FogGrid.DATA_PARAM, VarType.Vector4Array, view.data);
        material.setVector4("ViewScaleOffset", view.viewScaleOffset);
        material.setBoolean("Orthographic", view.data[1].w != 0f);
        if (history == null) {
            return;
        }
        material.setBoolean("UseHistory", view.known);
        if (view.known) {
            material.setMatrix4("ViewToPreviousView", view.viewToPreviousView);
            material.setVector4("PreviousViewScaleOffset", view.previousViewScaleOffset);
            material.setVector4("PreviousMapping", view.previousMapping);
            Vector4f[] spheres = view.changes.toArray(new Vector4f[MAX_CHANGES]);
            Arrays.fill(spheres, view.changes.size(), MAX_CHANGES, Vector4f.ZERO);
            material.setParam("Changes", VarType.Vector4Array, spheres);
            material.setInt("ChangeCount", view.changes.size());
        }
    }

    private void updateLight(PassContext context, View view, FrameHistory history, LampShadowMaps lampShadows) {
        updateView(context, view, context.isHistoryValid(history), lampShadows);
        updateGrid(lightMaterial, context, view, history);
        lightMaterial.setParam("ViewToWorld", VarType.Matrix3, viewToWorld);
        int index = (int) (context.getFrame() % OFFSETS) + 1;
        offset.set(halton(index, 2), halton(index, 3), halton(index, 5));
        lightMaterial.setVector3("Offset", offset);
        boolean underWater = view.location.y < seaLevel;
        lightMaterial.setVector4("Fog", fog.set(color.r, color.g, color.b, underWater ? 0f : density));
        lightMaterial.setVector3("HeightFog",
                heightFog.set(underWater ? 0f : heightDensity, groundHeight, 1f / falloff));
        lightMaterial.setFloat("Anisotropy", anisotropy);
        lightMaterial.setInt("ShadowSamples", quality.shadowSamples);
        updateAmbient(view);
        lightMaterial.setParam("Ambient", VarType.Vector3Array, ambient);
        lightMaterial.setBoolean("AreaLights", view.lights.stream().anyMatch(AreaLight.class::isInstance));
        clusters.apply(lightMaterial, context.getViewPort().getCamera(), view.lights, lampShadows);
        if (view.volumes.isEmpty() || underWater) {
            lightMaterial.clearParam("Volumes");
        } else {
            updateVolumes(view);
            lightMaterial.setTexture("Volumes", volumeTexture);
        }
    }

    private static float halton(int index, int base) {
        float result = 0f;
        float part = 1f;
        for (int i = index; i > 0; i /= base) {
            part /= base;
            result += part * (i % base);
        }
        return result;
    }

    /**
     * Adds up the light that comes from everywhere, as it is at the camera. Like in
     * PBRLighting, ambient light changes the brightness of light probes. Where no probe
     * reaches, it is the light itself.
     */
    private void updateAmbient(View view) {
        for (Vector3f value : ambient) {
            value.set(0f, 0f, 0f);
        }
        ColorRGBA ambientColor = new ColorRGBA(0f, 0f, 0f, 1f);
        boolean hasAmbient = false;
        float weights = 0f;
        for (Light light : view.lights) {
            if (light instanceof AmbientLight) {
                hasAmbient = true;
                ambientColor.addLocal(light.getColor());
            } else if (light instanceof LightProbe && ((LightProbe) light).isReady()) {
                weights += getWeight((LightProbe) light, view.location);
            }
        }
        Vector3f brightness = hasAmbient ? new Vector3f(ambientColor.r, ambientColor.g, ambientColor.b)
                : new Vector3f(1f, 1f, 1f);
        if (hasAmbient) {
            ambient[0].addLocal(brightness.mult(Math.max(1f - weights, 0f)));
        }
        for (Light light : view.lights) {
            if (light instanceof LightProbe && ((LightProbe) light).isReady()) {
                Vector3f weight = brightness.mult(getWeight((LightProbe) light, view.location) / Math.max(weights, 1f));
                Vector3f[] sh = ((LightProbe) light).getShCoeffs();
                ambient[0].addLocal(sh[0].mult(weight));
                // These are for the light on a surface, which is smoother than the light itself.
                weight.multLocal(1.5f);
                ambient[1].addLocal(sh[3].mult(weight));
                ambient[2].addLocal(sh[1].mult(weight));
                ambient[3].addLocal(sh[2].mult(weight));
            }
        }
    }

    /** Fades a probe out at the edge of its area. */
    private static float getWeight(LightProbe probe, Vector3f position) {
        Vector3f fromProbe = position.subtract(probe.getPosition());
        float outwards;
        if (probe.getAreaType() == LightProbe.AreaType.OrientedBox) {
            // The axes of the box are in the columns, with its size below.
            Matrix4f area = probe.getUniformMatrix();
            outwards = 0f;
            for (int i = 0; i < 3; i++) {
                float along = fromProbe.x * area.get(0, i) + fromProbe.y * area.get(1, i)
                        + fromProbe.z * area.get(2, i);
                outwards = Math.max(outwards, Math.abs(along / area.get(3, i)));
            }
        } else {
            outwards = fromProbe.length() / probe.getArea().getRadius();
        }
        return FastMath.clamp(5f * (1f - outwards), 0f, 1f);
    }

    /** Writes the visible volumes, and which of them each slice touches. */
    private void updateVolumes(View view) {
        Image image = volumeTexture.getImage();
        int width = image.getWidth();
        image.getData(0).clear();
        FloatBuffer data = image.getData(0).asFloatBuffer();
        int[] counts = new int[quality.slices];
        Vector4f mapping = view.data[1];
        Matrix4f toLocal = new Matrix4f();
        for (int i = 0; i < view.volumes.size(); i++) {
            FogVolume volume = view.volumes.get(i);
            Vector3f extent = volume.getExtent();
            toLocal.set(volume.getWorldTransform().toTransformMatrix());
            // Relative to the camera, to stay precise far from the origin of the world.
            toLocal.m03 -= view.location.x;
            toLocal.m13 -= view.location.y;
            toLocal.m23 -= view.location.z;
            // How far the volume reaches in the view direction
            Vector3f back = view.worldToView.getRow(2);
            float center = -(back.x * toLocal.m03 + back.y * toLocal.m13 + back.z * toLocal.m23);
            float reach = 0f;
            for (int column = 0; column < 3; column++) {
                reach += Math.abs(back.x * toLocal.get(0, column) + back.y * toLocal.get(1, column)
                        + back.z * toLocal.get(2, column)) * extent.get(column);
            }
            toLocal.invertLocal();
            for (int row = 0; row < 3; row++) {
                float scale = 1f / extent.get(row);
                put(data, width, i, row, toLocal.get(row, 0) * scale, toLocal.get(row, 1) * scale,
                        toLocal.get(row, 2) * scale, toLocal.get(row, 3) * scale);
            }
            ColorRGBA c = volume.getColor();
            put(data, width, i, 3, c.r, c.g, c.b, volume.getDensity());
            put(data, width, i, 4, volume.getShape() == FogVolume.Shape.Box ? 1f : 0f,
                    1f / Math.max(volume.getSoftness(), 1e-3f), 0f, 0f);
            int first = getSlice(center - reach, mapping);
            int last = getSlice(center + reach, mapping);
            for (int slice = Math.max(0, first); slice <= Math.min(quality.slices - 1, last); slice++) {
                counts[slice]++;
                put(data, width, counts[slice], VOLUME_ROWS + slice, i, 0f, 0f, 0f);
            }
        }
        for (int slice = 0; slice < counts.length; slice++) {
            put(data, width, 0, VOLUME_ROWS + slice, counts[slice], 0f, 0f, 0f);
        }
        image.setUpdateNeeded();
    }

    private static void put(FloatBuffer data, int width, int x, int y, float a, float b, float c, float d) {
        int i = (y * width + x) * 4;
        data.put(i, a).put(i + 1, b).put(i + 2, c).put(i + 3, d);
    }

    /** The same as FogGrid_getSlice. */
    private int getSlice(float distance, Vector4f mapping) {
        double slice = mapping.w != 0f ? (distance - mapping.y) * mapping.x
                : Math.log1p(Math.max(distance, 0f) * mapping.x) * mapping.y;
        return (int) Math.floor(slice * quality.slices);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        clusters.cleanup();
        clusters = null;
        volumeTexture.getImage().dispose();
        volumeTexture = null;
        lightMaterial = null;
        blendMaterial = null;
        sumMaterial = null;
        applyMaterial = null;
        views.clear();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(color, "color", null);
        oc.write(density, "density", 0.01f);
        oc.write(heightDensity, "heightDensity", 0f);
        oc.write(groundHeight, "groundHeight", 0f);
        oc.write(falloff, "falloff", 5f);
        oc.write(anisotropy, "anisotropy", 0.5f);
        oc.write(distance, "distance", 100f);
        oc.write(seaLevel, "seaLevel", Float.NEGATIVE_INFINITY);
        oc.write(quality, "quality", Quality.MEDIUM);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        color.set((ColorRGBA) ic.readSavable("color", ColorRGBA.White));
        density = ic.readFloat("density", 0.01f);
        heightDensity = ic.readFloat("heightDensity", 0f);
        groundHeight = ic.readFloat("groundHeight", 0f);
        falloff = ic.readFloat("falloff", 5f);
        anisotropy = ic.readFloat("anisotropy", 0.5f);
        distance = ic.readFloat("distance", 100f);
        seaLevel = ic.readFloat("seaLevel", Float.NEGATIVE_INFINITY);
        quality = ic.readEnum("quality", Quality.class, Quality.MEDIUM);
    }
}
