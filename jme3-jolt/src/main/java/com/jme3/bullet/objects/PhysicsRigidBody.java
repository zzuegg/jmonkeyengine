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
import com.jme3.bullet.collision.shapes.MeshCollisionShape;
import com.jme3.bullet.jolt.JoltBody;
import com.jme3.bullet.joints.PhysicsJoint;
import com.jme3.bullet.objects.infos.RigidBodyMotionState;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.Matrix3f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * <p>PhysicsRigidBody - Basic physics object</p>
 *
 * @author normenhansen
 */
public class PhysicsRigidBody extends PhysicsCollisionObject {

    /**
     * transforms to draw
     */
    protected RigidBodyMotionState motionState = new RigidBodyMotionState();
    /**
     * copy of mass (&gt;0) of a dynamic body, or 0 for a static body
     * (default=1)
     */
    protected float mass = 1.0f;
    /**
     * copy of kinematic flag: true&rarr;set kinematic mode (spatial controls
     * body), false&rarr;dynamic/static mode (body controls spatial)
     * (default=false)
     */
    protected boolean kinematic = false;
    /**
     * joint list
     */
    protected ArrayList<PhysicsJoint> joints = new ArrayList<>();

    private final JoltBody body = new JoltBody(this, motionState, mass);
    private float ccdSweptSphereRadius;

    /**
     * No-argument constructor needed by SavableClassUtil. Do not invoke
     * directly!
     */
    protected PhysicsRigidBody() {
    }

    /**
     * Creates a new PhysicsRigidBody with the supplied collision shape
     *
     * @param shape the desired shape (not null, alias created)
     */
    public PhysicsRigidBody(CollisionShape shape) {
        collisionShape = shape;
        rebuildRigidBody();
    }

    /**
     * Creates a new PhysicsRigidBody with the supplied collision shape
     *
     * @param shape the desired shape (not null, alias created)
     * @param mass if 0, a static body is created; otherwise a dynamic body is
     * created (&ge;0)
     */
    public PhysicsRigidBody(CollisionShape shape, float mass) {
        collisionShape = shape;
        this.mass = mass;
        rebuildRigidBody();
    }

    /**
     * Checks and applies the mass and the shape.
     */
    protected void rebuildRigidBody() {
        checkShape(collisionShape);
        preRebuild();
        body.setMass(mass);
        postRebuild();
    }

    private void checkShape(CollisionShape shape) {
        if (shape instanceof MeshCollisionShape && mass != 0) {
            throw new IllegalStateException("Dynamic rigid body cannot have mesh collision shape!");
        }
    }

    /**
     * Called before {@link #rebuildRigidBody()} applies the changes. Meant to
     * be overridden.
     */
    protected void preRebuild() {
        // do nothing
    }

    /**
     * Called after {@link #rebuildRigidBody()} applied the changes. Meant to be
     * overridden.
     */
    protected void postRebuild() {
        // do nothing
    }

    /**
     * Used internally: accesses the state of this body.
     *
     * @return the pre-existing instance (not null)
     */
    public final JoltBody getJoltBody() {
        return body;
    }

    @Override
    public void onShapeChanged() {
        body.onShapeChanged();
    }

    @Override
    protected void onGroupsChanged() {
        body.onGroupsChanged();
    }

    /**
     * @return the motionState
     */
    public RigidBodyMotionState getMotionState() {
        return motionState;
    }

    /**
     * Sets the physics object location. A kinematic body moves there during the
     * next update of the physics space, and pushes the bodies in its way.
     *
     * @param location the location of the actual physics object (in world
     * coordinates, not null, unaffected)
     */
    public void setPhysicsLocation(Vector3f location) {
        body.setLocation(location);
    }

    /**
     * Sets the physics object rotation
     *
     * @param rotation the rotation of the actual physics object (in world
     * coordinates, not null, unaffected)
     */
    public void setPhysicsRotation(Matrix3f rotation) {
        body.setRotation(new Quaternion().fromRotationMatrix(rotation));
    }

    /**
     * Sets the physics object rotation
     *
     * @param rotation the rotation of the actual physics object (in world
     * coordinates, not null, unaffected)
     */
    public void setPhysicsRotation(Quaternion rotation) {
        body.setRotation(rotation);
    }

    /**
     * Copy the location of this body's center of mass.
     *
     * @return a new location vector (in physics-space coordinates, not null)
     */
    public Vector3f getPhysicsLocation() {
        return getPhysicsLocation(null);
    }

    /**
     * @return the physicsLocation
     */
    public Matrix3f getPhysicsRotationMatrix() {
        return getPhysicsRotationMatrix(null);
    }

    /**
     * Gets the physics object location, instantiates a new Vector3f object
     *
     * @param location storage for the result (modified if not null)
     * @return the location (either the provided storage or a new vector)
     */
    public Vector3f getPhysicsLocation(Vector3f location) {
        if (location == null) {
            location = new Vector3f();
        }
        return location.set(body.getLocation());
    }

    /**
     * Gets the physics object rotation as a matrix, no conversions and no object instantiation
     *
     * @param rotation the rotation of the actual physics object is stored in this Matrix3f
     * @return the matrix (either the provided storage or a new one)
     */
    public Matrix3f getPhysicsRotationMatrix(Matrix3f rotation) {
        if (rotation == null) {
            rotation = new Matrix3f();
        }
        return rotation.set(body.getRotation());
    }

    /**
     * Gets the physics object rotation as a quaternion, instantiates a new Quaternion object
     *
     * @return the physicsLocation
     */
    public Quaternion getPhysicsRotation() {
        return getPhysicsRotation(null);
    }

    /**
     * Gets the physics object rotation as a quaternion
     *
     * @param rotation used to store result (if not null)
     * @return the physicsLocation
     */
    public Quaternion getPhysicsRotation(Quaternion rotation) {
        if (rotation == null) {
            rotation = new Quaternion();
        }
        return rotation.set(body.getRotation());
    }

    /**
     * Gets the physics object location that is used for drawing.
     *
     * @param location the location of the actual physics object is stored in this Vector3f
     * @return the location (either the provided storage or a new vector)
     */
    public Vector3f getInterpolatedPhysicsLocation(Vector3f location) {
        if (location == null) {
            location = new Vector3f();
        }
        return location.set(motionState.getWorldLocation());
    }

    /**
     * Gets the physics object rotation that is used for drawing.
     *
     * @param rotation the rotation of the actual physics object is stored in this Matrix3f
     * @return the matrix (either the provided storage or a new one)
     */
    public Matrix3f getInterpolatedPhysicsRotation(Matrix3f rotation) {
        if (rotation == null) {
            rotation = new Matrix3f();
        }
        return rotation.set(motionState.getWorldRotationQuat());
    }

    /**
     * Sets the node to kinematic mode. in this mode the node is not affected by physics
     * but affects other physics objects. Its kinetic force is calculated by the amount
     * of movement it is exposed to and its weight.
     *
     * @param kinematic true&rarr;set kinematic mode, false&rarr;set
     * dynamic/static mode (default=false)
     */
    public void setKinematic(boolean kinematic) {
        this.kinematic = kinematic;
        body.setKinematic(kinematic);
    }

    /**
     * Test whether this body is in kinematic mode.
     * <p>
     * In kinematic mode, the body is not influenced by physics but can affect
     * other physics objects. Its kinetic force is calculated based on its
     * movement and weight.
     *
     * @return true if in kinematic mode, otherwise false (dynamic/static mode)
     */
    public boolean isKinematic() {
        return kinematic;
    }

    /**
     * Enable/disable this body's contact response.
     *
     * @param responsive true to respond to contacts (default=true)
     */
    public void setContactResponse(boolean responsive) {
        body.setContactResponse(responsive);
    }

    /**
     * Test whether this body responds to contacts.
     *
     * @return true if responsive, otherwise false
     */
    public boolean isContactResponse() {
        return body.isContactResponse();
    }

    /**
     * Stores the swept-sphere radius. This module doesn't need it, since it
     * sweeps the actual shape.
     *
     * @param radius the desired radius of the sphere used for continuous
     * collision detection (&ge;0, default=0)
     */
    public void setCcdSweptSphereRadius(float radius) {
        ccdSweptSphereRadius = radius;
    }

    /**
     * Sets the amount of motion that has to happen in one physics tick to trigger the continuous motion detection<br>
     * This avoids the problem of fast objects moving through other objects, set to zero to disable (default).
     * In this module, any value greater than zero turns it on.
     *
     * @param threshold the desired minimum distance per timestep to trigger CCD
     * (in physics-space units, &gt;0) or zero to disable CCD (default=0)
     */
    public void setCcdMotionThreshold(float threshold) {
        body.setCcdMotionThreshold(threshold);
    }

    /**
     * Read the radius of the swept sphere used for continuous collision
     * detection (CCD).
     *
     * @return radius (&ge;0)
     */
    public float getCcdSweptSphereRadius() {
        return ccdSweptSphereRadius;
    }

    /**
     * Calculate this body's CCD motion threshold.
     *
     * @return the threshold value (in physics-space units per second, &gt;0)
     */
    public float getCcdMotionThreshold() {
        return body.getCcdMotionThreshold();
    }

    /**
     * Calculate the square of this body's CCD motion threshold.
     *
     * @return the threshold value (in physics-space units, &ge;0)
     */
    public float getCcdSquareMotionThreshold() {
        return body.getCcdMotionThreshold() * body.getCcdMotionThreshold();
    }

    /**
     * Read this body's mass.
     *
     * @return the mass (&gt;0) or zero for a static body
     */
    public float getMass() {
        return mass;
    }

    /**
     * Sets the mass of this PhysicsRigidBody, objects with mass=0 are static.
     *
     * @param mass the desired mass (&gt;0) or 0 for a static body (default=1)
     */
    public void setMass(float mass) {
        this.mass = mass;
        checkShape(collisionShape);
        body.setMass(mass);
    }

    /**
     * Copy this body's gravitational acceleration.
     *
     * @return a new acceleration vector (in physics-space coordinates, not
     * null)
     */
    public Vector3f getGravity() {
        return getGravity(null);
    }

    /**
     * Copy this body's gravitational acceleration.
     *
     * @param gravity storage for the result (modified if not null)
     * @return an acceleration vector (in physics-space coordinates, either the
     * provided storage or a new vector, not null)
     */
    public Vector3f getGravity(Vector3f gravity) {
        if (gravity == null) {
            gravity = new Vector3f();
        }
        return gravity.set(body.getGravity());
    }

    /**
     * Set the local gravity of this PhysicsRigidBody<br>
     * Set this after adding the node to the PhysicsSpace,
     * the PhysicsSpace assigns its current gravity to the physics node when its added.
     *
     * @param gravity the gravity vector to set
     */
    public void setGravity(Vector3f gravity) {
        body.setGravity(gravity);
    }

    /**
     * Read this body's friction.
     *
     * @return friction value
     */
    public float getFriction() {
        return body.getFriction();
    }

    /**
     * Sets the friction of this physics object
     *
     * @param friction the friction of this physics object
     */
    public void setFriction(float friction) {
        body.setFriction(friction);
    }

    /**
     * Alter this body's damping.
     *
     * @param linearDamping the desired linear damping value (default=0)
     * @param angularDamping the desired angular damping value (default=0)
     */
    public void setDamping(float linearDamping, float angularDamping) {
        body.setDamping(linearDamping, angularDamping);
    }

    /**
     * Alter this body's linear damping.
     *
     * @param linearDamping the desired linear damping value (default=0)
     */
    public void setLinearDamping(float linearDamping) {
        body.setDamping(linearDamping, body.getAngularDamping());
    }

    /**
     * Alter this body's angular damping.
     *
     * @param angularDamping the desired angular damping value (default=0)
     */
    public void setAngularDamping(float angularDamping) {
        body.setDamping(body.getLinearDamping(), angularDamping);
    }

    /**
     * Read this body's linear damping.
     *
     * @return damping value
     */
    public float getLinearDamping() {
        return body.getLinearDamping();
    }

    /**
     * Read this body's angular damping.
     *
     * @return damping value
     */
    public float getAngularDamping() {
        return body.getAngularDamping();
    }

    /**
     * Read this body's restitution (bounciness).
     *
     * @return restitution value
     */
    public float getRestitution() {
        return body.getRestitution();
    }

    /**
     * The "bouncyness" of the PhysicsRigidBody, best performance if restitution=0
     *
     * @param restitution the desired value (default=0)
     */
    public void setRestitution(float restitution) {
        body.setRestitution(restitution);
    }

    /**
     * Get the current angular velocity of this PhysicsRigidBody
     *
     * @return the current linear velocity
     */
    public Vector3f getAngularVelocity() {
        return body.getAngularVelocity().clone();
    }

    /**
     * Get the current angular velocity of this PhysicsRigidBody
     *
     * @param vec the vector to store the velocity in
     */
    public void getAngularVelocity(Vector3f vec) {
        vec.set(body.getAngularVelocity());
    }

    /**
     * Sets the angular velocity of this PhysicsRigidBody
     *
     * @param vec the angular velocity of this PhysicsRigidBody
     */
    public void setAngularVelocity(Vector3f vec) {
        body.setAngularVelocity(vec);
    }

    /**
     * Get the current linear velocity of this PhysicsRigidBody
     *
     * @return the current linear velocity
     */
    public Vector3f getLinearVelocity() {
        return body.getLinearVelocity().clone();
    }

    /**
     * Get the current linear velocity of this PhysicsRigidBody
     *
     * @param vec the vector to store the velocity in
     */
    public void getLinearVelocity(Vector3f vec) {
        vec.set(body.getLinearVelocity());
    }

    /**
     * Sets the linear velocity of this PhysicsRigidBody
     *
     * @param vec the linear velocity of this PhysicsRigidBody
     */
    public void setLinearVelocity(Vector3f vec) {
        body.setLinearVelocity(vec);
    }

    /**
     * Apply a force to the PhysicsRigidBody, only applies force if the next physics update call
     * updates the physics space.<br>
     * To apply an impulse, use applyImpulse, use applyContinuousForce to apply continuous force.
     *
     * @param force the force
     * @param location the location of the force
     */
    public void applyForce(final Vector3f force, final Vector3f location) {
        body.applyForce(force, location);
    }

    /**
     * Apply a force to the PhysicsRigidBody, only applies force if the next physics update call
     * updates the physics space.<br>
     * To apply an impulse, use applyImpulse.
     *
     * @param force the force
     */
    public void applyCentralForce(final Vector3f force) {
        body.applyForce(force, null);
    }

    /**
     * Apply a torque to the PhysicsRigidBody, only applies force if the next physics update call
     * updates the physics space.<br>
     * To apply an impulse, use applyImpulse.
     *
     * @param torque the torque
     */
    public void applyTorque(final Vector3f torque) {
        body.applyTorque(torque);
    }

    /**
     * Apply an impulse to the PhysicsRigidBody in the next physics update.
     *
     * @param impulse applied impulse
     * @param relativePosition location relative to object
     */
    public void applyImpulse(final Vector3f impulse, final Vector3f relativePosition) {
        body.applyImpulse(impulse, relativePosition);
    }

    /**
     * Apply a torque impulse to the PhysicsRigidBody in the next physics update.
     *
     * @param vec the torque impulse vector (in physics-space coordinates)
     */
    public void applyTorqueImpulse(final Vector3f vec) {
        body.applyAngularImpulse(vec);
    }

    /**
     * Clear all forces from the PhysicsRigidBody
     */
    public void clearForces() {
        body.clearForces();
    }

    @Override
    public void setCollisionShape(CollisionShape collisionShape) {
        checkShape(collisionShape);
        CollisionShape oldShape = this.collisionShape;
        super.setCollisionShape(collisionShape);
        if (oldShape == null) {
            rebuildRigidBody();
        } else if (body.getWorld() != null) {
            oldShape.removeUser(this);
            collisionShape.addUser(this);
            body.onShapeChanged();
        }
    }

    /**
     * reactivates this PhysicsRigidBody when it has been deactivated because it was not moving
     */
    public void activate() {
        body.activate();
    }

    /**
     * Test whether this body has been deactivated due to lack of motion.
     *
     * @return true if still active, false if deactivated
     */
    public boolean isActive() {
        return body.isActive();
    }

    /**
     * Stores the sleeping thresholds. In this module, all bodies fall asleep at
     * the same speed. If both thresholds are 0, the body stays awake.
     *
     * @param linear the linear sleeping threshold
     * @param angular the angular sleeping threshold
     */
    public void setSleepingThresholds(float linear, float angular) {
        body.setSleepingThresholds(linear, angular);
    }

    /**
     * Alter this body's linear sleeping threshold, see
     * {@link #setSleepingThresholds(float, float)}.
     *
     * @param linearSleepingThreshold the desired threshold (default=0.8)
     */
    public void setLinearSleepingThreshold(float linearSleepingThreshold) {
        body.setSleepingThresholds(linearSleepingThreshold, body.getAngularSleepingThreshold());
    }

    /**
     * Alter this body's angular sleeping threshold, see
     * {@link #setSleepingThresholds(float, float)}.
     *
     * @param angularSleepingThreshold the desired threshold (default=1)
     */
    public void setAngularSleepingThreshold(float angularSleepingThreshold) {
        body.setSleepingThresholds(body.getLinearSleepingThreshold(), angularSleepingThreshold);
    }

    /**
     * Read this body's linear sleeping threshold.
     *
     * @return the linear sleeping threshold
     */
    public float getLinearSleepingThreshold() {
        return body.getLinearSleepingThreshold();
    }

    /**
     * Read this body's angular sleeping threshold.
     *
     * @return the angular sleeping threshold
     */
    public float getAngularSleepingThreshold() {
        return body.getAngularSleepingThreshold();
    }

    /**
     * Read this body's angular factor.
     *
     * @return the angular factor
     */
    public float getAngularFactor() {
        return body.getAngularFactor();
    }

    /**
     * Alter how strongly this body responds to torques. With 0, contacts and
     * torques never turn it.
     *
     * @param factor the desired factor (&ge;0, default=1)
     */
    public void setAngularFactor(float factor) {
        body.setAngularFactor(factor);
    }

    /**
     * do not use manually, joints are added automatically
     *
     * @param joint the joint to add (not null)
     */
    public void addJoint(PhysicsJoint joint) {
        if (!joints.contains(joint)) {
            joints.add(joint);
        }
    }

    /**
     * Do not invoke directly! Joints are removed automatically when destroyed.
     *
     * @param joint the joint to remove (not null)
     */
    public void removeJoint(PhysicsJoint joint) {
        joints.remove(joint);
    }

    /**
     * Returns a list of connected joints. This list is only filled when
     * the PhysicsRigidBody is actually added to the physics space or loaded from disk.
     *
     * @return list of active joints connected to this PhysicsRigidBody
     */
    public List<PhysicsJoint> getJoints() {
        return joints;
    }

    /**
     * used internally
     *
     * @return the address of the native body, or 0 while this body isn't in a
     * physics space
     */
    public long getObjectId() {
        Body nativeBody = body.getBody();
        return nativeBody == null ? 0L : nativeBody.va();
    }

    /**
     * destroys this PhysicsRigidBody and removes it from memory
     */
    public void destroy() {
        // Native memory is freed when the body is removed from its space.
    }

    @Override
    public void write(JmeExporter e) throws IOException {
        super.write(e);
        OutputCapsule capsule = e.getCapsule(this);

        capsule.write(getMass(), "mass", 1.0f);

        capsule.write(getGravity(), "gravity", Vector3f.ZERO);
        capsule.write(getFriction(), "friction", 0.5f);
        capsule.write(getRestitution(), "restitution", 0);
        capsule.write(getAngularFactor(), "angularFactor", 1);
        capsule.write(kinematic, "kinematic", false);
        capsule.write(isContactResponse(), "contactResponse", true);

        capsule.write(getLinearDamping(), "linearDamping", 0);
        capsule.write(getAngularDamping(), "angularDamping", 0);
        capsule.write(getLinearSleepingThreshold(), "linearSleepingThreshold", 0.8f);
        capsule.write(getAngularSleepingThreshold(), "angularSleepingThreshold", 1.0f);

        capsule.write(getCcdMotionThreshold(), "ccdMotionThreshold", 0);
        capsule.write(getCcdSweptSphereRadius(), "ccdSweptSphereRadius", 0);

        capsule.write(getPhysicsLocation(new Vector3f()), "physicsLocation", new Vector3f());
        capsule.write(getPhysicsRotationMatrix(new Matrix3f()), "physicsRotation", new Matrix3f());
        capsule.write(getLinearVelocity(), "linearVelocity", null);
        capsule.write(getAngularVelocity(), "angularVelocity", null);

        capsule.writeSavableArrayList(joints, "joints", null);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void read(JmeImporter importer) throws IOException {
        super.read(importer);

        InputCapsule capsule = importer.getCapsule(this);
        mass = capsule.readFloat("mass", 1.0f);
        rebuildRigidBody();
        setGravity((Vector3f) capsule.readSavable("gravity", Vector3f.ZERO.clone()));
        setContactResponse(capsule.readBoolean("contactResponse", true));
        setFriction(capsule.readFloat("friction", 0.5f));
        setKinematic(capsule.readBoolean("kinematic", false));

        setRestitution(capsule.readFloat("restitution", 0));
        setAngularFactor(capsule.readFloat("angularFactor", 1));
        setDamping(capsule.readFloat("linearDamping", 0), capsule.readFloat("angularDamping", 0));
        setSleepingThresholds(capsule.readFloat("linearSleepingThreshold", 0.8f),
                capsule.readFloat("angularSleepingThreshold", 1.0f));
        setCcdMotionThreshold(capsule.readFloat("ccdMotionThreshold", 0));
        setCcdSweptSphereRadius(capsule.readFloat("ccdSweptSphereRadius", 0));

        setPhysicsLocation((Vector3f) capsule.readSavable("physicsLocation", new Vector3f()));
        setPhysicsRotation((Matrix3f) capsule.readSavable("physicsRotation", new Matrix3f()));
        setLinearVelocity((Vector3f) capsule.readSavable("linearVelocity", new Vector3f()));
        setAngularVelocity((Vector3f) capsule.readSavable("angularVelocity", new Vector3f()));

        joints = capsule.readSavableArrayList("joints", new ArrayList<PhysicsJoint>());
    }
}
