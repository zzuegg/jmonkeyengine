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

import com.jme3.material.MatParamOverride;
import com.jme3.math.Vector4f;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.shader.VarType;
import com.jme3.util.SafeArrayList;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Bounced light on a grid of probes around the camera, published as
 * {@link FrameKeys#GLOBAL_ILLUMINATION}. It can be read at any position, so it also lights
 * fog, particles and transparent objects.
 * <p>
 * A shader imports {@code Common/ShaderLib/GlobalIllumination.glsllib}, and its material
 * definition has the parameters {@value #LIGHT_PARAM} and {@value #DISTANCE_PARAM} (both
 * Texture2D), and {@value #DATA_PARAM} (Vector4Array). Then
 * <pre>
 * IlluminationGrid grid = builder.find(FrameKeys.GLOBAL_ILLUMINATION);
 * if (grid != null) {
 *     grid.bind(pass);
 * }
 * </pre>
 * connects them. The parameters of a pass are updated in every frame. A pass that draws
 * objects uses {@link #render} instead.
 */
public final class IlluminationGrid {

    /** The name of the material parameter for the light of the probes. */
    public static final String LIGHT_PARAM = "IlluminationMap";
    /** The name of the material parameter for the distances that the probes see. */
    public static final String DISTANCE_PARAM = "IlluminationDistance";
    /** The name of the material parameter for the positions and settings. */
    public static final String DATA_PARAM = "IlluminationData";
    /** The largest number of levels. */
    public static final int MAX_LEVELS = 6;
    /** The length of the array for {@value #DATA_PARAM}. GlobalIllumination.glsllib describes it. */
    public static final int DATA_LENGTH = 4 + 2 * MAX_LEVELS;

    /** The textures of the grid and those of ClusteredLights. */
    private static final String[] TEXTURE_PARAMS = {LIGHT_PARAM, DISTANCE_PARAM, "ClusterLights", "ClusterIndices",
        "AreaLightTable"};

    private final FrameTexture light;
    private final FrameTexture distance;
    private final Vector4f[] data;
    private final MatParamOverride[] overrides;

    /**
     * Describes a grid.
     *
     * @param light the light that arrives at each probe (not null)
     * @param distance the distances that each probe sees (not null)
     * @param data {@value #DATA_LENGTH} values in the layout of GlobalIllumination.glsllib,
     *     which the technique updates before the first pass of a frame (not null, alias created)
     */
    public IlluminationGrid(FrameTexture light, FrameTexture distance, Vector4f[] data) {
        this.light = Objects.requireNonNull(light, "light");
        this.distance = Objects.requireNonNull(distance, "distance");
        if (data.length != DATA_LENGTH) {
            throw new IllegalArgumentException("needs " + DATA_LENGTH + " values, not " + data.length);
        }
        this.data = data;
        overrides = new MatParamOverride[]{new MatParamOverride(VarType.Texture2D, LIGHT_PARAM, null),
            new MatParamOverride(VarType.Texture2D, DISTANCE_PARAM, null),
            new MatParamOverride(VarType.Vector4Array, DATA_PARAM, data)};
    }

    public FrameTexture getLight() {
        return light;
    }

    public FrameTexture getDistance() {
        return distance;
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
     * Lets the material of a fullscreen pass read the light.
     *
     * @param pass a pass with a material that has the parameters (not null)
     * @return the pass
     */
    public FramePass bind(FramePass pass) {
        return pass.texture(LIGHT_PARAM, light).texture(DISTANCE_PARAM, distance).param(DATA_PARAM, data);
    }

    /**
     * Draws objects of the scene, which receive this light if their materials support it. The
     * pass has to {@link #read} the grid.
     * <p>
     * Objects stay without it if the graphics card can't use that many textures at once (see
     * {@link TextureUnits}).
     *
     * @param context the context of the running pass (not null)
     * @param executor draws the objects (not null)
     */
    public void render(PassContext context, PassExecutor executor) {
        RenderManager manager = context.getRenderManager();
        overrides[0].setValue(context.getTexture(light));
        overrides[1].setValue(context.getTexture(distance));
        for (MatParamOverride override : overrides) {
            manager.addForcedMatParam(override);
        }
        Predicate<Geometry> previous = manager.getRenderFilter();
        manager.setRenderFilter(geometry -> {
            if (previous != null && !previous.test(geometry)) {
                return false;
            }
            boolean enabled = isSupported(geometry, manager);
            for (MatParamOverride override : overrides) {
                override.setEnabled(enabled);
            }
            return true;
        });
        try {
            executor.execute(context);
        } finally {
            manager.setRenderFilter(previous);
            for (MatParamOverride override : overrides) {
                manager.removeForcedMatParam(override);
            }
        }
    }

    /**
     * Declares that a pass reads the grid, for {@link #render}.
     *
     * @param pass the pass (not null)
     * @return the pass
     */
    public FramePass read(FramePass pass) {
        return pass.read(light).read(distance);
    }

    private static boolean isSupported(Geometry geometry, RenderManager manager) {
        if (geometry.getMaterial().getMaterialDef().getMaterialParam(LIGHT_PARAM) == null) {
            return false;
        }
        // ClusteredLights decides after this whether its textures still fit. Without a place for
        // them, the result would depend on the object that was drawn before.
        SafeArrayList<MatParamOverride> forced = manager.getForcedMatParams();
        for (int i = 0; i < forced.size(); i++) {
            if (forced.get(i).getName().equals(TEXTURE_PARAMS[2])) {
                return TextureUnits.fit(geometry, manager, TEXTURE_PARAMS);
            }
        }
        return TextureUnits.fit(geometry, manager, LIGHT_PARAM, DISTANCE_PARAM);
    }
}
