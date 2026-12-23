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
import com.jme3.math.Matrix3f;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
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
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * Darkens corners and gaps that little light of the environment reaches. Goes into
 * {@link RenderSlots#AMBIENT_OCCLUSION}:
 * <pre>
 * graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
 * graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, new GroundTruthAmbientOcclusion());
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
 * </pre>
 * With these techniques, it only darkens ambient light and light probes, as in reality.
 * It also works with any other lighting, including
 * {@link com.jme3.renderer.framegraph.technique.ForwardLighting}. It then darkens the
 * finished image of the opaque scene, including direct light and glowing surfaces, unless
 * the materials support {@link #setAmbientShareInAlpha(boolean)}.
 * <p>
 * It measures at half the resolution and only a few directions per pixel. The rest comes
 * from neighboring pixels and earlier frames, which are followed when the camera or
 * objects move, see {@link MotionVectors}.
 * <p>
 * Only what is visible in the image can occlude. With deferred lighting, objects that it
 * draws forward neither occlude nor get darker. Needs OpenGL 3.3 or OpenGL ES 3.0 with
 * floating point render targets.
 */
public class GroundTruthAmbientOcclusion extends RenderTechnique {

    /**
     * How much work goes into each frame. A lower quality has more noise while things move.
     */
    public enum Quality {
        /** For slow or mobile hardware. */
        LOW(1, 4),
        /** The default. */
        MEDIUM(1, 8),
        /** For fast hardware. */
        HIGH(2, 10),
        /** For screenshots and comparisons. */
        ULTRA(8, 32);

        private final int slices;
        private final int steps;

        Quality(int slices, int steps) {
            this.slices = slices;
            this.steps = steps;
        }
    }

    /** Where the camera was when a view port was rendered the last time. */
    private static final class CameraState {
        final Vector3f location = new Vector3f();
        final Matrix3f worldToView = new Matrix3f();
        final Vector4f viewScaleOffset = new Vector4f();

        void set(CameraState other) {
            location.set(other.location);
            worldToView.set(other.worldToView);
            viewScaleOffset.set(other.viewScaleOffset);
        }
    }

    /** What the passes in one place of the frame remember. Both places can be in use at once. */
    private static final class Memory {
        final MotionVectors motionVectors = new MotionVectors();
        final Map<ViewPort, CameraState> previousCameras = new WeakHashMap<>();
    }

    /** Changes the noise and the texels every frame. Repeats after this many frames. */
    private static final int NOISE_FRAMES = 64;
    private static final int DENOISE_PASSES = 2;

    private float radius = 1f;
    private float intensity = 1f;
    private Quality quality = Quality.MEDIUM;
    private boolean bentNormals;
    private boolean temporal = true;
    private boolean ambientShareInAlpha;
    private float unknownAmbientShare = 1f;
    private int maxFrames = 24;

    private Format distanceFormat = Format.R32F;
    private Material depthMaterial;
    private Material traceMaterial;
    private Material denoiseMaterial;
    private Material resolveMaterial;
    private Material applyMaterial;
    private Memory early;
    private Memory late;
    private FrameTexture result;

    private final CameraState current = new CameraState();
    private final Matrix4f viewToPreviousView = new Matrix4f();
    private final Matrix3f rotation = new Matrix3f();
    private final Matrix3f viewToWorld = new Matrix3f();
    private final Vector2f texelOffset = new Vector2f();
    private final Vector2f pixelsPerUnit = new Vector2f();
    private final Vector3f direction = new Vector3f();
    private final Vector3f translation = new Vector3f();

    public float getRadius() {
        return radius;
    }

    /**
     * Sets how far away an object can be and still darken a surface. The effect gets
     * weaker over the last 60% of that distance.
     *
     * @param radius the distance in world units (greater than 0, default 1)
     */
    public void setRadius(float radius) {
        if (!(radius > 0f)) {
            throw new IllegalArgumentException("radius must be greater than 0: " + radius);
        }
        this.radius = radius;
    }

    public float getIntensity() {
        return intensity;
    }

    /**
     * Sets how dark the occlusion looks, as an exponent.
     *
     * @param intensity 0 for no occlusion, 1 for what was measured, more to exaggerate
     *     (not negative, default 1)
     */
    public void setIntensity(float intensity) {
        if (!(intensity >= 0f)) {
            throw new IllegalArgumentException("intensity must not be negative: " + intensity);
        }
        this.intensity = intensity;
    }

    public Quality getQuality() {
        return quality;
    }

    /**
     * Sets how much work goes into each frame.
     *
     * @param quality the quality (not null, default MEDIUM)
     */
    public void setQuality(Quality quality) {
        this.quality = Objects.requireNonNull(quality, "quality");
    }

    public boolean isBentNormals() {
        return bentNormals;
    }

    /**
     * Also measures from which direction the most light can come, and publishes
     * {@link FrameKeys#BENT_NORMALS}. With
     * {@link com.jme3.renderer.framegraph.technique.DeferredLighting}, light probes then
     * light corners from their open side. Has no effect on other lighting.
     *
     * @param bentNormals true to turn on (default false)
     */
    public void setBentNormals(boolean bentNormals) {
        if (this.bentNormals != bentNormals) {
            this.bentNormals = bentNormals;
            invalidate();
        }
    }

    public boolean isTemporal() {
        return temporal;
    }

    /**
     * Reuses the results of earlier frames. Without this, the noise stands still and is
     * more visible, which is only useful if single frames are rendered.
     *
     * @param temporal true to reuse them (default true)
     */
    public void setTemporal(boolean temporal) {
        if (this.temporal != temporal) {
            this.temporal = temporal;
            invalidate();
        }
    }

    public boolean isAmbientShareInAlpha() {
        return ambientShareInAlpha;
    }

    /**
     * Darkens only ambient light if the lighting does not read the occlusion itself, as with
     * {@link com.jme3.renderer.framegraph.technique.ForwardLighting}. For this, the materials
     * of all opaque objects have to write into the alpha of their color how much of it is
     * ambient light: 0 is only direct light and glow, which stay as they are, and 1 is only
     * ambient light. Usual materials write 1, so they get darker as a whole. Afterwards the
     * alpha is 1. Has no effect if the lighting has used the occlusion.
     * <p>
     * If an object has more lights than fit into one pass, the engine multiplies the light of
     * the further passes with their alpha. A material must write 1 in these passes, where
     * g_IsFirstLightPass is false. All light of such objects then counts as ambient light, so
     * use clustered lights or enough lights per pass, see
     * {@link com.jme3.renderer.RenderManager#setSinglePassLightBatchSize(int)}. Without this
     * technique, or if the lighting uses the occlusion, the alpha stays as the materials write it.
     *
     * @param ambientShareInAlpha true if the materials do so (default false)
     */
    public void setAmbientShareInAlpha(boolean ambientShareInAlpha) {
        if (this.ambientShareInAlpha != ambientShareInAlpha) {
            this.ambientShareInAlpha = ambientShareInAlpha;
            invalidate();
        }
    }

    public float getUnknownAmbientShare() {
        return unknownAmbientShare;
    }

    /**
     * Sets how much of the light is taken as ambient where the alpha is 1, as usual materials
     * write it. With less than 1 they get less dark in sunlight, next to materials that
     * tell their share. Those must stay below 0.99 then. Only has an effect together with
     * {@link #setAmbientShareInAlpha(boolean)}.
     *
     * @param share the share, from 0 to 1 (default 1)
     */
    public void setUnknownAmbientShare(float share) {
        if (!(share >= 0f && share <= 1f)) {
            throw new IllegalArgumentException("The share must be from 0 to 1.");
        }
        if (unknownAmbientShare != share) {
            unknownAmbientShare = share;
            invalidate();
        }
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return (caps.contains(Caps.GLSL330) || caps.contains(Caps.OpenGLES30))
                && caps.contains(Caps.HalfFloatColorBufferR)
                && caps.contains(Caps.HalfFloatColorBufferRG)
                && caps.contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        depthMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionDepth.j3md");
        traceMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionTrace.j3md");
        denoiseMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionDenoise.j3md");
        resolveMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionResolve.j3md");
        applyMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionApply.j3md");
        early = new Memory();
        early.motionVectors.initialize(assetManager);
        late = new Memory();
        late.motionVectors.initialize(assetManager);
        distanceFormat = renderManager.getRenderer().getCaps().contains(Caps.FloatColorBufferR)
                ? Format.R32F : Format.R16F;
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.after(RenderSlots.LIGHTING, this::applyToImage);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        result = null;
        FrameTexture depth = builder.find(FrameKeys.SCENE_DEPTH);
        if (depth != null) {
            result = addPasses(builder, "Occlusion", early, depth, builder.find(FrameKeys.NORMALS),
                    bentNormals);
        }
    }

    /** Darkens the finished image if the lighting has not used the occlusion. */
    private void applyToImage(FrameGraphBuilder builder) {
        FrameTexture own = result;
        result = null;
        if (builder.find(FrameKeys.AMBIENT_OCCLUSION) != own || own != null && builder.isRead(own)) {
            return; // or another technique has replaced it
        }
        // The normals can belong to another depth buffer, or lack objects that were drawn
        // later. If there already are passes, nothing uses them, so the graph skips them.
        FrameTexture occlusion = addPasses(builder, "Late occlusion", late,
                builder.get(FrameKeys.SCENE_DEPTH), null, false);
        FrameTexture color = builder.createTexture("SceneColor with occlusion",
                TextureDesc.screen(builder.getColorFormat()));
        FramePass pass = builder.addPass("Occlusion apply").write(color).fullscreen(applyMaterial)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .texture("Occlusion", occlusion)
                .param("AmbientShareInAlpha", ambientShareInAlpha)
                .param("UnknownShare", unknownAmbientShare);
        if (ambientShareInAlpha) {
            pass.texture("Depth", builder.get(FrameKeys.SCENE_DEPTH));
        }
        builder.publish(FrameKeys.SCENE_COLOR, color);
    }

    private FrameTexture addPasses(FrameGraphBuilder builder, String name, Memory memory, FrameTexture depth,
            FrameTexture normals, boolean bentNormals) {
        FrameTexture[] distances = new FrameTexture[3];
        for (int i = 0; i < distances.length; i++) {
            FrameTexture source = i == 0 ? depth : distances[i - 1];
            distances[i] = builder.createTexture(name + " distance " + i,
                    TextureDesc.fixed(distanceFormat, half(source.getWidth()), half(source.getHeight()))
                            .withLinearFilter(false));
            builder.addPass(name + " distance " + i).write(distances[i]).fullscreen(depthMaterial)
                    .texture("Texture", source)
                    .param("FromDepth", i == 0)
                    .param("HalfPrecision", distanceFormat == Format.R16F)
                    .prepare(context -> updateCamera(depthMaterial, context, depth));
        }

        TextureDesc desc = TextureDesc.fixed(bentNormals ? Format.RGBA16F : Format.R16F,
                distances[0].getWidth(), distances[0].getHeight()).withLinearFilter(false);
        FrameTexture occlusion = builder.createTexture(name + " raw", desc);
        FramePass trace = builder.addPass(name + " trace").write(occlusion).fullscreen(traceMaterial)
                .texture("Distance0", distances[0])
                .texture("Distance1", distances[1])
                .texture("Distance2", distances[2])
                .texture("Depth", depth)
                .param("BentNormals", bentNormals)
                .prepare(context -> updateTrace(context, depth));
        if (normals != null) {
            trace.texture("Normals", normals);
        }

        for (int i = 0; i < DENOISE_PASSES; i++) {
            FrameTexture smooth = builder.createTexture(name + " denoised " + i, desc);
            builder.addPass(name + " denoise " + i).write(smooth).fullscreen(denoiseMaterial)
                    .texture("Texture", occlusion)
                    .texture("Distance", distances[0])
                    .param("Step", 1 << i)
                    .prepare(context -> updateCamera(denoiseMaterial, context, depth));
            occlusion = smooth;
        }
        return addResolve(builder, name, memory, depth, normals, bentNormals, occlusion, distances[0]);
    }

    private FrameTexture addResolve(FrameGraphBuilder builder, String name, Memory memory, FrameTexture depth,
            FrameTexture normals, boolean bentNormals, FrameTexture occlusion, FrameTexture distance) {
        TextureDesc desc = TextureDesc.screen(Format.RGBA16F).withLinearFilter(false);
        TextureDesc bentDesc = desc.withFormat(Format.RG16F);
        FrameHistory history = temporal ? builder.createHistory(name, desc) : null;
        FrameHistory bentHistory = temporal && bentNormals
                ? builder.createHistory(name + " bent normals", bentDesc) : null;

        FrameTexture velocity = temporal ? memory.motionVectors.build(builder) : null;

        FrameTexture output = temporal ? history.current() : builder.createTexture(name, desc);
        FramePass resolve = builder.addPass(name + " resolve").write(output);
        if (bentNormals) {
            FrameTexture bent = temporal ? bentHistory.current()
                    : builder.createTexture(name + " bent normals", bentDesc);
            resolve.write(bent);
            builder.publish(FrameKeys.BENT_NORMALS, bent);
        }
        resolve.fullscreen(resolveMaterial)
                .texture("Texture", occlusion)
                .texture("Distance", distance)
                .texture("Depth", depth)
                .param("BentNormals", bentNormals)
                .prepare(context -> updateResolve(context, memory, depth, history, bentHistory));
        if (bentNormals && normals != null) {
            resolve.texture("Normals", normals);
        }
        if (temporal) {
            resolve.texture("History", history.previous());
            if (bentNormals) {
                resolve.texture("BentNormalHistory", bentHistory.previous());
            }
            resolve.texture("Velocity", velocity);
        }
        builder.publish(FrameKeys.AMBIENT_OCCLUSION, output);
        return output;
    }

    private static int half(int size) {
        return (size + 1) / 2;
    }

    // -------------------------------------------------------------- every frame

    private void updateCamera(Material material, PassContext context, FrameTexture depth) {
        Camera camera = context.getCamera();
        Matrix4f projection = camera.getProjectionMatrix();
        boolean orthographic = projection.m33 != 0f;
        if (orthographic) {
            current.viewScaleOffset.set(2f / projection.m00, 2f / projection.m11,
                    (-1f - projection.m03) / projection.m00, (-1f - projection.m13) / projection.m11);
        } else {
            current.viewScaleOffset.set(2f / projection.m00, 2f / projection.m11,
                    (projection.m02 - 1f) / projection.m00, (projection.m12 - 1f) / projection.m11);
        }
        current.location.set(camera.getLocation());
        if (orthographic) {
            // Distances start at the near plane, which can be far from the camera.
            float near = (projection.m23 + 1f) / projection.m22;
            current.location.addLocal(camera.getDirection(direction).multLocal(near));
            float range = 2f / Math.abs(projection.m22);
            material.setFloat("DepthRange", range);
            material.setFloat("DepthError", range * (distanceFormat == Format.R16F ? 1e-3f : 4e-7f));
        }
        camera.getViewMatrix().toRotationMatrix(current.worldToView);

        // All four pixels in turn, diagonal ones first.
        int texel = temporal ? (int) (context.getFrame() & 3) : 0;
        texelOffset.set(texel & 1, (texel & 1) ^ (texel >> 1));
        material.setVector4("ViewScaleOffset", current.viewScaleOffset);
        material.setVector2("TexelOffset", texelOffset);
        material.setBoolean("Orthographic", orthographic);
        material.setFloat("Radius", radius);
        material.setFloat("PixelSize", current.viewScaleOffset.y / depth.getHeight());
    }

    private void updateNormal(Material material, PassContext context) {
        material.setParam("WorldToView", VarType.Matrix3, current.worldToView);
        pixelsPerUnit.set(context.getWidth() / current.viewScaleOffset.x,
                context.getHeight() / current.viewScaleOffset.y);
        material.setVector2("PixelsPerUnit", pixelsPerUnit);
    }

    private void updateTrace(PassContext context, FrameTexture depth) {
        updateCamera(traceMaterial, context, depth);
        updateNormal(traceMaterial, context);
        // The step between frames is the one of XeGTAO, chosen to give well spread values.
        traceMaterial.setFloat("NoiseIndex", temporal ? 288f * (context.getFrame() % NOISE_FRAMES) : 0f);
        traceMaterial.setInt("Slices", quality.slices);
        traceMaterial.setInt("Steps", quality.steps);
    }

    private void updateResolve(PassContext context, Memory memory, FrameTexture depth, FrameHistory history,
            FrameHistory bentHistory) {
        updateCamera(resolveMaterial, context, depth);
        updateNormal(resolveMaterial, context);
        resolveMaterial.setFloat("Intensity", intensity);
        viewToWorld.set(current.worldToView).transposeLocal();
        resolveMaterial.setParam("ViewToWorld", VarType.Matrix3, viewToWorld);

        CameraState previous = memory.previousCameras.get(context.getViewPort());
        boolean valid = history != null && previous != null && context.isHistoryValid(history);
        resolveMaterial.setBoolean("UseHistory", valid);
        // Bent normals can have been turned on later.
        resolveMaterial.setBoolean("UseBentHistory",
                valid && bentHistory != null && context.isHistoryValid(bentHistory));
        if (valid) {
            // Relative to the camera, to stay precise far from the origin of the world.
            previous.worldToView.mult(viewToWorld, rotation);
            previous.worldToView.mult(current.location.subtract(previous.location, translation), translation);
            viewToPreviousView.setTransform(translation, Vector3f.UNIT_XYZ, rotation);
            resolveMaterial.setMatrix4("ViewToPreviousView", viewToPreviousView);
            resolveMaterial.setVector4("PreviousViewScaleOffset", previous.viewScaleOffset);
            resolveMaterial.setFloat("MaxFrames", maxFrames);
        }
        if (previous == null) {
            previous = new CameraState();
            memory.previousCameras.put(context.getViewPort(), previous);
        }
        previous.set(current);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        early.motionVectors.cleanup();
        early = null;
        late.motionVectors.cleanup();
        late = null;
        depthMaterial = null;
        traceMaterial = null;
        denoiseMaterial = null;
        resolveMaterial = null;
        applyMaterial = null;
        result = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(radius, "radius", 1f);
        oc.write(intensity, "intensity", 1f);
        oc.write(quality, "quality", Quality.MEDIUM);
        oc.write(bentNormals, "bentNormals", false);
        oc.write(temporal, "temporal", true);
        oc.write(ambientShareInAlpha, "ambientShareInAlpha", false);
        oc.write(unknownAmbientShare, "unknownAmbientShare", 1f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        radius = ic.readFloat("radius", 1f);
        intensity = ic.readFloat("intensity", 1f);
        quality = ic.readEnum("quality", Quality.class, Quality.MEDIUM);
        bentNormals = ic.readBoolean("bentNormals", false);
        temporal = ic.readBoolean("temporal", true);
        ambientShareInAlpha = ic.readBoolean("ambientShareInAlpha", false);
        unknownAmbientShare = ic.readFloat("unknownAmbientShare", 1f);
    }
}
