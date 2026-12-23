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
import com.jme3.shader.VarType;
import java.util.Objects;

/**
 * A map of the light of the sun that gets through something high above the scene, such as
 * clouds. Published as {@link FrameKeys#SUN_LIGHT_MAP}.
 * <p>
 * A shader imports {@code Common/ShaderLib/SunLightMap.glsllib}, and its material
 * definition has the parameters {@value #MAP_PARAM} (Texture2D -LINEAR) and
 * {@value #DATA_PARAM} (Vector4Array). Then
 * <pre>
 * SunLightMap lightMap = builder.find(FrameKeys.SUN_LIGHT_MAP);
 * if (lightMap != null) {
 *     lightMap.bind(pass);
 * }
 * </pre>
 * connects them. The parameters of a pass are updated in every frame.
 */
public final class SunLightMap {

    /** The name of the material parameter for the map. */
    public static final String MAP_PARAM = "SunLightMap";
    /** The name of the material parameter that places the map in the world. */
    public static final String DATA_PARAM = "SunLightMapData";
    /** The length of the array for {@value #DATA_PARAM}. SunLightMap.glsllib describes it. */
    public static final int DATA_LENGTH = 3;

    private final FrameTexture map;
    private final Vector4f[] data;

    /**
     * Describes a map.
     *
     * @param map the share of the light in the red channel, with mip maps (not null)
     * @param data {@value #DATA_LENGTH} values in the layout of SunLightMap.glsllib, which
     *     the technique updates in every frame before anything reads them (not null, alias
     *     created)
     */
    public SunLightMap(FrameTexture map, Vector4f[] data) {
        this.map = Objects.requireNonNull(map, "map");
        if (data.length != DATA_LENGTH) {
            throw new IllegalArgumentException("needs " + DATA_LENGTH + " values, not " + data.length);
        }
        this.data = data;
    }

    /**
     * Returns the texture.
     *
     * @return the handle (not null)
     */
    public FrameTexture getMap() {
        return map;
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
     * Lets the material of a fullscreen pass read the map.
     *
     * @param pass a pass with a material that has both parameters (not null)
     * @return the pass
     */
    public FramePass bind(FramePass pass) {
        return pass.texture(MAP_PARAM, map).param(DATA_PARAM, data);
    }

    /**
     * Lets the objects of the scene that a pass draws read the map, if their materials
     * support it. Use {@link SunShadows#bindToScene} instead if there are shadows of the sun.
     *
     * @param pass a pass that draws objects with their own materials (not null)
     * @return the pass
     */
    public FramePass bindToScene(FramePass pass) {
        return pass.sceneTexture(MAP_PARAM, map).sceneParam(DATA_PARAM, VarType.Vector4Array, data);
    }
}
