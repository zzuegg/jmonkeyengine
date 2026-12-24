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
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import java.io.IOException;
import java.util.EnumSet;

/**
 * What the techniques share that measure ambient occlusion in the image. They publish it for
 * the lighting, or darken the finished image if the lighting does not use it.
 */
abstract class OcclusionTechnique extends RenderTechnique {

    final OcclusionCamera camera = new OcclusionCamera();
    private float radius = 1f;
    private float intensity = 1f;
    private boolean ambientShareInAlpha;
    private float unknownAmbientShare = 1f;
    private Material applyMaterial;
    private FrameTexture result;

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
        applyMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/OcclusionApply.j3md");
        camera.initialize(renderManager.getRenderer());
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.after(RenderSlots.LIGHTING, this::applyToImage);
    }

    @Override
    protected final void build(FrameGraphBuilder builder) {
        result = null;
        FrameTexture depth = builder.find(FrameKeys.SCENE_DEPTH);
        if (depth != null) {
            result = addPasses(builder, false, depth, builder.find(FrameKeys.NORMALS));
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
        FrameTexture occlusion = addPasses(builder, true, builder.get(FrameKeys.SCENE_DEPTH), null);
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

    /**
     * Adds the passes that measure the occlusion, and publishes it.
     *
     * @param isLate false before the lighting, true after it. The graph can contain both.
     * @param depth the depth buffer (not null)
     * @param normals the normals, or null to derive them from the depth
     * @return the occlusion
     */
    abstract FrameTexture addPasses(FrameGraphBuilder builder, boolean isLate, FrameTexture depth,
            FrameTexture normals);

    @Override
    protected void cleanup(RenderManager renderManager) {
        applyMaterial = null;
        result = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(radius, "radius", 1f);
        oc.write(intensity, "intensity", 1f);
        oc.write(ambientShareInAlpha, "ambientShareInAlpha", false);
        oc.write(unknownAmbientShare, "unknownAmbientShare", 1f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        radius = ic.readFloat("radius", 1f);
        intensity = ic.readFloat("intensity", 1f);
        ambientShareInAlpha = ic.readBoolean("ambientShareInAlpha", false);
        unknownAmbientShare = ic.readFloat("unknownAmbientShare", 1f);
    }
}
