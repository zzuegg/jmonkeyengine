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
package com.jme3.bullet.joints;

import com.github.stephengold.joltjni.Body;
import com.github.stephengold.joltjni.TwoBodyConstraint;
import com.jme3.bullet.jolt.JoltConstraint;
import com.jme3.bullet.objects.PhysicsRigidBody;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.Vector3f;
import java.io.IOException;

/**
 * <p>PhysicsJoint - Basic Phyiscs Joint</p>
 *
 * @author normenhansen
 */
public abstract class PhysicsJoint implements Savable {

    /**
     * one of the connected rigid bodies
     */
    protected PhysicsRigidBody nodeA;
    /**
     * the other connected rigid body
     */
    protected PhysicsRigidBody nodeB;
    /**
     * copy of the connection point in A's local coordinates
     */
    protected Vector3f pivotA;
    /**
     * copy of the connection point in B's local coordinates
     */
    protected Vector3f pivotB;
    protected boolean collisionBetweenLinkedBodys = true;
    private JoltConstraint constraint;

    /**
     * No-argument constructor needed by SavableClassUtil. Do not invoke
     * directly!
     */
    protected PhysicsJoint() {
    }

    /**
     * @param nodeA the first body to be joined (not null, alias created)
     * @param nodeB the 2nd body to be joined (not null, alias created)
     * @param pivotA local translation of the joint connection point in node A
     * @param pivotB local translation of the joint connection point in node B
     */
    public PhysicsJoint(PhysicsRigidBody nodeA, PhysicsRigidBody nodeB, Vector3f pivotA, Vector3f pivotB) {
        this.nodeA = nodeA;
        this.nodeB = nodeB;
        this.pivotA = pivotA;
        this.pivotB = pivotB;
        nodeA.addJoint(this);
        nodeB.addJoint(this);
    }

    /**
     * Creates the native constraint, using the current settings of this joint.
     *
     * @param nativeA the native body of the first body (not null)
     * @param nativeB the native body of the 2nd body (not null)
     * @return a new constraint (not null)
     */
    protected abstract TwoBodyConstraint createConstraint(Body nativeA, Body nativeB);

    /**
     * Called before each simulation step while the native constraint exists.
     *
     * @param constraint the native constraint (not null)
     * @param timeStep the duration of the step (in seconds, &gt;0)
     */
    protected void preStep(TwoBodyConstraint constraint, float timeStep) {
        // do nothing
    }

    /**
     * Must be called after changing a setting that {@link
     * #createConstraint(Body, Body)} uses.
     */
    protected final void invalidate() {
        if (constraint != null) {
            constraint.invalidate();
        }
    }

    /**
     * Used internally: accesses the connection to the native engine.
     *
     * @return the pre-existing instance (not null)
     */
    public final JoltConstraint getJoltConstraint() {
        if (constraint == null) {
            constraint = new JoltConstraint(nodeA.getJoltBody(), nodeB.getJoltBody()) {
                @Override
                protected TwoBodyConstraint create(Body nativeA, Body nativeB) {
                    return createConstraint(nativeA, nativeB);
                }

                @Override
                protected boolean isCollisionBetweenLinkedBodies() {
                    return collisionBetweenLinkedBodys;
                }

                @Override
                protected void preStep(float timeStep) {
                    PhysicsJoint.this.preStep(getNative(), timeStep);
                }
            };
        }
        return constraint;
    }

    /**
     * Read the magnitude of the impulse that kept the pivots of the bodies
     * together during the latest simulation step.
     *
     * @return the impulse (in mass times distance per second, &ge;0)
     */
    public float getAppliedImpulse() {
        TwoBodyConstraint result = constraint == null ? null : constraint.getNative();
        return result == null ? 0f : JointFrames.readImpulse(result);
    }

    /**
     * used internally
     *
     * @return the address of the native constraint, or 0 while it doesn't exist
     */
    public long getObjectId() {
        TwoBodyConstraint result = constraint == null ? null : constraint.getNative();
        return result == null ? 0L : result.va();
    }

    /**
     * @return the collisionBetweenLinkedBodys
     */
    public boolean isCollisionBetweenLinkedBodys() {
        return collisionBetweenLinkedBodys;
    }

    /**
     * toggles collisions between linked bodys<br>
     *
     * @param collisionBetweenLinkedBodies set to false to have no collisions between linked bodys
     */
    public void setCollisionBetweenLinkedBodys(boolean collisionBetweenLinkedBodies) {
        this.collisionBetweenLinkedBodys = collisionBetweenLinkedBodies;
        if (constraint != null) {
            constraint.onCollisionChanged();
        }
    }

    public PhysicsRigidBody getBodyA() {
        return nodeA;
    }

    public PhysicsRigidBody getBodyB() {
        return nodeB;
    }

    public Vector3f getPivotA() {
        return pivotA;
    }

    public Vector3f getPivotB() {
        return pivotB;
    }

    /**
     * destroys this joint and removes it from its connected PhysicsRigidBodys joint lists
     */
    public void destroy() {
        getBodyA().removeJoint(this);
        getBodyB().removeJoint(this);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(nodeA, "nodeA", null);
        capsule.write(nodeB, "nodeB", null);
        capsule.write(pivotA, "pivotA", null);
        capsule.write(pivotB, "pivotB", null);
        capsule.write(collisionBetweenLinkedBodys, "collisionBetweenLinkedBodys", true);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        this.nodeA = ((PhysicsRigidBody) capsule.readSavable("nodeA", null));
        this.nodeB = (PhysicsRigidBody) capsule.readSavable("nodeB", null);
        this.pivotA = (Vector3f) capsule.readSavable("pivotA", new Vector3f());
        this.pivotB = (Vector3f) capsule.readSavable("pivotB", new Vector3f());
        this.collisionBetweenLinkedBodys = capsule.readBoolean("collisionBetweenLinkedBodys", true);
    }
}
