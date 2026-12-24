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
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FogGrid;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.SunShadows;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.shader.VarType;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.stream.Stream;

/**
 * Fog that costs little, with shafts of sunlight. A cheaper alternative to
 * {@link VolumetricLight} for {@link RenderSlots#VOLUMETRICS}:
 * <pre>
 * graph.setTechnique(RenderSlots.VOLUMETRICS, new HeightFog());
 * </pre>
 * The fog is the same everywhere ({@link #setDensity}), lies on the ground
 * ({@link #setHeightFog}), or both. Its amount is calculated and not sampled, so it has no
 * noise and is exact at any distance. Transparent objects have fog too, as with VolumetricLight.
 * <p>
 * Directional lights, ambient light and light probes light the fog. The price for the speed is that
 * point, spot and area lights do not, and that there are no {@link FogVolume FogVolumes}.
 * <p>
 * Where something keeps the sun from the fog, there are {@link #setShafts shafts of light}.
 * They come from the shadow maps, if {@link RenderSlots#SHADOWS} has a technique such as
 * {@link com.jme3.renderer.framegraph.technique.CascadedSunShadows}. Without one, they come from
 * the picture itself, and then only what is visible casts shadows into the fog.
 * <p>
 * The {@link com.jme3.renderer.framegraph.Quality quality} decides how fine the shafts are. The
 * fog itself is always the same. Needs OpenGL 3.3 or OpenGL ES 3.0 with floating point render
 * targets.
 */
public class HeightFog extends FogTechnique {

    /**
     * How {@link HeightFog} finds out where the sun lights the fog.
     */
    public enum Shafts {
        /** The sun lights all of the fog. This is the fastest choice. */
        OFF,
        /**
         * Looks for objects between the fog and the sun in the picture. Needs no shadow maps. What
         * is outside of the picture casts no shadow.
         */
        SCREEN_SPACE,
        /** Uses the shadow maps of the sun, or {@link #SCREEN_SPACE} if there are none. */
        AUTO
    }

    /** What is known about a view port. */
    private static final class View {
        final SceneLights sceneLights = new SceneLights();
        final List<Light> lights = new ArrayList<>();
        final List<DirectionalLight> suns = new ArrayList<>();
        final Vector4f[] data = Stream.generate(Vector4f::new).limit(FogGrid.DATA_LENGTH).toArray(Vector4f[]::new);
        final Vector4f viewScaleOffset = new Vector4f();
        /** The light of the shadow maps, or null. */
        DirectionalLight shadowed;
    }

    /** Must match HeightFogLight.glsllib. */
    private static final int MAX_SUNS = 4;
    private static final int GRID_ROWS = 45;
    private static final int GRID_SLICES = 32;
    private static final int GRID_SLICES_PER_ROW = 8;

    private Shafts shafts = Shafts.AUTO;
    private float thickness = 1f;

    private Material shaftsMaterial;
    private Material smoothMaterial;
    private Material gridMaterial;
    private Material applyMaterial;
    private final Map<ViewPort, View> views = new WeakHashMap<>();
    private final Vector2f range = new Vector2f();
    private final Vector3f sunInView = new Vector3f();
    private final Vector3f[] directions = Stream.generate(Vector3f::new).limit(MAX_SUNS).toArray(Vector3f[]::new);
    private final Vector3f[] colors = Stream.generate(Vector3f::new).limit(MAX_SUNS).toArray(Vector3f[]::new);

    /**
     * Creates the technique with thin fog that is the same everywhere.
     */
    public HeightFog() {
    }

    public Shafts getShafts() {
        return shafts;
    }

    /**
     * Sets where shafts of light come from.
     *
     * @param shafts the source (not null, default AUTO)
     */
    public void setShafts(Shafts shafts) {
        if (this.shafts != Objects.requireNonNull(shafts, "shafts")) {
            this.shafts = shafts;
            invalidate();
        }
    }

    public float getThickness() {
        return thickness;
    }

    /**
     * Sets how thick objects are taken to be for {@link Shafts#SCREEN_SPACE}, because the picture
     * only shows their front. Thicker objects cast longer shadows into the fog.
     *
     * @param thickness in world units (greater than 0, default 1)
     */
    public void setThickness(float thickness) {
        if (!(thickness > 0f) || Float.isInfinite(thickness)) {
            throw new IllegalArgumentException("thickness must be greater than 0: " + thickness);
        }
        this.thickness = thickness;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return (caps.contains(Caps.GLSL330) || caps.contains(Caps.OpenGLES30))
                && caps.contains(Caps.HalfFloatColorBufferRG)
                && caps.contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        shaftsMaterial = new Material(assetManager, "Common/MatDefs/Fog/HeightFogShafts.j3md");
        smoothMaterial = new Material(assetManager, "Common/MatDefs/Fog/HeightFogSmooth.j3md");
        gridMaterial = new Material(assetManager, "Common/MatDefs/Fog/HeightFogGrid.j3md");
        applyMaterial = new Material(assetManager, "Common/MatDefs/Fog/HeightFogApply.j3md");
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.before(RenderSlots.TRANSPARENCY, this::addPasses);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        // Transparent objects need the fog, so everything happens before them.
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        View view = views.computeIfAbsent(viewPort, key -> new View());
        view.lights.clear();
        view.sceneLights.collect(viewPort.getScenes(), view.lights);
        view.suns.clear();
        for (Light light : view.lights) {
            if (light instanceof DirectionalLight) {
                view.suns.add((DirectionalLight) light);
            }
        }
        // The one with shafts first, then the brightest ones
        view.suns.sort((a, b) -> a == b ? 0 : a == view.shadowed ? -1 : b == view.shadowed ? 1
                : Float.compare(getBrightness(b), getBrightness(a)));
    }

    private static float getBrightness(Light light) {
        ColorRGBA color = light.getColor();
        return color.r + color.g + color.b;
    }

    private void addPasses(FrameGraphBuilder builder) {
        View view = views.computeIfAbsent(builder.getViewPort(), key -> new View());
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        FrameTexture lit = null;
        view.shadowed = null;
        if (shafts != Shafts.OFF) {
            SunShadows shadows = shafts == Shafts.AUTO ? builder.find(FrameKeys.SUN_SHADOWS) : null;
            view.shadowed = shadows == null ? null : shadows.getLight();
            int divisor = byQuality(4, 2, 2, 1);
            TextureDesc desc = TextureDesc.fixed(Format.RG16F, (builder.getWidth() + divisor - 1) / divisor,
                    (builder.getHeight() + divisor - 1) / divisor);
            FrameTexture noisy = builder.createTexture("Fog shafts", desc);
            FramePass pass = builder.addPass("Fog shafts").write(noisy).fullscreen(shaftsMaterial)
                    .texture("Depth", depth)
                    .param("Samples", shadows == null ? byQuality(12, 24, 40, 64) : byQuality(8, 12, 24, 40))
                    .prepare(context -> updateShafts(context, view));
            if (shadows != null) {
                shadows.bind(pass);
            }
            lit = builder.createTexture("Smooth fog shafts", desc);
            builder.addPass("Smooth fog shafts").write(lit).fullscreen(smoothMaterial).texture("Texture", noisy);
        }

        float size = (float) builder.getHeight() / GRID_ROWS;
        int columns = Math.max(2, Math.min(256, (int) Math.ceil(builder.getWidth() / size)));
        view.data[0].set(columns, GRID_ROWS, GRID_SLICES, GRID_SLICES_PER_ROW);
        FrameTexture gridTexture = builder.createTexture("Height fog grid", TextureDesc.fixed(Format.RGBA16F,
                columns * GRID_SLICES_PER_ROW, GRID_ROWS * (GRID_SLICES / GRID_SLICES_PER_ROW)));
        FramePass gridPass = builder.addPass("Height fog grid").write(gridTexture).fullscreen(gridMaterial)
                .prepare(context -> updateGrid(context, view));
        FrameTexture result = builder.createTexture("Scene with fog", TextureDesc.screen(builder.getColorFormat()));
        FramePass applyPass = builder.addPass("Height fog").write(result).fullscreen(applyMaterial)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .texture("Depth", depth)
                .prepare(context -> updateLight(applyMaterial, context, view));
        if (lit != null) {
            gridPass.texture("Shafts", lit);
            applyPass.texture("Shafts", lit);
        }
        builder.publish(FrameKeys.FOG_GRID, new FogGrid(gridTexture, view.data));
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    // -------------------------------------------------------------- every frame

    private void update(Material material, PassContext context) {
        Camera camera = context.getViewPort().getCamera();
        if (camera.isParallelProjection()) {
            float start = getStart(camera);
            range.set(start, Math.min(camera.getFrustumFar(), start + getDistance()));
        } else {
            range.set(0f, Math.min(camera.getFrustumFar(), getDistance()));
        }
        material.setVector2("Range", range);
        material.setBoolean("Orthographic", camera.isParallelProjection());
        updateFog(material, isUnderWater(camera.getLocation()));
    }

    private void updateShafts(PassContext context, View view) {
        update(shaftsMaterial, context);
        sunInView.set(0f, 0f, -1f);
        if (!view.suns.isEmpty()) {
            context.getCamera().getViewMatrix().multNormal(view.suns.get(0).getDirection(), sunInView)
                    .negateLocal().normalizeLocal();
        }
        shaftsMaterial.setVector3("SunInView", sunInView);
        shaftsMaterial.setFloat("Thickness", thickness);
    }

    private void updateLight(Material material, PassContext context, View view) {
        update(material, context);
        updateAmbient(material, view.lights, context.getViewPort().getCamera().getLocation());
        int count = Math.min(view.suns.size(), MAX_SUNS);
        for (int i = 0; i < count; i++) {
            DirectionalLight sun = view.suns.get(i);
            directions[i].set(sun.getDirection()).negateLocal();
            ColorRGBA color = sun.getColor();
            colors[i].set(color.r, color.g, color.b);
        }
        material.setParam("SunDirections", VarType.Vector3Array, directions);
        material.setParam("SunColors", VarType.Vector3Array, colors);
        material.setInt("SunCount", count);
    }

    private void updateGrid(PassContext context, View view) {
        updateMapping(context.getViewPort().getCamera(), view.data[1], view.viewScaleOffset);
        updateLight(gridMaterial, context, view);
        gridMaterial.setParam(FogGrid.DATA_PARAM, VarType.Vector4Array, view.data);
        gridMaterial.setVector4("ViewScaleOffset", view.viewScaleOffset);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        shaftsMaterial = null;
        smoothMaterial = null;
        gridMaterial = null;
        applyMaterial = null;
        views.clear();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(shafts, "shafts", Shafts.AUTO);
        oc.write(thickness, "thickness", 1f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        shafts = ic.readEnum("shafts", Shafts.class, Shafts.AUTO);
        thickness = ic.readFloat("thickness", 1f);
    }
}
