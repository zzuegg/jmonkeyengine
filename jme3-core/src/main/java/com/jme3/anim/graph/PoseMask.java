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

import com.jme3.anim.AnimationMask;
import com.jme3.anim.ArmatureMask;
import com.jme3.anim.Joint;
import java.util.Arrays;

/**
 * How much each part of a pose is affected by a blend, from 0 to 1.
 */
public final class PoseMask {

    private final PoseLayout layout;
    /**
     * a weight for each target, and one for the root motion
     */
    final float[] transformWeights;
    final float[] morphWeights;
    /**
     * a weight for each property, not for each of its components
     */
    final float[] propertyWeights;

    /**
     * Creates a mask that affects nothing.
     *
     * @param layout what the pose consists of (not null, alias created)
     */
    public PoseMask(PoseLayout layout) {
        this.layout = layout;
        this.transformWeights = new float[layout.getTargetCount() + 1];
        this.morphWeights = new float[layout.getMorphWeightCount()];
        this.propertyWeights = new float[layout.getPropertyCount()];
    }

    /**
     * Creates a mask from a simple yes-or-no mask. The root motion, morph
     * targets and properties are not affected.
     *
     * @param layout what the pose consists of (not null, alias created)
     * @param mask which targets to affect (not null)
     */
    public PoseMask(PoseLayout layout, AnimationMask mask) {
        this(layout);
        for (int i = 0; i < layout.getTargetCount(); ++i) {
            Object target = layout.getTarget(i);
            if (mask instanceof ArmatureMask && !(target instanceof Joint)) {
                continue; // An ArmatureMask only knows joints.
            }
            transformWeights[i] = mask.contains(target) ? 1f : 0f;
        }
    }

    /**
     * Affects a joint and all joints below it.
     *
     * @param jointName the name of the first joint
     * @param weight how much to affect the joints, from 0 to 1
     * @param featherJoints over how many levels of joints the weight builds up,
     * to avoid a hard seam, or 0 to start with the full weight
     * @return this
     */
    public PoseMask setBranch(String jointName, float weight, int featherJoints) {
        int first = layout.indexOf(jointName);
        if (first < 0) {
            throw new IllegalArgumentException("Cannot find joint " + jointName);
        }
        int[] depth = new int[layout.getTargetCount()];
        Arrays.fill(depth, -1);
        depth[first] = 0;
        for (int i = 0; i < depth.length; ++i) {
            int target = layout.getUpdateOrder(i);
            int parent = layout.getParent(target);
            if (target != first && parent >= 0 && depth[parent] >= 0) {
                depth[target] = depth[parent] + 1;
            }
            if (depth[target] >= 0) {
                transformWeights[target] = weight * Math.min(1f, (depth[target] + 1f) / (featherJoints + 1f));
            }
        }
        return this;
    }

    /**
     * Changes how much one part is affected.
     *
     * @param target the index of the target in the layout
     * @param weight the desired weight, from 0 to 1
     */
    public void setWeight(int target, float weight) {
        transformWeights[target] = weight;
    }

    /**
     * Returns how much one part is affected.
     *
     * @param target the index of the target in the layout
     * @return the weight, from 0 to 1
     */
    public float getWeight(int target) {
        return transformWeights[target];
    }

    /**
     * Changes how much all morph targets are affected.
     *
     * @param weight the desired weight, from 0 to 1
     */
    public void setMorphWeights(float weight) {
        Arrays.fill(morphWeights, weight);
    }

    /**
     * Changes how much all animated properties are affected, such as those of
     * materials and lights.
     *
     * @param weight the desired weight, from 0 to 1
     */
    public void setPropertyWeights(float weight) {
        Arrays.fill(propertyWeights, weight);
    }

    /**
     * Changes how much one animated property is affected.
     *
     * @param property the index of the property in the layout
     * @param weight the desired weight, from 0 to 1
     */
    public void setPropertyWeight(int property, float weight) {
        propertyWeights[property] = weight;
    }
}
