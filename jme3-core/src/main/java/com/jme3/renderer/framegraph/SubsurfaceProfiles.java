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
package com.jme3.renderer.framegraph;

import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import java.util.Objects;

/**
 * The profiles that the materials of a scene can choose from, published as
 * {@link FrameKeys#SUBSURFACE_PROFILES}.
 * <p>
 * A shader imports {@code Common/ShaderLib/Subsurface.glsllib}, and its material definition
 * has the parameter {@value #DATA_PARAM} (Vector4Array).
 */
public final class SubsurfaceProfiles {

    /** The name of the material parameter for the profiles. */
    public static final String DATA_PARAM = "SubsurfaceData";
    /** The number of profiles. */
    public static final int COUNT = 8;

    private final SubsurfaceProfile[] profiles = new SubsurfaceProfile[COUNT];
    private final Vector4f[] data = new Vector4f[COUNT];

    /**
     * Creates {@value #COUNT} profiles for skin.
     */
    public SubsurfaceProfiles() {
        for (int i = 0; i < COUNT; i++) {
            data[i] = new Vector4f();
            set(i, SubsurfaceProfile.skin());
        }
    }

    public SubsurfaceProfile get(int index) {
        return profiles[index];
    }

    /**
     * Changes a profile. Techniques use it from the next pass on.
     *
     * @param index 0 to 7, the number that materials choose it with
     * @param profile the profile (not null)
     */
    public void set(int index, SubsurfaceProfile profile) {
        profiles[index] = Objects.requireNonNull(profile, "profile");
        Vector3f distance = profile.getDistance();
        data[index].set(distance.x, distance.y, distance.z, profile.getMaxThickness());
    }

    /**
     * Lets the material of a fullscreen pass read the profiles.
     *
     * @param pass a pass with a material that has the parameter {@value #DATA_PARAM} (not null)
     * @return the pass
     */
    public FramePass bind(FramePass pass) {
        return pass.param(DATA_PARAM, data);
    }
}
