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
 * Blends between inputs that are arranged on a plane, for example walking
 * forward, backward and sideways by the 2 components of the velocity. The
 * inputs can have any positions and needn't form a grid.
 *
 * <p>The weights come from gradient band interpolation: smooth everywhere, and
 * exactly one input at its own position.
 */
public class BlendSpace2D extends BlendNode {

    private String xName;
    private String yName;
    private float[] xs = new float[0];
    private float[] ys = new float[0];

    private transient AnimationParameter xParameter;
    private transient AnimationParameter yParameter;
    private transient float x;
    private transient float y;

    /**
     * Serialization-only. Do not use.
     */
    protected BlendSpace2D() {
    }

    /**
     * Creates a blend space without inputs.
     *
     * @param xName the parameter that selects the X position (not null)
     * @param yName the parameter that selects the Y position (not null)
     */
    public BlendSpace2D(String xName, String yName) {
        this.xName = xName;
        this.yName = yName;
    }

    /**
     * Adds an input.
     *
     * @param inputX the X position at which only this input is used
     * @param inputY the Y position at which only this input is used
     * @param input the node to add (not null, alias created)
     * @return this
     */
    public BlendSpace2D add(float inputX, float inputY, PoseNode input) {
        for (int i = 0; i < xs.length; ++i) {
            if (xs[i] == inputX && ys[i] == inputY) {
                throw new IllegalArgumentException("There is already an input at this position.");
            }
        }
        addInput(input);
        xs = Arrays.copyOf(xs, xs.length + 1);
        ys = Arrays.copyOf(ys, ys.length + 1);
        xs[xs.length - 1] = inputX;
        ys[ys.length - 1] = inputY;
        return this;
    }

    /**
     * Adds a looping clip.
     *
     * @param inputX the X position at which only this clip is used
     * @param inputY the Y position at which only this clip is used
     * @param clipName the name of the clip (not null)
     * @return this
     */
    public BlendSpace2D add(float inputX, float inputY, String clipName) {
        return add(inputX, inputY, new ClipNode(clipName));
    }

    @Override
    protected void bind(AnimationContext context) {
        xParameter = context.getParameter(xName);
        yParameter = context.getParameter(yName);
        super.bind(context);
    }

    @Override
    protected void computeWeights(float follow, float[] store) {
        x += (xParameter.get() - x) * follow;
        y += (yParameter.get() - y) * follow;
        float sum = 0f;
        for (int i = 0; i < store.length; ++i) {
            // The influence falls from 1 at this input to 0 at each other one.
            float weight = 1f;
            for (int j = 0; j < store.length; ++j) {
                if (j != i) {
                    float dx = xs[j] - xs[i];
                    float dy = ys[j] - ys[i];
                    float along = ((x - xs[i]) * dx + (y - ys[i]) * dy) / (dx * dx + dy * dy);
                    weight = Math.min(weight, 1f - along);
                }
            }
            store[i] = Math.max(0f, weight);
            sum += store[i];
        }
        for (int i = 0; i < store.length; ++i) {
            store[i] /= sum;
        }
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        xs = xs.clone();
        ys = ys.clone();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(xName, "xName", null);
        oc.write(yName, "yName", null);
        oc.write(xs, "xs", null);
        oc.write(ys, "ys", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        xName = ic.readString("xName", null);
        yName = ic.readString("yName", null);
        xs = ic.readFloatArray("xs", new float[0]);
        ys = ic.readFloatArray("ys", new float[0]);
    }
}
