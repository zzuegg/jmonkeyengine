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
package com.jme3.anim.graph;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.Arrays;

/**
 * Blends between inputs that are arranged on a line, for example idle, walk and
 * run by speed.
 */
public class BlendSpace1D extends BlendNode {

    private String parameterName;
    private float[] positions = new float[0];

    private transient AnimationParameter parameter;
    private transient float value;

    /**
     * Serialization-only. Do not use.
     */
    protected BlendSpace1D() {
    }

    /**
     * Creates a blend space without inputs.
     *
     * @param parameterName the parameter that selects the position (not null)
     */
    public BlendSpace1D(String parameterName) {
        this.parameterName = parameterName;
    }

    /**
     * Adds an input.
     *
     * @param position the value of the parameter at which only this input is
     * used, greater than that of the inputs before
     * @param input the node to add (not null, alias created)
     * @return this
     */
    public BlendSpace1D add(float position, PoseNode input) {
        if (positions.length > 0 && !(position > positions[positions.length - 1])) {
            throw new IllegalArgumentException("Please add the inputs in ascending order.");
        }
        addInput(input);
        positions = Arrays.copyOf(positions, positions.length + 1);
        positions[positions.length - 1] = position;
        return this;
    }

    /**
     * Adds a looping clip.
     *
     * @param position the value of the parameter at which only this clip is
     * used, greater than that of the inputs before
     * @param clipName the name of the clip (not null)
     * @return this
     */
    public BlendSpace1D add(float position, String clipName) {
        return add(position, new ClipNode(clipName));
    }

    @Override
    protected void bind(AnimationContext context) {
        parameter = context.getParameter(parameterName);
        super.bind(context);
    }

    @Override
    protected void computeWeights(float follow, float[] store) {
        value += (parameter.get() - value) * follow;
        Arrays.fill(store, 0f);
        int last = positions.length - 1;
        if (value <= positions[0]) {
            store[0] = 1f;
        } else if (value >= positions[last]) {
            store[last] = 1f;
        } else {
            int i = 0;
            while (positions[i + 1] < value) {
                ++i;
            }
            float t = (value - positions[i]) / (positions[i + 1] - positions[i]);
            store[i] = 1f - t;
            store[i + 1] = t;
        }
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        positions = positions.clone();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(parameterName, "parameterName", null);
        oc.write(positions, "positions", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        parameterName = ic.readString("parameterName", null);
        positions = ic.readFloatArray("positions", new float[0]);
    }
}
