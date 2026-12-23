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

import com.jme3.anim.AnimClip;
import com.jme3.anim.AnimTrack;
import com.jme3.anim.MorphTrack;
import com.jme3.anim.PropertyTrack;
import com.jme3.anim.TransformTrack;
import com.jme3.anim.property.AnimatedProperty;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.Transform;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.Set;

/**
 * Plays an animation clip. Joints that the clip doesn't animate are at rest.
 */
public class ClipNode extends PoseNode {

    private String clipName;
    private float speed = 1f;
    private boolean looping = true;

    private transient AnimClip clip;
    /**
     * for each track, the index of its target or its first morph weight. Not
     * used for properties.
     */
    private transient int[] trackTargets;
    /**
     * for each track of a property, the indices of everything that it changes
     */
    private transient int[][] trackProperties;
    /**
     * for each track except those with transforms, storage for its values
     */
    private transient float[][] scratch;
    private transient RootMotionExtractor rootMotion;
    private transient double time;
    private transient double previousTime;
    /**
     * number of times the end was passed since the last evaluation
     */
    private transient int wraps;
    private transient double played;
    private transient boolean started;
    private transient Transform transform = new Transform();

    /**
     * Serialization-only. Do not use.
     */
    protected ClipNode() {
    }

    /**
     * Creates a node that loops a clip.
     *
     * @param clipName the name of the clip (not null)
     */
    public ClipNode(String clipName) {
        this.clipName = clipName;
    }

    /**
     * Returns which clip is played.
     *
     * @return the name of the clip (not null)
     */
    public String getClipName() {
        return clipName;
    }

    /**
     * Changes the playback speed. Can be changed during playback.
     *
     * @param speed the desired speed, 1 for normal speed, negative to play
     * backward
     * @return this
     */
    public ClipNode setSpeed(float speed) {
        this.speed = speed;
        return this;
    }

    /**
     * Returns the playback speed.
     *
     * @return the speed, 1 for normal speed
     */
    public float getSpeed() {
        return speed;
    }

    /**
     * Selects whether to start again at the end or to hold the last pose.
     *
     * @param looping true to loop (default), false to play once
     * @return this
     */
    public ClipNode setLooping(boolean looping) {
        this.looping = looping;
        return this;
    }

    /**
     * Tests whether the clip starts again at the end.
     *
     * @return true if looping
     */
    public boolean isLooping() {
        return looping;
    }

    /**
     * Returns the playback position.
     *
     * @return the time in the clip (in seconds)
     */
    public double getTime() {
        return time;
    }

    @Override
    protected void bind(AnimationContext context) {
        clip = context.getClip(clipName);
        AnimTrack<?>[] tracks = clip.getTracks();
        trackTargets = new int[tracks.length];
        trackProperties = new int[tracks.length][];
        scratch = new float[tracks.length][];
        PoseLayout layout = context.getLayout();
        TransformTrack rootTrack = null;
        for (int i = 0; i < tracks.length; ++i) {
            if (tracks[i] instanceof TransformTrack) {
                TransformTrack track = (TransformTrack) tracks[i];
                trackTargets[i] = layout.indexOf(track.getTarget());
                if (context.getRootMotion() != null && trackTargets[i] == context.getRootMotion().joint) {
                    rootTrack = track;
                }
            } else if (tracks[i] instanceof MorphTrack) {
                MorphTrack track = (MorphTrack) tracks[i];
                trackTargets[i] = layout.indexOfMorphWeights(track.getTarget());
                scratch[i] = new float[track.getNbMorphTargets()];
            } else if (tracks[i] instanceof PropertyTrack) {
                PropertyTrack track = (PropertyTrack) tracks[i];
                AnimatedProperty[] properties = track.getTarget().split();
                trackProperties[i] = new int[properties.length];
                for (int k = 0; k < properties.length; ++k) {
                    trackProperties[i][k] = layout.indexOfProperty(properties[k]);
                }
                scratch[i] = new float[track.getTarget().getComponentCount()];
            } else {
                trackTargets[i] = -1; // unknown kind of track
            }
        }
        rootMotion = rootTrack == null
                ? null : new RootMotionExtractor(layout, context.getRootMotion(), rootTrack);
        reset();
    }

    @Override
    protected boolean canUpdateInParallel() {
        return getClass() == ClipNode.class;
    }

    @Override
    protected void collectClips(Set<String> store) {
        store.add(clipName);
    }

    @Override
    protected void reset() {
        time = speed < 0f && clip != null ? clip.getLength() : 0.0;
        previousTime = time;
        wraps = 0;
        played = 0.0;
        started = false;
    }

    @Override
    protected void update(AnimationContext context, float tpf, float weight) {
        double length = clip.getLength();
        previousTime = time;
        wraps = 0;
        double step = (double) tpf * speed;
        if (length <= 0.0) {
            if (!started && weight > 0f) {
                addEvents(context, 0.0, 0.0, true, weight);
            }
            started = true;
            return;
        }

        boolean wasFinished = isFinished();
        time += step;
        played += Math.abs(step) / length;
        if (looping) {
            wraps = (int) Math.floor(time / length);
            time -= wraps * length;
            // Rounding can leave the time just outside the clip.
            time = Math.max(0.0, Math.min(time, length));
        } else {
            time = Math.max(0.0, Math.min(time, length));
        }

        if (weight > 0f && clip.getEventCount() > 0 && step != 0.0) {
            collectEvents(context, length, step > 0.0, weight);
        }
        started = started || step != 0.0;
        if (weight > 0f && !wasFinished && isFinished()) {
            context.addClipFinished(clip);
        }
    }

    private boolean isFinished() {
        return !looping && (speed < 0f ? time <= 0.0 : time >= clip.getLength());
    }

    private void collectEvents(AnimationContext context, double length, boolean forward, float weight) {
        if (wraps == 0) {
            addEvents(context, previousTime, time, !started, weight);
            return;
        }
        addEvents(context, previousTime, forward ? length : 0.0, !started, weight);
        // Report at most one complete cycle per update.
        if (Math.abs(wraps) > 1) {
            addEvents(context, forward ? 0.0 : length, forward ? length : 0.0, true, weight);
        }
        addEvents(context, forward ? 0.0 : length, time, true, weight);
    }

    /**
     * Adds the events between 2 times, including the one at the end, and
     * optionally the one at the start.
     */
    private void addEvents(AnimationContext context, double from, double to, boolean includeStart,
            float weight) {
        int count = clip.getEventCount();
        boolean forward = to >= from;
        for (int i = 0; i < count; ++i) {
            int index = forward ? i : count - 1 - i;
            double eventTime = clip.getEventTime(index);
            boolean passed = forward ? eventTime > from && eventTime <= to : eventTime < from && eventTime >= to;
            if (passed || includeStart && eventTime == from) {
                context.addEvent(clip, clip.getEventName(index), weight);
            }
        }
    }

    @Override
    protected void evaluate(AnimationContext context, Pose store) {
        store.setToRest();
        sample(context, time, store);
        if (rootMotion != null) {
            rootMotion.extract(previousTime, time, wraps, clip.getLength(), store);
        }
    }

    /**
     * Sets the animated parts of a pose to a specific time of the clip.
     */
    void sample(AnimationContext context, double sampleTime, Pose store) {
        AnimTrack<?>[] tracks = clip.getTracks();
        for (int i = 0; i < tracks.length; ++i) {
            int target = trackTargets[i];
            if (target < 0) {
                continue;
            }
            if (tracks[i] instanceof TransformTrack) {
                // A track without scales, for example, leaves the scale at rest.
                store.getTransform(target, transform);
                ((TransformTrack) tracks[i]).getDataAtTime(sampleTime, transform);
                store.setTransform(target, transform);
            } else if (tracks[i] instanceof PropertyTrack) {
                ((PropertyTrack) tracks[i]).getDataAtTime(sampleTime, scratch[i]);
                for (int property : trackProperties[i]) {
                    if (property >= 0) {
                        store.setPropertyValue(property, scratch[i]);
                    }
                }
            } else {
                float[] weights = scratch[i];
                ((MorphTrack) tracks[i]).getDataAtTime(sampleTime, weights);
                System.arraycopy(weights, 0, store.morphWeights, target, weights.length);
            }
        }
    }

    @Override
    protected float getDuration() {
        return speed == 0f ? 0f : (float) (clip.getLength() / Math.abs(speed));
    }

    @Override
    protected float getProgress() {
        double length = clip.getLength();
        if (length <= 0.0) {
            return 1f;
        } else if (looping) {
            return (float) played;
        }
        return (float) ((speed < 0f ? length - time : time) / length);
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        // The rest gets replaced when the clone is bound.
        transform = new Transform();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(clipName, "clipName", null);
        oc.write(speed, "speed", 1f);
        oc.write(looping, "looping", true);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        clipName = ic.readString("clipName", null);
        speed = ic.readFloat("speed", 1f);
        looping = ic.readBoolean("looping", true);
    }
}
