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

import com.github.stephengold.joltjni.Body;
import com.github.stephengold.joltjni.TwoBodyConstraint;
import com.github.stephengold.joltjni.Vec3;

/**
 * Connects two bodies. The native constraint exists while both bodies are in
 * the same physics space as the constraint.
 */
public abstract class JoltConstraint {

    /**
     * how thoroughly to solve groups of bodies that are linked by joints, since
     * chains such as ragdolls would come apart with the default settings
     */
    private static final int VELOCITY_STEPS = 30;
    private static final int POSITION_STEPS = 6;

    final JoltBody bodyA;
    final JoltBody bodyB;
    JoltWorld world;
    private TwoBodyConstraint constraint;
    private boolean outdated;

    /**
     * @param bodyA the first body (not null, alias created)
     * @param bodyB the other body (not null, alias created)
     */
    protected JoltConstraint(JoltBody bodyA, JoltBody bodyB) {
        this.bodyA = bodyA;
        this.bodyB = bodyB;
    }

    /**
     * Returns the world of this constraint.
     *
     * @return the pre-existing instance, or null if it isn't in a world
     */
    public JoltWorld getWorld() {
        return world;
    }

    /**
     * Creates the native constraint.
     *
     * @param nativeA the first body (not null)
     * @param nativeB the other body (not null)
     * @return a new constraint (not null)
     */
    protected abstract TwoBodyConstraint create(Body nativeA, Body nativeB);

    /**
     * Tests whether the linked bodies collide with each other.
     *
     * @return true if they collide, otherwise false
     */
    protected abstract boolean isCollisionBetweenLinkedBodies();

    /**
     * Called before each step in which the native constraint takes part.
     *
     * @param timeStep the duration of the step (in seconds, &gt;0)
     */
    protected void preStep(float timeStep) {
        // do nothing
    }

    /**
     * Returns the native constraint.
     *
     * @return the constraint, or null while it doesn't exist
     */
    public TwoBodyConstraint getNative() {
        return constraint;
    }

    /**
     * Must be called when the native constraint has to be created again because
     * of a change that can't be made to an existing one.
     */
    public void invalidate() {
        outdated = true;
        if (world != null) {
            world.constraintsDirty = true;
        }
    }

    /**
     * Must be called when the collision between the linked bodies has been
     * turned on or off.
     */
    public void onCollisionChanged() {
        if (world != null) {
            world.collisionGroupsDirty = true;
        }
    }

    void refresh() {
        boolean complete = bodyA.body != null && bodyB.body != null
                && bodyA.world == world && bodyB.world == world;
        if (constraint != null && (outdated || !complete)) {
            removeNative();
        }
        if (constraint == null && complete) {
            constraint = create(bodyA.body, bodyB.body);
            constraint.setNumVelocityStepsOverride(VELOCITY_STEPS);
            constraint.setNumPositionStepsOverride(POSITION_STEPS);
            world.system.addConstraint(constraint);
            bodyA.activate();
            bodyB.activate();
        }
        outdated = false;
    }

    void removeNative() {
        if (constraint != null) {
            world.system.removeConstraint(constraint);
            constraint = null;
        }
    }

    void onShapeChanged(int bodyId, Vec3 centerOffset) {
        if (constraint != null) {
            constraint.notifyShapeChanged(bodyId, centerOffset);
        }
    }
}
