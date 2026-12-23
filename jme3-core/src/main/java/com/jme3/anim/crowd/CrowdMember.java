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
import java.util.Arrays;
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
    private final int numJoints;
    /**
     * Where the block of this member starts. It contains two poses, or two
     * lists of baked samples, or three poses to blend and two lists of them. A
     * list takes the space of one joint.
     */
    private int firstJoint;
    private int blockSize;
    /**
     * True if the shaders blend the last two poses of the armature.
     */
    private boolean blended = false;
    /**
     * The position of the latest pose to blend: 0, 1 or 2.
     */
    private int newest = 0;
    /**
     * What the two lists contain while poses are blended.
     */
    private final int[] listedPose = new int[2];
    private final int[] listedOlderPose = new int[2];
    private final float[] listedWeight = new float[2];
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
        this.numJoints = skinning.getArmature().getJointCount();
        this.blockSize = numJoints * 2;
        this.firstJoint = palette.allocate(blockSize);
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
        blended = false;
        setBlockSize(2);
        skinning.setArmatureUpdated(false);
    }

    /**
     * Shows the pose of the armature again.
     */
    void stopBaked() {
        follower = null;
        skeleton = null;
        numChildren = -1;
        setBlockSize(numJoints * 2);
        skinning.setArmatureUpdated(true);
    }

    private void setBlockSize(int size) {
        dispose();
        blockSize = size;
        firstJoint = palette.allocate(size);
        resetMotion();
    }

    /**
     * Selects whether the shaders blend the last two poses of the armature. The
     * pose that is shown at the moment stays the same.
     */
    void setBlended(boolean blended) {
        if (this.blended == blended || isBaked()) {
            return;
        }
        int oldFirstJoint = firstJoint;
        int oldBlockSize = blockSize;
        int shownPose = blended ? getCurrentPose() : firstJoint + newest * numJoints;
        blockSize = blended ? numJoints * 3 + 2 : numJoints * 2;
        firstJoint = palette.allocate(blockSize);
        this.blended = blended;
        current = 0;
        newest = 0;
        palette.copy(shownPose, firstJoint, numJoints);
        if (blended) {
            listPoses(0, 1f);
        }
        palette.free(oldFirstJoint, oldBlockSize);
    }

    boolean isBlended() {
        return blended;
    }

    /**
     * Writes one of the two lists: the last two poses with their weights.
     */
    private void listPoses(int olderPose, float weight) {
        listedOlderPose[current] = olderPose;
        listedPose[current] = newest;
        listedWeight[current] = weight;
        writeList(current);
    }

    private void writeList(int index) {
        Arrays.fill(record, 0f);
        record[0] = firstJoint + listedOlderPose[index] * numJoints;
        record[1] = firstJoint + listedPose[index] * numJoints;
        record[2] = 1f - listedWeight[index];
        record[3] = listedWeight[index];
        palette.write(firstJoint + numJoints * 3 + index, record, 0, record.length);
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
        int length = blockSize * JointPalette.FLOATS_PER_JOINT;
        int offset = firstJoint * JointPalette.FLOATS_PER_JOINT;
        firstJoint = palette.allocate(blockSize);
        palette.write(firstJoint, old, offset, length);
        if (blended) {
            writeList(0);
            writeList(1);
        }
    }

    /**
     * Moves what is attached to the joints to the pose that the shaders blend.
     */
    void updateAttachments() {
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
        if (isBaked()) {
            follower.getSamples(samples, weights);
        }
        TempVars vars = TempVars.get();
        Matrix4f matrix = vars.tempMat4;
        Matrix4f bind = vars.tempMat42;
        for (int index : attachmentJoints) {
            matrix.zero();
            matrix.m33 = 1f;
            if (isBaked()) {
                for (int i = 0; i < samples.length; i++) {
                    if (weights[i] != 0f) {
                        skeleton.addMatrix(samples[i], index, weights[i], matrix);
                    }
                }
            } else {
                float weight = listedWeight[current];
                palette.addMatrix(firstJoint + listedOlderPose[current] * numJoints + index, 1f - weight, matrix);
                palette.addMatrix(firstJoint + listedPose[current] * numJoints + index, weight, matrix);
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
     * Takes over the pose of the armature or of the baked clips. Different
     * members may do this at the same time.
     */
    void updatePose() {
        beginPose();
        if (isBaked()) {
            writeSamples();
        } else {
            skinningMatrices = skinning.getArmature().computeSkinningMatrices();
            palette.write(getCurrentPose(), skinningMatrices);
        }
        for (CrowdPart part : parts) {
            part.updateModelBound();
        }
    }

    /**
     * Blends the last two poses.
     *
     * @param isUpdated true to take over a new pose of the armature first
     * @param weight the weight of the latest pose
     */
    void blendPoses(boolean isUpdated, float weight) {
        beginPose();
        int older = (newest + 2) % 3;
        if (isUpdated) {
            older = newest;
            // Not one of the two poses that the previous frame shows.
            newest = (newest + 1) % 3;
            skinningMatrices = skinning.getArmature().computeSkinningMatrices();
            palette.write(firstJoint + newest * numJoints, skinningMatrices);
            for (CrowdPart part : parts) {
                part.blendModelBound();
            }
        }
        listPoses(older, weight);
        updateAttachments();
    }

    private void beginPose() {
        previous = current;
        current = 1 - current;
        if (!motionValid) {
            previous = current;
            motionValid = true;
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

    /**
     * Returns how much the pose enlarges a mesh at most. For baked clips, this is
     * the largest scale at any time of the clips that are shown. Blending two
     * poses can't exceed the larger scale of both.
     */
    float getMaxScale() {
        if (!isBaked()) {
            return JointBounds.getMaxScale(skinningMatrices);
        }
        float result = skeleton.getMaxScale(follower.getClip());
        if (follower.getPreviousClip() != null) {
            result = Math.max(result, skeleton.getMaxScale(follower.getPreviousClip()));
        }
        return result;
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
        return getPose(current);
    }

    int getPreviousPose() {
        return getPose(previous);
    }

    private int getPose(int index) {
        if (blended) {
            return firstJoint + numJoints * 3 + index;
        }
        return firstJoint + index * (blockSize / 2);
    }

    void dispose() {
        palette.free(firstJoint, blockSize);
    }
}
