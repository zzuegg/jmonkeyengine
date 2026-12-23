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
package com.jme3.bullet.objects;

import com.github.stephengold.joltjni.Body;
import com.jme3.bullet.collision.PhysicsCollisionObject;
import com.jme3.bullet.collision.shapes.CollisionShape;
import com.jme3.bullet.jolt.JoltBody;
import com.jme3.bullet.jolt.JoltCharacter;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.io.IOException;

/**
 * Basic Bullet Character
 *
 * @author normenhansen
 */
public class PhysicsCharacter extends PhysicsCollisionObject {

    private static final Vector3f[] AXES = {Vector3f.UNIT_X, Vector3f.UNIT_Y, Vector3f.UNIT_Z};

    protected float stepHeight;
    protected Vector3f walkDirection = new Vector3f();
    protected float fallSpeed = 55.0f;
    protected float jumpSpeed = 10.0f;
    protected int upAxis = 1;
    protected final Quaternion tmp_inverseWorldRotation = new Quaternion();
    private final JoltCharacter character = new JoltCharacter(this);
    private final Vector3f physicsLocation = new Vector3f();
    private float ccdMotionThreshold;
    private float ccdSweptSphereRadius;

    /**
     * No-argument constructor needed by SavableClassUtil. Do not invoke
     * directly!
     */
    protected PhysicsCharacter() {
    }

    /**
     * @param shape The CollisionShape (no Mesh or CompoundCollisionShapes)
     * @param stepHeight The quantization size for vertical movement
     */
    public PhysicsCharacter(CollisionShape shape, float stepHeight) {
        checkShape(shape);
        this.collisionShape = shape;
        this.stepHeight = stepHeight;
        character.setStepHeight(stepHeight);
    }

    private static void checkShape(CollisionShape shape) {
        if (!shape.isConvex()) {
            throw new UnsupportedOperationException(
                    "Kinematic character nodes cannot have mesh collision shapes");
        }
    }

    /**
     * Used internally: accesses the state of this character.
     *
     * @return the pre-existing instance (not null)
     */
    public final JoltCharacter getJoltCharacter() {
        return character;
    }

    @Override
    public void onShapeChanged() {
        character.getBody().onShapeChanged();
        character.rebuild();
    }

    @Override
    protected void onGroupsChanged() {
        JoltBody body = character.getBody();
        body.onGroupsChanged();
        if (body.getWorld() != null) {
            character.rebuild();
        }
    }

    /**
     * Sets the location of this physics character
     *
     * @param location the desired physics location (not null, unaffected)
     */
    public void warp(Vector3f location) {
        character.warp(location);
    }

    /**
     * Set the walk direction, works continuously.
     * This should probably be called setPositionIncrementPerSimulatorStep.
     * This is neither a direction nor a velocity, but the amount to
     * increment the position each physics tick. So vector length = accuracy*speed in m/s
     *
     * @param vec the walk direction to set
     */
    public void setWalkDirection(Vector3f vec) {
        walkDirection.set(vec);
        character.setWalkDirection(vec);
    }

    /**
     * @return the currently set walkDirection
     */
    public Vector3f getWalkDirection() {
        return walkDirection;
    }

    /**
     * Alter this character's "up" direction.
     *
     * @param axis which axis: 0&rarr;X, 1&rarr;Y, 2&rarr;Z
     */
    public void setUpAxis(int axis) {
        upAxis = axis;
        character.setUp(AXES[axis]);
    }

    /**
     * Read which axis is this character's "up" direction.
     *
     * @return which axis: 0&rarr;X, 1&rarr;Y, 2&rarr;Z
     */
    public int getUpAxis() {
        return upAxis;
    }

    /**
     * Alter this character's fall speed.
     *
     * @param fallSpeed the desired speed (default=55)
     */
    public void setFallSpeed(float fallSpeed) {
        this.fallSpeed = fallSpeed;
        character.setFallSpeed(fallSpeed);
    }

    /**
     * Read this character's fall speed.
     *
     * @return speed
     */
    public float getFallSpeed() {
        return fallSpeed;
    }

    /**
     * Alter this character's jump speed.
     *
     * @param jumpSpeed the desired speed (default=10)
     */
    public void setJumpSpeed(float jumpSpeed) {
        this.jumpSpeed = jumpSpeed;
        character.setJumpSpeed(jumpSpeed);
    }

    /**
     * Read this character's jump speed.
     *
     * @return speed
     */
    public float getJumpSpeed() {
        return jumpSpeed;
    }

    /**
     * Alter this character's gravitational acceleration.
     *
     * @param value the desired downward acceleration (default=29.4)
     */
    public void setGravity(float value) {
        character.setGravity(value);
    }

    /**
     * Read this character's gravitational acceleration.
     *
     * @return the downward acceleration
     */
    public float getGravity() {
        return character.getGravity();
    }

    /**
     * Alter this character's maximum slope angle.
     *
     * @param slopeRadians the desired angle (in radians)
     */
    public void setMaxSlope(float slopeRadians) {
        character.setMaxSlope(slopeRadians);
    }

    /**
     * Read this character's maximum slope angle.
     *
     * @return the angle (in radians)
     */
    public float getMaxSlope() {
        return character.getMaxSlope();
    }

    /**
     * Enable/disable this character's contact response.
     *
     * @param newState true to respond to contacts (default=true)
     */
    public void setContactResponse(boolean newState) {
        if (!newState) {
            throw new UnsupportedOperationException("Not implemented.");
        }
    }

    /**
     * Test whether this character responds to contacts.
     *
     * @return true if responsive, otherwise false
     */
    public boolean isContactResponse() {
        return true;
    }

    /**
     * Test whether this character is on the ground.
     *
     * @return true if on the ground, otherwise false
     */
    public boolean onGround() {
        return character.isOnGround();
    }

    /**
     * Jump, if this character is on the ground.
     */
    public void jump() {
        character.jump();
    }

    @Override
    public void setCollisionShape(CollisionShape collisionShape) {
        checkShape(collisionShape);
        CollisionShape oldShape = this.collisionShape;
        super.setCollisionShape(collisionShape);
        if (character.getBody().getWorld() != null) {
            oldShape.removeUser(this);
            collisionShape.addUser(this);
            onShapeChanged();
        }
    }

    /**
     * Set the physics location (same as warp())
     *
     * @param location the location of the actual physics object
     */
    public void setPhysicsLocation(Vector3f location) {
        warp(location);
    }

    /**
     * Copy the location of this character's center of mass.
     *
     * @param trans storage for the result (modified if not null)
     * @return the physicsLocation (either the provided storage or a new vector)
     */
    public Vector3f getPhysicsLocation(Vector3f trans) {
        if (trans == null) {
            trans = new Vector3f();
        }
        return trans.set(character.getBody().getLocation());
    }

    /**
     * @return the physicsLocation
     */
    public Vector3f getPhysicsLocation() {
        return physicsLocation.set(character.getBody().getLocation());
    }

    /**
     * Read the location at which to draw this character. It lies between 2 steps
     * of the simulation, so that the character moves smoothly at any frame rate.
     * See {@link com.jme3.bullet.PhysicsSpace#setMotionSmoothing(com.jme3.bullet.jolt.MotionSmoothing)}.
     *
     * @param trans storage for the result (modified if not null)
     * @return a location vector (in physics-space coordinates, either trans or
     * a new vector)
     */
    protected Vector3f getDrawLocation(Vector3f trans) {
        if (trans == null) {
            trans = new Vector3f();
        }
        return character.getDrawLocation(trans);
    }

    /**
     * Stores the swept-sphere radius, which has no effect on characters because
     * they never pass through walls.
     *
     * @param radius the desired radius (&ge;0, default=0)
     */
    public void setCcdSweptSphereRadius(float radius) {
        ccdSweptSphereRadius = radius;
    }

    /**
     * Stores the motion threshold, which has no effect on characters because
     * they never pass through walls.
     *
     * @param threshold the desired threshold (&ge;0, default=0)
     */
    public void setCcdMotionThreshold(float threshold) {
        ccdMotionThreshold = threshold;
    }

    public float getCcdSweptSphereRadius() {
        return ccdSweptSphereRadius;
    }

    public float getCcdMotionThreshold() {
        return ccdMotionThreshold;
    }

    public float getCcdSquareMotionThreshold() {
        return ccdMotionThreshold * ccdMotionThreshold;
    }

    /**
     * used internally
     *
     * @return the address of the native body, or 0 while this character isn't
     * in a physics space
     */
    public long getObjectId() {
        Body nativeBody = character.getBody().getBody();
        return nativeBody == null ? 0L : nativeBody.va();
    }

    /**
     * Destroy this character and removes it from memory.
     */
    public void destroy() {
        // Native memory is freed when the character is removed from its space.
    }

    @Override
    public void write(JmeExporter e) throws IOException {
        super.write(e);
        OutputCapsule capsule = e.getCapsule(this);
        capsule.write(stepHeight, "stepHeight", 1.0f);
        capsule.write(getGravity(), "gravity", 9.8f * 3);
        capsule.write(getMaxSlope(), "maxSlope", 1.0f);
        capsule.write(fallSpeed, "fallSpeed", 55.0f);
        capsule.write(jumpSpeed, "jumpSpeed", 10.0f);
        capsule.write(upAxis, "upAxis", 1);
        capsule.write(getCcdMotionThreshold(), "ccdMotionThreshold", 0);
        capsule.write(getCcdSweptSphereRadius(), "ccdSweptSphereRadius", 0);
        capsule.write(getPhysicsLocation(new Vector3f()), "physicsLocation", new Vector3f());
    }

    @Override
    public void read(JmeImporter importer) throws IOException {
        super.read(importer);
        InputCapsule capsule = importer.getCapsule(this);
        stepHeight = capsule.readFloat("stepHeight", 1.0f);
        character.setStepHeight(stepHeight);
        setGravity(capsule.readFloat("gravity", 9.8f * 3));
        setContactResponse(capsule.readBoolean("contactResponse", true));
        setMaxSlope(capsule.readFloat("maxSlope", 1.0f));
        setFallSpeed(capsule.readFloat("fallSpeed", 55.0f));
        setJumpSpeed(capsule.readFloat("jumpSpeed", 10.0f));
        setUpAxis(capsule.readInt("upAxis", 1));
        setCcdMotionThreshold(capsule.readFloat("ccdMotionThreshold", 0));
        setCcdSweptSphereRadius(capsule.readFloat("ccdSweptSphereRadius", 0));
        setPhysicsLocation((Vector3f) capsule.readSavable("physicsLocation", new Vector3f()));
    }
}
