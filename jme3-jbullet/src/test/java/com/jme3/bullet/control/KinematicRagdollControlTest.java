/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.bullet.control;

import com.jme3.animation.AnimControl;
import com.jme3.animation.Bone;
import com.jme3.animation.Skeleton;
import com.jme3.animation.SkeletonControl;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.shape.Box;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the inverse kinematics of {@link KinematicRagdollControl}.
 */
@SuppressWarnings("deprecation")
public class KinematicRagdollControlTest {

    private Bone root;
    private Bone hand;
    private KinematicRagdollControl ragdoll;

    @BeforeEach
    public void createRagdoll() {
        root = new Bone("root");
        hand = new Bone("hand");
        root.addChild(hand);
        root.setBindTransforms(Vector3f.ZERO, Quaternion.IDENTITY, Vector3f.UNIT_XYZ);
        hand.setBindTransforms(Vector3f.UNIT_Y, Quaternion.IDENTITY, Vector3f.UNIT_XYZ);
        Skeleton skeleton = new Skeleton(new Bone[]{root, hand});
        skeleton.setBindingPose();

        // The first half of the vertices belongs to the root, the other half to the hand.
        Mesh mesh = new Box(1f, 1f, 1f);
        int numVertices = mesh.getVertexCount();
        byte[] indices = new byte[4 * numVertices];
        float[] weights = new float[4 * numVertices];
        for (int i = 0; i < numVertices; i++) {
            indices[4 * i] = (byte) (i < numVertices / 2 ? 0 : 1);
            weights[4 * i] = 1f;
        }
        mesh.setBuffer(Type.BoneIndex, 4, indices);
        mesh.setBuffer(Type.BoneWeight, 4, weights);
        mesh.setMaxNumWeights(1);

        Node model = new Node("model");
        model.attachChild(new Geometry("body", mesh));
        model.addControl(new AnimControl(skeleton));
        model.addControl(new SkeletonControl(skeleton));
        ragdoll = new KinematicRagdollControl();
        model.addControl(ragdoll);
    }

    /**
     * Bones that lead to a target are under user control in IK mode.
     */
    @Test
    public void testApplyUserControlWithTarget() {
        ragdoll.setIKTarget(hand, Vector3f.UNIT_XYZ, 1);
        ragdoll.applyUserControl();
        assertTrue(hand.hasUserControl());
    }

    /**
     * A removed target must not come back when user control is applied again.
     */
    @Test
    public void testRemoveTarget() {
        ragdoll.setIKTarget(hand, Vector3f.UNIT_XYZ, 1);
        ragdoll.removeIKTarget(hand);
        assertFalse(hand.hasUserControl());
        ragdoll.setIKTarget(root, Vector3f.UNIT_XYZ, 1);
        ragdoll.applyUserControl();
        assertFalse(hand.hasUserControl());
    }
}
