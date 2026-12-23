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

import com.jme3.anim.TransformTrack;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;

/**
 * Takes the movement and turning of a joint out of a clip, so it can move the
 * whole character. What remains in the pose is the joint as it was at the start
 * of the clip, plus everything that isn't extracted, such as leaning.
 */
final class RootMotionExtractor {

    private final AnimationContext.RootMotionSettings settings;
    private final TransformTrack track;
    /**
     * from the space of the joint's parent to the space of the control's
     * spatial, where Y is up. The joints above are assumed to be at rest.
     */
    private final Transform parentToModel;
    private final Transform modelToParent;
    private final Transform rest = new Transform();

    private final Vector3f startTranslation;
    private final Quaternion toStartRotation;
    private final Transform startOfClip = new Transform();
    private final Transform endOfClip = new Transform();
    private final Transform from = new Transform();
    private final Transform to = new Transform();
    private final Transform delta = new Transform();
    private final Transform joint = new Transform();
    private final Quaternion tmpRotation = new Quaternion();

    RootMotionExtractor(PoseLayout layout, AnimationContext.RootMotionSettings settings, TransformTrack track) {
        this.settings = settings;
        this.track = track;
        Pose restPose = new Pose(layout);
        restPose.getTransform(settings.joint, rest);
        parentToModel = new Transform();
        for (int i = layout.getParent(settings.joint); i >= 0; i = layout.getParent(i)) {
            parentToModel.combineWithParent(restPose.getTransform(i, new Transform()));
        }
        parentToModel.combineWithParent(settings.armatureToSpatial);
        modelToParent = parentToModel.invert();

        sampleModel(0.0, joint);
        startTranslation = joint.getTranslation().clone();
        toStartRotation = joint.getRotation().inverse();
    }

    void extract(double previousTime, double time, int wraps, double length, Pose store) {
        getMotion(previousTime, from);
        getMotion(time, to);

        if (wraps == 0) {
            difference(from, to, delta);
        } else {
            boolean forward = wraps > 0;
            getMotion(length, endOfClip);
            // To the end of the clip, then complete cycles, then from the start.
            difference(from, forward ? endOfClip : startOfClip, delta);
            Transform step = new Transform();
            for (int i = 1; i < Math.abs(wraps); ++i) {
                difference(forward ? startOfClip : endOfClip, forward ? endOfClip : startOfClip, step);
                append(delta, step);
            }
            difference(forward ? startOfClip : endOfClip, to, step);
            append(delta, step);
        }
        store.setRootMotion(delta);

        // Remove the motion since the start of the clip from the joint.
        store.getTransform(settings.joint, joint);
        joint.combineWithParent(parentToModel);
        joint.getTranslation().subtractLocal(to.getTranslation());
        to.getRotation().inverse(tmpRotation);
        tmpRotation.multLocal(joint.getTranslation());
        joint.setRotation(tmpRotation.mult(joint.getRotation()));
        joint.combineWithParent(modelToParent);
        store.setTransform(settings.joint, joint);
    }

    /**
     * Calculates how far the character has moved and turned since the start of
     * the clip. Applying the result to the first pose of the clip puts the
     * joint above the same point and facing the same way as at the given time.
     */
    private void getMotion(double time, Transform store) {
        sampleModel(time, joint);

        // the part of the rotation that turns around the Y axis
        Quaternion rotation = joint.getRotation().mult(toStartRotation);
        float y = rotation.getY();
        float w = rotation.getW();
        float norm = FastMath.sqrt(y * y + w * w);
        if (norm > 1e-6f) {
            store.getRotation().set(0f, y / norm, 0f, w / norm);
        } else {
            store.getRotation().loadIdentity();
        }

        Vector3f translation = store.getTranslation().set(startTranslation);
        store.getRotation().multLocal(translation);
        translation.negateLocal().addLocal(joint.getTranslation());
        if (!settings.vertical) {
            translation.y = 0f;
        }
        store.setScale(1f);
    }

    private void sampleModel(double time, Transform store) {
        store.set(rest);
        track.getDataAtTime(time, store);
        store.combineWithParent(parentToModel);
    }

    /**
     * Calculates the movement between 2 positions, as seen from the first one.
     */
    private void difference(Transform a, Transform b, Transform store) {
        Quaternion toA = a.getRotation().inverse(tmpRotation);
        b.getTranslation().subtract(a.getTranslation(), store.getTranslation());
        toA.multLocal(store.getTranslation());
        store.setRotation(toA.mult(b.getRotation()));
        store.setScale(1f);
    }

    private static void append(Transform motion, Transform next) {
        motion.getTranslation().addLocal(motion.getRotation().mult(next.getTranslation()));
        motion.setRotation(motion.getRotation().mult(next.getRotation()).normalizeLocal());
    }
}
