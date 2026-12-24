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
import com.jme3.material.Material;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.IlluminationGrid;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.MotionVectors;
import com.jme3.shader.VarType;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.EnumSet;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Lets the surfaces in the image light each other. An alternative to
 * {@link com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination} that needs no
 * preparation and does not draw the scene again:
 * <pre>
 * graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ScreenSpaceGlobalIllumination());
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
 * </pre>
 * It knows nothing about what is outside the image or behind other objects, so light changes
 * when its source leaves the image. The probes know all of that, but no small objects. Both
 * together have the advantages of both:
 * <pre>
 * graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ProbeGlobalIllumination());
 * graph.addTechnique(RenderSlots.GLOBAL_ILLUMINATION, new ScreenSpaceGlobalIllumination());
 * </pre>
 * <p>
 * The light comes from the image of the previous frame, without reflections, transparent
 * objects and what follows them. So it bounces once more in each frame. Glowing surfaces give
 * light too. Lights should have shadows, or surfaces in the shadow reflect too much.
 * <p>
 * Surfaces that are found also hide the light of the surroundings, so there is no need for a
 * technique in {@link RenderSlots#AMBIENT_OCCLUSION}. If there is one, the darker of both
 * counts, which adds small details.
 * <p>
 * With other lighting than {@link com.jme3.renderer.framegraph.technique.DeferredLighting}, it
 * needs {@link com.jme3.renderer.framegraph.technique.GBufferGeometry} in
 * {@link RenderSlots#GEOMETRY}. The light is added to the finished image then, and does not hide
 * the light of the surroundings. Objects that are not in the G-buffer give light, but
 * receive none.
 */
public class ScreenSpaceGlobalIllumination extends RenderTechnique {

    private static final Logger logger = Logger.getLogger(ScreenSpaceGlobalIllumination.class.getName());
    /** Changes the noise and the texels every frame. Repeats after this many frames. */
    private static final int NOISE_FRAMES = 64;
    private static final int LEVELS = 3;
    /** The most of the bounced light that can bounce again. */
    private static final float FEEDBACK = 0.95f;

    /** How far light from the image reaches next to light probes, relative to their spacing. */
    private static final float PROBE_REACH = 1f;

    private float radius = 8f;
    private float thickness = 0.5f;
    private float intensity = 1f;
    private int maxFrames = 32;

    private final OcclusionCamera camera = new OcclusionCamera();
    private final MotionVectors motionVectors = new MotionVectors();
    private final Map<ViewPort, OcclusionCamera.State> previousCameras = new WeakHashMap<>();
    private Material depthMaterial;
    private Material sourceMaterial;
    private Material traceMaterial;
    private Material denoiseMaterial;
    private Material resolveMaterial;
    private Material applyMaterial;
    private Material imageMaterial;
    private FrameHistory image;
    private FrameTexture result;
    private boolean warned;

    public float getRadius() {
        return radius;
    }

    /**
     * Sets how far light travels between two surfaces. More makes the light coarser and needs
     * more time.
     *
     * @param radius the distance in world units (greater than 0, default=8)
     */
    public void setRadius(float radius) {
        if (!(radius > 0f)) {
            throw new IllegalArgumentException("radius must be greater than 0: " + radius);
        }
        this.radius = radius;
    }

    public float getThickness() {
        return thickness;
    }

    /**
     * Sets how thick objects are taken to be, because the image only shows their front. Light
     * passes behind an object that is thinner. If thin objects have dark surroundings, choose a
     * smaller value. If light comes through walls, choose a larger one.
     *
     * @param thickness the thickness in world units (greater than 0, default=0.5)
     */
    public void setThickness(float thickness) {
        if (!(thickness > 0f)) {
            throw new IllegalArgumentException("thickness must be greater than 0: " + thickness);
        }
        this.thickness = thickness;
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

    @Override
    public boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return MotionVectors.isSupported(renderer)
                && caps.contains(Caps.PackedFloatColorBuffer)
                && caps.contains(Caps.HalfFloatColorBufferR)
                && caps.contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        camera.initialize(renderManager.getRenderer());
        motionVectors.initialize(assetManager);
        depthMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionDepth.j3md");
        sourceMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/ScreenLightSource.j3md");
        traceMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/ScreenLightTrace.j3md");
        denoiseMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionDenoise.j3md");
        resolveMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/ScreenLightResolve.j3md");
        applyMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/ScreenLightApply.j3md");
        imageMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/ScreenLightImage.j3md");
    }

    @Override
    protected void declare(Requirements requirements) {
        // Not in the own slot, so that light probes can come before or after this technique.
        requirements.before(RenderSlots.LIGHTING, this::addLight);
        requirements.after(RenderSlots.LIGHTING, this::keepImage);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
    }

    private void addLight(FrameGraphBuilder builder) {
        result = null;
        FrameTexture depth = builder.find(FrameKeys.SCENE_DEPTH);
        FrameTexture normals = builder.find(FrameKeys.NORMALS);
        if (depth == null || normals == null || builder.find(FrameKeys.GBUFFER_COLOR) == null) {
            if (!warned) {
                logger.log(Level.WARNING, "{0} does nothing, because there is no G-buffer before the lighting."
                        + " Use DeferredLighting, or put GBufferGeometry into the slot Geometry.", this);
                warned = true;
            }
            return;
        }
        FrameTexture velocity = motionVectors.build(builder);
        FrameTexture[] distances = addDistances(builder, depth);
        FrameTexture[] lights = addLights(builder, depth, distances, velocity);

        TextureDesc desc = describe(Format.RGBA16F, distances[0]);
        FrameTexture light = builder.createTexture("Screen light raw", desc);
        IlluminationGrid probes = builder.find(FrameKeys.GLOBAL_ILLUMINATION);
        FramePass trace = builder.addPass("Screen light trace").write(light).fullscreen(traceMaterial)
                .texture("Depth", depth)
                .texture("Normals", normals)
                .param("KeepUnknown", probes != null)
                .param("Slices", byQuality(1, 1, 2, 8))
                .param("Steps", byQuality(6, 12, 12, 24))
                .prepare(context -> updateTrace(context, depth, probes));
        for (int i = 0; i < LEVELS; i++) {
            trace.texture("Distance" + i, distances[i]).texture("Light" + i, lights[i]);
        }
        for (int i = 0; i < byQuality(2, 3, 3, 3); i++) {
            FrameTexture smooth = builder.createTexture("Screen light denoised " + i, desc);
            builder.addPass("Screen light denoise " + i).write(smooth).fullscreen(denoiseMaterial)
                    .texture("Texture", light)
                    .texture("Distance", distances[0])
                    .texture("Normals", normals)
                    .param("Step", 1 << i)
                    .prepare(context -> updateCamera(denoiseMaterial, context, depth));
            light = smooth;
        }

        TextureDesc fullDesc = TextureDesc.screen(Format.RGBA16F).withLinearFilter(false);
        FrameHistory history = builder.createHistory("Screen light", fullDesc);
        FrameHistory info = builder.createHistory("Screen light info", fullDesc);
        result = history.current();
        builder.addPass("Screen light resolve").write(result).write(info.current()).fullscreen(resolveMaterial)
                .texture("Texture", light)
                .texture("Distance", distances[0])
                .texture("Depth", depth)
                .texture("Normals", normals)
                .texture("Velocity", velocity)
                .texture("History", history.previous())
                .texture("HistoryInfo", info.previous())
                .prepare(context -> updateResolve(context, depth, history));
        builder.publish(FrameKeys.INDIRECT_LIGHT, result);
    }

    private FrameTexture[] addDistances(FrameGraphBuilder builder, FrameTexture depth) {
        FrameTexture[] distances = new FrameTexture[LEVELS];
        for (int i = 0; i < LEVELS; i++) {
            FrameTexture source = i == 0 ? depth : distances[i - 1];
            distances[i] = builder.createTexture("Screen light distance " + i,
                    TextureDesc.fixed(camera.getDistanceFormat(), OcclusionCamera.half(source.getWidth()),
                            OcclusionCamera.half(source.getHeight())).withLinearFilter(false));
            builder.addPass("Screen light distance " + i).write(distances[i]).fullscreen(depthMaterial)
                    .texture("Texture", source)
                    .param("FromDepth", i == 0)
                    .param("HalfPrecision", camera.getDistanceFormat() == Format.R16F)
                    .prepare(context -> updateCamera(depthMaterial, context, depth));
        }
        return distances;
    }

    /** Brings the image of the previous frame to where its surfaces are now, in several sizes. */
    private FrameTexture[] addLights(FrameGraphBuilder builder, FrameTexture depth, FrameTexture[] distances,
            FrameTexture velocity) {
        image = builder.createHistory("Lit image", describe(Format.RGBA16F, distances[0]));
        FrameHistory previousImage = image;
        FrameTexture[] lights = new FrameTexture[LEVELS];
        for (int i = 0; i < LEVELS; i++) {
            lights[i] = builder.createTexture("Screen light source " + i, describe(Format.RGB111110F, distances[i]));
            FramePass pass = builder.addPass("Screen light source " + i).write(lights[i]).fullscreen(sourceMaterial)
                    .texture("Texture", i == 0 ? image.previous() : lights[i - 1])
                    .param("FromImage", i == 0);
            if (i == 0) {
                pass.texture("Distance", distances[0])
                        .texture("Velocity", velocity)
                        .prepare(context -> {
                            updateCamera(sourceMaterial, context, depth);
                            updateHistory(sourceMaterial, context, previousImage);
                        });
            }
        }
        return lights;
    }

    private static TextureDesc describe(Format format, FrameTexture size) {
        return TextureDesc.fixed(format, size.getWidth(), size.getHeight()).withLinearFilter(false);
    }

    /** Adds the light if the lighting has not done so, and keeps the image for the next frame. */
    private void keepImage(FrameGraphBuilder builder) {
        FrameTexture light = result;
        result = null;
        if (light == null) {
            return;
        }
        FrameTexture gBufferColor = builder.get(FrameKeys.GBUFFER_COLOR);
        FrameTexture gBufferMaterial = builder.get(FrameKeys.GBUFFER_MATERIAL);
        FrameTexture color = builder.get(FrameKeys.SCENE_COLOR);
        if (!builder.isRead(light)) {
            FrameTexture lit = builder.createTexture("SceneColor with bounced light",
                    TextureDesc.screen(builder.getColorFormat()));
            builder.addPass("Screen light apply").write(lit).fullscreen(applyMaterial)
                    .texture("Texture", color)
                    .texture("Light", light)
                    .texture("GBufferColor", gBufferColor)
                    .texture("GBufferMaterial", gBufferMaterial);
            builder.publish(FrameKeys.SCENE_COLOR, lit);
            color = lit;
        }
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        builder.addPass("Screen light image").write(image.current()).fullscreen(imageMaterial)
                .texture("Texture", color)
                .texture("Depth", depth)
                .texture("Light", light)
                .texture("GBufferColor", gBufferColor)
                .texture("GBufferMaterial", gBufferMaterial)
                .prepare(context -> {
                    updateCamera(imageMaterial, context, depth);
                    imageMaterial.setFloat("Lost", 1f - FEEDBACK / Math.max(intensity, 1f));
                });
    }

    // -------------------------------------------------------------- every frame

    private void updateCamera(Material material, PassContext context, FrameTexture depth) {
        // All four pixels in turn, diagonal ones first.
        int texel = (int) (context.getFrame() & 3);
        camera.apply(material, context, depth, radius, texel & 1, (texel & 1) ^ (texel >> 1));
    }

    /** Needs {@link #updateCamera} first. */
    private boolean updateHistory(Material material, PassContext context, FrameHistory history) {
        OcclusionCamera.State previous = previousCameras.get(context.getViewPort());
        boolean valid = previous != null && context.isHistoryValid(history);
        material.setBoolean("UseHistory", valid);
        if (valid) {
            camera.applyPrevious(material, previous);
        }
        return valid;
    }

    private void updateTrace(PassContext context, FrameTexture depth, IlluminationGrid probes) {
        updateCamera(traceMaterial, context, depth);
        camera.applyNormals(traceMaterial, context);
        traceMaterial.setParam("ViewToWorld", VarType.Matrix3, camera.getViewToWorld());
        // The step between frames is the one of XeGTAO, chosen to give well spread values.
        traceMaterial.setFloat("NoiseIndex", 288f * (context.getFrame() % NOISE_FRAMES));
        traceMaterial.setFloat("Thickness", thickness);
        if (probes != null) {
            // Light probes know what is farther away than the next of them. Their light would be
            // darkened twice.
            traceMaterial.setFloat("Radius", Math.min(radius, PROBE_REACH * probes.getData()[4].w));
        }
    }

    private void updateResolve(PassContext context, FrameTexture depth, FrameHistory history) {
        updateCamera(resolveMaterial, context, depth);
        updateHistory(resolveMaterial, context, history);
        resolveMaterial.setFloat("Intensity", intensity);
        resolveMaterial.setFloat("MaxFrames", maxFrames);
        // The last pass that needs the previous camera.
        camera.store(previousCameras.computeIfAbsent(context.getViewPort(), key -> new OcclusionCamera.State()));
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        motionVectors.cleanup();
        previousCameras.clear();
        depthMaterial = null;
        sourceMaterial = null;
        traceMaterial = null;
        denoiseMaterial = null;
        resolveMaterial = null;
        applyMaterial = null;
        imageMaterial = null;
        image = null;
        result = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(radius, "radius", 8f);
        oc.write(thickness, "thickness", 0.5f);
        oc.write(intensity, "intensity", 1f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        radius = ic.readFloat("radius", 8f);
        thickness = ic.readFloat("thickness", 0.5f);
        intensity = ic.readFloat("intensity", 1f);
    }
}
