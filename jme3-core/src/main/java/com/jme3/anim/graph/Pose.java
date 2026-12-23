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

import com.jme3.anim.property.AnimatedProperty;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import java.util.Arrays;

/**
 * The local transforms of all animated joints and spatials, the weights of all
 * animated morph targets, the values of animated properties, and the root motion
 * of one update. Everything is kept in arrays of floats, so poses blend without
 * creating objects.
 */
public final class Pose {

    /**
     * number of floats for each transform: translation (x, y, z), rotation
     * (x, y, z, w) and scale (x, y, z)
     */
    static final int STRIDE = 10;

    private final PoseLayout layout;
    /**
     * the transforms, followed by a transform for the root motion
     */
    final float[] transforms;
    final float[] morphWeights;
    final float[] propertyValues;
    /**
     * for each property, how much of its value comes from animations. If this is
     * 0, the property is at rest.
     */
    final float[] propertyWeights;
    private float[] scratch1;
    private float[] scratch2;

    /**
     * Creates a pose in which everything is at rest.
     *
     * @param layout what the pose consists of (not null, alias created)
     */
    public Pose(PoseLayout layout) {
        this.layout = layout;
        this.transforms = new float[(layout.getTargetCount() + 1) * STRIDE];
        this.morphWeights = new float[layout.getMorphWeightCount()];
        this.propertyValues = new float[layout.restPropertyValues.length];
        this.propertyWeights = new float[layout.getPropertyCount()];
        setToRest();
    }

    /**
     * Returns what this pose consists of.
     *
     * @return the pre-existing instance (not null)
     */
    public PoseLayout getLayout() {
        return layout;
    }

    /**
     * Puts everything into the rest position, without any root motion.
     */
    public void setToRest() {
        System.arraycopy(layout.restTransforms, 0, transforms, 0, transforms.length);
        System.arraycopy(layout.restMorphWeights, 0, morphWeights, 0, morphWeights.length);
        System.arraycopy(layout.restPropertyValues, 0, propertyValues, 0, propertyValues.length);
        Arrays.fill(propertyWeights, 0f);
    }

    /**
     * Copies another pose.
     *
     * @param other the pose to copy, with the same layout (not null)
     */
    public void set(Pose other) {
        System.arraycopy(other.transforms, 0, transforms, 0, transforms.length);
        System.arraycopy(other.morphWeights, 0, morphWeights, 0, morphWeights.length);
        System.arraycopy(other.propertyValues, 0, propertyValues, 0, propertyValues.length);
        System.arraycopy(other.propertyWeights, 0, propertyWeights, 0, propertyWeights.length);
    }

    /**
     * Reads the local transform of a joint or spatial.
     *
     * @param target the index of the target in the layout
     * @param store storage for the result (not null, modified)
     * @return store
     */
    public Transform getTransform(int target, Transform store) {
        int i = target * STRIDE;
        store.getTranslation().set(transforms[i], transforms[i + 1], transforms[i + 2]);
        store.getRotation().set(transforms[i + 3], transforms[i + 4], transforms[i + 5], transforms[i + 6]);
        store.getScale().set(transforms[i + 7], transforms[i + 8], transforms[i + 9]);
        return store;
    }

    /**
     * Changes the local transform of a joint or spatial.
     *
     * @param target the index of the target in the layout
     * @param transform the desired transform (not null, unaffected)
     */
    public void setTransform(int target, Transform transform) {
        write(transforms, target, transform);
    }

    static void write(float[] transforms, int target, Transform transform) {
        int i = target * STRIDE;
        Vector3f translation = transform.getTranslation();
        transforms[i] = translation.x;
        transforms[i + 1] = translation.y;
        transforms[i + 2] = translation.z;
        Quaternion rotation = transform.getRotation();
        transforms[i + 3] = rotation.getX();
        transforms[i + 4] = rotation.getY();
        transforms[i + 5] = rotation.getZ();
        transforms[i + 6] = rotation.getW();
        Vector3f scale = transform.getScale();
        transforms[i + 7] = scale.x;
        transforms[i + 8] = scale.y;
        transforms[i + 9] = scale.z;
    }

    /**
     * Reads how far the character moves in this update, relative to where it
     * was before.
     *
     * @param store storage for the result (not null, modified)
     * @return store
     */
    public Transform getRootMotion(Transform store) {
        return getTransform(layout.getTargetCount(), store);
    }

    /**
     * Changes how far the character moves in this update.
     *
     * @param motion the desired movement (not null, unaffected)
     */
    public void setRootMotion(Transform motion) {
        setTransform(layout.getTargetCount(), motion);
    }

    /**
     * Reads the weight of a morph target.
     *
     * @param index the index of the weight in the layout
     * @return the weight
     */
    public float getMorphWeight(int index) {
        return morphWeights[index];
    }

    /**
     * Changes the weight of a morph target.
     *
     * @param index the index of the weight in the layout
     * @param weight the desired weight
     */
    public void setMorphWeight(int index, float weight) {
        morphWeights[index] = weight;
    }

    /**
     * Reads the value of an animated property.
     *
     * @param index the index of the property in the layout
     * @param store storage for the value, which may be longer than necessary
     * (not null, modified)
     */
    public void getPropertyValue(int index, float[] store) {
        int offset = layout.getPropertyOffset(index);
        System.arraycopy(propertyValues, offset, store, 0, layout.getPropertyOffset(index + 1) - offset);
    }

    /**
     * Changes the value of an animated property. Properties that no node
     * changes keep the value that the game gave them.
     *
     * @param index the index of the property in the layout
     * @param value the desired value. If it is shorter than the value in this
     * pose, the last components stay as they are. (not null, unaffected)
     */
    public void setPropertyValue(int index, float[] value) {
        int offset = layout.getPropertyOffset(index);
        int size = layout.getPropertyOffset(index + 1) - offset;
        System.arraycopy(value, 0, propertyValues, offset, Math.min(size, value.length));
        propertyWeights[index] = 1f;
    }

    private void blendProperty(Pose other, int index, float weight) {
        if (weight <= 0f || propertyWeights[index] == 0f && other.propertyWeights[index] == 0f) {
            return;
        }
        float w = Math.min(weight, 1f);
        float animated = propertyWeights[index] * (1f - w) + other.propertyWeights[index] * w;
        AnimatedProperty property = layout.getProperty(index);
        int size = property.getComponentCount();
        if (scratch1 == null || scratch1.length < size) {
            scratch1 = new float[size];
            scratch2 = new float[size];
        }
        getPropertyValue(index, scratch1);
        other.getPropertyValue(index, scratch2);
        property.blendValues(scratch1, scratch2, w);
        setPropertyValue(index, scratch1);
        propertyWeights[index] = animated;
    }

    /**
     * Moves this pose toward another one.
     *
     * @param other the pose to blend with, with the same layout (not null)
     * @param weight 0 to keep this pose, 1 to copy the other one
     */
    public void blend(Pose other, float weight) {
        if (weight <= 0f) {
            return;
        }
        if (weight >= 1f) {
            set(other);
            return;
        }
        for (int i = 0; i < transforms.length; i += STRIDE) {
            blendTransform(transforms, other.transforms, i, weight);
        }
        for (int i = 0; i < morphWeights.length; ++i) {
            morphWeights[i] += (other.morphWeights[i] - morphWeights[i]) * weight;
        }
        for (int i = 0; i < layout.getPropertyCount(); ++i) {
            blendProperty(other, i, weight);
        }
    }

    /**
     * Moves parts of this pose toward another one.
     *
     * @param other the pose to blend with, with the same layout (not null)
     * @param weight 0 to keep this pose, 1 to copy the other one
     * @param mask how much each part is affected (not null)
     */
    public void blend(Pose other, float weight, PoseMask mask) {
        if (weight <= 0f) {
            return;
        }
        for (int target = 0; target <= layout.getTargetCount(); ++target) {
            float w = weight * mask.transformWeights[target];
            int i = target * STRIDE;
            if (w >= 1f) {
                System.arraycopy(other.transforms, i, transforms, i, STRIDE);
            } else if (w > 0f) {
                blendTransform(transforms, other.transforms, i, w);
            }
        }
        for (int i = 0; i < morphWeights.length; ++i) {
            morphWeights[i] += (other.morphWeights[i] - morphWeights[i]) * weight * mask.morphWeights[i];
        }
        for (int i = 0; i < layout.getPropertyCount(); ++i) {
            blendProperty(other, i, weight * mask.propertyWeights[i]);
        }
    }

    private static void blendTransform(float[] a, float[] b, int i, float w) {
        a[i] += (b[i] - a[i]) * w;
        a[i + 1] += (b[i + 1] - a[i + 1]) * w;
        a[i + 2] += (b[i + 2] - a[i + 2]) * w;
        a[i + 7] += (b[i + 7] - a[i + 7]) * w;
        a[i + 8] += (b[i + 8] - a[i + 8]) * w;
        a[i + 9] += (b[i + 9] - a[i + 9]) * w;

        float ax = a[i + 3];
        float ay = a[i + 4];
        float az = a[i + 5];
        float aw = a[i + 6];
        // q and -q are the same rotation: take the shorter way.
        float dot = ax * b[i + 3] + ay * b[i + 4] + az * b[i + 5] + aw * b[i + 6];
        float bFactor = dot < 0f ? -w : w;
        float aFactor = 1f - w;
        setNormalized(a, i + 3,
                ax * aFactor + b[i + 3] * bFactor,
                ay * aFactor + b[i + 4] * bFactor,
                az * aFactor + b[i + 5] * bFactor,
                aw * aFactor + b[i + 6] * bFactor);
    }

    private static void setNormalized(float[] store, int i, float x, float y, float z, float w) {
        float lengthSquared = x * x + y * y + z * z + w * w;
        if (lengthSquared > 0f) {
            float factor = 1f / FastMath.sqrt(lengthSquared);
            store[i] = x * factor;
            store[i + 1] = y * factor;
            store[i + 2] = z * factor;
            store[i + 3] = w * factor;
        }
    }

    /**
     * Replaces this pose with its difference from a reference pose. Use
     * {@link #add(Pose, float, PoseMask)} to put the difference on top of
     * another pose. The root motion is dropped.
     *
     * @param reference the pose that means no difference (not null)
     */
    public void subtract(Pose reference) {
        float[] a = transforms;
        float[] r = reference.transforms;
        int end = layout.getTargetCount() * STRIDE;
        for (int i = 0; i < end; i += STRIDE) {
            a[i] -= r[i];
            a[i + 1] -= r[i + 1];
            a[i + 2] -= r[i + 2];
            // inverse(reference) * pose
            multiply(a, i + 3, -r[i + 3], -r[i + 4], -r[i + 5], r[i + 6],
                    a[i + 3], a[i + 4], a[i + 5], a[i + 6]);
            a[i + 7] = ratio(a[i + 7], r[i + 7]);
            a[i + 8] = ratio(a[i + 8], r[i + 8]);
            a[i + 9] = ratio(a[i + 9], r[i + 9]);
        }
        clearRootMotion();
        for (int i = 0; i < morphWeights.length; ++i) {
            morphWeights[i] -= reference.morphWeights[i];
        }
        for (int property = 0; property < propertyWeights.length; ++property) {
            // The game may have changed the rest values since then.
            float[] values = reference.propertyWeights[property] == 0f
                    ? layout.restPropertyValues : reference.propertyValues;
            int propertyEnd = layout.getPropertyOffset(property + 1);
            for (int i = layout.getPropertyOffset(property); i < propertyEnd; ++i) {
                propertyValues[i] -= values[i];
            }
        }
    }

    private static float ratio(float value, float reference) {
        return reference == 0f ? 1f : value / reference;
    }

    void clearRootMotion() {
        int i = layout.getTargetCount() * STRIDE;
        Arrays.fill(transforms, i, i + STRIDE, 0f);
        transforms[i + 6] = 1f;
        transforms[i + 7] = 1f;
        transforms[i + 8] = 1f;
        transforms[i + 9] = 1f;
    }

    /**
     * Puts a difference on top of this pose.
     *
     * @param difference the result of {@link #subtract(Pose)} (not null)
     * @param weight how much of the difference to add, usually 0 to 1
     * @param mask how much each part is affected, or null for all parts
     */
    public void add(Pose difference, float weight, PoseMask mask) {
        if (weight == 0f) {
            return;
        }
        float[] a = transforms;
        float[] d = difference.transforms;
        for (int target = 0; target < layout.getTargetCount(); ++target) {
            float w = mask == null ? weight : weight * mask.transformWeights[target];
            if (w == 0f) {
                continue;
            }
            int i = target * STRIDE;
            a[i] += d[i] * w;
            a[i + 1] += d[i + 1] * w;
            a[i + 2] += d[i + 2] * w;
            // Scale the rotation by blending from no rotation.
            float sign = d[i + 6] < 0f ? -w : w;
            float x = d[i + 3] * sign;
            float y = d[i + 4] * sign;
            float z = d[i + 5] * sign;
            float qw = 1f - w + d[i + 6] * sign;
            multiply(a, i + 3, a[i + 3], a[i + 4], a[i + 5], a[i + 6], x, y, z, qw);
            a[i + 7] *= 1f + (d[i + 7] - 1f) * w;
            a[i + 8] *= 1f + (d[i + 8] - 1f) * w;
            a[i + 9] *= 1f + (d[i + 9] - 1f) * w;
        }
        for (int i = 0; i < morphWeights.length; ++i) {
            float w = mask == null ? weight : weight * mask.morphWeights[i];
            morphWeights[i] += difference.morphWeights[i] * w;
        }
        for (int property = 0; property < layout.getPropertyCount(); ++property) {
            float w = mask == null ? weight : weight * mask.propertyWeights[property];
            if (w != 0f && difference.propertyWeights[property] != 0f) {
                propertyWeights[property] = 1f;
                int end = layout.getPropertyOffset(property + 1);
                for (int i = layout.getPropertyOffset(property); i < end; ++i) {
                    propertyValues[i] += difference.propertyValues[i] * w;
                }
            }
        }
    }

    private static void multiply(float[] store, int i, float ax, float ay, float az, float aw,
            float bx, float by, float bz, float bw) {
        setNormalized(store, i,
                ax * bw + ay * bz - az * by + aw * bx,
                -ax * bz + ay * bw + az * bx + aw * by,
                ax * by - ay * bx + az * bw + aw * bz,
                -ax * bx - ay * by - az * bz + aw * bw);
    }
}
