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

import com.jme3.math.Vector4f;
import java.util.Objects;

/**
 * Fog in front of the camera and the light in it, published as {@link FrameKeys#FOG_GRID}.
 * It is already on everything that was drawn before {@link RenderSlots#TRANSPARENCY}.
 * Techniques use it to put fog on what they draw later.
 * <p>
 * A shader imports {@code Common/ShaderLib/FogGrid.glsllib}, and its material definition has
 * the parameters {@value #GRID_PARAM} (Texture2D) and {@value #DATA_PARAM} (Vector4Array).
 * Then
 * <pre>
 * FogGrid fog = builder.find(FrameKeys.FOG_GRID);
 * if (fog != null) {
 *     fog.bind(pass);
 * }
 * </pre>
 * connects them.
 */
public final class FogGrid {

    /** The name of the material parameter for the texture. */
    public static final String GRID_PARAM = "FogGrid";
    /** The name of the material parameter for the size of the grid. */
    public static final String DATA_PARAM = "FogGridData";
    /** The length of the array for {@value #DATA_PARAM}. FogGrid.glsllib describes it. */
    public static final int DATA_LENGTH = 2;

    private final FrameTexture texture;
    private final Vector4f[] data;

    /**
     * Describes a grid.
     *
     * @param texture all slices side by side (not null)
     * @param data {@value #DATA_LENGTH} values in the layout of FogGrid.glsllib, which the
     *     technique updates in every frame (not null, alias created)
     */
    public FogGrid(FrameTexture texture, Vector4f[] data) {
        this.texture = Objects.requireNonNull(texture, "texture");
        if (data.length != DATA_LENGTH) {
            throw new IllegalArgumentException("needs " + DATA_LENGTH + " values, not " + data.length);
        }
        this.data = data;
    }

    /**
     * Returns the texture with the slices of the grid.
     *
     * @return the handle (not null)
     */
    public FrameTexture getTexture() {
        return texture;
    }

    /**
     * Returns the values for {@value #DATA_PARAM}.
     *
     * @return the pre-existing array (not null)
     */
    public Vector4f[] getData() {
        return data;
    }

    /**
     * Lets the material of a fullscreen pass read this fog.
     *
     * @param pass a pass with a material that has both parameters (not null)
     * @return the pass
     */
    public FramePass bind(FramePass pass) {
        return pass.texture(GRID_PARAM, texture).param(DATA_PARAM, data);
    }
}
