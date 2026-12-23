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
package com.jme3.anim.crowd;

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimComposer;
import com.jme3.anim.AnimLayer;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.Joint;
import com.jme3.anim.TransformTrack;
import com.jme3.anim.tween.action.Action;
import com.jme3.anim.tween.action.BlendableAction;
import com.jme3.anim.tween.action.ClipAction;
import com.jme3.anim.util.HasLocalTransform;
import com.jme3.math.Transform;

/**
 * Watches an {@link AnimComposer} and tells which baked samples show the same
 * pose.
 *
 * <p>When a clip starts or starts over, the composer blends from the last pose
 * to the clip within the transition length: in each frame, it moves the joints a
 * part of the way to where the clip is. So they show a mix of the last pose and
 * of many times of the clip, and lag behind it a little. This class shows nearly
 * the same with two poses: the last one, and the clip at the average of those
 * times.
 */
final class ClipFollower {

    /**
     * The weight of the clip before that counts as gone.
     */
    private static final float SETTLED_WEIGHT = 0.005f;

    private static final class State {
        AnimClip source;
        BakedClips.Clip clip;
        double time;
        /**
         * The average time of the clip in the pose, times its weight.
         */
        double weightedTime;
        AnimClip previousSource;
        BakedClips.Clip previousClip;
        double previousTime;
        float previousWeight;

        double getShownTime() {
            return previousWeight < 1f ? weightedTime / (1f - previousWeight) : time;
        }

        void set(State other) {
            source = other.source;
            clip = other.clip;
            time = other.time;
            weightedTime = other.weightedTime;
            previousSource = other.previousSource;
            previousClip = other.previousClip;
            previousTime = other.previousTime;
            previousWeight = other.previousWeight;
        }
    }

    private final AnimComposer composer;
    private final BakedClips clips;
    private final State state = new State();
    /**
     * The latest state that the baked samples could show.
     */
    private final State shown = new State();
    private Action action;
    private double speed;
    /**
     * False while the pose contains more than the two clips.
     */
    private boolean known = false;

    ClipFollower(AnimComposer composer, BakedClips clips) {
        this.composer = composer;
        this.clips = clips;
    }

    /**
     * Follows one update of the composer.
     *
     * @param tpf the time that the composer advanced, in seconds
     * @return true if the baked samples can show the pose, false if the joints
     * are needed
     */
    boolean update(float tpf) {
        boolean result = follow(tpf);
        if (result) {
            shown.set(state);
        }
        return result;
    }

    private boolean follow(float tpf) {
        AnimLayer layer = composer.getLayer(AnimComposer.DEFAULT_LAYER);
        Action currentAction = layer.getCurrentAction();
        BakedClips.Clip clip = isOnlyLayer(layer) ? findClip(currentAction) : null;
        if (clip == null) {
            if (currentAction == null && action != null && state.time + speed * tpf >= state.clip.length) {
                // The clip is over, and the character keeps the last pose.
                shown.time = state.clip.length;
                shown.weightedTime = shown.time * (1f - shown.previousWeight);
            }
            action = null;
            state.clip = null;
            known = false;
            return false;
        }

        double time = layer.getTime();
        speed = currentAction.getSpeed() * composer.getGlobalSpeed();
        double expectedTime = state.time + speed * tpf;
        // Backwards, the composer starts over before it shows the clip.
        boolean looped = currentAction == action && speed >= 0.0 && expectedTime >= clip.length;
        boolean startedOver = speed >= 0.0 ? time < state.time : time > state.time;
        if (currentAction != action || startedOver) {
            if (action == null || currentAction != action && state.previousWeight > SETTLED_WEIGHT) {
                known = false;
            }
            state.previousSource = state.source;
            state.previousClip = state.clip;
            state.previousTime = looped ? clip.length : state.getShownTime();
            state.previousWeight = 1f;
            state.weightedTime = 0.0;
        }
        action = currentAction;
        state.source = ((ClipAction) currentAction).getAnimClip();
        state.clip = clip;
        state.time = time;

        if (looped && startedOver && known) {
            // The composer shows the end of the clip once, then starts over.
            return known;
        }

        // Same as BlendableAction and ClipAction do with the joints.
        ClipAction clipAction = (ClipAction) currentAction;
        double transition = Math.min(clipAction.getTransitionLength(), clip.length);
        double progress = clipAction.getSpeed() < 0.0 ? Math.max(clip.length - time, 0.0) : time;
        double weight = progress >= transition ? 1.0 : progress / transition;
        weight = Math.min(weight, clipAction.getMaxTransitionWeight());
        state.previousWeight *= (float) (1.0 - weight);
        state.weightedTime = state.weightedTime * (1.0 - weight) + time * weight;
        if (state.previousWeight < SETTLED_WEIGHT) {
            known = true;
        }
        if (state.previousWeight > 0f && state.previousWeight < 0.001f) {
            state.weightedTime = state.getShownTime();
            state.previousWeight = 0f;
        }
        return known;
    }

    private boolean isOnlyLayer(AnimLayer layer) {
        if (layer.getMask() != null) {
            return false;
        }
        for (String name : composer.getLayerNames()) {
            if (!name.equals(AnimComposer.DEFAULT_LAYER) && composer.getCurrentAction(name) != null) {
                return false;
            }
        }
        return true;
    }

    private BakedClips.Clip findClip(Action currentAction) {
        if (currentAction == null || currentAction.getClass() != ClipAction.class
                || ((ClipAction) currentAction).getWeight() != 1f) {
            return null;
        }
        return clips.getClip(((ClipAction) currentAction).getAnimClip());
    }

    /**
     * Moves the joints to the latest pose that the baked samples could show, so
     * that the composer can go on from there.
     */
    void applyToJoints() {
        if (shown.source == null) {
            return;
        }
        if (shown.previousWeight > 0f && shown.previousSource != null) {
            apply(shown.previousSource, shown.previousTime, 1f);
        }
        apply(shown.source, shown.getShownTime(), 1f - shown.previousWeight);
        Action currentAction = composer.getLayer(AnimComposer.DEFAULT_LAYER).getCurrentAction();
        if (currentAction instanceof BlendableAction) {
            ((BlendableAction) currentAction).clearSkipped();
        }
    }

    private static void apply(AnimClip source, double time, float weight) {
        Transform transform = new Transform();
        for (AnimTrack<?> track : source.getTracks()) {
            if (track instanceof TransformTrack && ((TransformTrack) track).getTarget() instanceof Joint) {
                HasLocalTransform target = ((TransformTrack) track).getTarget();
                Transform local = target.getLocalTransform();
                transform.set(local);
                ((TransformTrack) track).getDataAtTime(time, transform);
                if (weight < 1f) {
                    transform.interpolateTransforms(local.clone(), transform.clone(), weight);
                }
                target.setLocalTransform(transform);
            }
        }
    }

    /**
     * Writes up to four samples whose weights add up to 1.
     *
     * @param samples stores the indices of the samples
     * @param weights stores their weights, 0 for unused ones
     */
    void getSamples(int[] samples, float[] weights) {
        float previousWeight = getPreviousClip() == null ? 0f : state.previousWeight;
        getSamples(state.clip, state.getShownTime(), 1f - previousWeight, samples, weights, 0);
        if (previousWeight > 0f) {
            getSamples(state.previousClip, state.previousTime, previousWeight, samples, weights, 2);
        } else {
            samples[2] = 0;
            samples[3] = 0;
            weights[2] = 0f;
            weights[3] = 0f;
        }
    }

    private static void getSamples(BakedClips.Clip clip, double time, float weight, int[] samples,
            float[] weights, int offset) {
        int last = clip.numSamples - 1;
        double position = clip.length > 0.0 ? time / clip.length * last : 0.0;
        position = Math.max(0.0, Math.min(position, last));
        int index = Math.min((int) position, Math.max(0, last - 1));
        float fraction = (float) (position - index);
        samples[offset] = clip.firstSample + index;
        samples[offset + 1] = clip.firstSample + Math.min(index + 1, last);
        weights[offset] = weight * (1f - fraction);
        weights[offset + 1] = weight * fraction;
    }

    BakedClips.Clip getClip() {
        return state.clip;
    }

    /**
     * @return the clip that is fading out, or null if there is none
     */
    BakedClips.Clip getPreviousClip() {
        return state.previousWeight > 0f ? state.previousClip : null;
    }
}
