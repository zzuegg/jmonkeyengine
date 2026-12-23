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
package com.jme3.material.logic;

import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.shader.Uniform;
import java.util.Arrays;

/**
 * Fills the uniform <code>g_LightData</code>, which holds three vectors for
 * each light. It is written only if the lights or the view have changed since
 * the last object, which is found by comparing the values, because
 * applications change the colors and positions of lights in place.
 */
final class LightData {

    private static final int FLOATS_PER_LIGHT = 12;

    private float[] values = new float[0];
    private int numLights;

    /**
     * What the uniform was set from
     */
    private Uniform lastUniform;
    private int lastChangeCount;
    private float[] lastValues = new float[0];
    private boolean lastInViewSpace;
    private final Matrix4f lastViewMatrix = new Matrix4f();
    private final Vector4f tmpVec = new Vector4f();
    private float[] viewSpaceValues = new float[0];

    /**
     * Collects the lights of one pass. Ambient lights, light probes and area lights are left out.
     *
     * @param lightList the lights (not null)
     * @param startIndex the index of the first light
     * @param maxLights the number of lights that fit into the uniform
     * @return the index of the first light that is not included
     */
    int collect(LightList lightList, int startIndex, int maxLights) {
        if (values.length != maxLights * FLOATS_PER_LIGHT) {
            values = new float[maxLights * FLOATS_PER_LIGHT];
        }
        int offset = 0;
        int index = startIndex;
        for (; index < lightList.size() && offset < values.length; index++) {
            Light light = lightList.get(index);
            switch (light.getType()) {
                case Ambient:
                case Probe:
                case Area:
                    continue;
                case Directional:
                    putVector(offset + 4, ((DirectionalLight) light).getDirection(), -1f);
                    putZero(offset + 8);
                    break;
                case Point:
                    PointLight point = (PointLight) light;
                    putVector(offset + 4, point.getPosition(), point.getInvRadius());
                    putZero(offset + 8);
                    break;
                case Spot:
                    SpotLight spot = (SpotLight) light;
                    putVector(offset + 4, spot.getPosition(), spot.getInvSpotRange());
                    putVector(offset + 8, spot.getDirection(), spot.getPackedAngleCos());
                    break;
                default:
                    throw new UnsupportedOperationException("Unknown type of light: " + light.getType());
            }
            ColorRGBA color = light.getColor();
            values[offset] = color.r;
            values[offset + 1] = color.g;
            values[offset + 2] = color.b;
            values[offset + 3] = light.getType().getId();
            offset += FLOATS_PER_LIGHT;
        }
        numLights = offset / FLOATS_PER_LIGHT;
        Arrays.fill(values, offset, values.length, 0f);
        return index;
    }

    /**
     * Returns the number of lights that were collected.
     *
     * @return the number of lights
     */
    int getNumLights() {
        return numLights;
    }

    /**
     * Sets the uniform to the lights that were collected.
     *
     * @param uniform the uniform to set (not null)
     * @param viewMatrix transforms positions and directions to view space, or
     *     null to keep them in world space
     */
    void apply(Uniform uniform, Matrix4f viewMatrix) {
        if (uniform == lastUniform && uniform.getChangeCount() == lastChangeCount
                && (viewMatrix != null) == lastInViewSpace
                && (viewMatrix == null || viewMatrix.equals(lastViewMatrix))
                && Arrays.equals(values, lastValues)) {
            return;
        }
        uniform.setVector4Array(viewMatrix == null ? values : toViewSpace(viewMatrix));

        lastUniform = uniform;
        lastChangeCount = uniform.getChangeCount();
        lastInViewSpace = viewMatrix != null;
        if (viewMatrix != null) {
            lastViewMatrix.set(viewMatrix);
        }
        float[] unused = lastValues;
        lastValues = values;
        values = unused;
    }

    private float[] toViewSpace(Matrix4f viewMatrix) {
        if (viewSpaceValues.length != values.length) {
            viewSpaceValues = new float[values.length];
        }
        float[] result = viewSpaceValues;
        System.arraycopy(values, 0, result, 0, values.length);
        for (int i = 0; i < numLights * FLOATS_PER_LIGHT; i += FLOATS_PER_LIGHT) {
            boolean directional = values[i + 3] == Light.Type.Directional.getId();
            transform(viewMatrix, result, i + 4, directional ? 0f : 1f, false);
            if (values[i + 3] == Light.Type.Spot.getId()) {
                // Saves the shader from passing the direction between its stages
                transform(viewMatrix, result, i + 8, 0f, true);
            }
        }
        return result;
    }

    private void transform(Matrix4f matrix, float[] data, int offset, float w, boolean normalize) {
        tmpVec.set(data[offset], data[offset + 1], data[offset + 2], w);
        matrix.mult(tmpVec, tmpVec);
        if (normalize) {
            tmpVec.normalizeLocal();
        }
        data[offset] = tmpVec.x;
        data[offset + 1] = tmpVec.y;
        data[offset + 2] = tmpVec.z;
    }

    private void putVector(int offset, Vector3f vector, float w) {
        values[offset] = vector.x;
        values[offset + 1] = vector.y;
        values[offset + 2] = vector.z;
        values[offset + 3] = w;
    }

    private void putZero(int offset) {
        Arrays.fill(values, offset, offset + 4, 0f);
    }
}
