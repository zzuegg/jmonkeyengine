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
package com.jme3.anim.util;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Joint;
import com.jme3.anim.MorphTrack;
import com.jme3.anim.PropertyTrack;
import com.jme3.anim.TransformTrack;
import com.jme3.anim.interpolator.KeyframeInterpolation;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Makes animation clips smaller by removing keyframes that make no visible
 * difference. Use it on imported clips, which often have a keyframe for each
 * joint in each frame, before saving the model:
 *
 * <pre>{@code
 * KeyframeReducer reducer = new KeyframeReducer();
 * for (AnimClip clip : composer.getAnimClips()) {
 *     reducer.reduce(clip);
 * }
 * }</pre>
 *
 * <p>The tolerance is the largest distance that a point of the model may move.
 * A joint that carries others gets a smaller share of it, because its error
 * also moves everything below.
 */
public class KeyframeReducer {

    private float tolerance = 0.001f;
    private float skinDistance = 0.1f;
    private float weightTolerance = 0.002f;

    /**
     * Changes how far a point may be from where the original clip puts it.
     *
     * @param distance the distance in units of the armature (&ge;0,
     * default=0.001, which is 1 mm for a model in meters)
     */
    public void setTolerance(float distance) {
        if (!(distance >= 0f)) {
            throw new IllegalArgumentException("The tolerance can't be negative.");
        }
        this.tolerance = distance;
    }

    /**
     * Changes how far the mesh extends around the joints.
     *
     * @param distance the distance in units of the armature (&ge;0,
     * default=0.1)
     */
    public void setSkinDistance(float distance) {
        this.skinDistance = distance;
    }

    /**
     * Changes how precise the weights of morph targets and the values of
     * properties must be.
     *
     * @param difference the largest difference of a weight, or of a property as
     * a fraction of the range that it covers in the clip (&ge;0, default=0.002)
     */
    public void setWeightTolerance(float difference) {
        this.weightTolerance = difference;
    }

    /**
     * Removes keyframes from the tracks of joints, morph targets and
     * properties such as colors. Tracks of spatials, whose size isn't known
     * here, and tracks with steps, splines or their own interpolator are left
     * alone.
     *
     * @param clip the clip to change (not null, modified)
     * @return how many keyframes were removed
     */
    public int reduce(AnimClip clip) {
        AnimTrack[] tracks = clip.getTracks();
        Map<Joint, TransformTrack> jointTracks = new IdentityHashMap<>();
        for (AnimTrack track : tracks) {
            if (track instanceof TransformTrack && ((TransformTrack) track).getTarget() instanceof Joint) {
                jointTracks.put((Joint) ((TransformTrack) track).getTarget(), (TransformTrack) track);
            }
        }
        // Measure everything before changing the first track.
        Map<Joint, Float> reaches = new IdentityHashMap<>();
        Map<Joint, Float> parentScales = new IdentityHashMap<>();
        for (Joint joint : jointTracks.keySet()) {
            float parentScale = 1f;
            for (Joint parent = joint.getParent(); parent != null; parent = parent.getParent()) {
                parentScale *= getLargestScale(parent, jointTracks);
            }
            parentScales.put(joint, parentScale);
            reaches.put(joint, getReach(joint, parentScale, jointTracks));
        }

        int removed = 0;
        for (AnimTrack track : tracks) {
            if (track instanceof TransformTrack && ((TransformTrack) track).getTarget() instanceof Joint) {
                Joint joint = (Joint) ((TransformTrack) track).getTarget();
                removed += reduce((TransformTrack) track, joint, reaches.get(joint), parentScales.get(joint));
            }
            if (track instanceof MorphTrack) {
                removed += reduce((MorphTrack) track);
            }
            if (track instanceof PropertyTrack) {
                removed += reduce((PropertyTrack) track);
            }
        }
        return removed;
    }

    private int reduce(TransformTrack track, Joint joint, float jointReach, float parentScale) {
        float[] times = track.getTimes();
        if (times.length < 2 || track.getFrameInterpolator() != null
                || track.getTranslationInterpolation() != KeyframeInterpolation.Linear
                || track.getRotationInterpolation() != KeyframeInterpolation.Linear
                || track.getScaleInterpolation() != KeyframeInterpolation.Linear) {
            return 0;
        }
        Vector3f[] translations = track.getTranslations();
        Quaternion[] rotations = track.getRotations();
        Vector3f[] scales = track.getScales();

        float reach = Math.max(jointReach + skinDistance, 1e-6f);
        float share = tolerance / (getDepth(joint) + getHeight(joint));
        Transform a = new Transform();
        boolean[] kept = findNeeded(times, (start, end, index, blend) -> {
            float error = 0f;
            if (translations != null) {
                a.getTranslation().interpolateLocal(translations[start], translations[end], blend);
                error += a.getTranslation().distance(translations[index]) * parentScale;
            }
            if (rotations != null) {
                Quaternion q = a.getRotation().set(rotations[start]);
                q.nlerp(rotations[end], blend);
                error += getAngle(q, rotations[index]) * reach;
            }
            if (scales != null) {
                a.getScale().interpolateLocal(scales[start], scales[end], blend);
                error += a.getScale().distance(scales[index]) * reach;
            }
            return error <= share;
        });
        int count = count(kept);
        if (count < times.length) {
            track.setKeyframes(select(times, kept, 1),
                    translations == null ? null : select(translations, kept),
                    rotations == null ? null : select(rotations, kept),
                    scales == null ? null : select(scales, kept));
        }
        return times.length - count;
    }

    private int reduce(MorphTrack track) {
        float[] times = track.getTimes();
        float[] weights = track.getWeights();
        int numTargets = track.getNbMorphTargets();
        if (times.length < 2 || weights == null || track.getFrameInterpolator() != null
                || track.getInterpolation() != KeyframeInterpolation.Linear) {
            return 0;
        }
        boolean[] kept = findNeeded(times, weights, numTargets, weightTolerance);
        int count = count(kept);
        if (count < times.length) {
            track.setKeyframes(select(times, kept, 1), select(weights, kept, numTargets));
        }
        return times.length - count;
    }

    private int reduce(PropertyTrack track) {
        float[] times = track.getTimes();
        float[] values = track.getValues();
        int size = track.getTarget().getComponentCount();
        if (times.length < 2 || track.getInterpolation() != KeyframeInterpolation.Linear) {
            return 0;
        }
        // Red, green and blue share the range, so that the hue stays.
        float[] errors = new float[size];
        Arrays.fill(errors, 0, Math.min(size, 3), weightTolerance * getRange(values, size, 0, Math.min(size, 3)));
        for (int i = 3; i < size; ++i) {
            errors[i] = weightTolerance * getRange(values, size, i, i + 1);
        }
        boolean[] kept = findNeeded(times, values, size, errors);
        int count = count(kept);
        if (count < times.length) {
            track.setKeyframes(select(times, kept, 1), select(values, kept, size));
        }
        return times.length - count;
    }

    /**
     * Calculates how far some components are from their first value at most.
     */
    private static float getRange(float[] values, int size, int from, int to) {
        float result = 0f;
        for (int i = 0; i < values.length; i += size) {
            for (int k = from; k < to; ++k) {
                result = Math.max(result, Math.abs(values[i + k] - values[k]));
            }
        }
        return result;
    }

    private static boolean[] findNeeded(float[] times, float[] values, int size, float... largestErrors) {
        return findNeeded(times, (start, end, index, blend) -> {
            for (int i = 0; i < size; ++i) {
                float a = values[start * size + i];
                float b = values[end * size + i];
                if (Math.abs(a + (b - a) * blend - values[index * size + i]) > largestErrors[i % largestErrors.length]) {
                    return false;
                }
            }
            return true;
        });
    }

    /**
     * Tests whether a keyframe is close enough to the line between two others.
     */
    private interface Comparison {
        boolean isClose(int start, int end, int index, float blend);
    }

    /**
     * Finds the keyframes that are needed. Each one is followed by the last one
     * that can be reached without missing any in between. The first and the last
     * always stay, so the length of the track doesn't change.
     */
    private static boolean[] findNeeded(float[] times, Comparison comparison) {
        boolean[] kept = new boolean[times.length];
        kept[0] = true;
        int start = 0;
        int last = times.length - 1;
        while (start < last) {
            int end = start + 1;
            while (end < last && isStraight(times, comparison, start, end + 1)) {
                ++end;
            }
            kept[end] = true;
            start = end;
        }
        return kept;
    }

    private static boolean isStraight(float[] times, Comparison comparison, int start, int end) {
        float duration = times[end] - times[start];
        if (!(duration > 0f)) {
            return false;
        }
        for (int i = start + 1; i < end; ++i) {
            // Two keyframes at the same time are a jump.
            if (times[i] <= times[i - 1] || times[i + 1] <= times[i]
                    || !comparison.isClose(start, end, i, (times[i] - times[start]) / duration)) {
                return false;
            }
        }
        return true;
    }

    private static int count(boolean[] kept) {
        int result = 0;
        for (boolean b : kept) {
            if (b) {
                ++result;
            }
        }
        return result;
    }

    private static <T> T[] select(T[] values, boolean[] kept) {
        T[] result = Arrays.copyOf(values, count(kept));
        int next = 0;
        for (int i = 0; i < kept.length; ++i) {
            if (kept[i]) {
                result[next++] = values[i];
            }
        }
        return result;
    }

    private static float[] select(float[] values, boolean[] kept, int size) {
        float[] result = new float[count(kept) * size];
        int next = 0;
        for (int i = 0; i < kept.length; ++i) {
            if (kept[i]) {
                System.arraycopy(values, i * size, result, next, size);
                next += size;
            }
        }
        return result;
    }

    private static float getAngle(Quaternion a, Quaternion b) {
        // More precise for small angles than the arc cosine of the dot product
        float sign = a.dot(b) < 0f ? -1f : 1f;
        float x = a.getX() - sign * b.getX();
        float y = a.getY() - sign * b.getY();
        float z = a.getZ() - sign * b.getZ();
        float w = a.getW() - sign * b.getW();
        float half = 0.5f * FastMath.sqrt(x * x + y * y + z * z + w * w);
        return 4f * FastMath.asin(Math.min(1f, half));
    }

    /**
     * Calculates how far the joints below get from a joint during the clip, in
     * units of the armature.
     */
    private static float getReach(Joint joint, float parentScale, Map<Joint, TransformTrack> tracks) {
        float scale = parentScale * getLargestScale(joint, tracks);
        float result = 0f;
        for (Joint child : joint.getChildren()) {
            float distance = child.getInitialTransform().getTranslation().length();
            TransformTrack track = tracks.get(child);
            if (track != null && track.getTranslations() != null) {
                for (Vector3f translation : track.getTranslations()) {
                    distance = Math.max(distance, translation.length());
                }
            }
            result = Math.max(result, distance * scale + getReach(child, scale, tracks));
        }
        return result;
    }

    private static float getLargestScale(Joint joint, Map<Joint, TransformTrack> tracks) {
        float result = getLargest(joint.getInitialTransform().getScale());
        TransformTrack track = tracks.get(joint);
        if (track != null && track.getScales() != null) {
            for (Vector3f scale : track.getScales()) {
                result = Math.max(result, getLargest(scale));
            }
        }
        return result;
    }

    private static float getLargest(Vector3f scale) {
        return Math.max(Math.abs(scale.x), Math.max(Math.abs(scale.y), Math.abs(scale.z)));
    }

    private static int getHeight(Joint joint) {
        int result = 0;
        for (Joint child : joint.getChildren()) {
            result = Math.max(result, 1 + getHeight(child));
        }
        return result;
    }

    private static int getDepth(Joint joint) {
        int result = 1;
        for (Joint parent = joint.getParent(); parent != null; parent = parent.getParent()) {
            ++result;
        }
        return result;
    }
}
