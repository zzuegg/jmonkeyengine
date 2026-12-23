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
import com.jme3.math.FastMath;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * A node that mixes any number of inputs. Subclasses decide how much each input
 * contributes.
 *
 * <p>The inputs are kept in step: each is played faster or slower so that all
 * of them take equally long for one cycle. When the feet touch the ground at
 * the same point of the cycle in each clip, for example halfway, then that
 * stays true for the blend.
 */
public abstract class BlendNode extends PoseNode {

    private ArrayList<PoseNode> inputs = new ArrayList<>();
    private boolean synchronizing = true;
    private float smoothingTime = 0f;

    private transient float[] weights = new float[0];
    private transient float duration;
    /**
     * the duration that all synchronized inputs play at
     */
    private transient float cycle;
    private transient double progress;
    private transient boolean started;

    /**
     * Creates a node without inputs.
     */
    protected BlendNode() {
    }

    void addInput(PoseNode input) {
        if (input == null) {
            throw new IllegalArgumentException("The input can't be null.");
        }
        inputs.add(input);
    }

    /**
     * Lists the inputs.
     *
     * @return the pre-existing instances
     */
    public List<PoseNode> getInputs() {
        return Collections.unmodifiableList(inputs);
    }

    /**
     * Selects whether the inputs are kept in step.
     *
     * @param synchronizing true to give all inputs the same duration (default),
     * false to play each one at its own speed
     * @return this
     */
    public BlendNode setSynchronizing(boolean synchronizing) {
        this.synchronizing = synchronizing;
        return this;
    }

    /**
     * Tests whether the inputs are kept in step.
     *
     * @return true if all inputs have the same duration
     */
    public boolean isSynchronizing() {
        return synchronizing;
    }

    /**
     * Makes the blend follow sudden changes of the parameters gradually.
     *
     * @param seconds about how long it takes to follow, or 0 to follow
     * immediately (default)
     * @return this
     */
    public BlendNode setSmoothingTime(float seconds) {
        this.smoothingTime = seconds;
        return this;
    }

    /**
     * Returns how fast the blend follows changes of the parameters.
     *
     * @return the time in seconds, or 0 for immediately
     */
    public float getSmoothingTime() {
        return smoothingTime;
    }

    /**
     * Returns how much an input currently contributes.
     *
     * @param index the index of the input
     * @return the weight, from 0 to 1
     */
    public float getInputWeight(int index) {
        return weights[index];
    }

    /**
     * Calculates how much each input contributes.
     *
     * @param follow how far to follow a change of the parameters, 1 to jump to
     * the current value
     * @param store storage for the weights, which must add up to 1 (modified)
     */
    protected abstract void computeWeights(float follow, float[] store);

    @Override
    protected void bind(AnimationContext context) {
        if (inputs.isEmpty()) {
            throw new IllegalStateException(getClass().getSimpleName() + " has no inputs.");
        }
        weights = new float[inputs.size()];
        for (PoseNode input : inputs) {
            input.bind(context);
        }
        reset();
    }

    @Override
    protected boolean canUpdateInParallel() {
        if (getClass() != BlendSpace1D.class && getClass() != BlendSpace2D.class) {
            return false;
        }
        for (PoseNode input : inputs) {
            if (!input.canUpdateInParallel()) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void collectClips(Set<String> store) {
        for (PoseNode input : inputs) {
            input.collectClips(store);
        }
    }

    @Override
    protected void reset() {
        for (PoseNode input : inputs) {
            input.reset();
        }
        progress = 0.0;
        started = false;
        // The duration must be known before the first update.
        computeWeights(1f, weights);
        updateDuration();
    }

    @Override
    protected void update(AnimationContext context, float tpf, float weight) {
        float follow = 1f;
        if (started && smoothingTime > 0f) {
            // After the smoothing time, 95% of a change has been followed.
            follow = 1f - FastMath.exp(-3f * tpf / smoothingTime);
        }
        started = true;
        computeWeights(follow, weights);

        updateDuration();
        for (int i = 0; i < weights.length; ++i) {
            PoseNode input = inputs.get(i);
            float inputTpf = tpf;
            float inputDuration = input.getDuration();
            if (synchronizing && inputDuration > 0f) {
                inputTpf = tpf * inputDuration / cycle;
            }
            input.update(context, inputTpf, weight * weights[i]);
        }
        progress = duration > 0f ? progress + tpf / duration : progress;
    }

    private void updateDuration() {
        float sum = 0f;
        float weightSum = 0f;
        float unweightedSum = 0f;
        int count = 0;
        for (int i = 0; i < weights.length; ++i) {
            float inputDuration = inputs.get(i).getDuration();
            if (inputDuration > 0f) {
                unweightedSum += inputDuration;
                ++count;
            }
            if (weights[i] > 0f && inputDuration > 0f) {
                sum += inputDuration * weights[i];
                weightSum += weights[i];
            }
        }
        duration = weightSum > 0f ? sum / weightSum : 0f;
        // Inputs must stay in step even while none of them is visible.
        cycle = weightSum > 0f || count == 0 ? duration : unweightedSum / count;
    }

    @Override
    protected void evaluate(AnimationContext context, Pose store) {
        float sum = 0f;
        for (int i = 0; i < weights.length; ++i) {
            if (weights[i] <= 0f) {
                continue;
            }
            sum += weights[i];
            if (sum == weights[i]) { // the first one
                inputs.get(i).evaluate(context, store);
            } else {
                Pose pose = context.acquirePose();
                inputs.get(i).evaluate(context, pose);
                store.blend(pose, weights[i] / sum);
                context.releasePose(pose);
            }
        }
    }

    @Override
    protected float getDuration() {
        return duration;
    }

    @Override
    protected float getProgress() {
        return duration > 0f ? (float) progress : 1f;
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        inputs = cloner.clone(inputs);
        weights = weights.clone();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.writeSavableArrayList(inputs, "inputs", null);
        oc.write(synchronizing, "synchronizing", true);
        oc.write(smoothingTime, "smoothingTime", 0f);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        inputs = ic.readSavableArrayList("inputs", new ArrayList<>());
        synchronizing = ic.readBoolean("synchronizing", true);
        smoothingTime = ic.readFloat("smoothingTime", 0f);
    }
}
