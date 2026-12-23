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
import com.jme3.anim.Joint;
import com.jme3.anim.util.HasLocalTransform;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything the nodes of one {@link AnimationGraphControl} share: the clips,
 * the parameters, and temporary poses.
 */
public final class AnimationContext {

    private final PoseLayout layout;
    private final Map<String, AnimClip> clips;
    private final Map<String, AnimationParameter> parameters;
    private final RootMotionSettings rootMotion;
    private final List<Pose> freePoses = new ArrayList<>();
    private final List<PendingEvent> events = new ArrayList<>();
    private int eventCount;
    private final Transform armatureToSpatial = new Transform();
    private final Transform spatialToParent = new Transform();
    private final Transform parentToWorld = new Transform();
    private boolean applyingRootMotion;
    private float frameTime;

    AnimationContext(PoseLayout layout, Map<String, AnimClip> clips,
            Map<String, AnimationParameter> parameters, RootMotionSettings rootMotion) {
        this.layout = layout;
        this.clips = new HashMap<>(clips);
        this.parameters = parameters;
        this.rootMotion = rootMotion;
    }

    /**
     * Returns what poses consist of.
     *
     * @return the pre-existing instance (not null)
     */
    public PoseLayout getLayout() {
        return layout;
    }

    /**
     * Finds a clip of the model.
     *
     * @param name the name of the clip
     * @return the pre-existing instance (not null)
     * @throws IllegalArgumentException if there is no such clip
     */
    public AnimClip getClip(String name) {
        AnimClip result = clips.get(name);
        if (result == null) {
            throw new IllegalArgumentException("Cannot find clip named " + name);
        }
        return result;
    }

    /**
     * Finds or creates a parameter.
     *
     * @param name the name of the parameter (not null)
     * @return the instance that is shared by the whole graph (not null)
     */
    public AnimationParameter getParameter(String name) {
        return parameters.computeIfAbsent(name, AnimationParameter::new);
    }

    /**
     * Returns how to extract root motion from clips.
     *
     * @return the settings, or null if root motion is disabled
     */
    RootMotionSettings getRootMotion() {
        return rootMotion;
    }

    /**
     * Returns the time since the last update of the graph, regardless of the
     * speed at which it plays its clips. Movements in the world need this.
     *
     * @return the time in seconds
     */
    public float getFrameTime() {
        return frameTime;
    }

    void setFrameTime(float tpf) {
        this.frameTime = tpf;
    }

    /**
     * Calculates where the armature will be in the world after this update,
     * including the root motion that is about to be applied.
     *
     * @param pose the pose with the root motion (not null, unaffected)
     * @param store storage for the result (not null, modified)
     * @return store
     */
    public Transform getArmatureToWorld(Pose pose, Transform store) {
        Transform moved = spatialToParent.clone();
        if (applyingRootMotion) {
            applyRootMotion(pose.getRootMotion(new Transform()), moved);
        }
        store.set(armatureToSpatial);
        return store.combineWithParent(moved).combineWithParent(parentToWorld);
    }

    /**
     * Updates where the model is.
     *
     * @param armatureSpatial the spatial with the armature: model, or a spatial
     * below it
     */
    void setPlacement(Spatial model, Spatial armatureSpatial, boolean applyingRootMotion) {
        armatureToSpatial.loadIdentity();
        for (Spatial s = armatureSpatial; s != model; s = s.getParent()) {
            armatureToSpatial.combineWithParent(s.getLocalTransform());
        }
        spatialToParent.set(model.getLocalTransform());
        if (model.getParent() == null) {
            parentToWorld.loadIdentity();
        } else {
            parentToWorld.set(model.getParent().getWorldTransform());
        }
        this.applyingRootMotion = applyingRootMotion;
    }

    /**
     * Moves and turns a local transform by the root motion.
     */
    static void applyRootMotion(Transform rootMotion, Transform local) {
        Vector3f movement = rootMotion.getTranslation().mult(local.getScale());
        local.getRotation().multLocal(movement);
        local.getTranslation().addLocal(movement);
        local.getRotation().multLocal(rootMotion.getRotation()).normalizeLocal();
    }

    /**
     * Borrows a temporary pose with undefined content.
     *
     * @return a pose that must be given back with {@link #releasePose(Pose)}
     */
    public Pose acquirePose() {
        int last = freePoses.size() - 1;
        return last >= 0 ? freePoses.remove(last) : new Pose(layout);
    }

    /**
     * Gives back a temporary pose.
     *
     * @param pose the pose from {@link #acquirePose()} (not null)
     */
    public void releasePose(Pose pose) {
        freePoses.add(pose);
    }

    /**
     * Remembers an event until the new pose has been applied.
     */
    void addEvent(AnimClip clip, String name, float weight) {
        if (eventCount == events.size()) {
            events.add(new PendingEvent());
        }
        PendingEvent event = events.get(eventCount++);
        event.clip = clip;
        event.name = name;
        event.weight = weight;
    }

    /**
     * Remembers the end of a clip until the new pose has been applied.
     */
    void addClipFinished(AnimClip clip) {
        addEvent(clip, null, 1f);
    }

    void deliverEvents(AnimationGraphControl control, List<AnimationEventListener> listeners) {
        int count = eventCount;
        eventCount = 0;
        for (int i = 0; i < count; ++i) {
            PendingEvent event = events.get(i);
            for (AnimationEventListener listener : listeners) {
                if (event.name == null) {
                    listener.onClipFinished(control, event.clip);
                } else {
                    listener.onAnimationEvent(control, event.clip, event.name, event.weight);
                }
            }
        }
    }

    private static final class PendingEvent {
        private AnimClip clip;
        /**
         * the name of the event, or null for the end of the clip
         */
        private String name;
        private float weight;
    }

    /**
     * How to extract root motion.
     */
    static final class RootMotionSettings {
        /**
         * index of the joint that carries the motion
         */
        final int joint;
        /**
         * true to also extract movement along the Y axis
         */
        final boolean vertical;
        /**
         * from the space of the armature to the space of the control's spatial
         */
        final Transform armatureToSpatial;

        RootMotionSettings(PoseLayout layout, String jointName, boolean vertical, Transform armatureToSpatial) {
            this.joint = layout.indexOf(jointName);
            if (joint < 0) {
                throw new IllegalArgumentException("Cannot find joint " + jointName);
            }
            HasLocalTransform target = layout.getTarget(joint);
            if (!(target instanceof Joint)) {
                throw new IllegalArgumentException(jointName + " is not a joint");
            }
            this.vertical = vertical;
            this.armatureToSpatial = armatureToSpatial;
        }
    }
}
