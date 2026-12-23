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

import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.material.RenderState.BlendFunc;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.TechniqueDef;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.framegraph.technique.OpaqueScene;
import com.jme3.scene.Geometry;
import com.jme3.shader.VarType;
import com.jme3.util.SafeArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Fog in front of the camera and the light in it, published as {@link FrameKeys#FOG_GRID}.
 * It is already on everything that was drawn before {@link RenderSlots#TRANSPARENCY}.
 * Techniques use it to put fog on what they draw later.
 * <p>
 * A shader imports {@code Common/ShaderLib/FogGrid.glsllib}, and its material definition has
 * the parameters {@value #GRID_PARAM} (Texture2D) and {@value #DATA_PARAM} (Vector4Array).
 * For a fullscreen pass,
 * <pre>
 * FogGrid fog = builder.find(FrameKeys.FOG_GRID);
 * if (fog != null) {
 *     fog.bind(pass);
 * }
 * </pre>
 * connects them. A pass that draws objects uses {@link #render} instead.
 */
public final class FogGrid {

    /** The name of the material parameter for the texture. */
    public static final String GRID_PARAM = "FogGrid";
    /** The name of the material parameter for the size of the grid. */
    public static final String DATA_PARAM = "FogGridData";
    /** The length of the array for {@value #DATA_PARAM}. FogGrid.glsllib describes it. */
    public static final int DATA_LENGTH = 5;

    /** The texture of the fog and those of ClusteredLights. */
    private static final String[] CLUSTER_PARAMS = {GRID_PARAM, "ClusterLights", "ClusterIndices"};

    private final FrameTexture texture;
    private final Vector4f[] data;
    private final RenderState mergedState = new RenderState();
    private final MatParamOverride textureOverride =
            new MatParamOverride(VarType.Texture2D, GRID_PARAM, null);
    private final MatParamOverride dataOverride;

    /**
     * Describes a grid.
     *
     * @param texture all slices side by side (not null)
     * @param data {@value #DATA_LENGTH} values in the layout of FogGrid.glsllib, which the
     *     technique updates in every frame, except for those of single objects (not null,
     *     alias created)
     */
    public FogGrid(FrameTexture texture, Vector4f[] data) {
        this.texture = Objects.requireNonNull(texture, "texture");
        if (data.length != DATA_LENGTH) {
            throw new IllegalArgumentException("needs " + DATA_LENGTH + " values, not " + data.length);
        }
        this.data = data;
        dataOverride = new MatParamOverride(VarType.Vector4Array, DATA_PARAM, data);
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

    /**
     * Draws objects with this fog in front of them. It changes the color of the objects
     * themselves, so this is for transparent ones, drawn over a picture with fog. The pass
     * has to {@link FramePass#read read} {@link #getTexture()}.
     * <p>
     * Objects stay as they are if their material doesn't support it, if it shows the scene
     * behind it itself (see {@link OpaqueScene}), or if the graphics card can't use that
     * many textures at once (see {@link TextureUnits}).
     *
     * @param context the context of the running pass (not null)
     * @param executor draws the objects (not null)
     */
    public void render(PassContext context, PassExecutor executor) {
        RenderManager manager = context.getRenderManager();
        setView(context);
        textureOverride.setValue(context.getTexture(texture));
        manager.addForcedMatParam(textureOverride);
        manager.addForcedMatParam(dataOverride);
        Predicate<Geometry> previous = manager.getRenderFilter();
        manager.setRenderFilter(geometry -> {
            if (previous != null && !previous.test(geometry)) {
                return false;
            }
            boolean enabled = isSupported(geometry, manager);
            textureOverride.setEnabled(enabled);
            dataOverride.setEnabled(enabled);
            if (enabled) {
                setBlending(getRenderState(geometry.getMaterial()));
            }
            return true;
        });
        try {
            executor.execute(context);
        } finally {
            manager.setRenderFilter(previous);
            manager.removeForcedMatParam(textureOverride);
            manager.removeForcedMatParam(dataOverride);
        }
    }

    private void setView(PassContext context) {
        Camera camera = context.getCamera();
        data[2].set(camera.getWidth() * camera.getViewPortLeft(),
                camera.getHeight() * camera.getViewPortBottom(),
                1f / context.getWidth(), 1f / context.getHeight());
        // From the depth to the distance, for both kinds of projections.
        Matrix4f p = camera.getProjectionMatrix();
        data[3].set(p.m23 + p.m33, -2f * p.m33, p.m22 + p.m32, -2f * p.m32);
    }

    private static boolean isSupported(Geometry geometry, RenderManager manager) {
        Material material = geometry.getMaterial();
        if (material.getMaterialDef().getMaterialParam(GRID_PARAM) == null || showsOpaqueScene(geometry)) {
            return false;
        }
        // ClusteredLights decides after this whether its textures still fit. Without a place for
        // them, the result would depend on the object that was drawn before.
        SafeArrayList<MatParamOverride> forced = manager.getForcedMatParams();
        for (int i = 0; i < forced.size(); i++) {
            if (forced.get(i).getName().equals(CLUSTER_PARAMS[1])) {
                return TextureUnits.fit(geometry, manager, CLUSTER_PARAMS);
            }
        }
        return TextureUnits.fit(geometry, manager, GRID_PARAM);
    }

    /** Tests whether the shader mixes the object with the scene behind it, which has its own fog. */
    private static boolean showsOpaqueScene(Geometry geometry) {
        MatParam param = geometry.getMaterial().getParam(OpaqueScene.USE_PARAM);
        boolean result = param != null && Boolean.TRUE.equals(param.getValue());
        SafeArrayList<MatParamOverride> overrides = geometry.getWorldMatParamOverrides();
        for (int i = 0; i < overrides.size(); i++) {
            MatParamOverride override = overrides.get(i);
            if (override.isEnabled() && override.getName().equals(OpaqueScene.USE_PARAM)) {
                result = Boolean.TRUE.equals(override.getValue());
            }
        }
        return result;
    }

    private RenderState getRenderState(Material material) {
        List<TechniqueDef> techniques = material.getMaterialDef().getTechniqueDefs(
                TechniqueDef.DEFAULT_TECHNIQUE_NAME);
        RenderState state = techniques == null ? null : techniques.get(0).getRenderState();
        return (state == null ? RenderState.DEFAULT : state).copyMergedTo(material.getAdditionalRenderState(),
                mergedState);
    }

    /** Chooses what the fog does to a color, so that the result is right after blending. */
    private void setBlending(RenderState state) {
        BlendFunc source = BlendFunc.One;
        BlendFunc target = BlendFunc.Zero;
        switch (state.getBlendMode()) {
            case Off:
                break;
            case Alpha:
            case AlphaSumA:
                source = BlendFunc.Src_Alpha;
                target = BlendFunc.One_Minus_Src_Alpha;
                break;
            case PremultAlpha:
                target = BlendFunc.One_Minus_Src_Alpha;
                break;
            case Modulate:
                source = BlendFunc.Dst_Color;
                break;
            case ModulateX2:
                source = BlendFunc.Dst_Color;
                target = BlendFunc.Src_Color;
                break;
            case Color:
            case Screen:
                target = BlendFunc.One_Minus_Src_Color;
                break;
            case Custom:
                source = state.getCustomSfactorRGB();
                target = state.getCustomDfactorRGB();
                break;
            default:
                target = BlendFunc.One;
                break;
        }
        Vector4f blending = data[4].set(0f, 0f, 0f, 0f);
        if (source == BlendFunc.Dst_Color && target == BlendFunc.Src_Color) {
            blending.z = 0.5f;
        } else if (source == BlendFunc.Dst_Color && target == BlendFunc.Zero
                || source == BlendFunc.Zero && target == BlendFunc.Src_Color) {
            blending.z = 1f;
        } else if (source == BlendFunc.One && target == BlendFunc.One_Minus_Src_Color) {
            blending.w = 1f;
        } else if (target == BlendFunc.Zero
                || source == BlendFunc.Src_Alpha && target == BlendFunc.One_Minus_Src_Alpha) {
            blending.x = 1f;
        } else if (source == BlendFunc.One && target == BlendFunc.One_Minus_Src_Alpha) {
            blending.y = 1f;
        }
        // The rest adds to a picture that has the light of the fog already.
    }
}
