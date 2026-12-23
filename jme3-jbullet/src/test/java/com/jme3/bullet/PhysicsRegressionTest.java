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
import com.jme3.bullet.joints.Point2PointJoint;
import com.jme3.bullet.objects.PhysicsRigidBody;
import com.jme3.export.Savable;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.Vector3f;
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
}
