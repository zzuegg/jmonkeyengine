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

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;

/**
 * Reads and changes joints of a pose in the space of the armature, instead of
 * the space of their parents.
 */
final class ModelPose {

    private final Transform tmp = new Transform();
    private final Quaternion parentRotation = new Quaternion();
    private final Quaternion tmpRotation = new Quaternion();
    private Pose pose;

    /**
     * Selects the pose to work on.
     *
     * @return this
     */
    ModelPose use(Pose pose) {
        this.pose = pose;
        return this;
    }

    /**
     * Calculates the transform of a joint relative to the armature.
     */
    Transform getTransform(int joint, Transform store) {
        PoseLayout layout = pose.getLayout();
        pose.getTransform(joint, store);
        for (int i = layout.getParent(joint); i >= 0; i = layout.getParent(i)) {
            store.combineWithParent(pose.getTransform(i, tmp));
        }
        return store;
    }

    Vector3f getPosition(int joint, Vector3f store) {
        PoseLayout layout = pose.getLayout();
        store.set(pose.getTransform(joint, tmp).getTranslation());
        for (int i = layout.getParent(joint); i >= 0; i = layout.getParent(i)) {
            pose.getTransform(i, tmp).transformVector(store, store);
        }
        return store;
    }

    Quaternion getRotation(int joint, Quaternion store) {
        PoseLayout layout = pose.getLayout();
        store.set(pose.getTransform(joint, tmp).getRotation());
        for (int i = layout.getParent(joint); i >= 0; i = layout.getParent(i)) {
            pose.getTransform(i, tmp).getRotation().mult(store, store);
        }
        return store;
    }

    /**
     * Turns a joint, and everything below it, around its position.
     *
     * @param rotation the additional rotation, in the space of the armature
     */
    void rotate(int joint, Quaternion rotation) {
        int parent = pose.getLayout().getParent(joint);
        if (parent < 0) {
            parentRotation.loadIdentity();
        } else {
            getRotation(parent, parentRotation);
        }
        // local = inverse(parent) * rotation * parent * local
        pose.getTransform(joint, tmp);
        parentRotation.mult(tmp.getRotation(), tmpRotation);
        rotation.mult(tmpRotation, tmpRotation);
        parentRotation.inverseLocal();
        parentRotation.mult(tmpRotation, tmpRotation);
        tmp.setRotation(tmpRotation.normalizeLocal());
        pose.setTransform(joint, tmp);
    }

    /**
     * Sets the rotation of a joint relative to the armature.
     */
    void setRotation(int joint, Quaternion rotation) {
        int parent = pose.getLayout().getParent(joint);
        if (parent < 0) {
            parentRotation.loadIdentity();
        } else {
            getRotation(parent, parentRotation).inverseLocal();
        }
        pose.getTransform(joint, tmp);
        parentRotation.mult(rotation, tmpRotation);
        tmp.setRotation(tmpRotation.normalizeLocal());
        pose.setTransform(joint, tmp);
    }

    /**
     * Moves a joint, and everything below it.
     *
     * @param offset the movement, in the space of the armature
     */
    void move(int joint, Vector3f offset) {
        int parent = pose.getLayout().getParent(joint);
        Vector3f position = getPosition(joint, new Vector3f()).addLocal(offset);
        if (parent >= 0) {
            getTransform(parent, new Transform()).transformInverseVector(position, position);
        }
        pose.getTransform(joint, tmp);
        tmp.setTranslation(position);
        pose.setTransform(joint, tmp);
    }

    /**
     * Calculates the smallest rotation that turns one direction into another.
     *
     * @param from the first direction (any length, unaffected)
     * @param to the second direction (any length, unaffected)
     * @param store storage for the result (not null, modified)
     * @return store, or no rotation if a direction has no length
     */
    static Quaternion arc(Vector3f from, Vector3f to, Quaternion store) {
        float lengths = FastMath.sqrt(from.lengthSquared() * to.lengthSquared());
        if (!(lengths > 1e-12f)) {
            store.loadIdentity();
            return store;
        }
        float dot = from.dot(to);
        if (dot < -0.99999f * lengths) {
            // Opposite directions: turn around any perpendicular axis.
            Vector3f axis = Math.abs(from.x) < 0.8f * from.length() ? Vector3f.UNIT_X : Vector3f.UNIT_Y;
            axis = from.cross(axis).normalizeLocal();
            return store.set(axis.x, axis.y, axis.z, 0f);
        }
        float x = from.y * to.z - from.z * to.y;
        float y = from.z * to.x - from.x * to.z;
        float z = from.x * to.y - from.y * to.x;
        store.set(x, y, z, lengths + dot);
        return store.normalizeLocal();
    }

    /**
     * Limits the angle of a rotation.
     *
     * @param rotation the rotation to limit (not null, modified)
     * @param maxAngle the largest angle (in radians)
     * @return rotation
     */
    static Quaternion limitAngle(Quaternion rotation, float maxAngle) {
        float w = Math.min(1f, Math.abs(rotation.getW()));
        float angle = 2f * FastMath.acos(w);
        if (angle > maxAngle) {
            scaleAngle(rotation, maxAngle / angle);
        }
        return rotation;
    }

    /**
     * Applies only a part of a rotation.
     *
     * @param rotation the rotation to change (not null, modified)
     * @param factor how much of the angle to keep, from 0 to 1
     * @return rotation
     */
    static Quaternion scaleAngle(Quaternion rotation, float factor) {
        float sign = rotation.getW() < 0f ? -1f : 1f;
        float x = rotation.getX() * sign;
        float y = rotation.getY() * sign;
        float z = rotation.getZ() * sign;
        float sin = FastMath.sqrt(x * x + y * y + z * z);
        if (sin < 1e-7f) {
            rotation.loadIdentity();
            return rotation;
        }
        float half = FastMath.atan2(sin, rotation.getW() * sign) * factor;
        float scale = FastMath.sin(half) / sin;
        return rotation.set(x * scale, y * scale, z * scale, FastMath.cos(half));
    }

    /**
     * Calculates how far to follow a target in one update, so that the result
     * doesn't depend on the frame rate.
     *
     * @param seconds the time after which 95% of a change has been followed
     */
    static float follow(float tpf, float seconds) {
        return seconds <= 0f ? 1f : 1f - FastMath.exp(-3f * tpf / seconds);
    }
}
