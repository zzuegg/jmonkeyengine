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
import com.jme3.light.LightProbe;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The light probes of the scene in one texture, published as
 * {@link FrameKeys#LOCAL_REFLECTIONS}. Lighting techniques put them into clusters together
 * with the lights, so that each pixel finds the probes around it. Shaders read them with
 * {@code Common/ShaderLib/LocalReflections.glsllib}.
 */
public final class ReflectionProbes {

    /** The name of the material parameter for what the probes see. */
    public static final String MAP_PARAM = "LocalReflectionMap";
    /** The number of values that describe a probe. */
    public static final int RECORD_LENGTH = 48;

    private final FrameTexture map;
    private final List<LightProbe> probes;
    private final List<float[]> records;
    private final Set<LightProbe> available = Collections.newSetFromMap(new IdentityHashMap<>());
    private float blendDistance;
    private boolean used;

    /**
     * Describes light probes. The technique updates the lists before the lighting of each
     * frame.
     *
     * @param map the texture (not null)
     * @param probes the probes, those that go first when areas overlap at the beginning.
     *     The last one is used wherever no other one is. (not null, alias created)
     * @param records {@value #RECORD_LENGTH} values for each probe, in the layout of
     *     LocalReflections.glsllib (not null, alias created)
     */
    public ReflectionProbes(FrameTexture map, List<LightProbe> probes, List<float[]> records) {
        this.map = Objects.requireNonNull(map, "map");
        this.probes = Collections.unmodifiableList(probes);
        this.records = Collections.unmodifiableList(records);
    }

    /**
     * Returns the texture with a tile for each probe.
     *
     * @return the handle (not null)
     */
    public FrameTexture getMap() {
        return map;
    }

    /**
     * Returns the probes of this frame.
     *
     * @return the pre-existing list, unmodifiable
     */
    public List<LightProbe> getProbes() {
        return probes;
    }

    /**
     * Returns what shaders need to know about each probe.
     *
     * @return the pre-existing list, unmodifiable, in the order of {@link #getProbes()}
     */
    public List<float[]> getRecords() {
        return records;
    }

    /**
     * Sets which probes belong to the scene, including those for which there is no place in
     * this frame.
     *
     * @param probes the probes (not null, unaffected)
     */
    public void setAvailable(List<LightProbe> probes) {
        available.clear();
        available.addAll(probes);
    }

    /**
     * Tests whether the probes of an object are those of the scene. Other objects, which have
     * more or less of them, have to use their own.
     *
     * @param lights the lights of the object (not null, unaffected)
     * @return true if {@link #getProbes()} is right for the object
     */
    public boolean isRightFor(LightList lights) {
        if (probes.isEmpty()) {
            return false;
        }
        int count = 0;
        for (int i = 0; i < lights.size(); i++) {
            Light light = lights.get(i);
            if (light instanceof LightProbe && light.isEnabled() && ((LightProbe) light).isReady()) {
                if (!available.contains(light)) {
                    return false;
                }
                count++;
            }
        }
        return count == available.size();
    }

    /**
     * Declares that a pass draws objects that read the texture, for
     * {@link com.jme3.renderer.framegraph.technique.ClusteredLights#render(PassContext,
     * LampShadowMaps, ReflectionProbes, PassExecutor)}.
     *
     * @param pass the pass (not null)
     * @return the pass
     */
    public FramePass read(FramePass pass) {
        used = true;
        return pass.read(map);
    }

    /**
     * Tests whether a pass of the frame reads the texture.
     *
     * @return false if it does not have to be made
     */
    public boolean isUsed() {
        return used;
    }

    public float getBlendDistance() {
        return blendDistance;
    }

    /**
     * Sets how far the light of a probe reaches out of its area while it fades.
     *
     * @param distance in world units (&ge;0)
     */
    public void setBlendDistance(float distance) {
        blendDistance = distance;
    }

    /**
     * Lets the material of a fullscreen pass read the texture.
     *
     * @param pass a pass with a material that has the parameter {@value #MAP_PARAM} (not null)
     * @return the pass
     */
    public FramePass bind(FramePass pass) {
        used = true;
        return pass.texture(MAP_PARAM, map);
    }
}
