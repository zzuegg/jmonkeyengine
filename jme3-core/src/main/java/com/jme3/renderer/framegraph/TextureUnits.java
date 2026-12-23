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

import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.MaterialDef;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.util.SafeArrayList;
import java.util.Arrays;

/**
 * Counts the textures of objects. Hardware may allow no more than 16 in a fragment shader,
 * and shaders with more do not compile. A technique that adds textures to the materials of
 * the scene, for example with shadows, asks here first whether they fit.
 */
public final class TextureUnits {

    /** What all hardware with OpenGL 3 or OpenGL ES 3 has at least. */
    private static final int GUARANTEED = 16;
    /** The most light probes that shaders blend. */
    private static final int MAX_PROBES = 3;

    /**
     * Textures of ClusteredLights, which decides last whether they fit. Their overrides can still
     * be as they were for the object that was drawn before.
     */
    private static final String[] LIGHT_PARAMS = {"ClusterLights", "ClusterIndices", "AreaLightTable"};

    private TextureUnits() {
    }

    /**
     * Tests whether the fragment shader of an object can read some more textures. Counts all
     * textures that its material and the overrides set, including some that only other
     * shaders of the material read, and those of the light probes that may reach it.
     *
     * @param geometry the object, with up-to-date lights and overrides (not null)
     * @param renderManager the render manager (not null)
     * @param names the material parameters of the additional textures. It does not matter
     *     whether they are set already. (not null, unaffected)
     * @return true if they fit
     */
    public static boolean fit(Geometry geometry, RenderManager renderManager, String... names) {
        Integer limit = renderManager.getRenderer().getLimits().get(Limits.FragmentTextureUnits);
        int free = (limit == null ? GUARANTEED : limit) - names.length;
        SafeArrayList<MatParamOverride> own = geometry.getWorldMatParamOverrides();
        SafeArrayList<MatParamOverride> forced = renderManager.getForcedMatParams();
        Material material = geometry.getMaterial();
        if (material.getParams().size() + own.size() + forced.size() + MAX_PROBES <= free) {
            // Most materials are done here.
            return true;
        }
        return count(material, own, forced, names) + countProbes(geometry.getWorldLightList()) <= free;
    }

    /**
     * Like {@link #fit(Geometry, RenderManager, String...)}, but leaves a place for the textures
     * of clustered lights if the running pass has them. For everything that is decided before the
     * lights of an object are known. Without a place for them, the result would depend on the
     * object that was drawn before.
     */
    static boolean fitWithLights(Geometry geometry, RenderManager renderManager, String... names) {
        SafeArrayList<MatParamOverride> forced = renderManager.getForcedMatParams();
        MaterialDef definition = geometry.getMaterial().getMaterialDef();
        String[] all = names;
        for (String name : LIGHT_PARAMS) {
            if (isForced(forced, name) && definition.getMaterialParam(name) != null) {
                all = Arrays.copyOf(all, all.length + 1);
                all[all.length - 1] = name;
            }
        }
        return fit(geometry, renderManager, all);
    }

    /**
     * Tests whether the fragment shader of a fullscreen pass can read all textures of its
     * material and the light probes.
     *
     * @param material the material, without overrides (not null)
     * @param lights the lights that the pass draws with (not null)
     * @param renderManager the render manager (not null)
     * @return true if they fit
     */
    public static boolean fit(Material material, LightList lights, RenderManager renderManager) {
        Integer limit = renderManager.getRenderer().getLimits().get(Limits.FragmentTextureUnits);
        int count = countProbes(lights);
        for (MatParam param : material.getParams()) {
            count += isTexture(param) ? 1 : 0;
        }
        return count <= (limit == null ? GUARANTEED : limit);
    }

    private static int count(Material material, SafeArrayList<MatParamOverride> own,
            SafeArrayList<MatParamOverride> forced, String[] except) {
        int count = 0;
        for (MatParam param : material.getParams()) {
            // Overrides replace it, even by nothing.
            if (isTexture(param) && !contains(except, param.getName())
                    && !isOverridden(own, 0, param.getName()) && !isOverridden(forced, 0, param.getName())) {
                count++;
            }
        }
        MaterialDef definition = material.getMaterialDef();
        for (int i = 0; i < own.size(); i++) {
            String name = own.get(i).getName();
            if (counts(own, i, definition, except) && !isOverridden(forced, 0, name)) {
                count++;
            }
        }
        for (int i = 0; i < forced.size(); i++) {
            if (counts(forced, i, definition, except)) {
                count++;
            }
        }
        return count;
    }

    /** Tests whether an override sets a texture, and is the last one in its list for the parameter. */
    private static boolean counts(SafeArrayList<MatParamOverride> overrides, int index, MaterialDef definition,
            String[] except) {
        MatParamOverride override = overrides.get(index);
        return override.isEnabled() && isTexture(override)
                && definition.getMaterialParam(override.getName()) != null
                && !contains(except, override.getName())
                // It takes the place of light probes, which are counted.
                && !override.getName().equals(ReflectionProbes.MAP_PARAM)
                && !isOverridden(overrides, index + 1, override.getName());
    }

    private static boolean isTexture(MatParam param) {
        return param.getVarType().isTextureType() && param.getValue() != null;
    }

    private static boolean isOverridden(SafeArrayList<MatParamOverride> overrides, int start, String name) {
        for (int i = start; i < overrides.size(); i++) {
            MatParamOverride override = overrides.get(i);
            if (override.isEnabled() && override.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Tests whether the running pass can set a parameter, also if not for the last object. */
    private static boolean isForced(SafeArrayList<MatParamOverride> forced, String name) {
        for (int i = 0; i < forced.size(); i++) {
            if (forced.get(i).getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean contains(String[] names, String name) {
        for (String candidate : names) {
            if (candidate.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static int countProbes(LightList lights) {
        int probes = 0;
        for (int i = 0; i < lights.size() && probes < MAX_PROBES; i++) {
            Light light = lights.get(i);
            if (light.isEnabled() && light.getType() == Light.Type.Probe) {
                probes++;
            }
        }
        return probes;
    }
}
