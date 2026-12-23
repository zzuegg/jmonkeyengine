/*
 * Copyright (c) 2009-2023 jMonkeyEngine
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

import com.jme3.anim.interpolator.FrameInterpolator;
import com.jme3.anim.interpolator.KeyframeInterpolation;
import com.jme3.anim.util.HasLocalTransform;
import com.jme3.animation.CompactQuaternionArray;
import com.jme3.animation.CompactVector3Array;
import com.jme3.export.*;
import com.jme3.math.*;
import com.jme3.util.TempVars;
import com.jme3.util.clone.Cloner;

import java.io.IOException;

/**
 * An AnimTrack that transforms a Joint or Spatial
 * using a list of transforms and times for keyframes.
 *
 * @author Rémy Bouquet
 */
public class TransformTrack implements AnimTrack<Transform> {

    private double length;
    /**
     * The interpolator to use, or null to always use the default interpolator
     * of the current thread.
     */
    private FrameInterpolator interpolator = null;
    private HasLocalTransform target;

    /**
     * Transforms and times for keyframes.
     */
    private CompactVector3Array translations;
    private CompactQuaternionArray rotations;
    private CompactVector3Array scales;
    private float[] times;

    /**
     * How to get the values between keyframes. The tangents are only used for
     * cubic splines, and are null otherwise.
     */
    private KeyframeInterpolation translationInterpolation = KeyframeInterpolation.Linear;
    private KeyframeInterpolation rotationInterpolation = KeyframeInterpolation.Linear;
    private KeyframeInterpolation scaleInterpolation = KeyframeInterpolation.Linear;
    private CompactVector3Array translationInTangents;
    private CompactVector3Array translationOutTangents;
    private CompactQuaternionArray rotationInTangents;
    private CompactQuaternionArray rotationOutTangents;
    private CompactVector3Array scaleInTangents;
    private CompactVector3Array scaleOutTangents;

    /**
     * Serialization-only. Do not use.
     */
    protected TransformTrack() {
    }

    /**
     * Creates a transform track for the given target.
     *
     * @param target       the target Joint or Spatial of the new track
     * @param times        the time for each keyframe, or null for none
     * @param translations the translation of the target for each keyframe
     *                     (same length as times) or null for no translation
     * @param rotations    the rotation of the target for each keyframe
     *                     (same length as times) or null for no rotation
     * @param scales       the scale of the target for each keyframe
     *                     (same length as times) or null for no scaling
     */
    public TransformTrack(HasLocalTransform target, float[] times, Vector3f[] translations, Quaternion[] rotations, Vector3f[] scales) {
        this.target = target;
        this.setKeyframes(times, translations, rotations, scales);
    }

    /**
     * Copies the rotations.
     *
     * @return a new array, or null if no rotations
     */
    public Quaternion[] getRotations() {
        return rotations == null ? null : rotations.toObjectArray();
    }

    /**
     * Copies the scales.
     *
     * @return a new array, or null if no scales
     */
    public Vector3f[] getScales() {
        return scales == null ? null : scales.toObjectArray();
    }

    /**
     * Gives access to the keyframe times.
     *
     * @return the pre-existing array
     */
    public float[] getTimes() {
        return times;
    }

    /**
     * Copies the translations.
     *
     * @return a new array, or null if no translations
     */
    public Vector3f[] getTranslations() {
        return translations == null ? null : translations.toObjectArray();
    }


    /**
     * Sets the keyframe times.
     *
     * @param times the desired keyframe times (alias created, not null, not empty)
     */
    public void setTimes(float[] times) {
        if (times == null || times.length == 0) {
            throw new IllegalArgumentException(
                    "No keyframe times were provided.");
        }
        this.times = times;
        length = times[times.length - 1] - times[0];
    }

    /**
     * Sets the translations.
     *
     * @param translations the desired translation of the target for each
     *     keyframe (not null, same length as "times")
     */
    public void setKeyframesTranslation(Vector3f[] translations) {
        if (times == null) {
            throw new IllegalStateException(
                    "TransformTrack lacks keyframe times.  "
                    + "Please invoke setTimes() first.");
        }
        if (translations == null || translations.length == 0) {
            throw new IllegalArgumentException(
                    "No translations were provided.");
        }
        this.translations = new CompactVector3Array();
        this.translations.add(translations);
        this.translations.freeze();
        if (translationInterpolation == KeyframeInterpolation.CubicSpline) {
            // The old tangents don't belong to the new keyframes.
            setTranslationInterpolation(KeyframeInterpolation.Linear);
        }

        assert times != null && times.length == translations.length;
    }

    /**
     * Sets the scales.
     *
     * @param scales the desired scale of the target for each keyframe (not
     *     null, same length as "times")
     */
    public void setKeyframesScale(Vector3f[] scales) {
        if (times == null) {
            throw new IllegalStateException(
                    "TransformTrack lacks keyframe times.  "
                    + "Please invoke setTimes() first.");
        }
        if (scales == null || scales.length == 0) {
            throw new IllegalArgumentException(
                    "No scale vectors were provided.");
        }
        this.scales = new CompactVector3Array();
        this.scales.add(scales);
        this.scales.freeze();
        if (scaleInterpolation == KeyframeInterpolation.CubicSpline) {
            // The old tangents don't belong to the new keyframes.
            setScaleInterpolation(KeyframeInterpolation.Linear);
        }

        assert times != null && times.length == scales.length;
    }

    /**
     * Sets the rotations.
     *
     * @param rotations the desired rotation of the target for each keyframe
     *     (not null, same length as "times")
     */
    public void setKeyframesRotation(Quaternion[] rotations) {
        if (times == null) {
            throw new IllegalStateException(
                    "TransformTrack lacks keyframe times.  "
                    + "Please invoke setTimes() first.");
        }
        if (rotations == null || rotations.length == 0) {
            throw new IllegalArgumentException(
                    "No rotations were provided.");
        }
        this.rotations = new CompactQuaternionArray();
        this.rotations.add(rotations);
        this.rotations.freeze();
        if (rotationInterpolation == KeyframeInterpolation.CubicSpline) {
            // The old tangents don't belong to the new keyframes.
            setRotationInterpolation(KeyframeInterpolation.Linear);
        }

        assert times != null && times.length == rotations.length;
    }


    /**
     * Sets the translations, rotations, and/or scales.
     *
     * @param times        the desired time for each keyframe,
     *                     or null to leave the times unchanged
     * @param translations the desired translation of the target for each
     *                     keyframe (same length as times)
     *                     or null to leave the translations unchanged
     * @param rotations    the desired rotation of the target for each keyframe
     *                     (same length as times)
     *                     or null to leave the rotations unchanged
     * @param scales       the desired scale of the target for each keyframe
     *                     (same length as times)
     *                     or null to leave the scales unchanged
     */
    public void setKeyframes(float[] times, Vector3f[] translations, Quaternion[] rotations, Vector3f[] scales) {
        if (times != null) {
            setTimes(times);
        }
        if (translations != null) {
            setKeyframesTranslation(translations);
        }
        if (rotations != null) {
            setKeyframesRotation(rotations);
        }
        if (scales != null) {
            setKeyframesScale(scales);
        }
    }

    /**
     * Returns how this track interpolates between translation keyframes.
     *
     * @return the interpolation (not null, default=Linear)
     */
    public KeyframeInterpolation getTranslationInterpolation() {
        return translationInterpolation;
    }

    /**
     * Selects linear or step interpolation between translation keyframes. For a
     * cubic spline, use
     * {@link #setTranslationSpline(Vector3f[], Vector3f[])} instead.
     *
     * @param interpolation the desired interpolation (Linear or Step)
     */
    public void setTranslationInterpolation(KeyframeInterpolation interpolation) {
        checkNoTangentsNeeded(interpolation);
        this.translationInterpolation = interpolation;
        this.translationInTangents = null;
        this.translationOutTangents = null;
    }

    /**
     * Makes the translation keyframes follow a cubic Hermite spline. The
     * keyframes themselves must already be set, and replacing them removes
     * the spline.
     *
     * @param inTangents the change per second when arriving at each keyframe
     * (same length as times, copied)
     * @param outTangents the change per second when leaving each keyframe
     * (same length as times, copied)
     */
    public void setTranslationSpline(Vector3f[] inTangents, Vector3f[] outTangents) {
        checkSpline(translations, inTangents, outTangents);
        this.translationInTangents = compact(inTangents);
        this.translationOutTangents = compact(outTangents);
        this.translationInterpolation = KeyframeInterpolation.CubicSpline;
    }

    /**
     * Returns how this track interpolates between rotation keyframes.
     *
     * @return the interpolation (not null, default=Linear)
     */
    public KeyframeInterpolation getRotationInterpolation() {
        return rotationInterpolation;
    }

    /**
     * Selects linear or step interpolation between rotation keyframes. For a
     * cubic spline, use
     * {@link #setRotationSpline(Quaternion[], Quaternion[])} instead.
     *
     * @param interpolation the desired interpolation (Linear or Step)
     */
    public void setRotationInterpolation(KeyframeInterpolation interpolation) {
        checkNoTangentsNeeded(interpolation);
        this.rotationInterpolation = interpolation;
        this.rotationInTangents = null;
        this.rotationOutTangents = null;
    }

    /**
     * Makes the rotation keyframes follow a cubic Hermite spline. The
     * keyframes themselves must already be set, and replacing them removes
     * the spline. The spline is evaluated for
     * each quaternion component, and the result is normalized.
     *
     * @param inTangents the change per second when arriving at each keyframe
     * (same length as times, copied)
     * @param outTangents the change per second when leaving each keyframe
     * (same length as times, copied)
     */
    public void setRotationSpline(Quaternion[] inTangents, Quaternion[] outTangents) {
        checkSpline(rotations, inTangents, outTangents);
        this.rotationInTangents = compact(inTangents);
        this.rotationOutTangents = compact(outTangents);
        this.rotationInterpolation = KeyframeInterpolation.CubicSpline;
    }

    /**
     * Returns how this track interpolates between scale keyframes.
     *
     * @return the interpolation (not null, default=Linear)
     */
    public KeyframeInterpolation getScaleInterpolation() {
        return scaleInterpolation;
    }

    /**
     * Selects linear or step interpolation between scale keyframes. For a
     * cubic spline, use
     * {@link #setScaleSpline(Vector3f[], Vector3f[])} instead.
     *
     * @param interpolation the desired interpolation (Linear or Step)
     */
    public void setScaleInterpolation(KeyframeInterpolation interpolation) {
        checkNoTangentsNeeded(interpolation);
        this.scaleInterpolation = interpolation;
        this.scaleInTangents = null;
        this.scaleOutTangents = null;
    }

    /**
     * Makes the scale keyframes follow a cubic Hermite spline. The
     * keyframes themselves must already be set, and replacing them removes
     * the spline.
     *
     * @param inTangents the change per second when arriving at each keyframe
     * (same length as times, copied)
     * @param outTangents the change per second when leaving each keyframe
     * (same length as times, copied)
     */
    public void setScaleSpline(Vector3f[] inTangents, Vector3f[] outTangents) {
        checkSpline(scales, inTangents, outTangents);
        this.scaleInTangents = compact(inTangents);
        this.scaleOutTangents = compact(outTangents);
        this.scaleInterpolation = KeyframeInterpolation.CubicSpline;
    }

    private static void checkNoTangentsNeeded(KeyframeInterpolation interpolation) {
        if (interpolation == null || interpolation == KeyframeInterpolation.CubicSpline) {
            throw new IllegalArgumentException(
                    "Interpolation must be Linear or Step. A cubic spline needs tangents.");
        }
    }

    private void checkSpline(Object keyframes, Object[] inTangents, Object[] outTangents) {
        if (keyframes == null) {
            throw new IllegalStateException("Please set the keyframes before their tangents.");
        }
        if (inTangents.length != times.length || outTangents.length != times.length) {
            throw new IllegalArgumentException("A cubic spline needs 2 tangents for each keyframe.");
        }
    }

    private static CompactVector3Array compact(Vector3f[] vectors) {
        CompactVector3Array result = new CompactVector3Array();
        result.add(vectors);
        result.freeze();
        return result;
    }

    private static CompactQuaternionArray compact(Quaternion[] quaternions) {
        CompactQuaternionArray result = new CompactQuaternionArray();
        result.add(quaternions);
        result.freeze();
        return result;
    }

    @Override
    public double getLength() {
        return length;
    }

    @Override
    public void getDataAtTime(double t, Transform transform) {
        float time = (float) t;

        int lastFrame = times.length - 1;
        if (time < 0 || lastFrame == 0) {
            if (translations != null) {
                translations.get(0, transform.getTranslation());
            }
            if (rotations != null) {
                rotations.get(0, transform.getRotation());
            }
            if (scales != null) {
                scales.get(0, transform.getScale());
            }
            return;
        }

        KeyframeSegment segment = KeyframeSegment.get();
        segment.locate(times, time);

        // Step and spline channels don't go through the FrameInterpolator.
        boolean linearTranslation = translations != null
                && translationInterpolation == KeyframeInterpolation.Linear;
        boolean linearRotation = rotations != null
                && rotationInterpolation == KeyframeInterpolation.Linear;
        boolean linearScale = scales != null
                && scaleInterpolation == KeyframeInterpolation.Linear;

        if (linearTranslation || linearRotation || linearScale) {
            FrameInterpolator fi = (interpolator == null)
                    ? FrameInterpolator.getThreadDefault() : interpolator;
            Transform interpolated = fi.interpolate(segment.blend, segment.start,
                    linearTranslation ? translations : null,
                    linearRotation ? rotations : null,
                    linearScale ? scales : null, times);

            if (linearTranslation) {
                transform.setTranslation(interpolated.getTranslation());
            }
            if (linearRotation) {
                transform.setRotation(interpolated.getRotation());
            }
            if (linearScale) {
                transform.setScale(interpolated.getScale());
            }
        }

        if (translations != null && !linearTranslation) {
            interpolate(segment, translationInterpolation, translations, translationInTangents,
                    translationOutTangents, transform.getTranslation());
        }
        if (rotations != null && !linearRotation) {
            interpolateRotation(segment, transform.getRotation());
        }
        if (scales != null && !linearScale) {
            interpolate(segment, scaleInterpolation, scales, scaleInTangents,
                    scaleOutTangents, transform.getScale());
        }
    }

    private void interpolate(KeyframeSegment segment, KeyframeInterpolation interpolation,
            CompactVector3Array values, CompactVector3Array inTangents,
            CompactVector3Array outTangents, Vector3f store) {
        if (interpolation == KeyframeInterpolation.Step) {
            values.get(segment.stepIndex(), store);
            return;
        }

        segment.computeSplineWeights(times);
        TempVars vars = TempVars.get();
        Vector3f tmp = vars.vect1;
        values.get(segment.start, store).multLocal(segment.startValue);
        store.addLocal(outTangents.get(segment.start, tmp).multLocal(segment.startTangent));
        store.addLocal(values.get(segment.end, tmp).multLocal(segment.endValue));
        store.addLocal(inTangents.get(segment.end, tmp).multLocal(segment.endTangent));
        vars.release();
    }

    private void interpolateRotation(KeyframeSegment segment, Quaternion store) {
        if (rotationInterpolation == KeyframeInterpolation.Step) {
            rotations.get(segment.stepIndex(), store);
            return;
        }

        segment.computeSplineWeights(times);
        TempVars vars = TempVars.get();
        Quaternion tmp = vars.quat1;
        store.set(0f, 0f, 0f, 0f);
        addScaled(store, rotations.get(segment.start, tmp), segment.startValue);
        addScaled(store, rotationOutTangents.get(segment.start, tmp), segment.startTangent);
        addScaled(store, rotations.get(segment.end, tmp), segment.endValue);
        addScaled(store, rotationInTangents.get(segment.end, tmp), segment.endTangent);
        if (store.norm() > 1e-6f) {
            store.normalizeLocal();
        } else {
            // The spline passes through 0, which isn't a rotation.
            rotations.get(segment.blend < 0.5f ? segment.start : segment.end, store).normalizeLocal();
        }
        vars.release();
    }

    private static void addScaled(Quaternion store, Quaternion q, float factor) {
        store.set(store.getX() + q.getX() * factor, store.getY() + q.getY() * factor,
                store.getZ() + q.getZ() * factor, store.getW() + q.getW() * factor);
    }

    /**
     * Access the FrameInterpolator.
     *
     * @return the pre-existing instance or null
     */
    public FrameInterpolator getFrameInterpolator() {
        return interpolator;
    }

    /**
     * Replaces the frame interpolator.
     *
     * @param interpolator the interpolator to use (alias created)
     */
    public void setFrameInterpolator(FrameInterpolator interpolator) {
        this.interpolator = interpolator;
    }

    /**
     * Gives access to the target, which might be a Joint or a Spatial.
     *
     * @return the pre-existing instance
     */
    public HasLocalTransform getTarget() {
        return target;
    }

    /**
     * Replaces the target, which might be a Joint or a Spatial.
     *
     * @param target the target to use (alias created)
     */
    public void setTarget(HasLocalTransform target) {
        this.target = target;
    }

    /**
     * Serializes this track to the specified exporter, for example when
     * saving to a J3O file.
     *
     * @param ex the exporter to write to (not null)
     * @throws IOException from the exporter
     */
    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(translations, "translations", null);
        oc.write(rotations, "rotations", null);
        oc.write(times, "times", null);
        oc.write(scales, "scales", null);
        oc.write(target, "target", null);
        oc.write(translationInterpolation, "translationInterpolation", KeyframeInterpolation.Linear);
        oc.write(translationInTangents, "translationInTangents", null);
        oc.write(translationOutTangents, "translationOutTangents", null);
        oc.write(rotationInterpolation, "rotationInterpolation", KeyframeInterpolation.Linear);
        oc.write(rotationInTangents, "rotationInTangents", null);
        oc.write(rotationOutTangents, "rotationOutTangents", null);
        oc.write(scaleInterpolation, "scaleInterpolation", KeyframeInterpolation.Linear);
        oc.write(scaleInTangents, "scaleInTangents", null);
        oc.write(scaleOutTangents, "scaleOutTangents", null);
    }

    /**
     * De-serializes this track from the specified importer, for example when
     * loading from a J3O file.
     *
     * @param im the importer to read from (not null)
     * @throws IOException from the importer
     */
    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        translations = (CompactVector3Array) ic.readSavable("translations", null);
        rotations = (CompactQuaternionArray) ic.readSavable("rotations", null);
        times = ic.readFloatArray("times", null);
        scales = (CompactVector3Array) ic.readSavable("scales", null);
        target = (HasLocalTransform) ic.readSavable("target", null);
        translationInterpolation = ic.readEnum("translationInterpolation", KeyframeInterpolation.class,
                KeyframeInterpolation.Linear);
        translationInTangents = (CompactVector3Array) ic.readSavable("translationInTangents", null);
        translationOutTangents = (CompactVector3Array) ic.readSavable("translationOutTangents", null);
        rotationInterpolation = ic.readEnum("rotationInterpolation", KeyframeInterpolation.class,
                KeyframeInterpolation.Linear);
        rotationInTangents = (CompactQuaternionArray) ic.readSavable("rotationInTangents", null);
        rotationOutTangents = (CompactQuaternionArray) ic.readSavable("rotationOutTangents", null);
        scaleInterpolation = ic.readEnum("scaleInterpolation", KeyframeInterpolation.class,
                KeyframeInterpolation.Linear);
        scaleInTangents = (CompactVector3Array) ic.readSavable("scaleInTangents", null);
        scaleOutTangents = (CompactVector3Array) ic.readSavable("scaleOutTangents", null);
        setTimes(times);
    }

    @Override
    public TransformTrack jmeClone() {
        try {
            TransformTrack clone = (TransformTrack) super.clone();
            return clone;
        } catch (CloneNotSupportedException ex) {
            throw new AssertionError();
        }
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        this.target = cloner.clone(target);
    }
}
