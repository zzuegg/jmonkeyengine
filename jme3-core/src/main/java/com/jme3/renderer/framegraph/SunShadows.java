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

import com.jme3.light.DirectionalLight;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector4f;
import com.jme3.shader.VarType;
import java.util.Objects;

/**
 * The shadow maps of the sun, published as {@link FrameKeys#SUN_SHADOWS}. Techniques use
 * them to shadow what is not in {@link FrameKeys#SHADOW_MASK}, such as fog, clouds and
 * objects that are drawn with their own materials.
 * <p>
 * A shader imports {@code Common/ShaderLib/SunShadows.glsllib} or
 * {@code Common.ShaderLib.SunShadows}, and its material definition has the parameters
 * {@value #MAP_PARAM} (Texture2D) and {@value #DATA_PARAM} (Vector4Array). Then
 * <pre>
 * SunShadows shadows = builder.find(FrameKeys.SUN_SHADOWS);
 * if (shadows != null) {
 *     shadows.bind(pass);
 * }
 * </pre>
 * connects them. The parameters of a pass are updated in every frame.
 */
public final class SunShadows {

    /** The name of the material parameter for the shadow maps. */
    public static final String MAP_PARAM = "SunShadowMap";
    /** The name of the material parameter for the matrices, ranges and settings. */
    public static final String DATA_PARAM = "SunShadowData";
    /** The largest number of cascades. */
    public static final int MAX_CASCADES = 4;
    /** The length of the array for {@value #DATA_PARAM}. SunShadows.glsllib describes it. */
    public static final int DATA_LENGTH = 10;

    private final DirectionalLight light;
    private final FrameTexture map;
    private final Vector4f[] data;
    private final SunLightMap lightMap;

    /**
     * Describes shadow maps, without clouds.
     *
     * @param light the light (not null, alias created)
     * @param map the depth of all cascades side by side, see {@link #getMatrix} (not null)
     * @param data {@value #DATA_LENGTH} values, as in the other constructor (not null,
     *     alias created)
     */
    public SunShadows(DirectionalLight light, FrameTexture map, Vector4f[] data) {
        this(light, map, data, null);
    }

    /**
     * Describes shadow maps.
     *
     * @param light the light (not null, alias created)
     * @param map the depth of all cascades side by side, see {@link #getMatrix} (not null)
     * @param data {@value #DATA_LENGTH} values in the layout of SunShadows.glsllib, which
     *     the technique updates before the first pass of a frame (not null, alias created)
     * @param lightMap the light that gets through the clouds, or null for no clouds
     */
    public SunShadows(DirectionalLight light, FrameTexture map, Vector4f[] data, SunLightMap lightMap) {
        this.light = Objects.requireNonNull(light, "light");
        this.map = Objects.requireNonNull(map, "map");
        if (data.length != DATA_LENGTH) {
            throw new IllegalArgumentException("needs " + DATA_LENGTH + " values, not " + data.length);
        }
        this.data = data;
        this.lightMap = lightMap;
    }

    public DirectionalLight getLight() {
        return light;
    }

    /**
     * Returns the texture with the depth of all cascades. 0 is closest to the sun.
     *
     * @return the handle (not null)
     */
    public FrameTexture getMap() {
        return map;
    }

    /**
     * Returns the values for {@value #DATA_PARAM}. They change in every frame, before the
     * first pass.
     *
     * @return the pre-existing array (not null)
     */
    public Vector4f[] getData() {
        return data;
    }

    /**
     * Returns the light that gets through the clouds. {@link #bind} and
     * {@link #bindToScene} include it.
     *
     * @return the map, or null for no clouds
     */
    public SunLightMap getLightMap() {
        return lightMap;
    }

    /**
     * Returns the number of cascades. 0 while the light is disabled.
     *
     * @return the number of cascades in this frame
     */
    public int getCascadeCount() {
        return (int) data[3].x;
    }

    /**
     * Returns the distance from the camera where shadows end.
     *
     * @return the distance in world units
     */
    public float getDistance() {
        return data[3].y;
    }

    /**
     * Returns the size of a texel of a cascade.
     *
     * @param cascade the index of the cascade, 0 is the finest
     * @return the size in world units
     */
    public float getTexelSize(int cascade) {
        return data[4 + cascade].w;
    }

    /**
     * Returns the matrix from positions in the world to texture coordinates and depth in
     * {@link #getMap()}. A cascade covers positions with texture coordinates in its own
     * tile. For shaders, use the shader library instead, which is more precise far from
     * the origin of the world.
     *
     * @param cascade the index of the cascade, 0 is the finest
     * @param store storage for the result (modified if not null)
     * @return the matrix (either store or a new instance)
     */
    public Matrix4f getMatrix(int cascade, Matrix4f store) {
        Matrix4f result = store == null ? new Matrix4f() : store;
        int count = getCascadeCount();
        Vector4f c = data[4 + cascade];
        float columns = count > 1 ? 2f : 1f;
        float rows = count > 2 ? 2f : 1f;
        setRow(result, 0, data[0], c.x / columns, (c.y + cascade % 2) / columns);
        setRow(result, 1, data[1], c.x / rows, (c.z + cascade / 2) / rows);
        setRow(result, 2, data[2], data[1].w, data[2].w);
        result.m30 = 0f;
        result.m31 = 0f;
        result.m32 = 0f;
        result.m33 = 1f;
        return result;
    }

    private void setRow(Matrix4f matrix, int row, Vector4f axis, float scale, float offset) {
        Vector4f camera = data[9];
        double distance = (double) axis.x * camera.x + (double) axis.y * camera.y + (double) axis.z * camera.z;
        matrix.set(row, 0, axis.x * scale);
        matrix.set(row, 1, axis.y * scale);
        matrix.set(row, 2, axis.z * scale);
        matrix.set(row, 3, (float) (offset - distance * scale));
    }

    /**
     * Lets the material of a fullscreen pass read these shadows. Those of clouds are only
     * included if the material has the parameters of {@link SunLightMap}, too.
     *
     * @param pass a pass with a material that has both parameters (not null)
     * @return the pass
     */
    public FramePass bind(FramePass pass) {
        if (lightMap != null && pass.hasMaterialParam(SunLightMap.MAP_PARAM)) {
            lightMap.bind(pass);
        }
        return pass.texture(MAP_PARAM, map).param(DATA_PARAM, data);
    }

    /**
     * Shadows the objects of the scene that a pass draws, if their materials support it.
     *
     * @param pass a pass that draws objects with their own materials (not null)
     * @return the pass
     */
    public FramePass bindToScene(FramePass pass) {
        if (lightMap != null) {
            lightMap.bindToScene(pass);
        }
        return pass.sceneTexture(MAP_PARAM, map).sceneParam(DATA_PARAM, VarType.Vector4Array, data);
    }
}
