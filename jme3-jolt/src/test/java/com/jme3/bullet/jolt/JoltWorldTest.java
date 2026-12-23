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
import com.jme3.bullet.PhysicsTickListener;
import com.jme3.bullet.collision.shapes.BoxCollisionShape;
import com.jme3.bullet.collision.shapes.CapsuleCollisionShape;
import com.jme3.bullet.collision.shapes.CollisionShape;
import com.jme3.bullet.collision.shapes.CompoundCollisionShape;
import com.jme3.bullet.collision.shapes.HullCollisionShape;
import com.jme3.bullet.joints.HingeJoint;
import com.jme3.bullet.joints.PhysicsJoint;
import com.jme3.bullet.joints.Point2PointJoint;
import com.jme3.bullet.joints.SixDofJoint;
import com.jme3.bullet.objects.PhysicsCharacter;
import com.jme3.bullet.objects.PhysicsRigidBody;
import com.jme3.math.Vector3f;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks what only concerns the native engine: memory, and mistakes that must
 * not crash it.
 */
public class JoltWorldTest {

    private static final float STEP = 1f / 60f;

    private static PhysicsSpace createSpace() {
        return new PhysicsSpace(PhysicsSpace.BroadphaseType.DBVT);
    }

    private static PhysicsRigidBody createBox(float mass) {
        return new PhysicsRigidBody(new BoxCollisionShape(new Vector3f(0.5f, 0.5f, 0.5f)), mass);
    }

    private static WeakReference<JoltWorld> useWorld(boolean destroy, List<Object> kept) {
        PhysicsSpace space = createSpace();
        space.addCollisionListener(event -> {
        });
        space.addCollisionGroupListener((a, b) -> space != null, 1);
        PhysicsCharacter character = new PhysicsCharacter(new CapsuleCollisionShape(0.5f, 1f), 0.1f);
        space.add(createBox(0f));
        space.add(createBox(1f));
        space.add(character);
        space.update(STEP, 1);
        WeakReference<JoltWorld> result = new WeakReference<>(space.getJoltWorld());
        if (destroy) {
            space.destroy();
            kept.add(character); // must not keep the world
        }
        return result;
    }

    @Test
    public void testMemoryIsFreed() throws InterruptedException {
        List<Object> kept = new ArrayList<>();
        List<WeakReference<JoltWorld>> worlds = new ArrayList<>();
        for (int i = 0; i < 6; ++i) {
            worlds.add(useWorld(i % 2 == 0, kept));
        }
        PhysicsSpace.setLocalThreadPhysicsSpace(null);
        for (int i = 0; i < 50 && worlds.stream().anyMatch(world -> world.get() != null); ++i) {
            System.gc();
            Thread.sleep(20);
        }
        for (WeakReference<JoltWorld> world : worlds) {
            assertNull(world.get());
        }
        assertEquals(3, kept.size());
    }

    @Test
    public void testMoveToOtherSpace() {
        PhysicsSpace first = createSpace();
        PhysicsSpace second = createSpace();
        PhysicsRigidBody body = createBox(1f);
        PhysicsRigidBody other = createBox(1f);
        PhysicsJoint joint = new Point2PointJoint(body, other, new Vector3f(), new Vector3f(0f, 2f, 0f));
        PhysicsCharacter character = new PhysicsCharacter(new CapsuleCollisionShape(0.5f, 1f), 0.1f);
        for (PhysicsSpace space : new PhysicsSpace[]{first, second}) {
            space.add(body);
            space.add(other);
            space.add(joint);
            space.add(character);
            space.update(STEP, 1);
        }
        assertTrue(first.getRigidBodyList().isEmpty());
        assertTrue(first.getJointList().isEmpty());
        assertTrue(first.getCharacterList().isEmpty());
        assertSame(second.getJoltWorld(), body.getJoltBody().getWorld());

        first.remove(body); // does nothing
        first.add(createBox(1f));
        first.update(STEP, 1);
        second.update(STEP, 1);
        assertEquals(2, second.getRigidBodyList().size());
        first.destroy();
        second.destroy();
    }

    @Test
    public void testFullSpace() {
        int oldLimit = JoltRuntime.getMaxBodies();
        JoltRuntime.setMaxBodies(2);
        PhysicsSpace space;
        try {
            space = createSpace();
        } finally {
            JoltRuntime.setMaxBodies(oldLimit);
        }
        space.add(createBox(1f));
        PhysicsRigidBody removed = createBox(1f);
        space.add(removed);
        PhysicsRigidBody late = createBox(1f);
        assertThrows(IllegalStateException.class, () -> space.add(late));
        assertEquals(2, space.getRigidBodyList().size());
        space.remove(removed);
        space.add(late);
        space.update(STEP, 1);
        space.destroy();
    }

    @Test
    public void testHullsWithoutVolume() {
        PhysicsSpace space = createSpace();
        float[][] hulls = {{}, {1f, 2f, 3f}, {0f, 0f, 0f, 1f, 0f, 0f}, {0f, 0f, 0f, 1f, 0f, 0f, 2f, 0f, 0f},
            {0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f}};
        for (float[] points : hulls) {
            CollisionShape shape = new HullCollisionShape(points);
            space.add(new PhysicsRigidBody(shape, 1f));
        }
        space.update(STEP, 1);
        assertEquals(hulls.length, space.getRigidBodyList().size());
        space.destroy();
    }

    @Test
    public void testDestroyInTick() {
        for (int i = 0; i < 2; ++i) {
            boolean before = i == 0;
            PhysicsSpace space = createSpace();
            space.add(createBox(1f));
            space.addTickListener(new PhysicsTickListener() {
                @Override
                public void prePhysicsTick(PhysicsSpace ticking, float tpf) {
                    if (before) {
                        ticking.destroy();
                    }
                }

                @Override
                public void physicsTick(PhysicsSpace ticking, float tpf) {
                    ticking.destroy();
                }
            });
            space.update(3f * STEP, 4);
            assertNull(space.getJoltWorld());
        }
    }

    @Test
    public void testAppliedImpulse() {
        Vector3f pivotB = new Vector3f(0f, 2f, 0f);
        for (int i = 0; i < 3; ++i) {
            PhysicsSpace space = createSpace();
            PhysicsRigidBody anchor = createBox(0f);
            PhysicsRigidBody weight = createBox(3f);
            weight.setPhysicsLocation(new Vector3f(0f, -2f, 0f));
            PhysicsJoint joint;
            if (i == 0) {
                joint = new Point2PointJoint(anchor, weight, new Vector3f(), pivotB);
            } else if (i == 1) {
                joint = new HingeJoint(anchor, weight, new Vector3f(), pivotB, Vector3f.UNIT_X, Vector3f.UNIT_X);
            } else {
                SixDofJoint sixDof = new SixDofJoint(anchor, weight, new Vector3f(), pivotB, true);
                sixDof.setLinearLowerLimit(new Vector3f());
                sixDof.setLinearUpperLimit(new Vector3f(1f, 0f, 0f));
                joint = sixDof;
            }
            space.add(anchor);
            space.add(weight);
            space.add(joint);
            for (int k = 0; k < 20; ++k) {
                space.update(STEP, 1);
            }
            assertEquals(3f * space.getGravity(new Vector3f()).length() * STEP, joint.getAppliedImpulse(), 0.05f);
            space.destroy();
        }
    }

    @Test
    public void testScaledChildShape() {
        PhysicsSpace space = createSpace();
        PhysicsRigidBody floor = new PhysicsRigidBody(new BoxCollisionShape(new Vector3f(9f, 1f, 9f)), 0f);
        floor.setPhysicsLocation(new Vector3f(0f, -1f, 0f));
        space.add(floor);
        BoxCollisionShape child = new BoxCollisionShape(new Vector3f(0.5f, 0.5f, 0.5f));
        CompoundCollisionShape shape = new CompoundCollisionShape();
        shape.addChildShape(child, new Vector3f());
        PhysicsRigidBody body = new PhysicsRigidBody(shape, 1f);
        body.setPhysicsLocation(new Vector3f(0f, 5f, 0f));
        space.add(body);
        for (int i = 2; i < 4; ++i) { // the second change must count as well
            child.setScale(new Vector3f(i, i, i));
            body.setPhysicsLocation(new Vector3f(0f, 5f, 0f));
            for (int k = 0; k < 180; ++k) {
                space.update(STEP, 1);
            }
            assertEquals(0.5f * i, body.getPhysicsLocation().y, 0.05f);
        }
        space.destroy();
    }
}
