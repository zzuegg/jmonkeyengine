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
import com.jme3.export.Savable;
import com.jme3.material.Material;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.SubsurfaceProfile;
import com.jme3.renderer.framegraph.SubsurfaceProfiles;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.EnumSet;

/**
 * Lets light enter skin, wax, leaves or marble and leave it nearby. This makes them look soft,
 * and lets thin parts such as ears glow when the light is behind them. For
 * {@link RenderSlots#SUBSURFACE_SCATTERING}:
 * <pre>
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
 * graph.setTechnique(RenderSlots.SUBSURFACE_SCATTERING, new SubsurfaceScattering());
 * </pre>
 * Then turn it on for a material:
 * <pre>
 * material.setFloat("Subsurface", 1f);
 * material.setInt("SubsurfaceProfile", SubsurfaceScattering.SKIN);
 * material.setFloat("SubsurfaceTranslucency", 0.7f); // for thin objects
 * </pre>
 * The parameter SubsurfaceMap holds a texture for objects that are not the same everywhere: the
 * strength is in the red channel, and the translucency in the green one. Paint ears green, and leave
 * out hair in the red channel.
 * <p>
 * The profiles describe real sizes for worlds with units of one meter. In other worlds, call
 * {@link #setScale(float)}. A small character in a cartoon also looks better with a larger scale.
 * <p>
 * It works for objects with the material PBRLighting that are lit by
 * {@link com.jme3.renderer.framegraph.technique.DeferredLighting}. All others, and everything with
 * other lighting techniques, look as they do without it. There is no noise, so it needs no temporal
 * anti-aliasing.
 * <p>
 * Things to know:
 * <ul>
 * <li>Light through thin parts stops at shadows of
 * {@link com.jme3.renderer.framegraph.technique.CascadedSunShadows} and
 * {@link com.jme3.renderer.framegraph.technique.LampShadows}. Other shadows also contain the one
 * that the object casts on its own back, so nothing shines through where they are used.</li>
 * <li>Bright and dark objects that both scatter light can have a faint seam where one covers the
 * other in a close view. More samples make it weaker.</li>
 * <li>Light maps are not spread.</li>
 * <li>Where objects with different profiles touch, light gets from one to the other.</li>
 * </ul>
 */
public class SubsurfaceScattering extends RenderTechnique {

    /** The number of the default profile for skin. */
    public static final int SKIN = 0;
    /** The number of the default profile for wax. */
    public static final int WAX = 1;
    /** The number of the default profile for leaves. */
    public static final int LEAF = 2;
    /** The number of the default profile for marble. */
    public static final int MARBLE = 3;

    private final SubsurfaceProfile[] profiles = new SubsurfaceProfile[SubsurfaceProfiles.COUNT];
    private final SubsurfaceProfiles scaledProfiles = new SubsurfaceProfiles();
    private float scale = 1f;
    private int samples = 16;

    private Material collect;
    private Material spreadX;
    private Material spreadY;

    /**
     * Creates the technique with profiles for {@link #SKIN}, {@link #WAX}, {@link #LEAF} and
     * {@link #MARBLE}. The numbers from 4 to 7 are free for your own ones, and are skin until then.
     */
    public SubsurfaceScattering() {
        for (int i = 0; i < profiles.length; i++) {
            profiles[i] = SubsurfaceProfile.skin();
        }
        profiles[WAX] = SubsurfaceProfile.wax();
        profiles[LEAF] = SubsurfaceProfile.leaf();
        profiles[MARBLE] = SubsurfaceProfile.marble();
        updateProfiles();
    }

    private void updateProfiles() {
        for (int i = 0; i < profiles.length; i++) {
            scaledProfiles.set(i, profiles[i].scale(scale));
        }
    }

    /**
     * Returns a profile, without {@link #getScale()}.
     *
     * @param index 0 to 7
     * @return the profile (not null)
     */
    public SubsurfaceProfile getProfile(int index) {
        return profiles[index];
    }

    /**
     * Changes how far light gets in materials with a certain profile.
     *
     * @param index the value of the material parameter SubsurfaceProfile, 0 to 7
     * @param profile the profile (not null)
     */
    public void setProfile(int index, SubsurfaceProfile profile) {
        scaledProfiles.set(index, profile.scale(scale));
        profiles[index] = profile;
    }

    public float getScale() {
        return scale;
    }

    /**
     * Sets the size of all profiles. Choose the number of world units in a meter for a natural look,
     * and more to exaggerate.
     *
     * @param scale greater than 0 (default=1)
     */
    public void setScale(float scale) {
        if (!(scale > 0f && scale < Float.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("scale must be greater than 0: " + scale);
        }
        this.scale = scale;
        updateProfiles();
    }

    public int getSamples() {
        return samples;
    }

    /**
     * Sets how many places are read at most on each side of a pixel, first from left to right and
     * then from top to bottom. Small and distant objects need fewer. Choose more if edges of shadows
     * leave stripes on objects that fill the screen, and fewer for speed.
     *
     * @param samples 2 to 64 (default=16)
     */
    public void setSamples(int samples) {
        if (samples < 2 || samples > 64) {
            throw new IllegalArgumentException("samples must be 2 to 64: " + samples);
        }
        this.samples = samples;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return (caps.contains(Caps.GLSL330) || caps.contains(Caps.OpenGLES30))
                && caps.contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        collect = new Material(assetManager, "Common/MatDefs/Subsurface/Collect.j3md");
        spreadX = new Material(assetManager, "Common/MatDefs/Subsurface/Spread.j3md");
        spreadY = new Material(assetManager, "Common/MatDefs/Subsurface/Spread.j3md");
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.before(RenderSlots.SHADOWS,
                builder -> builder.publish(FrameKeys.SUBSURFACE_PROFILES, scaledProfiles));
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture light = builder.find(FrameKeys.SUBSURFACE_LIGHT);
        if (light == null) {
            // The lighting does not support it.
            return;
        }
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        FrameTexture material = builder.get(FrameKeys.GBUFFER_MATERIAL);
        TextureDesc desc = TextureDesc.screen(Format.RGBA16F).withMipMaps(true);

        // These textures keep their contents because the passes are left out in frames without
        // objects that need them.
        GBufferObjects objects = builder.get(FrameKeys.GBUFFER_OBJECTS);
        FrameTexture visible = builder.createPersistentTexture("Visible subsurface light", desc);
        builder.addPass("Collect subsurface light").write(visible).onlyIf(objects::isScatteringLight)
                .fullscreen(collect)
                .texture("Light", light)
                .texture("Depth", depth)
                .prepare(this::updateCollect);

        FrameTexture[] parts = new FrameTexture[3];
        for (int i = 0; i < parts.length; i++) {
            parts[i] = builder.createPersistentTexture("Spread light " + (i + 1), desc);
        }
        scaledProfiles.bind(builder.addPass("Spread light along x")
                .write(parts[0]).write(parts[1]).write(parts[2]).onlyIf(objects::isScatteringLight)
                .fullscreen(spreadX))
                .texture("Light", visible)
                .texture("Depth", depth)
                .texture("GBufferMaterial", material)
                .prepare(context -> updateSpread(spreadX, samples, context));

        FrameTexture result = builder.createTexture("SceneColor", TextureDesc.screen(builder.getColorFormat()));
        scaledProfiles.bind(builder.addPass("Spread light along y").write(result).fullscreen(spreadY))
                .texture("Light1", parts[0])
                .texture("Light2", parts[1])
                .texture("Light3", parts[2])
                .texture("SceneColor", builder.get(FrameKeys.SCENE_COLOR))
                .texture("GBufferColor", builder.get(FrameKeys.GBUFFER_COLOR))
                .texture("Depth", depth)
                .texture("GBufferMaterial", material)
                .prepare(context -> updateSpread(spreadY,
                        objects.isScatteringLight() ? samples : 0, context));
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    private void updateCollect(PassContext context) {
        Camera camera = context.getCamera();
        collect.setVector4("DepthToDistance", ScreenSpaceReflections.getDepthToDistance(camera));
        collect.setFloat("DistanceShift", PreviousCamera.getDistanceShift(camera));
    }

    private void updateSpread(Material material, int samples, PassContext context) {
        Camera camera = context.getCamera();
        Matrix4f projection = camera.getProjectionMatrix();
        float x = 2f / (Math.abs(projection.m00) * context.getWidth());
        float y = 2f / (Math.abs(projection.m11) * context.getHeight());
        material.setVector4("PixelSize", camera.isParallelProjection()
                ? new Vector4f(0f, 0f, x, y) : new Vector4f(x, y, 0f, 0f));
        material.setVector4("DepthToDistance", ScreenSpaceReflections.getDepthToDistance(camera));
        material.setInt("Samples", samples);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        collect = null;
        spreadX = null;
        spreadY = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(profiles, "profiles", null);
        oc.write(scale, "scale", 1f);
        oc.write(samples, "samples", 16);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        Savable[] saved = ic.readSavableArray("profiles", new Savable[0]);
        for (int i = 0; i < Math.min(saved.length, profiles.length); i++) {
            profiles[i] = (SubsurfaceProfile) saved[i];
        }
        scale = ic.readFloat("scale", 1f);
        samples = ic.readInt("samples", 16);
        updateProfiles();
    }
}
