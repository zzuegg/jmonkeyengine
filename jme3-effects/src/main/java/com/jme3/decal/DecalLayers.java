/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.decal;

import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.shader.VarType;
import com.jme3.util.SafeArrayList;

/**
 * Chooses which objects get which decals. Each {@link Decal} is in one of {@value #COUNT}
 * layers, and each object receives all layers unless told otherwise here.
 *
 * <p>For example, to keep the decals of the world off the characters that walk through them:</p>
 * <pre>
 * DecalLayers.receiveNone(character);
 * </pre>
 *
 * <p>Or to have decals that only reach a car:</p>
 * <pre>
 * scratch.setLayer(3);
 * DecalLayers.receive(rootNode, 0, 1, 2);
 * DecalLayers.receive(car, 0, 1, 2, 3);
 * </pre>
 *
 * <p>The choice for a node applies to everything below it that has none of its own, and is
 * saved with the scene. It works for materials with a technique named {@value #TECHNIQUE}, such
 * as those of PBRLighting, Lighting, Unshaded, PBRTerrain, AdvancedPBRTerrain and plants. Other
 * objects receive all decals.</p>
 */
public final class DecalLayers {

    /** The number of layers. */
    public static final int COUNT = 4;
    /** The technique that draws the excluded layers of an object. */
    static final String TECHNIQUE = "DecalMask";
    private static final String PARAM = "ExcludedDecalLayers";
    private static final int ALL = (1 << COUNT) - 1;

    private DecalLayers() {
    }

    /**
     * Lets an object receive only the decals of some layers.
     *
     * @param spatial the object (not null, modified)
     * @param layers the layers (each &ge;0, &lt;{@value #COUNT})
     */
    public static void receive(Spatial spatial, int... layers) {
        int excluded = ALL;
        for (int layer : layers) {
            check(layer);
            excluded &= ~(1 << layer);
        }
        reset(spatial);
        spatial.addMatParamOverride(new MatParamOverride(VarType.Int, PARAM, excluded));
    }

    /**
     * Keeps all decals off an object.
     *
     * @param spatial the object (not null, modified)
     */
    public static void receiveNone(Spatial spatial) {
        receive(spatial);
    }

    /**
     * Forgets the choice for an object, so that it receives the same layers as its parent.
     *
     * @param spatial the object (not null, modified)
     */
    public static void reset(Spatial spatial) {
        for (MatParamOverride override : spatial.getLocalMatParamOverrides().getArray()) {
            if (override.getName().equals(PARAM)) {
                spatial.removeMatParamOverride(override);
            }
        }
    }

    /**
     * Returns one bit for each layer that does not reach an object.
     */
    static int getExcluded(Geometry geometry) {
        int excluded = 0;
        MatParam param = geometry.getMaterial().getParam(PARAM);
        if (param != null && param.getValue() instanceof Integer) {
            excluded = (Integer) param.getValue();
        }
        SafeArrayList<MatParamOverride> overrides = geometry.getWorldMatParamOverrides();
        // Those of the object itself come last.
        for (int i = 0; i < overrides.size(); i++) {
            MatParamOverride override = overrides.get(i);
            if (override.isEnabled() && override.getName().equals(PARAM)
                    && override.getValue() instanceof Integer) {
                excluded = (Integer) override.getValue();
            }
        }
        return excluded;
    }

    static void check(int layer) {
        if (layer < 0 || layer >= COUNT) {
            throw new IllegalArgumentException("The layer must be from 0 to " + (COUNT - 1) + ": " + layer);
        }
    }
}
