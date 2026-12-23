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
package com.jme3.bullet;

import com.jme3.asset.DesktopAssetManager;
import com.jme3.bullet.collision.shapes.BoxCollisionShape;
import com.jme3.bullet.collision.shapes.SphereCollisionShape;
import com.jme3.bullet.control.BetterCharacterControl;
import com.jme3.bullet.joints.PhysicsJoint;
import com.jme3.bullet.joints.Point2PointJoint;
import com.jme3.bullet.joints.SixDofJoint;
import com.jme3.bullet.joints.SliderJoint;
import com.jme3.bullet.objects.PhysicsGhostObject;
import com.jme3.bullet.objects.PhysicsRigidBody;
import com.jme3.export.Savable;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Regression tests for the physics tick queue and for saving and loading
 * bodies and joints.
 */
public class PhysicsRegressionTest {

    private static final float STEP = 1f / 60f;

    private static <T extends Savable> T copy(T object) {
        return BinaryExporter.saveAndLoad(new DesktopAssetManager(true), object);
    }

    private static PhysicsRigidBody box(float mass) {
        return new PhysicsRigidBody(new BoxCollisionShape(new Vector3f(0.5f, 0.5f, 0.5f)), mass);
    }

    /**
     * Every enqueued task must run, in order, on the next tick.
     */
    @Test
    public void testEnqueuedTasksAllRun() {
        PhysicsSpace space = new PhysicsSpace();
        List<Integer> calls = new ArrayList<>();
        Future<Boolean> first = space.enqueue(() -> calls.add(1));
        Future<Boolean> cancelled = space.enqueue(() -> calls.add(2));
        space.enqueue(() -> calls.add(3));
        Future<Boolean> lastCancelled = space.enqueue(() -> calls.add(4));
        cancelled.cancel(false);
        lastCancelled.cancel(false);

        space.update(STEP);

        Assertions.assertEquals(Arrays.asList(1, 3), calls);
        Assertions.assertTrue(first.isDone());
        space.destroy();
    }

    /**
     * Point2PointJoint used to load every tuning value into its damping.
     */
    @Test
    public void testPoint2PointJointSettings() {
        Point2PointJoint joint = new Point2PointJoint(box(1f), box(1f), new Vector3f(), new Vector3f(0f, 2f, 0f));
        joint.setDamping(0.7f);
        joint.setTau(0.2f);
        joint.setImpulseClamp(5f);

        Point2PointJoint copy = copy(joint);

        Assertions.assertEquals(0.7f, copy.getDamping(), 0f);
        Assertions.assertEquals(0.2f, copy.getTau(), 0f);
        Assertions.assertEquals(5f, copy.getImpulseClamp(), 0f);
    }

    /**
     * A SixDofJoint used to lose its frame orientations when saved. Here the
     * joint only allows motion along the X axis of its frame, which is the
     * world Z axis.
     */
    @Test
    public void testSixDofJointOrientation() {
        Matrix3f rotation = new Quaternion().fromAngles(0f, -FastMath.HALF_PI, 0f).toRotationMatrix();
        SixDofJoint joint = new SixDofJoint(box(0f), box(1f), new Vector3f(), new Vector3f(),
                rotation, rotation, true);
        joint.setLinearLowerLimit(new Vector3f(-5f, 0f, 0f));
        joint.setLinearUpperLimit(new Vector3f(5f, 0f, 0f));

        assertSlidesAlongZ(copy(joint));
    }

    /**
     * A saved SliderJoint could not be loaded, because its frame orientations
     * were not saved.
     */
    @Test
    public void testSliderJointOrientation() {
        Matrix3f rotation = new Quaternion().fromAngles(0f, -FastMath.HALF_PI, 0f).toRotationMatrix();
        SliderJoint joint = new SliderJoint(box(0f), box(1f), new Vector3f(), new Vector3f(),
                rotation, rotation, true);
        joint.setLowerLinLimit(-5f);
        joint.setUpperLinLimit(5f);

        assertSlidesAlongZ(copy(joint));
    }

    private static void assertSlidesAlongZ(PhysicsJoint joint) {
        PhysicsSpace space = new PhysicsSpace();
        space.setGravity(Vector3f.ZERO);
        PhysicsRigidBody slider = joint.getBodyB();
        joint.getBodyA().setCollideWithGroups(0);
        slider.setCollideWithGroups(0);
        space.add(joint.getBodyA());
        space.add(slider);
        space.add(joint);
        slider.setLinearVelocity(new Vector3f(1f, 0f, 1f));
        for (int i = 0; i < 60; ++i) {
            space.update(STEP);
        }
        Vector3f location = slider.getPhysicsLocation();
        Assertions.assertEquals(0f, location.x, 0.05f);
        Assertions.assertTrue(location.z > 0.5f, "Should slide along Z, but is at " + location);
        space.destroy();
    }

    /**
     * Joints used to forget that collisions between their bodies are off.
     */
    @Test
    public void testJointCollisionFlag() {
        Point2PointJoint joint = new Point2PointJoint(box(1f), box(1f), new Vector3f(), new Vector3f(0f, 2f, 0f));
        Assertions.assertTrue(copy(joint).isCollisionBetweenLinkedBodys());

        joint.setCollisionBetweenLinkedBodys(false);
        Assertions.assertFalse(copy(joint).isCollisionBetweenLinkedBodys());
    }

    /**
     * Rigid bodies used to become solid again when loaded.
     */
    @Test
    public void testContactResponse() {
        PhysicsRigidBody body = new PhysicsRigidBody(new SphereCollisionShape(1f), 1f);
        Assertions.assertTrue(copy(body).isContactResponse());

        body.setContactResponse(false);
        Assertions.assertFalse(copy(body).isContactResponse());
    }

    /**
     * Loading a static body used to fail when assertions were enabled.
     */
    @Test
    public void testLoadStaticBody() {
        PhysicsRigidBody body = box(0f);
        body.setPhysicsLocation(new Vector3f(1f, 2f, 3f));

        PhysicsRigidBody copy = copy(body);

        Assertions.assertEquals(0f, copy.getMass(), 0f);
        Assertions.assertEquals(new Vector3f(1f, 2f, 3f), copy.getPhysicsLocation());
    }

    /**
     * A ghost object used to throw an exception when asked for one of the
     * objects that it had just counted.
     */
    @Test
    public void testGhostGetOverlapping() {
        PhysicsSpace space = new PhysicsSpace(PhysicsSpace.BroadphaseType.DBVT);
        PhysicsGhostObject ghost = new PhysicsGhostObject(new SphereCollisionShape(1f));
        space.add(ghost);
        PhysicsRigidBody body = box(0f);
        space.add(body);
        space.update(STEP, 1);

        Assertions.assertEquals(1, ghost.getOverlappingCount());
        Assertions.assertSame(body, ghost.getOverlapping(0));
    }

    /**
     * The character used to stutter whenever the frame rate wasn't 60.
     */
    @Test
    public void testCharacterMovesSmoothly() {
        PhysicsSpace space = new PhysicsSpace(PhysicsSpace.BroadphaseType.DBVT);
        PhysicsRigidBody floor = new PhysicsRigidBody(new BoxCollisionShape(new Vector3f(50f, 1f, 50f)), 0f);
        floor.setPhysicsLocation(new Vector3f(0f, -1f, 0f));
        space.add(floor);
        Node model = new Node("character");
        BetterCharacterControl control = new BetterCharacterControl(0.5f, 2f, 50f);
        model.addControl(control);
        space.add(control);
        control.setWalkDirection(new Vector3f(5f, 0f, 0f));

        float frameTime = 1f / 144f;
        float lastX = 0f;
        for (int i = 0; i < 288; ++i) {
            model.updateLogicalState(frameTime);
            space.update(frameTime, 4);
            float x = model.getLocalTranslation().x;
            if (i > 72) {
                Assertions.assertEquals(5f, (x - lastX) / frameTime, 0.5f);
            }
            lastX = x;
        }
        space.destroy();
    }
}
