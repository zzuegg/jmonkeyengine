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

import com.jme3.anim.SkinningControl;
import com.jme3.math.Matrix4f;
import java.util.ArrayList;
import java.util.List;

/**
 * One armature of one character, with room for two poses in the palette. New
 * poses go to the two places in turn, so the previous pose needs no copying.
 */
final class CrowdMember {

    final SkinningControl skinning;
    final List<CrowdPart> parts = new ArrayList<>();
    private final JointPalette palette;
    private final int numJoints;
    private final int firstJoint;
    private Matrix4f[] skinningMatrices;
    private int current = 0;
    private int previous = 0;
    private boolean motionValid = false;

    CrowdMember(SkinningControl skinning, JointPalette palette) {
        this.skinning = skinning;
        this.palette = palette;
        this.numJoints = skinning.getArmature().getJointCount();
        this.firstJoint = palette.allocate(numJoints * 2);
    }

    /**
     * Takes over the pose of the armature. Different members may do this at the
     * same time.
     */
    void updatePose() {
        previous = current;
        current = 1 - current;
        skinningMatrices = skinning.getArmature().computeSkinningMatrices();
        palette.write(getCurrentPose(), skinningMatrices);
        if (!motionValid) {
            previous = current;
            motionValid = true;
        }
        for (CrowdPart part : parts) {
            part.updateModelBound();
        }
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
        return firstJoint + current * numJoints;
    }

    int getPreviousPose() {
        return firstJoint + previous * numJoints;
    }

    void dispose() {
        palette.free(firstJoint, numJoints * 2);
    }
}
