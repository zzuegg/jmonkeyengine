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
import com.github.stephengold.joltjni.BodyCreationSettings;
import com.github.stephengold.joltjni.BodyInterface;
import com.github.stephengold.joltjni.CollisionGroup;
import com.github.stephengold.joltjni.MassProperties;
import com.github.stephengold.joltjni.Mat44;
import com.github.stephengold.joltjni.MotionProperties;
import com.github.stephengold.joltjni.Quat;
import com.github.stephengold.joltjni.RVec3;
import com.github.stephengold.joltjni.Vec3;
import com.github.stephengold.joltjni.enumerate.EActivation;
import com.github.stephengold.joltjni.enumerate.EMotionQuality;
import com.github.stephengold.joltjni.enumerate.EMotionType;
import com.github.stephengold.joltjni.enumerate.EOverrideMassProperties;
import com.github.stephengold.joltjni.readonly.ConstShape;
import com.jme3.bullet.collision.PhysicsCollisionObject;
import com.jme3.bullet.collision.shapes.CollisionShape;
import com.jme3.bullet.objects.infos.RigidBodyMotionState;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;

/**
 * The state of a rigid body or ghost object, and its native body while it is in
 * a physics space. All properties are kept here, so that an object can be
 * created, configured, saved, and loaded without a physics space, and so that
 * reading them never has to call native code.
 */
public final class JoltBody {

    /**
     * Everything that can move
     */
    static final int ALL_DOFS = 0b111111;
    static final int TRANSLATION_DOFS = 0b000111;
    private static final int NO_SLOT = -1;

    // The following fields belong to JoltWorld.
    int slot = NO_SLOT;
    int id;
    Body body;
    JoltWorld world;
    boolean active;
    long lastActiveStep;
    boolean hasForces;
    boolean hasCustomGravity;
    /**
     * the constraints in the same space that this body takes part in
     */
    final List<JoltConstraint> constraints = new ArrayList<>(2);

    private final PhysicsCollisionObject owner;
    /**
     * null for a rigid body
     */
    private final CollisionLayers.Kind specialKind;
    private final RigidBodyMotionState motionState;
    private CollisionLayers.Layer layer;

    // state
    final Vector3f location = new Vector3f();
    final Quaternion rotation = new Quaternion();
    final Vector3f previousLocation = new Vector3f();
    final Quaternion previousRotation = new Quaternion();
    final Vector3f linearVelocity = new Vector3f();
    final Vector3f angularVelocity = new Vector3f();
    final Vector3f force = new Vector3f();
    final Vector3f torque = new Vector3f();
    /**
     * the inverse moments of inertia around the principal axes
     */
    private final Vector3f inverseInertia = new Vector3f();
    /**
     * the principal axes (in local coordinates)
     */
    private final Quaternion inertiaRotation = new Quaternion();
    private Vector3f pendingAngularImpulse;

    // properties
    final Vector3f gravity = new Vector3f();
    private float mass;
    private boolean kinematic;
    private boolean contactResponse = true;
    private boolean neverSleeps;
    private float friction = 0.5f;
    private float restitution;
    private float linearDamping;
    private float angularDamping;
    private float linearSleepingThreshold = 0.8f;
    private float angularSleepingThreshold = 1f;
    private float angularFactor = 1f;
    private float ccdMotionThreshold;

    // kinematic motion
    boolean targetPending;
    boolean targetSetInTick;
    boolean moving;
    long arrivalStep;

    /**
     * Creates the state for a rigid body.
     *
     * @param owner the rigid body (not null, alias created)
     * @param motionState receives the transforms to draw (not null, alias
     * created)
     * @param mass the mass (&ge;0, 0 for a static body)
     */
    public JoltBody(PhysicsCollisionObject owner, RigidBodyMotionState motionState, float mass) {
        this.owner = owner;
        this.motionState = motionState;
        this.mass = mass;
        this.specialKind = null;
    }

    /**
     * Creates the state for a ghost object or a character.
     *
     * @param owner the object (not null, alias created)
     * @param kind either Ghost or Character
     */
    public JoltBody(PhysicsCollisionObject owner, CollisionLayers.Kind kind) {
        this.owner = owner;
        this.motionState = null;
        this.specialKind = kind;
        this.kinematic = true;
        this.contactResponse = kind != CollisionLayers.Kind.Ghost;
        this.neverSleeps = true;
    }

    // *************************************************************************
    // native body

    CollisionLayers.Kind getKind() {
        if (specialKind != null) {
            return specialKind;
        }
        return isStatic() ? CollisionLayers.Kind.Static : CollisionLayers.Kind.Moving;
    }

    private boolean isStatic() {
        return !kinematic && (mass == 0f || owner.getCollisionShape().isStaticOnly());
    }

    boolean isDynamic() {
        return !kinematic && !isStatic();
    }

    private EMotionType getMotionType() {
        if (kinematic) {
            return EMotionType.Kinematic;
        }
        return isStatic() ? EMotionType.Static : EMotionType.Dynamic;
    }

    private ConstShape getNativeShape() {
        CollisionShape shape = owner.getCollisionShape();
        return shape.getNativeShape(specialKind == null && mass != 0f && !shape.isStaticOnly());
    }

    int getLayer() {
        setLayer(world.layers.acquire(getKind(), owner.getCollisionGroup(), owner.getCollideWithGroups()));
        return layer.getIndex();
    }

    /**
     * Replaces the collision layer that this body uses.
     */
    void setLayer(CollisionLayers.Layer value) {
        if (layer != null) {
            layer.release();
        }
        layer = value;
    }

    void create(BodyInterface bodies) {
        ConstShape shape = getNativeShape();
        EMotionType type = getMotionType();
        BodyCreationSettings settings = new BodyCreationSettings(shape,
                location.x, location.y, location.z,
                rotation.getX(), rotation.getY(), rotation.getZ(), rotation.getW(),
                type, getLayer());
        settings.setUserData(slot);
        settings.setFriction(friction);
        settings.setRestitution(restitution);
        settings.setIsSensor(!contactResponse);
        // Bullet reports when a kinematic body touches a static one. The
        // contacts of characters are reported by JoltCharacter.
        settings.setCollideKinematicVsNonDynamic(
                type != EMotionType.Static && specialKind != CollisionLayers.Kind.Character);
        if (type != EMotionType.Static) {
            settings.setAllowDynamicOrKinematic(true);
            settings.setAllowedDofs(angularFactor == 0f ? TRANSLATION_DOFS : ALL_DOFS);
            settings.setOverrideMassProperties(EOverrideMassProperties.MassAndInertiaProvided);
            settings.setMassPropertiesOverride(computeMassProperties(shape));
            settings.setLinearDamping(world.convertDamping(linearDamping));
            settings.setAngularDamping(world.convertDamping(angularDamping));
            settings.setMaxLinearVelocity(JoltWorld.MAX_LINEAR_VELOCITY);
            settings.setMaxAngularVelocity(JoltWorld.MAX_ANGULAR_VELOCITY);
            settings.setAllowSleeping(canSleep());
            settings.setMotionQuality(ccdMotionThreshold > 0f ? EMotionQuality.LinearCast : EMotionQuality.Discrete);
            settings.setGravityFactor(world.updateGravity(this));
            if (type == EMotionType.Dynamic) {
                settings.setLinearVelocity(linearVelocity.x, linearVelocity.y, linearVelocity.z);
                settings.setAngularVelocity(angularVelocity.x, angularVelocity.y, angularVelocity.z);
            }
        }
        body = bodies.createBody(settings);
        if (body == null) {
            throw new IllegalStateException("The physics space can't hold more than "
                    + world.getMaxBodies() + " objects. See JoltRuntime.setMaxBodies().");
        }
        id = body.getId();
        active = type != EMotionType.Static;
        readInertia();
        bodies.addBody(id, active ? EActivation.Activate : EActivation.DontActivate);
        moving = false;
        targetPending = false;
        previousLocation.set(location);
        previousRotation.set(rotation);

        if (pendingAngularImpulse != null) {
            changeVelocity(null, pendingAngularImpulse);
            flushVelocities();
            pendingAngularImpulse = null;
        }
        if (hasForces) {
            world.forcedBodies.add(this);
        }
    }

    private MassProperties computeMassProperties(ConstShape shape) {
        float usedMass = mass != 0f ? mass : 1f;
        MassProperties result = null;
        if (!shape.mustBeStatic()) {
            result = shape.getMassProperties();
        }
        if (result != null && result.getMass() > 1e-12f) {
            result.scaleToMass(usedMass);
        } else { // a shape without volume
            result = new MassProperties();
            result.setMass(usedMass);
            float inertia = 0.4f * usedMass;
            result.setInertia(Mat44.sScale(inertia));
        }
        if (angularFactor > 0f && angularFactor != 1f) {
            float scale = 1f / angularFactor;
            Mat44 inertia = result.getInertia();
            for (int row = 0; row < 3; ++row) {
                for (int column = 0; column < 3; ++column) {
                    inertia.setElement(row, column, scale * inertia.getElement(row, column));
                }
            }
            result.setInertia(inertia);
        }
        return result;
    }

    private void updateMassProperties() {
        if (body != null && !isStatic()) {
            body.getMotionProperties().setMassProperties(
                    angularFactor == 0f ? TRANSLATION_DOFS : ALL_DOFS,
                    computeMassProperties(getNativeShape()));
            readInertia();
        }
    }

    private void readInertia() {
        inverseInertia.zero();
        if (!isStatic()) {
            MotionProperties motion = body.getMotionProperties();
            Vec3 diagonal = new Vec3();
            Quat axes = new Quat();
            motion.getInverseInertiaDiagonal(diagonal);
            motion.getInertiaRotation(axes);
            inverseInertia.set(diagonal.getX(), diagonal.getY(), diagonal.getZ());
            inertiaRotation.set(axes.getX(), axes.getY(), axes.getZ(), axes.getW());
        }
    }

    private boolean canSleep() {
        return !neverSleeps && !(linearSleepingThreshold == 0f && angularSleepingThreshold == 0f);
    }

    /**
     * Reads the state of a body that isn't in the list of active bodies any
     * more.
     */
    void readFinalState() {
        RVec3 position = new RVec3();
        Quat orientation = new Quat();
        world.bodies.getPositionAndRotation(id, position, orientation);
        location.set((float) position.xx(), (float) position.yy(), (float) position.zz());
        rotation.set(orientation.getX(), orientation.getY(), orientation.getZ(), orientation.getW());
        previousLocation.set(location);
        previousRotation.set(rotation);
        linearVelocity.zero();
        angularVelocity.zero();
    }

    /**
     * Starts the motion of a kinematic body to its new transform.
     */
    void startMove(float duration) {
        targetPending = false;
        Vec3 linear = new Vec3();
        Vec3 angular = new Vec3();
        RVec3 position = world.bodies.getPosition(id);
        double dx = location.x - position.xx();
        double dy = location.y - position.yy();
        double dz = location.z - position.zz();
        double limit = JoltWorld.MAX_LINEAR_VELOCITY * duration;
        if (dx * dx + dy * dy + dz * dz >= limit * limit) {
            stopMove();
            teleport();
            return;
        }
        world.bodies.moveKinematic(id, new RVec3(location.x, location.y, location.z),
                new Quat(rotation.getX(), rotation.getY(), rotation.getZ(), rotation.getW()), duration);
        world.bodies.getLinearAndAngularVelocity(id, linear, angular);
        linearVelocity.set(linear.getX(), linear.getY(), linear.getZ());
        angularVelocity.set(angular.getX(), angular.getY(), angular.getZ());
        moving = true;
    }

    void stopMove() {
        moving = false;
        linearVelocity.zero();
        angularVelocity.zero();
        world.bodies.setLinearAndAngularVelocity(id, 0f, 0f, 0f, 0f, 0f, 0f);
    }

    private void teleport() {
        world.bodies.setPositionAndRotation(id, location.x, location.y, location.z,
                rotation.getX(), rotation.getY(), rotation.getZ(), rotation.getW(),
                isStatic() ? EActivation.DontActivate : EActivation.Activate);
    }

    /**
     * Passes the transform to draw to the motion state.
     *
     * @param fraction the time since the latest step, as a fraction of the time
     * between steps
     * @param step the time between steps
     */
    void publish(MotionSmoothing smoothing, float fraction, float step, PublishBuffer buffer) {
        if (motionState == null) {
            return;
        }
        if (smoothing == MotionSmoothing.None || kinematic) {
            motionState.setWorldTransform(location, rotation);
        } else if (smoothing == MotionSmoothing.Interpolate) {
            buffer.location.interpolateLocal(previousLocation, location, fraction);
            buffer.rotation.set(previousRotation);
            buffer.rotation.nlerp(rotation, fraction);
            motionState.setWorldTransform(buffer.location, buffer.rotation);
        } else {
            float time = fraction * step;
            buffer.location.set(linearVelocity).multLocal(time).addLocal(location);
            float speed = angularVelocity.length();
            float angle = speed * time;
            if (angle > 1e-6f) {
                float scale = FastMath.sin(0.5f * angle) / speed;
                buffer.rotation.set(angularVelocity.x * scale, angularVelocity.y * scale,
                        angularVelocity.z * scale, FastMath.cos(0.5f * angle));
                buffer.rotation.multLocal(rotation);
                buffer.rotation.normalizeLocal();
            } else {
                buffer.rotation.set(rotation);
            }
            motionState.setWorldTransform(buffer.location, buffer.rotation);
        }
    }

    /**
     * Avoids creating objects for each body.
     */
    static final class PublishBuffer {

        final Vector3f location = new Vector3f();
        final Quaternion rotation = new Quaternion();
    }

    // *************************************************************************
    // shape and collision filtering

    /**
     * Must be called when the object gets another shape, or when its shape
     * changes.
     */
    public void onShapeChanged() {
        if (body == null) {
            return;
        }
        boolean wasStatic = body.isStatic();
        if (wasStatic != isStatic()) {
            world.recreate(this);
            return;
        }
        world.wakeNeighbors(this);
        Vec3 oldCenter = body.getShape().getCenterOfMass();
        world.bodies.setShape(id, getNativeShape(), false,
                isStatic() ? EActivation.DontActivate : EActivation.Activate);
        updateMassProperties();
        Vec3 newCenter = body.getShape().getCenterOfMass();
        Vec3 delta = new Vec3(newCenter.getX() - oldCenter.getX(),
                newCenter.getY() - oldCenter.getY(), newCenter.getZ() - oldCenter.getZ());
        for (JoltConstraint constraint : constraints) {
            constraint.onShapeChanged(id, delta);
        }
    }

    /**
     * Must be called when the collision group or the groups to collide with
     * have changed.
     */
    public void onGroupsChanged() {
        if (body != null) {
            world.bodies.setObjectLayer(id, getLayer());
            world.bodies.invalidateContactCache(id);
            if (!isStatic()) {
                world.bodies.activateBody(id);
            }
        }
    }

    void setCollisionGroup(CollisionGroup group) {
        world.bodies.setCollisionGroup(id, group);
    }

    public PhysicsCollisionObject getOwner() {
        return owner;
    }

    /**
     * Returns the physics space that this object is in.
     *
     * @return the world, or null if none
     */
    public JoltWorld getWorld() {
        return world;
    }

    /**
     * Returns the native body.
     *
     * @return the body, or null while the object isn't in a physics space
     */
    public Body getBody() {
        return body;
    }

    /**
     * Returns the id of the native body. It changes each time that the object
     * is added to a physics space.
     *
     * @return the id, only valid while the object is in a physics space
     */
    public int getId() {
        return id;
    }

    // *************************************************************************
    // transform

    public Vector3f getLocation() {
        return location;
    }

    public Quaternion getRotation() {
        return rotation;
    }

    public void setLocation(Vector3f value) {
        location.set(value);
        onTransformChanged();
    }

    public void setRotation(Quaternion value) {
        rotation.set(value);
        float norm = rotation.norm();
        if (norm > 0f && Math.abs(norm - 1f) > 1e-6f) {
            rotation.normalizeLocal();
        }
        onTransformChanged();
    }

    private void onTransformChanged() {
        if (body != null && kinematic && specialKind == null) {
            if (!targetPending && !moving) {
                world.movingKinematics.add(this);
            }
            targetPending = true;
            targetSetInTick = world.isInTick();
        } else {
            previousLocation.set(location);
            previousRotation.set(rotation);
            if (body != null) {
                if (isStatic()) {
                    world.wakeNeighbors(this);
                }
                teleport();
            }
        }
        if (motionState != null) {
            motionState.setWorldTransform(location, rotation);
        }
    }

    // *************************************************************************
    // motion

    public Vector3f getLinearVelocity() {
        return linearVelocity;
    }

    public Vector3f getAngularVelocity() {
        return angularVelocity;
    }

    public void setLinearVelocity(Vector3f value) {
        if (isStatic()) {
            return;
        }
        linearVelocity.set(value);
        if (body != null && isDynamic()) {
            activate();
            world.bodies.setLinearVelocity(id, value.x, value.y, value.z);
        }
    }

    public void setAngularVelocity(Vector3f value) {
        if (isStatic()) {
            return;
        }
        angularVelocity.set(value);
        if (body != null && isDynamic()) {
            activate();
            if (angularFactor == 0f) { // Jolt ignores it
                angularVelocity.zero();
            } else {
                world.bodies.setAngularVelocity(id, value.x, value.y, value.z);
            }
        }
    }

    /**
     * Applies a force and a torque for the duration of the next update of the
     * physics space, or of the current step if a tick listener is calling.
     *
     * @param addForce the force (in world coordinates, not null, unaffected)
     * @param offset where the force is applied, relative to the center of the
     * body (in world coordinates, unaffected) or null for the center
     */
    public void applyForce(Vector3f addForce, Vector3f offset) {
        if (!isDynamic()) {
            return;
        }
        Vector3f addTorque = offset == null ? null : offset.cross(addForce);
        applyForceAndTorque(addForce, addTorque);
    }

    public void applyTorque(Vector3f addTorque) {
        if (isDynamic()) {
            applyForceAndTorque(null, addTorque);
        }
    }

    private void applyForceAndTorque(Vector3f addForce, Vector3f addTorque) {
        if (body != null) {
            activate();
            if (world.isInTick()) {
                if (addForce != null) {
                    world.bodies.addForce(id, addForce.x, addForce.y, addForce.z);
                }
                if (addTorque != null) {
                    world.bodies.addTorque(id, addTorque.x, addTorque.y, addTorque.z);
                }
                return;
            }
        }
        if (addForce != null) {
            force.addLocal(addForce);
        }
        if (addTorque != null) {
            torque.addLocal(addTorque);
        }
        if (!hasForces) {
            hasForces = true;
            if (body != null) {
                world.forcedBodies.add(this);
            }
        }
    }

    /**
     * Forgets the forces for the next step.
     */
    public void clearForces() {
        force.zero();
        torque.zero();
        if (body != null && isDynamic()) {
            MotionProperties motion = body.getMotionProperties();
            motion.resetForce();
            motion.resetTorque();
        }
    }

    /**
     * Applies an impulse, which changes the velocity at once.
     *
     * @param impulse the impulse (in world coordinates, not null, unaffected)
     * @param offset where the impulse is applied, relative to the center of the
     * body (in world coordinates, unaffected) or null for the center
     */
    public void applyImpulse(Vector3f impulse, Vector3f offset) {
        if (!isDynamic()) {
            return;
        }
        Vector3f angularImpulse = offset == null ? null : offset.cross(impulse);
        if (body != null) {
            activate();
            changeVelocity(impulse, angularImpulse);
            flushVelocities();
        } else {
            changeVelocity(impulse, null);
            if (angularImpulse != null) {
                applyAngularImpulse(angularImpulse);
            }
        }
    }

    public void applyAngularImpulse(Vector3f impulse) {
        if (!isDynamic()) {
            return;
        }
        if (body != null) {
            activate();
            changeVelocity(null, impulse);
            flushVelocities();
        } else {
            // The inertia is only known once there is a native body.
            if (pendingAngularImpulse == null) {
                pendingAngularImpulse = new Vector3f();
            }
            pendingAngularImpulse.addLocal(impulse);
        }
    }

    /**
     * Applies impulses without telling the native body, which takes another
     * call to {@link #flushVelocities()}.
     *
     * @param impulse the impulse at the center of the body (in world
     * coordinates, unaffected) or null for none
     * @param angularImpulse the angular impulse (in world coordinates,
     * unaffected) or null for none
     */
    public void changeVelocity(Vector3f impulse, Vector3f angularImpulse) {
        if (!isDynamic()) {
            return;
        }
        if (impulse != null) {
            linearVelocity.addLocal(impulse.x / mass, impulse.y / mass, impulse.z / mass);
        }
        if (angularImpulse != null) {
            Vector3f change = new Vector3f(angularImpulse);
            multiplyInverseInertia(change);
            angularVelocity.addLocal(change);
        }
    }

    /**
     * Passes the velocities on to the native body.
     */
    public void flushVelocities() {
        if (body != null && isDynamic()) {
            world.bodies.setLinearAndAngularVelocity(id,
                    linearVelocity.x, linearVelocity.y, linearVelocity.z,
                    angularVelocity.x, angularVelocity.y, angularVelocity.z);
        }
    }

    /**
     * Returns the velocity of a point of the body.
     *
     * @param offset the position relative to the center of the body (in world
     * coordinates, not null, unaffected)
     * @param store storage for the result (not null, modified)
     * @return the velocity (in world coordinates, store)
     */
    public Vector3f getPointVelocity(Vector3f offset, Vector3f store) {
        angularVelocity.cross(offset, store);
        return store.addLocal(linearVelocity);
    }

    /**
     * Finds out how much the velocity of a point changes in the direction of an
     * impulse that is applied there.
     *
     * @param offset the position relative to the center of the body (in world
     * coordinates, not null, unaffected)
     * @param direction the direction of the impulse (unit vector, unaffected)
     * @return the change of velocity for a unit impulse, 0 for a body that
     * can't be pushed
     */
    public float getImpulseResponse(Vector3f offset, Vector3f direction) {
        if (!isDynamic()) {
            return 0f;
        }
        Vector3f angular = offset.cross(direction);
        multiplyInverseInertia(angular);
        return 1f / mass + direction.dot(angular.crossLocal(offset));
    }

    private void multiplyInverseInertia(Vector3f vector) {
        Quaternion axes = rotation.mult(inertiaRotation);
        axes.inverse().multLocal(vector);
        vector.multLocal(inverseInertia);
        axes.multLocal(vector);
    }

    /**
     * Wakes the body, so that the simulation moves it.
     */
    public void activate() {
        if (body != null && !active && !isStatic()) {
            world.bodies.activateBody(id);
            world.markActive(this);
        } else if (body != null && active) {
            world.bodies.resetSleepTimer(id);
        }
    }

    public boolean isActive() {
        return body == null ? !isStatic() : active;
    }

    // *************************************************************************
    // properties

    public float getMass() {
        return mass;
    }

    public void setMass(float value) {
        boolean wasStatic = isStatic();
        boolean wasZero = mass == 0f;
        mass = value;
        if (body == null) {
            return;
        }
        if (wasStatic != isStatic() || wasZero != (value == 0f)) {
            world.recreate(this);
        } else {
            updateMassProperties();
        }
    }

    public boolean isKinematic() {
        return kinematic;
    }

    public void setKinematic(boolean value) {
        if (kinematic == value) {
            return;
        }
        boolean wasStatic = isStatic();
        kinematic = value;
        if (body == null) {
            return;
        }
        if (wasStatic || isStatic()) {
            world.recreate(this);
            return;
        }
        if (!value) {
            targetPending = false;
            teleport();
        }
        previousLocation.set(location);
        previousRotation.set(rotation);
        world.bodies.setMotionType(id, value ? EMotionType.Kinematic : EMotionType.Dynamic,
                EActivation.Activate);
        world.markActive(this);
        if (value) {
            // A kinematic body only moves when it is told to. As in Bullet, it
            // is at rest when it becomes dynamic again.
            linearVelocity.zero();
            angularVelocity.zero();
            world.bodies.setLinearAndAngularVelocity(id, 0f, 0f, 0f, 0f, 0f, 0f);
        } else {
            moving = false;
            world.bodies.setLinearAndAngularVelocity(id, linearVelocity.x, linearVelocity.y,
                    linearVelocity.z, angularVelocity.x, angularVelocity.y, angularVelocity.z);
        }
    }

    public boolean isContactResponse() {
        return contactResponse;
    }

    public void setContactResponse(boolean value) {
        if (contactResponse != value) {
            contactResponse = value;
            if (body != null) {
                world.bodies.setIsSensor(id, !value);
                world.bodies.invalidateContactCache(id);
                activate();
            }
        }
    }

    public Vector3f getGravity() {
        return gravity;
    }

    public void setGravity(Vector3f value) {
        gravity.set(value);
        if (body != null && !isStatic()) {
            world.bodies.setGravityFactor(id, world.updateGravity(this));
            activate();
        }
    }

    public float getFriction() {
        return friction;
    }

    public void setFriction(float value) {
        friction = value;
        if (body != null) {
            world.bodies.setFriction(id, value);
        }
    }

    public float getRestitution() {
        return restitution;
    }

    public void setRestitution(float value) {
        restitution = value;
        if (body != null) {
            world.bodies.setRestitution(id, value);
        }
    }

    public float getLinearDamping() {
        return linearDamping;
    }

    public float getAngularDamping() {
        return angularDamping;
    }

    public void setDamping(float linear, float angular) {
        linearDamping = linear;
        angularDamping = angular;
        updateDamping();
    }

    void updateDamping() {
        if (body != null && !isStatic()) {
            MotionProperties motion = body.getMotionProperties();
            motion.setLinearDamping(world.convertDamping(linearDamping));
            motion.setAngularDamping(world.convertDamping(angularDamping));
        }
    }

    public float getLinearSleepingThreshold() {
        return linearSleepingThreshold;
    }

    public float getAngularSleepingThreshold() {
        return angularSleepingThreshold;
    }

    public void setSleepingThresholds(float linear, float angular) {
        linearSleepingThreshold = linear;
        angularSleepingThreshold = angular;
        updateSleeping();
    }

    /**
     * Keeps the body awake all the time.
     *
     * @param value true to keep it awake, false to let it sleep
     */
    public void setNeverSleeps(boolean value) {
        neverSleeps = value;
        updateSleeping();
    }

    private void updateSleeping() {
        if (body != null && !isStatic()) {
            body.setAllowSleeping(canSleep());
            if (!canSleep()) {
                activate();
            }
        }
    }

    public float getAngularFactor() {
        return angularFactor;
    }

    public void setAngularFactor(float value) {
        if (angularFactor != value) {
            angularFactor = value;
            updateMassProperties();
            if (value == 0f && body != null && isDynamic()) {
                angularVelocity.zero();
                world.bodies.setAngularVelocity(id, 0f, 0f, 0f);
            }
        }
    }

    public float getCcdMotionThreshold() {
        return ccdMotionThreshold;
    }

    public void setCcdMotionThreshold(float value) {
        ccdMotionThreshold = value;
        if (body != null && !isStatic()) {
            world.bodies.setMotionQuality(id, value > 0f ? EMotionQuality.LinearCast : EMotionQuality.Discrete);
        }
    }
}
