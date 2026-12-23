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
package com.jme3.bullet.jolt;

import com.jme3.bullet.PhysicsSpace;
import com.jme3.bullet.collision.shapes.BoxCollisionShape;
import com.jme3.bullet.collision.shapes.CapsuleCollisionShape;
import com.jme3.bullet.control.CharacterControl;
import com.jme3.bullet.control.RigidBodyControl;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Checks what is drawn when the frame rate differs from the rate of the
 * simulation.
 */
public class MotionSmoothingTest {

    private static final float FRAME = 1f / 144f;
    private static final float STEP = 1f / 60f;

    @ParameterizedTest
    @EnumSource(MotionSmoothing.class)
    public void testMotion(MotionSmoothing smoothing) {
        PhysicsSpace space = new PhysicsSpace(PhysicsSpace.BroadphaseType.DBVT);
        space.setMotionSmoothing(smoothing);
        RigidBodyControl floor = new RigidBodyControl(new BoxCollisionShape(new Vector3f(50f, 1f, 50f)), 0f);
        floor.setPhysicsLocation(new Vector3f(0f, -1f, 0f));
        space.add(floor);

        Node root = new Node("root");
        CharacterControl character = new CharacterControl(new CapsuleCollisionShape(0.5f, 1f), 0.3f);
        Node walker = addNode(root, 1.01f);
        walker.addControl(character);
        space.add(character);
        character.setWalkDirection(new Vector3f(3f * STEP, 0f, 0f));

        RigidBodyControl body = new RigidBodyControl(new BoxCollisionShape(new Vector3f(0.5f, 0.5f, 0.5f)), 1f);
        Node flyer = addNode(root, 10f);
        flyer.addControl(body);
        space.add(body);
        body.setGravity(new Vector3f());
        body.setLinearVelocity(new Vector3f(3f, 0f, 0f));

        float walkerX = 0f;
        float flyerX = 0f;
        float worst = 0f;
        for (int i = 0; i < 288; ++i) {
            root.updateLogicalState(FRAME);
            root.updateGeometricState();
            space.update(FRAME, 4);
            float newWalkerX = walker.getLocalTranslation().x;
            float newFlyerX = flyer.getLocalTranslation().x;
            if (i > 72) {
                worst = Math.max(worst, Math.abs((newWalkerX - walkerX) / FRAME - 3f));
                worst = Math.max(worst, Math.abs((newFlyerX - flyerX) / FRAME - 3f));
                float behind = character.getPhysicsLocation().x - newWalkerX;
                assertEquals(0f, behind, 3f * (STEP + FRAME) + 0.001f);
            }
            walkerX = newWalkerX;
            flyerX = newFlyerX;
        }
        if (smoothing == MotionSmoothing.None) {
            assertEquals(4.2f, worst, 0.1f); // either 0 or one step per frame
        } else {
            assertEquals(0f, worst, 0.02f);
        }
        space.destroy();
    }

    private static Node addNode(Node root, float height) {
        Node result = new Node("moving");
        result.setLocalTranslation(0f, height, 0f);
        root.attachChild(result);
        return result;
    }
}
