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
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.SubsurfaceProfile;
import com.jme3.renderer.framegraph.SubsurfaceProfiles;
import java.io.IOException;
import java.util.EnumSet;

/**
 * The settings that all techniques for {@link RenderSlots#SUBSURFACE_SCATTERING} in this package
 * share: {@link SubsurfaceScattering} and {@link DiscSubsurfaceScattering}.
 */
public abstract class SubsurfaceTechnique extends RenderTechnique {

    /** The number of the default profile for skin. */
    public static final int SKIN = 0;
    /** The number of the default profile for wax. */
    public static final int WAX = 1;
    /** The number of the default profile for leaves. */
    public static final int LEAF = 2;
    /** The number of the default profile for marble. */
    public static final int MARBLE = 3;

    private final SubsurfaceProfile[] profiles = new SubsurfaceProfile[SubsurfaceProfiles.COUNT];
    final SubsurfaceProfiles scaledProfiles = new SubsurfaceProfiles();
    private float scale = 1f;

    SubsurfaceTechnique() {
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

    @Override
    public boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return (caps.contains(Caps.GLSL330) || caps.contains(Caps.OpenGLES30))
                && caps.contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.before(RenderSlots.SHADOWS,
                builder -> builder.publish(FrameKeys.SUBSURFACE_PROFILES, scaledProfiles));
    }

    /** Tells a material how large pixels are. */
    static void updatePixelSize(Material material, PassContext context) {
        Camera camera = context.getCamera();
        Matrix4f projection = camera.getProjectionMatrix();
        float x = 2f / (Math.abs(projection.m00) * context.getWidth());
        float y = 2f / (Math.abs(projection.m11) * context.getHeight());
        material.setVector4("PixelSize", camera.isParallelProjection()
                ? new Vector4f(0f, 0f, x, y) : new Vector4f(x, y, 0f, 0f));
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(profiles, "profiles", null);
        oc.write(scale, "scale", 1f);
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
        updateProfiles();
    }
}
