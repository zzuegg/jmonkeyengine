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
import com.jme3.bounding.BoundingBox;
import com.jme3.bullet.animation.DynamicAnimControl;
import com.jme3.bullet.animation.RangeOfMotion;
import com.jme3.bullet.collision.PhysicsCollisionObject;
import com.jme3.bullet.collision.PhysicsRayTestResult;
import com.jme3.bullet.collision.PhysicsSweepTestResult;
import com.jme3.bullet.collision.shapes.BoxCollisionShape;
import com.jme3.bullet.collision.shapes.CapsuleCollisionShape;
import com.jme3.bullet.collision.shapes.CollisionShape;
import com.jme3.bullet.collision.shapes.CompoundCollisionShape;
import com.jme3.bullet.collision.shapes.CylinderCollisionShape;
import com.jme3.bullet.collision.shapes.GImpactCollisionShape;
import com.jme3.bullet.collision.shapes.HeightfieldCollisionShape;
import com.jme3.bullet.collision.shapes.HullCollisionShape;
import com.jme3.bullet.collision.shapes.MeshCollisionShape;
import com.jme3.bullet.collision.shapes.PlaneCollisionShape;
import com.jme3.bullet.collision.shapes.SphereCollisionShape;
import com.jme3.bullet.control.BetterCharacterControl;
import com.jme3.bullet.control.KinematicRagdollControl;
import com.jme3.bullet.joints.ConeJoint;
import com.jme3.bullet.joints.HingeJoint;
import com.jme3.bullet.joints.PhysicsJoint;
import com.jme3.bullet.joints.Point2PointJoint;
import com.jme3.bullet.joints.SixDofJoint;
import com.jme3.bullet.joints.SliderJoint;
import com.jme3.bullet.joints.motors.RotationalLimitMotor;
import com.jme3.bullet.objects.PhysicsCharacter;
import com.jme3.bullet.objects.PhysicsGhostObject;
import com.jme3.bullet.objects.PhysicsRigidBody;
import com.jme3.bullet.objects.PhysicsVehicle;
import com.jme3.bullet.util.DebugShapeFactory;
import com.jme3.export.Savable;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.FastMath;
import com.jme3.math.Plane;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks how physics objects move. The tests run with both physics modules, so
 * that games behave the same with either.
 */
public class PhysicsBehaviorTest {

    private static final float STEP = 1f / 60f;
    private static final Vector3f HALF = new Vector3f(0.5f, 0.5f, 0.5f);

    private final PhysicsSpace space = new PhysicsSpace(PhysicsSpace.BroadphaseType.DBVT);

    // *************************************************************************
    // helpers

    private PhysicsRigidBody addBody(CollisionShape shape, float mass, float x, float y, float z) {
        PhysicsRigidBody body = new PhysicsRigidBody(shape, mass);
        body.setPhysicsLocation(new Vector3f(x, y, z));
        space.add(body);
        return body;
    }

    /**
     * Adds a large box whose surface is at y=0.
     */
    private PhysicsRigidBody addFloor() {
        return addBody(new BoxCollisionShape(new Vector3f(50f, 1f, 50f)), 0f, 0f, -1f, 0f);
    }

    private void step(int count) {
        for (int i = 0; i < count; ++i) {
            space.update(STEP, 1);
        }
    }

    private static void assertVector(float x, float y, float z, Vector3f actual, float tolerance) {
        assertTrue(new Vector3f(x, y, z).distance(actual) <= tolerance,
                "expected (" + x + ", " + y + ", " + z + ") but was " + actual);
    }

    private static float[] angles(PhysicsRigidBody body) {
        return body.getPhysicsRotation().toAngles(null);
    }

    private static Vector3f axis(int index, float length) {
        Vector3f result = new Vector3f();
        result.set(index, length);
        return result;
    }

    private static <T extends Savable> T copy(T object) {
        return BinaryExporter.saveAndLoad(new DesktopAssetManager(), object);
    }

    // *************************************************************************
    // bodies

    @Test
    public void testFreeFall() {
        PhysicsRigidBody body = addBody(new SphereCollisionShape(0.5f), 2f, 0f, 10f, 0f);
        step(60);
        assertVector(0f, 5.013f, 0f, body.getPhysicsLocation(), 0.01f);
        assertVector(0f, -9.81f, 0f, body.getLinearVelocity(), 0.01f);
    }

    /**
     * An update that is shorter than a step counts towards the next step.
     */
    @Test
    public void testFixedTimeStep() {
        PhysicsRigidBody body = addBody(new SphereCollisionShape(0.5f), 2f, 0f, 10f, 0f);
        for (int i = 0; i < 100; ++i) {
            space.update(0.01f);
        }
        assertVector(0f, 5.013f, 0f, body.getPhysicsLocation(), 0.01f);
    }

    @Test
    public void testDamping() {
        space.setGravity(Vector3f.ZERO);
        PhysicsRigidBody body = addBody(new SphereCollisionShape(0.5f), 2f, 0f, 0f, 0f);
        body.setDamping(0.5f, 0.3f);
        body.setLinearVelocity(new Vector3f(1f, 0f, 0f));
        body.setAngularVelocity(new Vector3f(0f, 1f, 0f));
        step(60);
        assertVector(0.5f, 0f, 0f, body.getLinearVelocity(), 0.01f);
        assertVector(0f, 0.7f, 0f, body.getAngularVelocity(), 0.01f);
    }

    @Test
    public void testForces() {
        space.setGravity(Vector3f.ZERO);
        PhysicsRigidBody body = addBody(new BoxCollisionShape(new Vector3f(1f, 0.5f, 0.25f)), 3f, 0f, 0f, 0f);
        body.applyImpulse(new Vector3f(1f, 2f, 3f), new Vector3f(0.5f, 0f, 0.2f));
        step(1);
        assertVector(0.333f, 0.667f, 1f, body.getLinearVelocity(), 0.01f);
        assertVector(-1.28f, -1.224f, 0.8f, body.getAngularVelocity(), 0.01f);

        // A force lasts for all steps of the next update.
        body.applyTorque(new Vector3f(1f, 1f, 1f));
        body.applyForce(new Vector3f(10f, 0f, 0f), new Vector3f(0f, 0.1f, 0f));
        space.update(4f * STEP, 4);
        step(30);
        assertVector(0.556f, 0.667f, 1f, body.getLinearVelocity(), 0.01f);
        assertVector(-1.062f, -1.155f, 0.808f, body.getAngularVelocity(), 0.02f);
    }

    @Test
    public void testGravityOfBody() {
        PhysicsRigidBody up = addBody(new SphereCollisionShape(0.5f), 2f, 0f, 0f, 0f);
        up.setGravity(new Vector3f(0f, 3f, 0f));
        PhysicsRigidBody sideways = addBody(new SphereCollisionShape(0.5f), 2f, 5f, 0f, 0f);
        sideways.setGravity(new Vector3f(3f, 0f, 1f));
        PhysicsRigidBody none = addBody(new SphereCollisionShape(0.5f), 2f, -5f, 0f, 0f);
        none.setGravity(Vector3f.ZERO);
        step(60);
        assertVector(0f, 3f, 0f, up.getLinearVelocity(), 0.02f);
        assertVector(3f, 0f, 1f, sideways.getLinearVelocity(), 0.02f);
        assertVector(0f, 0f, 0f, none.getLinearVelocity(), 0.001f);
    }

    /**
     * Drops all kinds of shapes on all kinds of floors.
     */
    @Test
    public void testRestingContact() {
        CompoundCollisionShape compound = new CompoundCollisionShape();
        compound.addChildShape(new BoxCollisionShape(HALF), new Vector3f(0f, 0.5f, 0f));
        compound.addChildShape(new BoxCollisionShape(new Vector3f(1f, 0.25f, 1f)), new Vector3f(0f, -0.25f, 0f));
        CollisionShape[] shapes = {
            new BoxCollisionShape(HALF),
            new SphereCollisionShape(0.5f),
            new CapsuleCollisionShape(0.5f, 1f, 0),
            new CylinderCollisionShape(new Vector3f(0.5f, 0.5f, 0.5f), 1),
            new HullCollisionShape(new Box(0.5f, 0.5f, 0.5f)),
            compound
        };
        CollisionShape[] floors = {
            new BoxCollisionShape(new Vector3f(50f, 1f, 50f)),
            new PlaneCollisionShape(new Plane(Vector3f.UNIT_Y, 1f)),
            new MeshCollisionShape(new Box(50f, 1f, 50f)),
            new HeightfieldCollisionShape(new float[33 * 33], new Vector3f(3f, 1f, 3f))
        };
        for (CollisionShape floorShape : floors) {
            float y = floorShape instanceof HeightfieldCollisionShape ? 0f : -1f;
            PhysicsRigidBody floor = addBody(floorShape, 0f, 0f, y, 0f);
            for (CollisionShape shape : shapes) {
                PhysicsRigidBody body = addBody(shape, 1f, 0.3f, 1.5f, 0.2f);
                step(120);
                assertEquals(0.52f, body.getPhysicsLocation().y, 0.07f,
                        shape.getClass() + " on " + floorShape.getClass());
                space.remove(body);
            }
            space.remove(floor);
        }
    }

    @Test
    public void testScaledShape() {
        addFloor();
        CollisionShape[] shapes = {
            new BoxCollisionShape(HALF),
            new SphereCollisionShape(0.5f),
            new HullCollisionShape(new Box(0.5f, 0.5f, 0.5f))
        };
        for (CollisionShape shape : shapes) {
            shape.setScale(new Vector3f(2f, 2f, 2f));
            PhysicsRigidBody body = addBody(shape, 1f, 0f, 2f, 0f);
            step(120);
            assertEquals(1.01f, body.getPhysicsLocation().y, 0.04f, shape.getClass().getSimpleName());
            space.remove(body);
        }
    }

    /**
     * The wireframe must show where the shape is, even far from its origin.
     */
    @Test
    public void testDebugShape() {
        Mesh mesh = new Box(new Vector3f(1f, 2f, 3f), new Vector3f(2f, 4f, 6f));
        CompoundCollisionShape compound = new CompoundCollisionShape();
        compound.addChildShape(new BoxCollisionShape(new Vector3f(0.5f, 1f, 1.5f)), new Vector3f(1.5f, 3f, 4.5f));
        CollisionShape[] shapes = {new HullCollisionShape(mesh), new MeshCollisionShape(mesh),
            new GImpactCollisionShape(mesh), compound};
        for (CollisionShape shape : shapes) {
            BoundingBox bounds = (BoundingBox) DebugShapeFactory.getDebugShape(shape).getWorldBound();
            assertVector(1.5f, 3f, 4.5f, bounds.getCenter(), 0.1f);
            assertVector(0.5f, 1f, 1.5f, bounds.getExtent(null), 0.1f);
        }
    }

    @Test
    public void testFriction() {
        Quaternion tilt = new Quaternion().fromAngleAxis(0.5f, Vector3f.UNIT_Z); // tan = 0.546
        PhysicsRigidBody ramp = addFloor();
        ramp.setFriction(1f);
        ramp.setPhysicsRotation(tilt);
        float[] frictions = {0.3f, 0.5f, 0.7f};
        float[] distances = {3.8f, 0.7f, 0f};
        for (int i = 0; i < frictions.length; ++i) {
            PhysicsRigidBody box = addBody(new BoxCollisionShape(HALF), 1f, 0f, 0f, 0f);
            box.setPhysicsRotation(tilt);
            Vector3f start = tilt.mult(new Vector3f(0f, 1.5f, 0f)).add(0f, -1f, 0f);
            box.setPhysicsLocation(start);
            box.setFriction(frictions[i]);
            step(120);
            assertEquals(distances[i], box.getPhysicsLocation().distance(start), 0.5f, "friction " + frictions[i]);
            space.remove(box);
        }
    }

    @Test
    public void testRestitution() {
        addFloor().setRestitution(1f);
        PhysicsRigidBody ball = addBody(new SphereCollisionShape(0.5f), 1f, 0f, 3f, 0f);
        ball.setRestitution(0.7f);
        float highest = 0f;
        boolean bounced = false;
        for (int i = 0; i < 120; ++i) {
            step(1);
            bounced = bounced || ball.getLinearVelocity().y > 0f;
            if (bounced) {
                highest = Math.max(highest, ball.getPhysicsLocation().y);
            }
        }
        assertEquals(0.5f + 2.5f * 0.49f, highest, 0.15f);
    }

    @Test
    public void testStack() {
        addFloor();
        PhysicsRigidBody top = null;
        for (int i = 0; i < 10; ++i) {
            top = addBody(new BoxCollisionShape(HALF), 1f, 0f, 0.5f + i, 0f);
        }
        step(300);
        assertVector(0f, 9.5f, 0f, top.getPhysicsLocation(), 0.2f);
        assertFalse(top.isActive());
    }

    @Test
    public void testKinematicCarriesBody() {
        PhysicsRigidBody lift = addBody(new BoxCollisionShape(new Vector3f(2f, 0.5f, 2f)), 1f, 0f, 0f, 0f);
        lift.setKinematic(true);
        lift.setFriction(1f);
        PhysicsRigidBody box = addBody(new BoxCollisionShape(HALF), 1f, 0f, 1f, 0f);
        box.setFriction(1f);
        step(30);
        assertVector(0f, 0f, 0f, lift.getPhysicsLocation(), 0f);
        for (int i = 1; i <= 60; ++i) {
            lift.setPhysicsLocation(new Vector3f(0.03f * i, 0.02f * i, 0f));
            step(1);
        }
        assertVector(1.8f, 1.2f, 0f, lift.getPhysicsLocation(), 0.001f);
        assertVector(1.8f, 2.2f, 0f, box.getPhysicsLocation(), 0.08f);
    }

    @Test
    public void testContinuousCollisionDetection() {
        addBody(new BoxCollisionShape(new Vector3f(0.05f, 5f, 5f)), 0f, 5f, 0f, 0f);
        PhysicsRigidBody bullet = addBody(new SphereCollisionShape(0.1f), 1f, 0f, 0f, 0f);
        bullet.setCcdMotionThreshold(0.05f);
        bullet.setCcdSweptSphereRadius(0.09f);
        bullet.setLinearVelocity(new Vector3f(100f, 0f, 0f));
        step(30);
        assertTrue(bullet.getPhysicsLocation().x < 5f);
    }

    // *************************************************************************
    // queries and collisions

    /**
     * The collision height must be the same as the one of the visible terrain,
     * whose squares are split from (1,0) to (0,1).
     */
    @Test
    public void testHeightfieldAlignment() {
        int size = 17;
        Random random = new Random(3L);
        float[] heights = new float[size * size];
        for (int i = 0; i < heights.length; ++i) {
            heights[i] = 4f * random.nextFloat() + 0.3f * (i % size) + 5f;
        }
        Vector3f scale = new Vector3f(2f, 1.5f, 2f);
        addBody(new HeightfieldCollisionShape(heights, scale), 0f, 0f, 0f, 0f);

        for (int i = 0; i < 50; ++i) {
            float column = 15.9f * random.nextFloat();
            float row = 15.9f * random.nextFloat();
            int x = (int) column;
            int z = (int) row;
            float u = column - x;
            float v = row - z;
            float h10 = heights[z * size + x + 1];
            float h01 = heights[(z + 1) * size + x];
            float expected;
            if (u + v < 1f) {
                float h00 = heights[z * size + x];
                expected = h00 + u * (h10 - h00) + v * (h01 - h00);
            } else {
                float h11 = heights[(z + 1) * size + x + 1];
                expected = h11 + (1f - u) * (h01 - h11) + (1f - v) * (h10 - h11);
            }

            float worldX = 2f * (column - 8f);
            float worldZ = 2f * (row - 8f);
            List<PhysicsRayTestResult> hits = space.rayTest(
                    new Vector3f(worldX, 100f, worldZ), new Vector3f(worldX, -100f, worldZ));
            assertEquals(1, hits.size());
            assertEquals(1.5f * expected, 100f - 200f * hits.get(0).getHitFraction(), 0.02f);
        }
    }

    @Test
    public void testRayTest() {
        addBody(new MeshCollisionShape(new Box(1f, 1f, 1f)), 0f, 0f, 0f, 0f);
        PhysicsRigidBody ball = addBody(new SphereCollisionShape(1f), 1f, 4f, 0f, 0f);
        List<PhysicsRayTestResult> hits = space.rayTest(new Vector3f(-5f, 0f, 0.1f), new Vector3f(15f, 0f, 0.1f));
        float ballFraction = 2f;
        for (PhysicsRayTestResult hit : hits) {
            if (hit.getCollisionObject() == ball) {
                ballFraction = hit.getHitFraction();
            }
        }
        assertEquals(0.4f, ballFraction, 0.001f);
        assertEquals(3, hits.size()); // both sides of the mesh, and the ball
        assertTrue(space.rayTest(new Vector3f(-5f, 5f, 0f), new Vector3f(15f, 5f, 0f)).isEmpty());
    }

    @Test
    public void testSweepTest() {
        addFloor();
        PhysicsRigidBody wall = addBody(new BoxCollisionShape(new Vector3f(0.5f, 3f, 3f)), 1f, 5f, 3f, 0f);
        List<PhysicsSweepTestResult> hits = space.sweepTest(new SphereCollisionShape(0.5f),
                new Transform(new Vector3f(0f, 2f, 0f)), new Transform(new Vector3f(10f, 2f, 0f)));
        assertEquals(1, hits.size());
        assertEquals(wall, hits.get(0).getCollisionObject());
        assertEquals(0.4f, hits.get(0).getHitFraction(), 0.005f);
        assertVector(-1f, 0f, 0f, hits.get(0).getHitNormalLocal(), 0.01f);
    }

    @Test
    public void testGhostObject() {
        PhysicsGhostObject ghost = new PhysicsGhostObject(new SphereCollisionShape(1f));
        ghost.setPhysicsLocation(new Vector3f(0f, 5f, 0f));
        space.add(ghost);
        PhysicsRigidBody ball = addBody(new SphereCollisionShape(0.5f), 1f, 0f, 7f, 0f);
        step(1);
        assertEquals(0, ghost.getOverlappingCount());
        step(30); // it falls through the ghost
        assertEquals(1, ghost.getOverlappingCount());
        assertEquals(ball, ghost.getOverlapping(0));
        step(29);
        assertEquals(0, ghost.getOverlappingCount());
        assertEquals(7f - 4.987f, ball.getPhysicsLocation().y, 0.2f);
    }

    @Test
    public void testCollisionEvents() {
        PhysicsRigidBody floor = addFloor();
        PhysicsRigidBody box = addBody(new BoxCollisionShape(HALF), 2f, 0f, 0.51f, 0f);
        int[] count = {0};
        space.addCollisionListener(event -> {
            boolean first = event.getObjectA() == box;
            assertEquals(first ? floor : box, event.getObjectB());
            Vector3f point = first ? event.getLocalPointA() : event.getLocalPointB();
            assertEquals(-0.5f, point.y, 0.05f);
            assertTrue(Math.abs(point.x) <= 0.51f && Math.abs(point.z) <= 0.51f);
            assertEquals(first ? 1f : -1f, event.getNormalWorldOnB().y, 0.01f);
            assertEquals(0f, event.getDistance1(), 0.05f);
            ++count[0];
        });
        step(10);
        assertEquals(0, count[0]); // not before they get distributed
        space.distributeEvents();
        assertTrue(count[0] >= 9);
    }

    @Test
    public void testCollisionGroups() {
        PhysicsRigidBody floor = addFloor();
        floor.setCollisionGroup(2);
        floor.setCollideWithGroups(0);
        PhysicsRigidBody falling = addBody(new SphereCollisionShape(0.5f), 1f, 0f, 1f, 0f);
        PhysicsRigidBody resting = addBody(new SphereCollisionShape(0.5f), 1f, 5f, 1f, 0f);
        resting.setCollideWithGroups(3);
        PhysicsRigidBody rejected = addBody(new SphereCollisionShape(0.5f), 1f, 10f, 1f, 0f);
        rejected.setCollisionGroup(4);
        rejected.setCollideWithGroups(2);
        space.addCollisionGroupListener((objectA, objectB) -> false, 4);
        step(60);
        assertTrue(falling.getPhysicsLocation().y < -3f);
        assertEquals(0.5f, resting.getPhysicsLocation().y, 0.05f);
        assertTrue(rejected.getPhysicsLocation().y < -3f);
    }

    // *************************************************************************
    // joints

    private PhysicsRigidBody anchor;
    private PhysicsRigidBody moving;

    private void addJointBodies() {
        space.setGravity(Vector3f.ZERO);
        CollisionShape shape = new BoxCollisionShape(new Vector3f(0.2f, 0.2f, 0.2f));
        anchor = addBody(shape, 0f, 0f, 0f, 0f);
        moving = addBody(shape, 1f, 0f, 0f, 0f);
    }

    @Test
    public void testPoint2PointJoint() {
        PhysicsRigidBody pivot = addBody(new BoxCollisionShape(new Vector3f(0.2f, 0.2f, 0.2f)), 0f, 0f, 0f, 0f);
        PhysicsRigidBody weight = addBody(new SphereCollisionShape(0.2f), 1f, 2f, 0f, 0f);
        space.add(new Point2PointJoint(pivot, weight, new Vector3f(), new Vector3f(-2f, 0f, 0f)));
        float lowest = 0f;
        for (int i = 0; i < 120; ++i) {
            step(1);
            lowest = Math.min(lowest, weight.getPhysicsLocation().y);
            assertEquals(2f, weight.getPhysicsLocation().length(), 0.15f);
        }
        assertEquals(-2f, lowest, 0.05f);
    }

    /**
     * Tests the direction of the angle, the limits, and the motor, no matter
     * which of the bodies can move.
     */
    @Test
    public void testHingeJoint() {
        for (float direction : new float[]{1f, -1f}) {
            for (boolean firstMoves : new boolean[]{true, false}) {
                space.setGravity(Vector3f.ZERO);
                CollisionShape shape = new BoxCollisionShape(new Vector3f(0.5f, 0.1f, 0.1f));
                PhysicsRigidBody post = addBody(shape, 0f, 0f, 0f, 0f);
                PhysicsRigidBody door = addBody(shape, 1f, 2f, 0f, 0f);
                Vector3f postPivot = new Vector3f(1f, 0f, 0f);
                Vector3f doorPivot = new Vector3f(-1f, 0f, 0f);
                Vector3f axisA = new Vector3f(0f, 0f, 1f);
                Vector3f axisB = new Vector3f(0f, 0f, 1f);
                HingeJoint joint = firstMoves
                        ? new HingeJoint(door, post, doorPivot, postPivot, axisA, axisB)
                        : new HingeJoint(post, door, postPivot, doorPivot, axisA, axisB);
                space.add(joint);
                assertEquals(0f, joint.getHingeAngle(), 0.001f);

                joint.enableMotor(true, direction, 1f);
                step(30);
                assertEquals(0.5f * direction, joint.getHingeAngle(), 0.06f);
                float doorAngle = firstMoves ? joint.getHingeAngle() : -joint.getHingeAngle();
                assertEquals(FastMath.sin(doorAngle), door.getPhysicsLocation().y, 0.06f);

                joint.setLimit(-0.4f, 0.9f);
                step(120);
                assertEquals(direction > 0f ? 0.9f : -0.4f, joint.getHingeAngle(), 0.07f);
                space.remove(joint);
                space.remove(post);
                space.remove(door);
            }
        }
    }

    /**
     * A motor that is too weak to reach its speed must be equally weak with
     * both modules.
     */
    @Test
    public void testHingeMotorStrength() {
        space.setGravity(Vector3f.ZERO);
        CollisionShape shape = new BoxCollisionShape(new Vector3f(0.5f, 0.1f, 0.1f));
        PhysicsRigidBody post = addBody(shape, 0f, 0f, 0f, 0f);
        PhysicsRigidBody door = addBody(shape, 1f, 2f, 0f, 0f);
        HingeJoint joint = new HingeJoint(post, door, new Vector3f(1f, 0f, 0f), new Vector3f(-1f, 0f, 0f),
                new Vector3f(0f, 0f, 1f), new Vector3f(0f, 0f, 1f));
        space.add(joint);
        joint.enableMotor(true, 5f, 0.01f);
        step(30);
        assertVector(0f, 0f, -2.73f, door.getAngularVelocity(), 0.1f);
    }

    @Test
    public void testSliderJoint() {
        for (float direction : new float[]{1f, -1f}) {
            for (boolean useA : new boolean[]{true, false}) {
                addJointBodies();
                SliderJoint joint = new SliderJoint(anchor, moving, new Vector3f(), new Vector3f(), useA);
                joint.setCollisionBetweenLinkedBodys(false);
                joint.setLowerLinLimit(-1f);
                joint.setUpperLinLimit(2f);
                joint.setLowerAngLimit(-0.5f);
                joint.setUpperAngLimit(1f);
                joint.setPoweredLinMotor(true);
                joint.setTargetLinMotorVelocity(direction);
                joint.setMaxLinMotorForce(5f);
                joint.setPoweredAngMotor(true);
                joint.setTargetAngMotorVelocity(direction);
                joint.setMaxAngMotorForce(0.02f);
                space.add(joint);
                step(15);
                float sign = useA ? direction : -direction;
                assertVector(0.25f * sign, 0f, 0f, moving.getPhysicsLocation(), 0.02f);
                assertVector(-sign, 0f, 0f, moving.getAngularVelocity(), 0.02f);

                step(200);
                assertVector((direction > 0f ? 2f : -1f) * (useA ? 1f : -1f), 0f, 0f,
                        moving.getPhysicsLocation(), 0.05f);
                float angle = direction > 0f ? -0.52f : 1.07f;
                assertEquals(useA ? angle : -angle, angles(moving)[0], 0.09f);
                space.remove(joint);
                space.remove(anchor);
                space.remove(moving);
            }
        }
    }

    @Test
    public void testSixDofJointTranslation() {
        for (float direction : new float[]{1f, -1f}) {
            for (boolean useA : new boolean[]{true, false}) {
                addJointBodies();
                SixDofJoint joint = new SixDofJoint(anchor, moving, new Vector3f(), new Vector3f(), useA);
                joint.setCollisionBetweenLinkedBodys(false);
                joint.setLinearLowerLimit(new Vector3f(-1f, -2f, 0f));
                joint.setLinearUpperLimit(new Vector3f(3f, 4f, 0.5f));
                joint.setAngularLowerLimit(new Vector3f());
                joint.setAngularUpperLimit(new Vector3f());
                space.add(joint);
                moving.setGravity(new Vector3f(5f, 5f, 5f).mult(direction));
                step(180);
                if (direction > 0f) {
                    assertVector(3f, 4f, 0.5f, moving.getPhysicsLocation(), 0.02f);
                } else {
                    assertVector(-1f, -2f, 0f, moving.getPhysicsLocation(), 0.02f);
                }
                space.remove(joint);
                space.remove(anchor);
                space.remove(moving);
            }
        }
    }

    @Test
    public void testSixDofJointRotation() {
        for (int i = 0; i < 3; ++i) {
            for (float direction : new float[]{1f, -1f}) {
                for (boolean useA : new boolean[]{true, false}) {
                    addJointBodies();
                    SixDofJoint joint = new SixDofJoint(anchor, moving, new Vector3f(), new Vector3f(), useA);
                    joint.setCollisionBetweenLinkedBodys(false);
                    joint.setLinearLowerLimit(new Vector3f());
                    joint.setLinearUpperLimit(new Vector3f());
                    joint.setAngularLowerLimit(new Vector3f(-0.3f, -0.3f, -0.3f));
                    joint.setAngularUpperLimit(new Vector3f(0.6f, 0.6f, 0.6f));
                    space.add(joint);
                    for (int j = 0; j < 120; ++j) {
                        moving.applyTorque(axis(i, 0.05f * direction));
                        step(1);
                    }
                    assertEquals(direction > 0f ? 0.3f : -0.6f, angles(moving)[i], 0.01f);
                    space.remove(joint);

                    // lower limits above the upper ones: free
                    joint.setAngularLowerLimit(new Vector3f(1f, 1f, 1f));
                    joint.setAngularUpperLimit(new Vector3f(-1f, -1f, -1f));
                    RotationalLimitMotor motor = joint.getRotationalLimitMotor(i);
                    motor.setEnableMotor(true);
                    motor.setTargetVelocity(direction);
                    motor.setMaxMotorForce(10f);
                    moving.setPhysicsRotation(new Quaternion());
                    moving.setAngularVelocity(Vector3f.ZERO);
                    space.add(joint);
                    step(15);
                    Vector3f expected = axis(i, -direction);
                    assertVector(expected.x, expected.y, expected.z, moving.getAngularVelocity(), 0.15f);
                    space.remove(joint);
                    space.remove(anchor);
                    space.remove(moving);
                }
            }
        }
    }

    @Test
    public void testConeJoint() {
        float[] limits = {0.9f, 0.6f, 0.3f};
        for (int i = 0; i < 3; ++i) {
            addJointBodies();
            ConeJoint joint = new ConeJoint(anchor, moving, new Vector3f(), new Vector3f());
            joint.setCollisionBetweenLinkedBodys(false);
            joint.setLimit(0.3f, 0.6f, 0.9f);
            space.add(joint);
            for (int j = 0; j < 200; ++j) {
                moving.applyTorque(axis(i, 0.03f));
                step(1);
            }
            assertEquals(limits[i], angles(moving)[i], 0.13f, "axis " + i);
            assertVector(0f, 0f, 0f, moving.getPhysicsLocation(), 0.02f);
            space.remove(joint);
            space.remove(anchor);
            space.remove(moving);
        }
    }

    // *************************************************************************
    // vehicles and characters

    private static PhysicsVehicle createVehicle() {
        CompoundCollisionShape shape = new CompoundCollisionShape();
        shape.addChildShape(new BoxCollisionShape(new Vector3f(1.2f, 0.5f, 2.4f)), new Vector3f(0f, 1f, 0f));
        PhysicsVehicle vehicle = new PhysicsVehicle(shape, 400f);
        float stiffness = 60f;
        vehicle.setSuspensionCompression(0.3f * 2f * FastMath.sqrt(stiffness));
        vehicle.setSuspensionDamping(0.4f * 2f * FastMath.sqrt(stiffness));
        vehicle.setSuspensionStiffness(stiffness);
        vehicle.setMaxSuspensionForce(10000f);
        Vector3f down = new Vector3f(0f, -1f, 0f);
        Vector3f axle = new Vector3f(-1f, 0f, 0f);
        for (int i = 0; i < 4; ++i) {
            vehicle.addWheel(new Vector3f(i % 2 == 0 ? 1f : -1f, 0.5f, i < 2 ? 2f : -2f),
                    down, axle, 0.3f, 0.5f, i < 2);
        }
        vehicle.setPhysicsLocation(new Vector3f(0f, 1f, 0f));
        return vehicle;
    }

    @Test
    public void testVehicle() {
        addFloor();
        drive(createVehicle());
    }

    @Test
    public void testLoadedVehicle() {
        addFloor();
        drive(copy(createVehicle()));
    }

    private void drive(PhysicsVehicle vehicle) {
        space.add(vehicle);
        step(120);
        assertVector(0f, 0.259f, 0f, vehicle.getPhysicsLocation(), 0.02f);
        assertEquals(1f, vehicle.getWheel(0).getCollisionNormal().y, 0.001f);

        vehicle.accelerate(400f);
        step(180);
        assertVector(0f, 0.259f, 17.9f, vehicle.getPhysicsLocation(), 0.2f);
        assertEquals(42.96f, vehicle.getCurrentVehicleSpeedKmHour(), 0.5f);
        assertVector(0f, 0f, 1f, vehicle.getForwardVector(null), 0.01f);

        vehicle.steer(0.3f);
        step(60);
        assertVector(7.06f, 0.259f, 28.52f, vehicle.getPhysicsLocation(), 0.4f);
        assertVector(0.839f, 0f, 0.543f, vehicle.getForwardVector(null), 0.03f);

        vehicle.accelerate(0f);
        vehicle.steer(0f);
        vehicle.brake(20f);
        step(400);
        assertEquals(0f, vehicle.getCurrentVehicleSpeedKmHour(), 1f);
    }

    @Test
    public void testCharacter() {
        addFloor();
        addBody(new BoxCollisionShape(new Vector3f(1f, 3f, 5f)), 0f, 5f, 0f, 0f); // wall
        PhysicsCharacter character = new PhysicsCharacter(new CapsuleCollisionShape(0.5f, 1f, 1), 0.4f);
        character.setGravity(30f);
        character.setJumpSpeed(20f);
        character.setFallSpeed(30f);
        character.setPhysicsLocation(new Vector3f(0f, 5f, 0f));
        space.add(character);
        step(90);
        assertVector(0f, 1f, 0f, character.getPhysicsLocation(), 0.05f);
        assertTrue(character.onGround());

        character.jump();
        float highest = 0f;
        for (int i = 0; i < 90; ++i) {
            step(1);
            highest = Math.max(highest, character.getPhysicsLocation().y);
        }
        assertEquals(7.5f, highest, 0.1f);
        assertTrue(character.onGround());

        character.setWalkDirection(new Vector3f(0.1f, 0f, 0f));
        step(20);
        assertVector(2f, 1f, 0f, character.getPhysicsLocation(), 0.05f);
        step(60);
        assertVector(3.5f, 1f, 0f, character.getPhysicsLocation(), 0.15f);
    }

    @Test
    public void testCharacterOnSlope() {
        PhysicsRigidBody ramp = addFloor();
        for (float angle : new float[]{0.6f, 1f}) { // the default limit is 45 degrees
            ramp.setPhysicsRotation(new Quaternion().fromAngleAxis(angle, Vector3f.UNIT_Z));
            PhysicsCharacter character = new PhysicsCharacter(new CapsuleCollisionShape(0.5f, 1f, 1), 0.1f);
            character.setPhysicsLocation(new Vector3f(0f, 5f, 0f));
            space.add(character);
            step(60);
            float before = character.getPhysicsLocation().y;
            step(30);
            float after = character.getPhysicsLocation().y;
            if (angle < FastMath.QUARTER_PI) {
                assertEquals(before, after, 0.1f);
                character.setWalkDirection(new Vector3f(0.05f, 0f, 0f));
                step(60);
                assertTrue(character.getPhysicsLocation().y > after + 0.8f);
            } else {
                assertTrue(after < before - 3f);
            }
            space.remove(character);
        }
    }

    @Test
    public void testBetterCharacterControl() {
        addFloor();
        Node node = new Node();
        BetterCharacterControl control = new BetterCharacterControl(0.3f, 1.8f, 80f);
        node.addControl(control);
        space.add(control);
        control.warp(new Vector3f(0f, 2f, 0f));
        for (int i = 0; i < 90; ++i) {
            step(1);
            node.updateLogicalState(STEP);
        }
        assertVector(0f, 0f, 0f, node.getLocalTranslation(), 0.02f);
        assertTrue(control.isOnGround());

        control.setWalkDirection(new Vector3f(3f, 0f, 0f));
        for (int i = 0; i < 60; ++i) {
            step(1);
            node.updateLogicalState(STEP);
        }
        assertVector(2.96f, 0f, 0f, node.getLocalTranslation(), 0.1f);

        control.jump();
        float highest = 0f;
        for (int i = 0; i < 90; ++i) {
            step(1);
            node.updateLogicalState(STEP);
            highest = Math.max(highest, node.getLocalTranslation().y);
        }
        assertEquals(1.23f, highest, 0.05f);
    }

    // *************************************************************************
    // ragdolls

    @Test
    public void testDynamicAnimControl() {
        Node model = loadModel("Models/Sinbad/Sinbad.j3o");
        DynamicAnimControl ragdoll = new DynamicAnimControl();
        ragdoll.link("Waist", 1f, new RangeOfMotion(1f, -0.4f, 0.8f, -0.8f, 0.4f, -0.4f));
        ragdoll.link("Chest", 1f, new RangeOfMotion(0.4f, 0f, 0.4f));
        ragdoll.link("Neck", 1f, new RangeOfMotion(0.5f, 1f, 0.7f));
        ragdoll.link("Clavicle.R", 1f, new RangeOfMotion(0.3f, -0.6f, 0f, 0f, 0.4f, -0.4f));
        ragdoll.link("Humerus.R", 1f, new RangeOfMotion(1.6f, -0.8f, 1f, -1f, 1.6f, -1f));
        ragdoll.link("Ulna.R", 1f, new RangeOfMotion(0f, 0f, 1f, -1f, 0f, -2f));
        ragdoll.link("Thigh.R", 1f, new RangeOfMotion(0.4f, -1f, 0.4f, -0.4f, 1f, -0.5f));
        ragdoll.link("Calf.R", 1f, new RangeOfMotion(2f, 0f, 0f, 0f, 0f, 0f));
        model.addControl(ragdoll);
        space.add(ragdoll);
        update(model, 2);
        PhysicsRigidBody torso = ragdoll.getTorsoLink().getRigidBody();
        float height = torso.getPhysicsLocation().y;
        update(model, 30);
        assertEquals(height, torso.getPhysicsLocation().y, 0.1f); // the animation still holds it

        ragdoll.setRagdollMode();
        collapse(model);
    }

    @Test
    public void testKinematicRagdollControl() {
        Node model = loadModel("Models/Sinbad/SinbadOldAnim.j3o");
        KinematicRagdollControl ragdoll = new KinematicRagdollControl(0.5f);
        for (String bone : new String[]{"Root", "Waist", "Stomach", "Chest", "Neck", "Clavicle.L",
            "Clavicle.R", "Humerus.L", "Humerus.R", "Ulna.L", "Ulna.R", "Hand.L", "Hand.R",
            "Thigh.L", "Thigh.R", "Calf.L", "Calf.R", "Foot.L", "Foot.R"}) {
            ragdoll.addBoneName(bone);
        }
        model.addControl(ragdoll);
        space.add(ragdoll);
        ragdoll.setRagdollMode();
        collapse(model);
    }

    private static Node loadModel(String path) {
        Node model = (Node) new DesktopAssetManager(true).loadModel(path);
        new Node().attachChild(model);
        return model;
    }

    private void update(Node model, int count) {
        for (int i = 0; i < count; ++i) {
            step(1);
            space.distributeEvents();
            model.getParent().updateLogicalState(STEP);
            model.getParent().updateGeometricState();
        }
    }

    /**
     * Lets a ragdoll fall down, and checks that it neither comes apart nor
     * keeps moving.
     */
    private void collapse(Node model) {
        addFloor().setPhysicsLocation(new Vector3f(0f, -7f, 0f)); // surface at -6
        update(model, 300);
        for (PhysicsRigidBody body : space.getRigidBodyList()) {
            if (body.getMass() > 0f && !body.getJoints().isEmpty()) {
                float height = body.getPhysicsLocation().y;
                assertTrue(height > -6.1f && height < -0.5f, "height " + height);
                assertTrue(body.getLinearVelocity().length() < 4f);
            }
        }
        assertFalse(space.getJointList().isEmpty());
        for (PhysicsJoint joint : space.getJointList()) {
            Vector3f pointA = toWorld(joint.getBodyA(), joint.getPivotA());
            Vector3f pointB = toWorld(joint.getBodyB(), joint.getPivotB());
            assertEquals(0f, pointA.distance(pointB), 0.2f); // the model is 10 units tall
        }
    }

    private static Vector3f toWorld(PhysicsRigidBody body, Vector3f point) {
        return body.getPhysicsRotation().mult(point).add(body.getPhysicsLocation());
    }

    // *************************************************************************
    // listeners, and changes to a space

    /**
     * Counts the events between two objects from now on.
     */
    private int[] countEvents(PhysicsCollisionObject a, PhysicsCollisionObject b) {
        int[] result = {0};
        space.addCollisionListener(event -> {
            if (event.getObjectA() == a && event.getObjectB() == b
                    || event.getObjectA() == b && event.getObjectB() == a) {
                ++result[0];
            }
        });
        return result;
    }

    private void stepWithEvents(int count) {
        for (int i = 0; i < count; ++i) {
            step(1);
            space.distributeEvents();
        }
    }

    private PhysicsCharacter addWalker() {
        PhysicsCharacter character = new PhysicsCharacter(new CapsuleCollisionShape(0.5f, 1f), 0.1f);
        character.setPhysicsLocation(new Vector3f(0f, 1.05f, 0f));
        space.add(character);
        character.setWalkDirection(new Vector3f(0.1f, 0f, 0f));
        return character;
    }

    @Test
    public void testCharacterEvents() {
        PhysicsRigidBody floor = addFloor();
        PhysicsRigidBody wall = addBody(new BoxCollisionShape(new Vector3f(0.5f, 3f, 3f)), 0f, 3f, 3f, 0f);
        PhysicsCharacter character = addWalker();
        int[] wallEvents = countEvents(character, wall);
        int[] floorEvents = countEvents(character, floor);
        stepWithEvents(15);
        assertEquals(0, wallEvents[0]);
        assertTrue(floorEvents[0] > 0);
        stepWithEvents(60);
        assertTrue(wallEvents[0] > 30, "events " + wallEvents[0]);
        assertTrue(character.getPhysicsLocation().x < 2.2f);
    }

    @Test
    public void testCharacterGroupListener() {
        addFloor();
        PhysicsRigidBody wall = addBody(new BoxCollisionShape(new Vector3f(0.5f, 3f, 3f)), 0f, 3f, 3f, 0f);
        PhysicsCharacter character = addWalker();
        wall.setCollisionGroup(PhysicsCollisionObject.COLLISION_GROUP_02);
        wall.setCollideWithGroups(PhysicsCollisionObject.COLLISION_GROUP_01);
        character.addCollideWithGroup(PhysicsCollisionObject.COLLISION_GROUP_02);
        space.addCollisionGroupListener((a, b) -> false, PhysicsCollisionObject.COLLISION_GROUP_02);
        step(120);
        assertTrue(character.getPhysicsLocation().x > 8f, "stopped by the wall");
        assertTrue(character.getPhysicsLocation().y > 0.9f, "fell through the floor");
    }

    @Test
    public void testNewCharacterJumps() {
        addFloor();
        PhysicsCharacter character = addWalker();
        character.jump();
        step(5);
        assertTrue(character.getPhysicsLocation().y > 1.3f);
    }

    @Test
    public void testKinematicEvents() {
        PhysicsRigidBody wall = addBody(new BoxCollisionShape(HALF), 0f, 0f, 0f, 0f);
        PhysicsRigidBody other = addBody(new BoxCollisionShape(HALF), 1f, 0f, 1.5f, 0f);
        other.setKinematic(true);
        PhysicsRigidBody mover = addBody(new BoxCollisionShape(HALF), 1f, -3f, 0.75f, 0f);
        mover.setKinematic(true);
        int[] wallEvents = countEvents(mover, wall);
        int[] otherEvents = countEvents(mover, other);
        for (int i = 0; i < 60; ++i) {
            mover.setPhysicsLocation(new Vector3f(-3f + 0.05f * i, 0.75f, 0f));
            stepWithEvents(1);
        }
        assertTrue(wallEvents[0] > 10);
        assertTrue(otherEvents[0] > 10);
    }

    @Test
    public void testListenersOfNewSpace() {
        int[] events = {0};
        space.addCollisionListener(event -> ++events[0]);
        space.destroy();
        space.create();
        addFloor();
        addBody(new BoxCollisionShape(HALF), 1f, 0f, 0.5f, 0f);
        stepWithEvents(10);
        assertTrue(events[0] > 0);
    }

    @Test
    public void testSpaceGravityOfKinematicBody() {
        space.setGravity(new Vector3f());
        PhysicsRigidBody body = addBody(new BoxCollisionShape(HALF), 1f, 0f, 0f, 0f);
        body.setKinematic(true);
        step(1);
        space.setGravity(new Vector3f(0f, -10f, 0f));
        body.setKinematic(false);
        body.activate();
        step(60);
        assertEquals(-5f, body.getPhysicsLocation().y, 0.2f);
    }

    @Test
    public void testCompoundOfMeshes() {
        addBody(new MeshCollisionShape(new Box(20f, 1f, 20f)), 0f, 0f, -1f, 0f);
        CompoundCollisionShape shape = new CompoundCollisionShape();
        shape.addChildShape(new GImpactCollisionShape(new Box(0.5f, 0.5f, 0.5f)), new Vector3f(-1f, 0f, 0f));
        shape.addChildShape(new GImpactCollisionShape(new Box(0.5f, 0.5f, 0.5f)), new Vector3f(1f, 0f, 0f));
        PhysicsRigidBody body = addBody(shape, 1f, 0f, 1f, 0f);
        step(120);
        assertEquals(0.5f, body.getPhysicsLocation().y, 0.1f);
    }

    @Test
    public void testWarpOfMovingKinematicBody() {
        PhysicsRigidBody body = addBody(new BoxCollisionShape(HALF), 1f, 0f, 0f, 0f);
        PhysicsRigidBody target = addBody(new BoxCollisionShape(HALF), 0f, 1000f, 0f, 0f);
        body.setKinematic(true);
        for (int i = 1; i <= 10; ++i) {
            body.setPhysicsLocation(new Vector3f(0f, 0f, 0.1f * i));
            step(1);
        }
        body.setPhysicsLocation(new Vector3f(1000f, 5f, 0f));
        step(120);
        assertVector(1000f, 5f, 0f, body.getPhysicsLocation(), 0.001f);
        List<PhysicsRayTestResult> hits
                = space.rayTest(new Vector3f(1000f, 10f, 0f), new Vector3f(1000f, 2f, 0f));
        assertEquals(1, hits.size());
        assertTrue(hits.get(0).getCollisionObject() == body);
        assertVector(1000f, 0f, 0f, target.getPhysicsLocation(), 0.001f);
    }

    @Test
    public void testVelocityAfterKinematicMode() {
        space.setGravity(new Vector3f());
        PhysicsRigidBody body = addBody(new BoxCollisionShape(HALF), 1f, 0f, 0f, 0f);
        body.setLinearVelocity(new Vector3f(10f, 0f, 0f));
        body.setAngularVelocity(new Vector3f(0f, 3f, 0f));
        step(1);
        body.setKinematic(true);
        step(10);
        Vector3f location = body.getPhysicsLocation();
        body.setKinematic(false);
        body.activate();
        step(30);
        assertVector(location.x, location.y, location.z, body.getPhysicsLocation(), 0.01f);
        assertEquals(0f, body.getAngularVelocity().length(), 0.01f);
    }

    /**
     * Bodies that aren't linked any more must collide again.
     */
    @Test
    public void testCollisionAfterJoint() {
        CollisionShape shape = new BoxCollisionShape(HALF);
        addFloor();
        PhysicsRigidBody lower = addBody(shape, 1f, 0f, 0.5f, 0f);
        PhysicsRigidBody upper = addBody(shape, 1f, 0f, 1.6f, 0f);
        Point2PointJoint joint = new Point2PointJoint(lower, upper, new Vector3f(0f, 1.1f, 0f), new Vector3f());
        joint.setCollisionBetweenLinkedBodys(false);
        space.add(joint);
        step(5);
        joint.setCollisionBetweenLinkedBodys(true);
        space.remove(joint);
        step(60);
        assertEquals(1.5f, upper.getPhysicsLocation().y, 0.05f);
    }

    @Test
    public void testAngularOnlyHinge() {
        addJointBodies();
        HingeJoint joint = new HingeJoint(anchor, moving, new Vector3f(), new Vector3f(),
                Vector3f.UNIT_Z, Vector3f.UNIT_Z);
        joint.setAngularOnly(true);
        joint.setCollisionBetweenLinkedBodys(false);
        space.add(joint);
        moving.setLinearVelocity(new Vector3f(0f, 1f, 0f));
        moving.setAngularVelocity(new Vector3f(1f, 0f, 1f));
        step(60);
        assertVector(0f, 1f, 0f, moving.getPhysicsLocation(), 0.05f);
        assertVector(0f, 0f, 1f, moving.getPhysicsRotation().mult(Vector3f.UNIT_Z), 0.05f);
        assertTrue(angles(moving)[2] > 0.5f);
    }

    @Test
    public void testManyCollisionGroups() {
        PhysicsRigidBody body = addBody(new BoxCollisionShape(HALF), 1f, 0f, 5f, 0f);
        for (int i = 1; i < 1000; ++i) {
            body.setCollisionGroup(i);
        }
        body.setCollisionGroup(PhysicsCollisionObject.COLLISION_GROUP_01);
        addFloor();
        step(120);
        assertEquals(0.5f, body.getPhysicsLocation().y, 0.05f);
    }

    // *************************************************************************
    // saving and loading

    @Test
    public void testLoadedJoints() {
        addJointBodies();
        space.remove(anchor);
        space.remove(moving);
        SixDofJoint joint = new SixDofJoint(anchor, moving, new Vector3f(), new Vector3f(), true);
        joint.setLinearLowerLimit(new Vector3f(-1f, 0f, 0f));
        joint.setLinearUpperLimit(new Vector3f(2f, 0f, 0f));
        joint.setCollisionBetweenLinkedBodys(false);
        joint.setAngularLowerLimit(new Vector3f());
        joint.setAngularUpperLimit(new Vector3f());

        SixDofJoint copy = copy(joint);
        space.add(copy.getBodyA());
        space.add(copy.getBodyB());
        space.add(copy);
        copy.getBodyB().setGravity(new Vector3f(5f, 5f, 5f));
        step(120);
        assertVector(2f, 0f, 0f, copy.getBodyB().getPhysicsLocation(), 0.02f);
    }
}
