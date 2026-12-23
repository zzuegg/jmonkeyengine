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
import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.TransformTrack;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Transfers animation clips from one character to another one with different
 * proportions, and with different axes or names of its joints:
 *
 * <pre>{@code
 * ClipRetargeter retargeter = new ClipRetargeter(sourceArmature, targetArmature);
 * retargeter.map("mixamorig:LeftArm", "upperArm_L");
 * targetComposer.addAnimClip(retargeter.retarget(sourceComposer.getAnimClip("Walk")));
 * }</pre>
 *
 * <p>Joints with similar names are mapped automatically. Each joint of the
 * target turns away from its rest pose like the joint of the source does, seen
 * from the outside. The bones keep their lengths. Only the topmost mapped joint,
 * usually the hips, also moves, scaled to the size of the target.
 */
public class ClipRetargeter {

    private final Armature source;
    private final Armature target;
    /**
     * from the joints of the target to those of the source
     */
    private final Map<Joint, Joint> mapping = new IdentityHashMap<>();
    private Quaternion sourceToTarget = new Quaternion();
    private float sampleRate = 30f;
    private float scale = Float.NaN;
    private float alignmentAngle = 15f * FastMath.DEG_TO_RAD;
    private KeyframeReducer reducer = new KeyframeReducer();

    /**
     * Creates a retargeter and maps joints with similar names. Case, prefixes
     * that end with a colon, and characters other than letters and digits are
     * ignored.
     *
     * @param source the armature for which the clips were made (not null,
     * unaffected)
     * @param target the armature that should play them (not null, unaffected)
     */
    public ClipRetargeter(Armature source, Armature target) {
        this.source = source;
        this.target = target;
        Map<String, Joint> byName = new HashMap<>();
        for (Joint joint : source.getJointList()) {
            byName.putIfAbsent(simplify(joint.getName()), joint);
        }
        for (Joint joint : target.getJointList()) {
            Joint match = byName.get(simplify(joint.getName()));
            if (match != null) {
                mapping.put(joint, match);
            }
        }
    }

    private static String simplify(String name) {
        if (name == null) {
            return "";
        }
        return name.substring(name.lastIndexOf(':') + 1).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /**
     * Maps a joint, instead of the one that was found by its name.
     *
     * @param sourceName the name of a joint of the source, or null to keep the
     * joint of the target at rest
     * @param targetName the name of a joint of the target (not null)
     * @return this
     */
    public ClipRetargeter map(String sourceName, String targetName) {
        Joint targetJoint = find(target, targetName);
        if (sourceName == null) {
            mapping.remove(targetJoint);
        } else {
            mapping.put(targetJoint, find(source, sourceName));
        }
        return this;
    }

    private static Joint find(Armature armature, String name) {
        Joint result = armature.getJoint(name);
        if (result == null) {
            throw new IllegalArgumentException("Cannot find joint " + name);
        }
        return result;
    }

    /**
     * Finds the joint of the source that a joint of the target follows.
     *
     * @param targetName the name of a joint of the target (not null)
     * @return the name of a joint of the source, or null if there is none
     */
    public String getMappedName(String targetName) {
        Joint result = mapping.get(find(target, targetName));
        return result == null ? null : result.getName();
    }

    /**
     * Sets how to turn the source so that it faces in the same direction as the
     * target, with the same direction up.
     *
     * @param rotation the rotation from the space of the source armature to
     * that of the target armature (not null, unaffected, default=identity)
     */
    public void setSourceToTarget(Quaternion rotation) {
        this.sourceToTarget = rotation.clone().normalizeLocal();
    }

    /**
     * Changes how to scale the movement of the hips.
     *
     * @param scale the size of the target compared to the source, or NaN to
     * compare the heights of the hips (default)
     */
    public void setScale(float scale) {
        this.scale = scale;
    }

    /**
     * Changes how different the rest poses may be. If a bone points in another
     * direction by more than this angle, for example because one character rests
     * with its arms out and the other one with its arms down, the difference is
     * corrected.
     *
     * @param radians the angle, or a value above PI to never correct anything
     * (default=15 degrees)
     */
    public void setAlignmentAngle(float radians) {
        this.alignmentAngle = radians;
    }

    /**
     * Changes how many keyframes to calculate.
     *
     * @param framesPerSecond the number of keyframes per second (&gt;0,
     * default=30)
     */
    public void setSampleRate(float framesPerSecond) {
        if (!(framesPerSecond > 0f)) {
            throw new IllegalArgumentException("The rate must be greater than 0.");
        }
        this.sampleRate = framesPerSecond;
    }

    /**
     * Replaces how keyframes that aren't needed get removed.
     *
     * @param reducer the reducer to use (alias created), or null to keep all
     * keyframes
     */
    public void setReducer(KeyframeReducer reducer) {
        this.reducer = reducer;
    }

    /**
     * Transfers a clip, including its events. Morph targets and animated
     * spatials are left out.
     *
     * @param clip the clip to transfer (not null, unaffected)
     * @return a new clip with the same name and length
     */
    public AnimClip retarget(AnimClip clip) {
        Map<Joint, TransformTrack> tracks = new IdentityHashMap<>();
        for (AnimTrack track : clip.getTracks()) {
            if (track instanceof TransformTrack && ((TransformTrack) track).getTarget() instanceof Joint) {
                Joint joint = (Joint) ((TransformTrack) track).getTarget();
                if (!source.getJointList().contains(joint)) {
                    throw new IllegalArgumentException("The clip " + clip.getName()
                            + " doesn't belong to the source armature.");
                }
                tracks.put(joint, (TransformTrack) track);
            }
        }

        List<Bone> bones = createBones();
        double length = clip.getLength();
        int numKeys = Math.max(2, 1 + (int) Math.ceil(length * sampleRate - 1e-3));
        float[] times = new float[numKeys];
        for (Bone bone : bones) {
            if (bone.source != null) {
                bone.rotations = new Quaternion[numKeys];
                bone.translations = bone.isMoving ? new Vector3f[numKeys] : null;
            }
        }
        for (int i = 0; i < numKeys; ++i) {
            times[i] = i == numKeys - 1 ? (float) length : i / sampleRate;
            Map<Joint, Transform> pose = new IdentityHashMap<>();
            for (Joint root : source.getRoots()) {
                sample(root, new Transform(), tracks, times[i], pose);
            }
            for (Bone bone : bones) {
                bone.addKeyframe(i, pose);
            }
        }

        List<AnimTrack> result = new ArrayList<>();
        for (Bone bone : bones) {
            if (bone.source != null) {
                result.add(new TransformTrack(bone.target, times, bone.translations, bone.rotations, null));
            }
        }
        AnimClip newClip = new AnimClip(clip.getName());
        newClip.setTracks(result.toArray(new AnimTrack[0]));
        for (int i = 0; i < clip.getEventCount(); ++i) {
            newClip.addEvent(clip.getEventTime(i), clip.getEventName(i));
        }
        if (reducer != null) {
            reducer.reduce(newClip);
        }
        return newClip;
    }

    /**
     * Calculates the transforms of a joint and those below, relative to the
     * armature.
     *
     * @param tracks null for the rest pose
     */
    private static void sample(Joint joint, Transform parent, Map<Joint, TransformTrack> tracks, float time,
            Map<Joint, Transform> store) {
        Transform transform = joint.getInitialTransform().clone();
        TransformTrack track = tracks == null ? null : tracks.get(joint);
        if (track != null) {
            track.getDataAtTime(time, transform);
        }
        transform.combineWithParent(parent);
        store.put(joint, transform);
        for (Joint child : joint.getChildren()) {
            sample(child, transform, tracks, time, store);
        }
    }

    private List<Bone> createBones() {
        Map<Joint, Transform> sourceRest = new IdentityHashMap<>();
        for (Joint root : source.getRoots()) {
            sample(root, new Transform(), null, 0f, sourceRest);
        }
        List<Bone> result = new ArrayList<>();
        for (Joint root : target.getRoots()) {
            addBones(root, null, false, sourceRest, result);
        }
        return result;
    }

    /**
     * Lists the bones so that parents come first.
     */
    private void addBones(Joint joint, Bone parent, boolean isBelowMapped, Map<Joint, Transform> sourceRest,
            List<Bone> store) {
        Bone bone = new Bone(joint, parent);
        bone.source = mapping.get(joint);
        if (bone.source != null) {
            bone.isMoving = !isBelowMapped;
            Transform rest = sourceRest.get(bone.source);
            bone.sourceRestInverse.set(rest.getRotation()).inverseLocal();
            bone.sourceRestPosition.set(rest.getTranslation());
            Vector3f position = sourceToTarget.mult(rest.getTranslation());
            align(bone, sourceRest, position);
            if (bone.isMoving) {
                float height = bone.rest.getTranslation().y;
                bone.scale = !Float.isNaN(scale) ? scale
                        : Math.abs(position.y) > 1e-4f && height / position.y > 0f ? height / position.y : 1f;
            }
        }
        store.add(bone);
        for (Joint child : joint.getChildren()) {
            addBones(child, bone, isBelowMapped || bone.source != null, sourceRest, store);
        }
    }

    /**
     * Turns the rest pose of a bone if it points in another direction than that
     * of the source.
     */
    private void align(Bone bone, Map<Joint, Transform> sourceRest, Vector3f sourcePosition) {
        List<Joint> ends = new ArrayList<>();
        findMappedBelow(bone.target, ends);
        if (ends.size() != 1) {
            return; // The hips and the chest carry several bones, and have no direction.
        }
        Joint end = ends.get(0);
        Vector3f direction = getRestTransform(end).getTranslation().subtract(getRestTransform(bone.target)
                .getTranslation());
        // The bones above may have been turned already.
        bone.alignment.set(bone.parent == null ? new Quaternion() : bone.parent.alignment);
        Vector3f wanted = sourceToTarget.mult(sourceRest.get(mapping.get(end)).getTranslation())
                .subtractLocal(sourcePosition);
        float lengths = direction.length() * wanted.length();
        if (lengths > 0f) {
            direction.normalizeLocal();
            wanted.normalizeLocal();
            if (direction.angleBetween(wanted) > alignmentAngle) {
                bone.alignment.set(getArc(direction, wanted));
            } else {
                bone.alignment.loadIdentity();
            }
        }
    }

    private void findMappedBelow(Joint joint, List<Joint> store) {
        for (Joint child : joint.getChildren()) {
            if (mapping.containsKey(child)) {
                store.add(child);
            } else {
                findMappedBelow(child, store);
            }
        }
    }

    private static Transform getRestTransform(Joint joint) {
        Transform result = joint.getInitialTransform().clone();
        for (Joint parent = joint.getParent(); parent != null; parent = parent.getParent()) {
            result.combineWithParent(parent.getInitialTransform());
        }
        return result;
    }

    /**
     * Calculates the smallest rotation between two directions of length 1.
     */
    private static Quaternion getArc(Vector3f from, Vector3f to) {
        float dot = from.dot(to);
        if (dot < -0.9999f) {
            Vector3f axis = from.cross(Math.abs(from.x) < 0.8f ? Vector3f.UNIT_X : Vector3f.UNIT_Y);
            axis.normalizeLocal();
            return new Quaternion(axis.x, axis.y, axis.z, 0f);
        }
        Vector3f cross = from.cross(to);
        return new Quaternion(cross.x, cross.y, cross.z, 1f + dot).normalizeLocal();
    }

    private final class Bone {
        private final Joint target;
        private final Bone parent;
        /**
         * the joint to follow, or null to stay at rest
         */
        private Joint source;
        private boolean isMoving;
        private float scale = 1f;
        /**
         * at rest, relative to the armature
         */
        private final Transform rest;
        private final Quaternion alignment = new Quaternion();
        private final Quaternion sourceRestInverse = new Quaternion();
        private final Vector3f sourceRestPosition = new Vector3f();
        /**
         * at the current keyframe, relative to the armature
         */
        private final Transform current = new Transform();
        private Quaternion[] rotations;
        private Vector3f[] translations;

        private Bone(Joint target, Bone parent) {
            this.target = target;
            this.parent = parent;
            this.rest = getRestTransform(target);
            if (parent != null) {
                alignment.set(parent.alignment);
            }
        }

        private void addKeyframe(int index, Map<Joint, Transform> pose) {
            Transform local = target.getInitialTransform().clone();
            Transform parentTransform = parent == null ? new Transform() : parent.current;
            if (source != null) {
                Transform sourceTransform = pose.get(source);
                // How the source turned away from its rest pose
                Quaternion turn = sourceTransform.getRotation().mult(sourceRestInverse);
                turn = sourceToTarget.mult(turn).multLocal(sourceToTarget.inverse());
                Quaternion rotation = turn.multLocal(alignment).multLocal(rest.getRotation());
                local.setRotation(parentTransform.getRotation().inverse().mult(rotation).normalizeLocal());
                if (index > 0 && local.getRotation().dot(rotations[index - 1]) < 0f) {
                    local.getRotation().negateLocal();
                }
                rotations[index] = local.getRotation().clone();
                if (isMoving) {
                    Vector3f movement = sourceTransform.getTranslation().subtract(sourceRestPosition);
                    sourceToTarget.multLocal(movement).multLocal(scale).addLocal(rest.getTranslation());
                    local.setTranslation(parentTransform.transformInverseVector(movement, null));
                    translations[index] = local.getTranslation().clone();
                }
            }
            current.set(local).combineWithParent(parentTransform);
        }
    }
}
