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
 * from the outside. The bones keep their lengths. Only the topmost mapped joint
 * also moves, and those below it that move in the clip, usually the hips. This
 * is scaled to the size of the target. Everything else stays at rest.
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
    private Vector3f up = new Vector3f(0f, 1f, 0f);
    private boolean usingBindPose = false;
    private float alignmentAngle = 15f * FastMath.DEG_TO_RAD;
    private KeyframeReducer reducer = new KeyframeReducer();

    /**
     * Creates a retargeter and maps joints with the same or similar names. Case,
     * prefixes that end with a colon, and characters other than letters and
     * digits are ignored.
     *
     * @param source the armature for which the clips were made (not null,
     * unaffected)
     * @param target the armature that should play them (not null, unaffected)
     */
    public ClipRetargeter(Armature source, Armature target) {
        this.source = source;
        this.target = target;
        Map<String, Joint> byName = new HashMap<>();
        Map<String, Joint> bySimpleName = new HashMap<>();
        for (Joint joint : source.getJointList()) {
            byName.putIfAbsent(joint.getName(), joint);
            bySimpleName.putIfAbsent(simplify(joint.getName()), joint);
        }
        for (Joint joint : target.getJointList()) {
            String simpleName = simplify(joint.getName());
            Joint match = byName.getOrDefault(joint.getName(), bySimpleName.get(simpleName));
            if (match != null && !simpleName.isEmpty()) {
                mapping.put(joint, match);
            }
        }
    }

    private static String simplify(String name) {
        if (name == null) {
            return "";
        }
        String result = name.substring(name.lastIndexOf(':') + 1).toLowerCase(Locale.ROOT);
        // Bone.1.1 isn't Bone.11.
        result = result.replaceAll("(?<=\\p{N})[^\\p{L}\\p{N}]+(?=\\p{N})", "#");
        return result.replaceAll("[^\\p{L}\\p{N}#]", "");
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
     * Sets which way is up in the space of the target armature, to compare the
     * heights of the hips.
     *
     * @param direction the direction (not null, unaffected, default=(0,1,0))
     */
    public void setUp(Vector3f direction) {
        this.up = direction.normalize();
    }

    /**
     * Selects the poses in which both characters are the same. That is usually
     * the initial pose, but some models are saved in the middle of a movement.
     *
     * @param use true for the bind pose, in which the mesh was attached to the
     * joints, false for the initial pose (default)
     */
    public void setUsingBindPose(boolean use) {
        this.usingBindPose = use;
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

        List<Bone> bones = createBones(tracks);
        double length = clip.getLength();
        int numKeys = Math.max(2, 1 + (int) Math.ceil(length * sampleRate - 1e-3));
        float[] times = new float[numKeys];
        for (Bone bone : bones) {
            if (bone.source != null) {
                bone.rotations = new Quaternion[numKeys];
                bone.translations = new Vector3f[numKeys];
                bone.scales = new Vector3f[numKeys];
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
                result.add(new TransformTrack(bone.target, times, bone.translations, bone.rotations, bone.scales));
            } else {
                // Without this, it would stay where the previous clip put it.
                result.add(new TransformTrack(bone.target, new float[]{0f},
                        new Vector3f[]{bone.localRest.getTranslation()},
                        new Quaternion[]{bone.localRest.getRotation()}, new Vector3f[]{bone.localRest.getScale()}));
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
    private void sample(Joint joint, Transform parent, Map<Joint, TransformTrack> tracks, float time,
            Map<Joint, Transform> store) {
        Transform transform = tracks == null ? getLocalRest(joint) : joint.getInitialTransform().clone();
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

    /**
     * Calculates the transform of a joint at rest, relative to its parent.
     */
    private Transform getLocalRest(Joint joint) {
        if (!usingBindPose) {
            return joint.getInitialTransform().clone();
        }
        Transform result = new Transform();
        result.fromTransformMatrix(joint.getInverseModelBindMatrix().invert());
        if (joint.getParent() != null) {
            Transform parent = new Transform();
            parent.fromTransformMatrix(joint.getParent().getInverseModelBindMatrix().invert());
            result.combineWithParent(parent.invert());
        }
        return result;
    }

    private List<Bone> createBones(Map<Joint, TransformTrack> tracks) {
        Map<Joint, Transform> sourceRest = new IdentityHashMap<>();
        for (Joint root : source.getRoots()) {
            sample(root, new Transform(), null, 0f, sourceRest);
        }
        List<Bone> result = new ArrayList<>();
        for (Joint root : target.getRoots()) {
            addBones(root, null, true, tracks, sourceRest, result);
        }
        float movementScale = Float.isNaN(scale) ? compareSizes(result, sourceRest) : scale;
        for (Bone bone : result) {
            bone.scale = movementScale;
        }
        return result;
    }

    /**
     * Compares the heights of the first joints that aren't on the ground,
     * usually the hips. If there are none, compares the largest distances
     * between joints.
     */
    private float compareSizes(List<Bone> bones, Map<Joint, Transform> sourceRest) {
        float sourceSize = 0f;
        float targetSize = 0f;
        Bone first = null;
        for (Bone bone : bones) {
            if (bone.source != null) {
                first = first == null ? bone : first;
                sourceSize = Math.max(sourceSize, sourceRest.get(bone.source).getTranslation()
                        .distance(sourceRest.get(first.source).getTranslation()));
                targetSize = Math.max(targetSize, bone.rest.getTranslation().distance(first.rest.getTranslation()));
            }
        }
        for (Bone bone : bones) {
            if (bone.source != null) {
                float sourceHeight = sourceToTarget.mult(sourceRest.get(bone.source).getTranslation()).dot(up);
                float targetHeight = bone.rest.getTranslation().dot(up);
                if (sourceHeight > 0.1f * sourceSize && targetHeight > 0.1f * targetSize) {
                    return targetHeight / sourceHeight;
                }
            }
        }
        return sourceSize > 0f && targetSize > 0f ? targetSize / sourceSize : 1f;
    }

    /**
     * Lists the bones so that parents come first.
     *
     * @param canMove true if all mapped joints above move
     */
    private void addBones(Joint joint, Bone parent, boolean canMove, Map<Joint, TransformTrack> tracks,
            Map<Joint, Transform> sourceRest, List<Bone> store) {
        Bone bone = new Bone(joint, parent);
        bone.source = mapping.get(joint);
        bone.hasMappedAbove = parent != null && (parent.hasMappedAbove || parent.source != null);
        if (bone.source != null) {
            bone.isMoving = canMove && (!bone.hasMappedAbove || isMoving(tracks.get(bone.source)));
            canMove = bone.isMoving;
            Transform rest = sourceRest.get(bone.source);
            bone.sourceRestInverse.set(rest.getRotation()).inverseLocal();
            bone.sourceRestPosition.set(rest.getTranslation());
            align(bone, sourceRest);
        }
        store.add(bone);
        for (Joint child : joint.getChildren()) {
            addBones(child, bone, canMove, tracks, sourceRest, store);
        }
    }

    /**
     * Tests whether a joint moves, compared to its distance from its parent and
     * from its own joints.
     */
    private static boolean isMoving(TransformTrack track) {
        if (track == null || track.getTranslations() == null) {
            return false;
        }
        Joint joint = (Joint) track.getTarget();
        float size = joint.getInitialTransform().getTranslation().length();
        for (Joint child : joint.getChildren()) {
            size = Math.max(size, child.getInitialTransform().getTranslation().length());
        }
        Vector3f[] translations = track.getTranslations();
        for (Vector3f translation : translations) {
            if (translation.distance(translations[0]) > 0.01f * size) {
                return true;
            }
        }
        return translations[0].distance(joint.getInitialTransform().getTranslation()) > 0.01f * size;
    }

    /**
     * Turns the rest pose of a bone if it points in another direction than that
     * of the source.
     */
    private void align(Bone bone, Map<Joint, Transform> sourceRest) {
        Joint end = findEnd(bone.target);
        if (end == null) {
            return; // The hips and the chest carry several bones, and have no direction.
        }
        Vector3f direction = getRestTransform(end).getTranslation().subtract(bone.rest.getTranslation());
        Vector3f wanted = sourceRest.get(mapping.get(end)).getTranslation().subtract(bone.sourceRestPosition);
        sourceToTarget.multLocal(wanted);
        // Rounding errors have no direction.
        if (direction.length() <= 1e-3f * getSize(target) || wanted.length() <= 1e-3f * getSize(source)) {
            return;
        }
        direction.normalizeLocal();
        wanted.normalizeLocal();
        if (direction.angleBetween(wanted) > alignmentAngle) {
            bone.alignment.set(getArc(direction, wanted));
        } else {
            bone.alignment.loadIdentity();
        }
    }

    private float getSize(Armature armature) {
        float result = 0f;
        Vector3f first = null;
        for (Joint joint : armature.getJointList()) {
            Vector3f position = getRestTransform(joint).getTranslation();
            first = first == null ? position : first;
            result = Math.max(result, position.distance(first));
        }
        return result;
    }

    /**
     * Finds the mapped joint to which a bone points. Joints that only help to
     * twist a limb have no mapped joints below, unlike the next one of the limb.
     *
     * @return the joint, or null if there are several or none
     */
    private Joint findEnd(Joint joint) {
        List<Joint> below = new ArrayList<>();
        findMappedBelow(joint, below);
        Joint result = null;
        int numCarrying = 0;
        for (Joint candidate : below) {
            List<Joint> carried = new ArrayList<>();
            findMappedBelow(candidate, carried);
            if (!carried.isEmpty()) {
                result = candidate;
                ++numCarrying;
            }
        }
        if (numCarrying > 0) {
            return numCarrying == 1 ? result : null;
        }
        Vector3f start = getRestTransform(joint).getTranslation();
        float farthest = -1f;
        for (Joint candidate : below) {
            float distance = getRestTransform(candidate).getTranslation().distance(start);
            if (distance > farthest) {
                farthest = distance;
                result = candidate;
            }
        }
        // Eyes and a jaw don't tell where the head points.
        for (Joint candidate : below) {
            Vector3f direction = getRestTransform(candidate).getTranslation().subtractLocal(start);
            Vector3f main = getRestTransform(result).getTranslation().subtractLocal(start);
            if (direction.dot(main) < 0.95f * direction.length() * main.length()) {
                return null;
            }
        }
        return result;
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

    private Transform getRestTransform(Joint joint) {
        Transform result = getLocalRest(joint);
        for (Joint parent = joint.getParent(); parent != null; parent = parent.getParent()) {
            result.combineWithParent(getLocalRest(parent));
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
        private boolean hasMappedAbove;
        private float scale = 1f;
        /**
         * at rest, relative to the armature, and to the parent
         */
        private final Transform rest;
        private final Transform localRest;
        private final Quaternion alignment = new Quaternion();
        private final Quaternion sourceRestInverse = new Quaternion();
        private final Vector3f sourceRestPosition = new Vector3f();
        /**
         * at the current keyframe, relative to the armature
         */
        private final Transform current = new Transform();
        private Quaternion[] rotations;
        private Vector3f[] translations;
        private Vector3f[] scales;

        private Bone(Joint target, Bone parent) {
            this.target = target;
            this.parent = parent;
            this.rest = getRestTransform(target);
            this.localRest = getLocalRest(target);
            if (parent != null) {
                alignment.set(parent.alignment);
            }
        }

        private void addKeyframe(int index, Map<Joint, Transform> pose) {
            Transform local = localRest.clone();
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
                }
                translations[index] = local.getTranslation().clone();
                scales[index] = local.getScale().clone();
            }
            current.set(local).combineWithParent(parentTransform);
        }
    }
}
