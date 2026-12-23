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
package com.jme3.anim;

import com.jme3.anim.interpolator.KeyframeInterpolation;
import com.jme3.anim.property.AnimatedProperty;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.util.clone.Cloner;
import java.io.IOException;

/**
 * Keyframes for something that is not a transform or a morph target, such as a
 * material parameter or the color of a light.
 * <p>
 * The target decides how values are blended with those of other animations. An
 * {@link AnimationMask} only selects joints and spatials by their transforms,
 * so all layers play these tracks, just like a {@link MorphTrack}.
 */
public class PropertyTrack implements AnimTrack<float[]> {

    private AnimatedProperty target;
    private float[] times;
    /**
     * the values of all components for the first keyframe, then those for the
     * second keyframe, and so on
     */
    private float[] values;
    private KeyframeInterpolation interpolation = KeyframeInterpolation.Linear;
    /**
     * the tangents of a cubic spline, otherwise null
     */
    private float[] inTangents;
    private float[] outTangents;

    /**
     * Serialization-only. Do not use.
     */
    protected PropertyTrack() {
    }

    /**
     * Creates a track with linear interpolation.
     *
     * @param target the property to animate (not null, alias created)
     * @param times the time of each keyframe, in ascending order (at least one,
     * alias created)
     * @param values the values of each keyframe, one after the other (alias
     * created)
     */
    public PropertyTrack(AnimatedProperty target, float[] times, float[] values) {
        this.target = target;
        setKeyframes(times, values);
    }

    /**
     * Returns the animated property.
     *
     * @return the pre-existing property (not null)
     */
    public AnimatedProperty getTarget() {
        return target;
    }

    /**
     * Returns the time of each keyframe.
     *
     * @return the pre-existing array -- do not modify
     */
    public float[] getTimes() {
        return times;
    }

    /**
     * Returns the values of all keyframes.
     *
     * @return the pre-existing array -- do not modify
     */
    public float[] getValues() {
        return values;
    }

    /**
     * Replaces the keyframes. A cubic spline becomes linear, because its
     * tangents don't belong to the new values.
     *
     * @param times the time of each keyframe, in ascending order (at least one,
     * alias created)
     * @param values the values of each keyframe, one after the other (alias
     * created)
     */
    public final void setKeyframes(float[] times, float[] values) {
        if (times.length == 0) {
            throw new IllegalArgumentException("PropertyTrack with no keyframes!");
        }
        if (values.length != times.length * target.getComponentCount()) {
            throw new IllegalArgumentException("Each keyframe needs " + target.getComponentCount() + " value(s).");
        }
        this.times = times;
        this.values = values;
        if (interpolation == KeyframeInterpolation.CubicSpline) {
            setInterpolation(KeyframeInterpolation.Linear);
        }
    }

    /**
     * Returns how this track interpolates between keyframes.
     *
     * @return the interpolation (not null, default=Linear)
     */
    public KeyframeInterpolation getInterpolation() {
        return interpolation;
    }

    /**
     * Selects linear or step interpolation between keyframes. For a cubic
     * spline, use {@link #setSpline(float[], float[])} instead.
     *
     * @param interpolation the desired interpolation (Linear or Step)
     */
    public void setInterpolation(KeyframeInterpolation interpolation) {
        if (interpolation == null || interpolation == KeyframeInterpolation.CubicSpline) {
            throw new IllegalArgumentException(
                    "Interpolation must be Linear or Step. A cubic spline needs tangents.");
        }
        this.interpolation = interpolation;
        this.inTangents = null;
        this.outTangents = null;
    }

    /**
     * Makes the values follow a cubic Hermite spline.
     *
     * @param inTangents the change per second when arriving at each keyframe
     * (same layout as the values, alias created)
     * @param outTangents the change per second when leaving each keyframe (same
     * layout as the values, alias created)
     */
    public void setSpline(float[] inTangents, float[] outTangents) {
        if (inTangents.length != values.length || outTangents.length != values.length) {
            throw new IllegalArgumentException("A cubic spline needs 2 tangents for each value.");
        }
        this.inTangents = inTangents;
        this.outTangents = outTangents;
        this.interpolation = KeyframeInterpolation.CubicSpline;
    }

    /**
     * Returns the tangents of a cubic spline when arriving at the keyframes.
     *
     * @return the pre-existing array -- do not modify -- or null if this track
     * is not a cubic spline
     */
    public float[] getInTangents() {
        return inTangents;
    }

    /**
     * Returns the tangents of a cubic spline when leaving the keyframes.
     *
     * @return the pre-existing array -- do not modify -- or null if this track
     * is not a cubic spline
     */
    public float[] getOutTangents() {
        return outTangents;
    }

    @Override
    public double getLength() {
        return times[times.length - 1] - times[0];
    }

    @Override
    public void getDataAtTime(double time, float[] store) {
        int size = target.getComponentCount();
        if (time < 0 || times.length == 1) {
            System.arraycopy(values, 0, store, 0, size);
            return;
        }

        KeyframeSegment segment = KeyframeSegment.get();
        segment.locate(times, (float) time);
        int start = segment.start * size;
        int end = segment.end * size;
        switch (interpolation) {
            case Step:
                System.arraycopy(values, segment.stepIndex() * size, store, 0, size);
                break;

            case CubicSpline:
                segment.computeSplineWeights(times);
                for (int i = 0; i < size; ++i) {
                    store[i] = values[start + i] * segment.startValue
                            + outTangents[start + i] * segment.startTangent
                            + values[end + i] * segment.endValue
                            + inTangents[end + i] * segment.endTangent;
                }
                break;

            default:
                // Hold the first and the last value outside the keyframes.
                float blend = Math.max(segment.blend, 0f);
                for (int i = 0; i < size; ++i) {
                    store[i] = values[start + i] + (values[end + i] - values[start + i]) * blend;
                }
        }
    }

    @Override
    public Object jmeClone() {
        try {
            return super.clone();
        } catch (CloneNotSupportedException exception) {
            throw new AssertionError(exception);
        }
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        // The keyframes are shared.
        target = cloner.clone(target);
    }

    @Override
    public void write(JmeExporter exporter) throws IOException {
        OutputCapsule capsule = exporter.getCapsule(this);
        capsule.write(target, "target", null);
        capsule.write(times, "times", null);
        capsule.write(values, "values", null);
        capsule.write(interpolation, "interpolation", KeyframeInterpolation.Linear);
        capsule.write(inTangents, "inTangents", null);
        capsule.write(outTangents, "outTangents", null);
    }

    @Override
    public void read(JmeImporter importer) throws IOException {
        InputCapsule capsule = importer.getCapsule(this);
        target = (AnimatedProperty) capsule.readSavable("target", null);
        times = capsule.readFloatArray("times", null);
        values = capsule.readFloatArray("values", null);
        interpolation = capsule.readEnum("interpolation", KeyframeInterpolation.class,
                KeyframeInterpolation.Linear);
        inTangents = capsule.readFloatArray("inTangents", null);
        outTangents = capsule.readFloatArray("outTangents", null);
    }
}
