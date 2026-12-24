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
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.MotionVectors;
import com.jme3.shader.VarType;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.Map;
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
public class GroundTruthAmbientOcclusion extends OcclusionTechnique {

    /** What the passes in one place of the frame remember. Both places can be in use at once. */
    private static final class Memory {
        final MotionVectors motionVectors = new MotionVectors();
        final Map<ViewPort, OcclusionCamera.State> previousCameras = new WeakHashMap<>();
    }

    /** Changes the noise and the texels every frame. Repeats after this many frames. */
    private static final int NOISE_FRAMES = 64;
    private static final int DENOISE_PASSES = 2;

    private boolean bentNormals;
    private boolean temporal = true;
    private int maxFrames = 24;

    private Material depthMaterial;
    private Material traceMaterial;
    private Material denoiseMaterial;
    private Material resolveMaterial;
    private Memory early;
    private Memory late;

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

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        depthMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionDepth.j3md");
        traceMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionTrace.j3md");
        denoiseMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionDenoise.j3md");
        resolveMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionResolve.j3md");
        early = new Memory();
        early.motionVectors.initialize(assetManager);
        late = new Memory();
        late.motionVectors.initialize(assetManager);
    }

    @Override
    FrameTexture addPasses(FrameGraphBuilder builder, boolean isLate, FrameTexture depth, FrameTexture normals) {
        String name = isLate ? "Late occlusion" : "Occlusion";
        Memory memory = isLate ? late : early;
        // Nothing reads them anymore after the lighting.
        boolean bentNormals = this.bentNormals && !isLate;
        FrameTexture[] distances = new FrameTexture[3];
        for (int i = 0; i < distances.length; i++) {
            FrameTexture source = i == 0 ? depth : distances[i - 1];
            distances[i] = builder.createTexture(name + " distance " + i,
                    TextureDesc.fixed(camera.getDistanceFormat(), OcclusionCamera.half(source.getWidth()), OcclusionCamera.half(source.getHeight()))
                            .withLinearFilter(false));
            builder.addPass(name + " distance " + i).write(distances[i]).fullscreen(depthMaterial)
                    .texture("Texture", source)
                    .param("FromDepth", i == 0)
                    .param("HalfPrecision", camera.getDistanceFormat() == Format.R16F)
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

    // -------------------------------------------------------------- every frame

    private void updateCamera(Material material, PassContext context, FrameTexture depth) {
        // All four pixels in turn, diagonal ones first.
        int texel = temporal ? (int) (context.getFrame() & 3) : 0;
        camera.apply(material, context, depth, getRadius(), texel & 1, (texel & 1) ^ (texel >> 1));
    }

    private void updateTrace(PassContext context, FrameTexture depth) {
        updateCamera(traceMaterial, context, depth);
        camera.applyNormals(traceMaterial, context);
        // The step between frames is the one of XeGTAO, chosen to give well spread values.
        traceMaterial.setFloat("NoiseIndex", temporal ? 288f * (context.getFrame() % NOISE_FRAMES) : 0f);
        traceMaterial.setInt("Slices", byQuality(1, 1, 2, 8));
        traceMaterial.setInt("Steps", byQuality(4, 8, 10, 32));
    }

    private void updateResolve(PassContext context, Memory memory, FrameTexture depth, FrameHistory history,
            FrameHistory bentHistory) {
        updateCamera(resolveMaterial, context, depth);
        camera.applyNormals(resolveMaterial, context);
        resolveMaterial.setFloat("Intensity", getIntensity());
        resolveMaterial.setParam("ViewToWorld", VarType.Matrix3, camera.getViewToWorld());

        OcclusionCamera.State previous = memory.previousCameras.get(context.getViewPort());
        boolean valid = history != null && previous != null && context.isHistoryValid(history);
        resolveMaterial.setBoolean("UseHistory", valid);
        // Bent normals can have been turned on later.
        resolveMaterial.setBoolean("UseBentHistory",
                valid && bentHistory != null && context.isHistoryValid(bentHistory));
        if (valid) {
            camera.applyPrevious(resolveMaterial, previous);
            resolveMaterial.setFloat("MaxFrames", maxFrames);
        }
        if (previous == null) {
            previous = new OcclusionCamera.State();
            memory.previousCameras.put(context.getViewPort(), previous);
        }
        camera.store(previous);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        super.cleanup(renderManager);
        early.motionVectors.cleanup();
        early = null;
        late.motionVectors.cleanup();
        late = null;
        depthMaterial = null;
        traceMaterial = null;
        denoiseMaterial = null;
        resolveMaterial = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(bentNormals, "bentNormals", false);
        oc.write(temporal, "temporal", true);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        bentNormals = ic.readBoolean("bentNormals", false);
        temporal = ic.readBoolean("temporal", true);
    }
}
