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
import com.jme3.export.Savable;
import com.jme3.util.clone.Cloner;
import com.jme3.util.clone.JmeCloneable;
import java.io.IOException;
import java.util.Arrays;

/**
 * When and how a {@link StateMachineNode} changes from one state to another.
 * All conditions must be met at the same time. Without any conditions, the
 * transition happens at the end of the first state.
 */
public class StateTransition implements Savable, JmeCloneable {

    private enum Comparison {
        Greater,
        Less,
        NotZero,
        Zero;

        boolean test(float value, float threshold) {
            switch (this) {
                case Greater:
                    return value > threshold;
                case Less:
                    return value < threshold;
                case NotZero:
                    return value != 0f;
                default:
                    return value == 0f;
            }
        }
    }

    private String from;
    private String to;
    private float duration;
    private boolean interruptible = true;
    /**
     * how many cycles to wait, or -1 to not wait
     */
    private float cycles = -1f;
    private boolean atEnd = false;

    private String[] parameterNames = new String[0];
    private String[] comparisons = new String[0];
    private float[] thresholds = new float[0];

    private transient AnimationParameter[] parameters;

    /**
     * Serialization-only. Do not use.
     */
    protected StateTransition() {
    }

    StateTransition(String from, String to, float duration) {
        this.from = from;
        this.to = to;
        this.duration = duration;
    }

    /**
     * Returns the state to leave.
     *
     * @return the name of the state, or null for any state
     */
    public String getFrom() {
        return from;
    }

    /**
     * Returns the state to enter.
     *
     * @return the name of the state (not null)
     */
    public String getTo() {
        return to;
    }

    /**
     * Returns how long both states are blended.
     *
     * @return the time in seconds
     */
    public float getDuration() {
        return duration;
    }

    /**
     * Requires a parameter that isn't 0. If it was set by
     * {@link AnimationParameter#trigger()}, the transition resets it.
     *
     * @param parameterName the name of the parameter (not null)
     * @return this
     */
    public StateTransition when(String parameterName) {
        return addCondition(parameterName, Comparison.NotZero, 0f);
    }

    /**
     * Requires a parameter that is 0, or false.
     *
     * @param parameterName the name of the parameter (not null)
     * @return this
     */
    public StateTransition whenNot(String parameterName) {
        return addCondition(parameterName, Comparison.Zero, 0f);
    }

    /**
     * Requires a parameter above a threshold.
     *
     * @param parameterName the name of the parameter (not null)
     * @param threshold the threshold
     * @return this
     */
    public StateTransition whenGreater(String parameterName, float threshold) {
        return addCondition(parameterName, Comparison.Greater, threshold);
    }

    /**
     * Requires a parameter below a threshold.
     *
     * @param parameterName the name of the parameter (not null)
     * @param threshold the threshold
     * @return this
     */
    public StateTransition whenLess(String parameterName, float threshold) {
        return addCondition(parameterName, Comparison.Less, threshold);
    }

    private StateTransition addCondition(String parameterName, Comparison comparison, float threshold) {
        int count = thresholds.length;
        parameterNames = Arrays.copyOf(parameterNames, count + 1);
        parameterNames[count] = parameterName;
        comparisons = Arrays.copyOf(comparisons, count + 1);
        comparisons[count] = comparison.name();
        thresholds = Arrays.copyOf(thresholds, count + 1);
        thresholds[count] = threshold;
        parameters = null;
        return this;
    }

    /**
     * Requires that the first state has been playing for a while.
     *
     * @param cycles how much must have been played, for example 0.5 for half of
     * a clip, or 3 for 3 complete loops
     * @return this
     */
    public StateTransition after(float cycles) {
        this.cycles = cycles;
        return this;
    }

    /**
     * Starts the transition early enough to be complete when the first state
     * has played once.
     *
     * @return this
     */
    public StateTransition atEnd() {
        this.atEnd = true;
        return this;
    }

    /**
     * Selects whether another transition may start before this one is complete.
     *
     * @param interruptible true to allow it (default)
     * @return this
     */
    public StateTransition setInterruptible(boolean interruptible) {
        this.interruptible = interruptible;
        return this;
    }

    /**
     * Tests whether another transition may start before this one is complete.
     *
     * @return true if allowed
     */
    public boolean isInterruptible() {
        return interruptible;
    }

    void bind(AnimationContext context) {
        parameters = new AnimationParameter[parameterNames.length];
        for (int i = 0; i < parameters.length; ++i) {
            parameters[i] = context.getParameter(parameterNames[i]);
        }
    }

    /**
     * Tests all conditions.
     *
     * @param current the current state
     */
    boolean isReady(AnimationContext context, PoseNode current) {
        if (parameters == null) {
            bind(context);
        }
        boolean waitForEnd = atEnd || cycles < 0f && parameters.length == 0;
        if (waitForEnd) {
            float cycle = current.getDuration();
            float lead = cycle > 0f ? Math.min(1f, duration / cycle) : 0f;
            if (current.getProgress() < 1f - lead) {
                return false;
            }
        }
        if (cycles >= 0f && current.getProgress() < cycles) {
            return false;
        }
        for (int i = 0; i < parameters.length; ++i) {
            if (!Comparison.valueOf(comparisons[i]).test(parameters[i].get(), thresholds[i])) {
                return false;
            }
        }
        return true;
    }

    void consumeTriggers() {
        for (AnimationParameter parameter : parameters) {
            parameter.consumeTrigger();
        }
    }

    @Override
    public StateTransition jmeClone() {
        try {
            return (StateTransition) super.clone();
        } catch (CloneNotSupportedException exception) {
            throw new AssertionError(exception);
        }
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        // The arrays are replaced when they change, so they can be shared.
        parameters = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(from, "from", null);
        oc.write(to, "to", null);
        oc.write(duration, "duration", 0f);
        oc.write(interruptible, "interruptible", true);
        oc.write(cycles, "cycles", -1f);
        oc.write(atEnd, "atEnd", false);
        oc.write(parameterNames, "parameterNames", null);
        oc.write(comparisons, "comparisons", null);
        oc.write(thresholds, "thresholds", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        from = ic.readString("from", null);
        to = ic.readString("to", null);
        duration = ic.readFloat("duration", 0f);
        interruptible = ic.readBoolean("interruptible", true);
        cycles = ic.readFloat("cycles", -1f);
        atEnd = ic.readBoolean("atEnd", false);
        parameterNames = ic.readStringArray("parameterNames", new String[0]);
        comparisons = ic.readStringArray("comparisons", new String[0]);
        thresholds = ic.readFloatArray("thresholds", new float[0]);
    }
}
