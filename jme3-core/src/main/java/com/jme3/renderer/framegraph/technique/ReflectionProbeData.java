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
package com.jme3.renderer.framegraph.technique;

import com.jme3.material.Material;
import com.jme3.math.Vector4f;
import com.jme3.renderer.framegraph.ReflectionProbes;
import com.jme3.texture.Image.Format;
import java.util.List;

/**
 * Lets the material of an effect find light probes at any place, also outside of the view, where
 * there are no clusters. Every point has to look at all probes, so use it for few pixels.
 * <p>
 * The material needs the parameters ClusterLights, LocalReflectionInfo, LocalReflectionMap and
 * AllLocalProbes with the defines CLUSTERED_LIGHTS, LOCAL_REFLECTIONS and ALL_LOCAL_PROBES, as in
 * ReflectionTrace.j3md. Its shader reads the probes with
 * {@code Common/ShaderLib/LocalReflections.slang}. The pass has to
 * {@link ReflectionProbes#bind} the texture itself.
 */
public final class ReflectionProbeData {

    private static final String[] PARAMS = {"ClusterLights", "LocalReflectionInfo", "AllLocalProbes"};

    private final DataTexture texture = LightClusters.createLightTexture();
    private final Vector4f info = new Vector4f();

    /**
     * Sets the parameters of a material. Call it before each pass that uses them, because every
     * view port has its own probes.
     *
     * @param material the material of the pass (not null)
     * @param probes the probes, or null to remove the parameters
     */
    public void apply(Material material, ReflectionProbes probes) {
        if (probes == null) {
            for (String name : PARAMS) {
                if (material.getParam(name) != null) {
                    material.clearParam(name);
                }
            }
            return;
        }
        List<float[]> records = probes.getRecords();
        int length = ReflectionProbes.RECORD_LENGTH;
        texture.reserve(records.size() * length);
        for (int i = 0; i < records.size(); i++) {
            System.arraycopy(records.get(i), 0, texture.data, i * length, length);
        }
        texture.upload(records.size() * length);
        info.set(0f, records.size() - 1, probes.getBlendDistance(), 0f);
        material.setTexture(PARAMS[0], texture.texture);
        material.setVector4(PARAMS[1], info);
        material.setBoolean(PARAMS[2], true);
    }

    /** Frees the memory. The object can still be used afterwards. */
    public void dispose() {
        texture.dispose();
    }
}
