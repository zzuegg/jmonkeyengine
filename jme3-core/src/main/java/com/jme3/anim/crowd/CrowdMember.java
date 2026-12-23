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

import com.jme3.anim.Armature;
import com.jme3.anim.Joint;
import com.jme3.anim.SkinningControl;
import com.jme3.math.Matrix4f;
import com.jme3.math.Transform;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.util.TempVars;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/**
 * One armature of one character, with room for two poses in the palette. New
 * poses go to the two places in turn, so the previous pose needs no copying.
 * A baked pose only takes the place of one joint, which tells what samples to
 * blend.
 */
final class CrowdMember {

    final SkinningControl skinning;
    final List<CrowdPart> parts = new ArrayList<>();
    private final JointPalette palette;
    /**
     * The number of joints of a pose, or 1 for the samples of a baked pose.
     */
    private int poseSize;
    private int firstJoint;
    private ClipFollower follower;
    private BakedClips.Skeleton skeleton;
    private int firstBakedJoint;
    private final int[] samples = new int[4];
    private final float[] weights = new float[4];
    private final float[] record = new float[8];
    private int[] attachmentJoints = new int[0];
    private int numChildren = -1;
    private final Transform attachmentTransform = new Transform();
    private Matrix4f[] skinningMatrices;
    private int current = 0;
    private int previous = 0;
    private boolean motionValid = false;

    CrowdMember(SkinningControl skinning, JointPalette palette) {
        this.skinning = skinning;
        this.palette = palette;
        this.poseSize = skinning.getArmature().getJointCount();
        this.firstJoint = palette.allocate(poseSize * 2);
    }

    /**
     * Shows baked clips from now on, instead of the pose of the armature.
     *
     * @param firstBakedJoint where the samples of the skeleton start
     */
    void startBaked(ClipFollower follower, BakedClips.Skeleton skeleton, int firstBakedJoint) {
        this.follower = follower;
        this.skeleton = skeleton;
        this.firstBakedJoint = firstBakedJoint;
        setPoseSize(1);
        skinning.setArmatureUpdated(false);
    }

    /**
     * Shows the pose of the armature again.
     */
    void stopBaked() {
        follower = null;
        skeleton = null;
        numChildren = -1;
        setPoseSize(skinning.getArmature().getJointCount());
        skinning.setArmatureUpdated(true);
    }

    private void setPoseSize(int size) {
        dispose();
        poseSize = size;
        firstJoint = palette.allocate(size * 2);
        resetMotion();
    }

    boolean isBaked() {
        return follower != null;
    }

    ClipFollower getFollower() {
        return follower;
    }

    BakedClips.Skeleton getSkeleton() {
        return skeleton;
    }

    /**
     * Moves the poses after the palette was cleared.
     *
     * @param old the old content of the palette
     */
    void relocate(float[] old) {
        int length = poseSize * 2 * JointPalette.FLOATS_PER_JOINT;
        int offset = firstJoint * JointPalette.FLOATS_PER_JOINT;
        firstJoint = palette.allocate(poseSize * 2);
        palette.write(firstJoint, old, offset, length);
    }

    /**
     * Moves what is attached to the joints, since the armature stands still.
     */
    void updateBakedAttachments() {
        Armature armature = skinning.getArmature();
        Spatial spatial = skinning.getSpatial();
        int count = spatial instanceof Node ? ((Node) spatial).getQuantity() : 0;
        if (count != numChildren) {
            numChildren = count;
            attachmentJoints = IntStream.range(0, armature.getJointCount())
                    .filter(i -> armature.getJoint(i).hasAttachments()).toArray();
        }
        if (attachmentJoints.length == 0) {
            return;
        }
        follower.getSamples(samples, weights);
        TempVars vars = TempVars.get();
        Matrix4f matrix = vars.tempMat4;
        Matrix4f bind = vars.tempMat42;
        for (int index : attachmentJoints) {
            matrix.zero();
            matrix.m33 = 1f;
            for (int i = 0; i < samples.length; i++) {
                if (weights[i] != 0f) {
                    skeleton.addMatrix(samples[i], index, weights[i], matrix);
                }
            }
            Joint joint = armature.getJoint(index);
            joint.getInverseModelBindMatrix().invert(bind);
            matrix.multLocal(bind);
            attachmentTransform.fromTransformMatrix(matrix);
            joint.updateAttachments(attachmentTransform);
        }
        vars.release();
    }

    /**
     * Takes over the pose of the armature. Different members may do this at the
     * same time.
     */
    void updatePose() {
        previous = current;
        current = 1 - current;
        if (isBaked()) {
            writeSamples();
        } else {
            skinningMatrices = skinning.getArmature().computeSkinningMatrices();
            palette.write(getCurrentPose(), skinningMatrices);
        }
        if (!motionValid) {
            previous = current;
            motionValid = true;
        }
        for (CrowdPart part : parts) {
            part.updateModelBound();
        }
    }

    /**
     * Writes two rows with two samples each: the first joints of both and their
     * weights.
     */
    private void writeSamples() {
        follower.getSamples(samples, weights);
        for (int i = 0; i < 4; i++) {
            int row = i / 2 * 4;
            record[row + i % 2] = firstBakedJoint + samples[i] * skeleton.getNumJoints();
            record[row + 2 + i % 2] = weights[i];
        }
        palette.write(getCurrentPose(), record, 0, record.length);
    }

    Matrix4f[] getSkinningMatrices() {
        return skinningMatrices;
    }

    /**
     * Makes the next pose its own previous pose.
     */
    void resetMotion() {
        motionValid = false;
    }

    int getCurrentPose() {
        return firstJoint + current * poseSize;
    }

    int getPreviousPose() {
        return firstJoint + previous * poseSize;
    }

    void dispose() {
        palette.free(firstJoint, poseSize * 2);
    }
}
