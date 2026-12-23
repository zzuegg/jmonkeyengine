/*
 * Copyright (c) 2009-2022 jMonkeyEngine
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
package com.jme3.scene.plugins.gltf;

import com.jme3.anim.interpolator.KeyframeInterpolation;
import com.jme3.asset.AssetLoadException;
import com.jme3.math.*;

import java.util.*;

public class TrackData {

    public enum Type {
        Translation,
        Rotation,
        Scale,
        Morph
    }

    Float length;
    float[] times;
    List<TimeData> timeArrays = new ArrayList<>();


    Vector3f[] translations;
    Quaternion[] rotations;
    Vector3f[] scales;
    float[] weights;

    // Tangents of the channels that use a cubic spline, null for the others.
    Vector3f[] translationInTangents;
    Vector3f[] translationOutTangents;
    Quaternion[] rotationInTangents;
    Quaternion[] rotationOutTangents;
    Vector3f[] scaleInTangents;
    Vector3f[] scaleOutTangents;
    float[] weightInTangents;
    float[] weightOutTangents;

    /**
     * Brings all channels to the same keyframe times, because a track has one
     * array of times for all its transforms. Keyframes that a channel lacks are
     * added on its curve, so the animation doesn't change.
     */
    public void update() {
        float[] merged = mergeTimes();
        for (TimeData timeData : timeArrays) {
            if (!Arrays.equals(merged, timeData.times)) {
                resample(timeData, merged);
            }
        }
        times = merged;

        checkTimesConsistency();

        length = times[times.length - 1];
    }

    /**
     * Verify that the
     * {@link #times}, {@link #translations}, {@link #rotations}, and
     * {@link #scales} vectors all have the same length, if present.
     *
     * @throws AssetLoadException if the lengths differ
     */
    public void checkTimesConsistency() {
        if ((translations != null && times.length != translations.length)
                || (rotations != null && times.length != rotations.length)
                || (scales != null && times.length != scales.length)) {
            throw new AssetLoadException("Inconsistent animation sampling ");
        }
    }

    @Deprecated
    public void checkTimesConsistantcy() {
        checkTimesConsistency();
    }

    public int getNbKeyFrames() {
        if (times != null) {
            return times.length;
        }
        return 0;
    }

    //JME assumes there are translation and rotation track every time, so we create them with identity transforms if they don't exist
    //TODO change this behavior in BoneTrack.
    public void ensureTranslationRotations(Transform localTransforms) {
        if (translations == null) {
            translations = new Vector3f[times.length];
            for (int i = 0; i < translations.length; i++) {
                translations[i] = localTransforms.getTranslation();
            }
        }
        if (rotations == null) {
            rotations = new Quaternion[times.length];
            for (int i = 0; i < rotations.length; i++) {
                rotations[i] = localTransforms.getRotation();
            }
        }
        if (scales == null) {
            scales = new Vector3f[times.length];
            for (int i = 0; i < scales.length; i++) {
                scales[i] = localTransforms.getScale();
            }
        }
    }

    /**
     * Returns how the values of a channel are interpolated.
     *
     * @param type which channel
     * @return the interpolation (not null)
     */
    KeyframeInterpolation getInterpolation(Type type) {
        for (TimeData timeData : timeArrays) {
            if (timeData.type == type) {
                return timeData.interpolation;
            }
        }
        return KeyframeInterpolation.Linear;
    }

    /**
     * Collects the keyframe times of all channels. The result starts at 0,
     * because playback does.
     */
    private float[] mergeTimes() {
        float[] first = timeArrays.get(0).times;
        boolean equal = first[0] <= 0f;
        for (TimeData timeData : timeArrays) {
            equal = equal && Arrays.equals(first, timeData.times);
        }
        if (equal) {
            return first;
        }

        int total = 1;
        for (TimeData timeData : timeArrays) {
            total += timeData.times.length;
        }
        float[] all = new float[total]; // includes a keyframe at 0
        int count = 1;
        for (TimeData timeData : timeArrays) {
            System.arraycopy(timeData.times, 0, all, count, timeData.times.length);
            count += timeData.times.length;
        }
        Arrays.sort(all);

        count = 0;
        for (float time : all) {
            if (count == 0 || time > all[count - 1]) {
                all[count++] = time;
            }
        }
        return Arrays.copyOf(all, count);
    }

    private void resample(TimeData timeData, float[] newTimes) {
        Resampler resampler = new Resampler(timeData, newTimes);
        switch (timeData.type) {
            case Translation:
                resampler.run(toFloats(translations), toFloats(translationInTangents),
                        toFloats(translationOutTangents));
                translations = toVectors(resampler.values);
                translationInTangents = toVectors(resampler.inTangents);
                translationOutTangents = toVectors(resampler.outTangents);
                break;
            case Rotation:
                resampler.run(toFloats(rotations), toFloats(rotationInTangents),
                        toFloats(rotationOutTangents));
                rotations = toQuaternions(resampler.values);
                rotationInTangents = toQuaternions(resampler.inTangents);
                rotationOutTangents = toQuaternions(resampler.outTangents);
                break;
            case Scale:
                resampler.run(toFloats(scales), toFloats(scaleInTangents), toFloats(scaleOutTangents));
                scales = toVectors(resampler.values);
                scaleInTangents = toVectors(resampler.inTangents);
                scaleOutTangents = toVectors(resampler.outTangents);
                break;
            case Morph:
                resampler.run(weights, weightInTangents, weightOutTangents);
                weights = resampler.values;
                weightInTangents = resampler.inTangents;
                weightOutTangents = resampler.outTangents;
                break;
        }
    }

    private static float[] toFloats(Vector3f[] vectors) {
        if (vectors == null) {
            return null;
        }
        float[] result = new float[vectors.length * 3];
        for (int i = 0; i < vectors.length; i++) {
            result[i * 3] = vectors[i].x;
            result[i * 3 + 1] = vectors[i].y;
            result[i * 3 + 2] = vectors[i].z;
        }
        return result;
    }

    private static float[] toFloats(Quaternion[] quaternions) {
        if (quaternions == null) {
            return null;
        }
        float[] result = new float[quaternions.length * 4];
        for (int i = 0; i < quaternions.length; i++) {
            result[i * 4] = quaternions[i].getX();
            result[i * 4 + 1] = quaternions[i].getY();
            result[i * 4 + 2] = quaternions[i].getZ();
            result[i * 4 + 3] = quaternions[i].getW();
        }
        return result;
    }

    private static Vector3f[] toVectors(float[] floats) {
        if (floats == null) {
            return null;
        }
        Vector3f[] result = new Vector3f[floats.length / 3];
        for (int i = 0; i < result.length; i++) {
            result[i] = new Vector3f(floats[i * 3], floats[i * 3 + 1], floats[i * 3 + 2]);
        }
        return result;
    }

    private static Quaternion[] toQuaternions(float[] floats) {
        if (floats == null) {
            return null;
        }
        Quaternion[] result = new Quaternion[floats.length / 4];
        for (int i = 0; i < result.length; i++) {
            result[i] = new Quaternion(floats[i * 4], floats[i * 4 + 1], floats[i * 4 + 2], floats[i * 4 + 3]);
        }
        return result;
    }

    static class TimeData {

        float[] times;
        Type type;
        KeyframeInterpolation interpolation;

        public TimeData(float[] times, Type type) {
            this(times, type, KeyframeInterpolation.Linear);
        }

        TimeData(float[] times, Type type, KeyframeInterpolation interpolation) {
            this.times = times;
            this.type = type;
            this.interpolation = interpolation;
        }
    }

    /**
     * Evaluates the curve of one channel at new keyframe times, which include
     * the old ones.
     */
    private static class Resampler {

        private final float[] oldTimes;
        private final float[] newTimes;
        private final KeyframeInterpolation interpolation;
        private final boolean rotation;

        float[] values;
        float[] inTangents;
        float[] outTangents;

        Resampler(TimeData timeData, float[] newTimes) {
            this.oldTimes = timeData.times;
            this.newTimes = newTimes;
            this.interpolation = timeData.interpolation;
            this.rotation = timeData.type == Type.Rotation;
        }

        void run(float[] oldValues, float[] oldIn, float[] oldOut) {
            if (oldValues.length == 0 || oldValues.length % oldTimes.length != 0) {
                throw new AssetLoadException("Inconsistent animation sampling ");
            }
            int size = oldValues.length / oldTimes.length;
            boolean spline = interpolation == KeyframeInterpolation.CubicSpline;
            values = new float[newTimes.length * size];
            if (spline) {
                inTangents = new float[values.length];
                outTangents = new float[values.length];
            }

            int next = 0; // first old keyframe that isn't before the new time
            for (int i = 0; i < newTimes.length; i++) {
                float time = newTimes[i];
                while (next < oldTimes.length && oldTimes[next] < time) {
                    next++;
                }
                int to = i * size;
                if (next == oldTimes.length || next == 0 || oldTimes[next] == time) {
                    // On a keyframe, or held outside the curve.
                    int key = Math.min(next, oldTimes.length - 1);
                    System.arraycopy(oldValues, key * size, values, to, size);
                    if (spline && oldTimes[key] == time) {
                        // The curve is flat before its first and after its last keyframe.
                        if (key > 0) {
                            System.arraycopy(oldIn, key * size, inTangents, to, size);
                        }
                        if (key < oldTimes.length - 1) {
                            System.arraycopy(oldOut, key * size, outTangents, to, size);
                        }
                    }
                    continue;
                }

                int start = (next - 1) * size;
                int end = next * size;
                float interval = oldTimes[next] - oldTimes[next - 1];
                float t = (time - oldTimes[next - 1]) / interval;
                switch (interpolation) {
                    case Step:
                        System.arraycopy(oldValues, start, values, to, size);
                        break;
                    case CubicSpline:
                        for (int c = 0; c < size; c++) {
                            splitSpline(t, interval, oldValues[start + c], oldOut[start + c],
                                    oldValues[end + c], oldIn[end + c], to + c);
                        }
                        break;
                    default:
                        blend(t, oldValues, start, end, to, size);
                }
            }
        }

        /**
         * Adds a keyframe on a spline. The position and slope there are all
         * that is needed for the 2 new parts to follow the original curve.
         */
        private void splitSpline(float t, float interval, float startValue, float startTangent,
                float endValue, float endTangent, int to) {
            float t2 = t * t;
            float t3 = t2 * t;
            values[to] = (2f * t3 - 3f * t2 + 1f) * startValue
                    + (t3 - 2f * t2 + t) * interval * startTangent
                    + (3f * t2 - 2f * t3) * endValue
                    + (t3 - t2) * interval * endTangent;
            float slope = 6f * (t2 - t) * (startValue - endValue) / interval
                    + (3f * t2 - 4f * t + 1f) * startTangent
                    + (3f * t2 - 2f * t) * endTangent;
            inTangents[to] = slope;
            outTangents[to] = slope;
        }

        private void blend(float t, float[] oldValues, int start, int end, int to, int size) {
            float endFactor = t;
            if (rotation) {
                float dot = 0f;
                for (int c = 0; c < size; c++) {
                    dot += oldValues[start + c] * oldValues[end + c];
                }
                if (dot < 0f) {
                    endFactor = -t; // take the shorter way around
                }
            }
            float lengthSquared = 0f;
            for (int c = 0; c < size; c++) {
                float value = oldValues[start + c] * (1f - t) + oldValues[end + c] * endFactor;
                values[to + c] = value;
                lengthSquared += value * value;
            }
            if (rotation && lengthSquared > 0f) {
                float factor = 1f / FastMath.sqrt(lengthSquared);
                for (int c = 0; c < size; c++) {
                    values[to + c] *= factor;
                }
            }
        }
    }
}
