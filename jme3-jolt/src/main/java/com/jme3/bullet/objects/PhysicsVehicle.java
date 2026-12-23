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

import com.jme3.bullet.PhysicsSpace;
import com.jme3.bullet.collision.PhysicsCollisionObject;
import com.jme3.bullet.collision.shapes.CollisionShape;
import com.jme3.bullet.jolt.JoltBody;
import com.jme3.bullet.jolt.JoltQueries;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * <p>PhysicsVehicleNode - Special PhysicsNode that implements vehicle functions</p>
 * <p>
 * <i>From bullet manual:</i><br>
 * For most vehicle simulations, it is recommended to use the simplified Bullet
 * vehicle model as provided in btRaycastVehicle. Instead of simulation each wheel
 * and chassis as separate rigid bodies, connected by constraints, it uses a simplified model.
 * This simplified model has many benefits, and is widely used in commercial driving games.<br>
 * The entire vehicle is represented as a single rigid body, the chassis.
 * The collision detection of the wheels is approximated by ray casts,
 * and the tire friction is a basic anisotropic friction model.
 * </p>
 * @author normenhansen
 */
public class PhysicsVehicle extends PhysicsRigidBody {

    protected ArrayList<VehicleWheel> wheels = new ArrayList<>();
    protected PhysicsSpace physicsSpace;
    // settings for new wheels
    private float frictionSlip = 10.5f;
    private float maxSuspensionTravelCm = 500f;
    private float maxSuspensionForce = 6000f;
    private float suspensionCompression = 0.83f;
    private float suspensionDamping = 0.88f;
    private float suspensionStiffness = 5.88f;
    private float currentSpeedKmHour;

    protected PhysicsVehicle() {
    }

    public PhysicsVehicle(CollisionShape shape) {
        super(shape);
    }

    public PhysicsVehicle(CollisionShape shape, float mass) {
        super(shape, mass);
    }

    /**
     * used internally
     */
    public void updateWheels() {
        for (VehicleWheel wheel : wheels) {
            wheel.updateWorldTransform(motionState.getWorldLocation(), motionState.getWorldRotationQuat());
        }
    }

    /**
     * used internally
     */
    public void applyWheelTransforms() {
        if (wheels != null) {
            for (int i = 0; i < wheels.size(); i++) {
                wheels.get(i).applyWheelTransform();
            }
        }
    }

    @Override
    protected void postRebuild() {
        super.postRebuild();
        getJoltBody().setNeverSleeps(true);
        motionState.setVehicle(this);
    }

    /**
     * Used internally, creates the actual vehicle constraint when vehicle is
     * added to physics space.
     *
     * @param space which space
     */
    public void createVehicle(PhysicsSpace space) {
        physicsSpace = space;
    }

    /**
     * Add a wheel to this vehicle
     * @param connectionPoint The starting point of the ray, where the suspension connects to the chassis (chassis space)
     * @param direction the direction of the wheel (should be -Y / 0,-1,0 for a normal car)
     * @param axle The axis of the wheel, pointing right in vehicle direction (should be -X / -1,0,0 for a normal car)
     * @param suspensionRestLength The current length of the suspension (metres)
     * @param wheelRadius the wheel radius
     * @param isFrontWheel sets if this wheel is a front wheel (steering)
     * @return the PhysicsVehicleWheel object to get/set infos on the wheel
     */
    public VehicleWheel addWheel(Vector3f connectionPoint, Vector3f direction, Vector3f axle, float suspensionRestLength, float wheelRadius, boolean isFrontWheel) {
        return addWheel(null, connectionPoint, direction, axle, suspensionRestLength, wheelRadius, isFrontWheel);
    }

    /**
     * Add a wheel to this vehicle
     * @param spat the wheel Geometry
     * @param connectionPoint The starting point of the ray, where the suspension connects to the chassis (chassis space)
     * @param direction the direction of the wheel (should be -Y / 0,-1,0 for a normal car)
     * @param axle The axis of the wheel, pointing right in vehicle direction (should be -X / -1,0,0 for a normal car)
     * @param suspensionRestLength The current length of the suspension (metres)
     * @param wheelRadius the wheel radius
     * @param isFrontWheel sets if this wheel is a front wheel (steering)
     * @return the PhysicsVehicleWheel object to get/set infos on the wheel
     */
    public VehicleWheel addWheel(Spatial spat, Vector3f connectionPoint, Vector3f direction, Vector3f axle, float suspensionRestLength, float wheelRadius, boolean isFrontWheel) {
        VehicleWheel wheel;
        if (spat == null) {
            wheel = new VehicleWheel(connectionPoint, direction, axle, suspensionRestLength, wheelRadius, isFrontWheel);
        } else {
            wheel = new VehicleWheel(spat, connectionPoint, direction, axle, suspensionRestLength, wheelRadius, isFrontWheel);
        }
        wheel.setFrictionSlip(frictionSlip);
        wheel.setMaxSuspensionTravelCm(maxSuspensionTravelCm);
        wheel.setSuspensionStiffness(suspensionStiffness);
        wheel.setWheelsDampingCompression(suspensionCompression);
        wheel.setWheelsDampingRelaxation(suspensionDamping);
        wheel.setMaxSuspensionForce(maxSuspensionForce);
        wheels.add(wheel);
        return wheel;
    }

    /**
     * This rebuilds the vehicle as there is no way in bullet to remove a wheel.
     *
     * @param wheel the index of the wheel to remove (&ge;0, &lt;count)
     */
    public void removeWheel(int wheel) {
        wheels.remove(wheel);
        rebuildRigidBody();
    }

    /**
     * You can get access to the single wheels via this method.
     * @param wheel the wheel index
     * @return the WheelInfo of the selected wheel
     */
    public VehicleWheel getWheel(int wheel) {
        return wheels.get(wheel);
    }

    public int getNumWheels() {
        return wheels.size();
    }

    /**
     * @return the frictionSlip
     */
    public float getFrictionSlip() {
        return frictionSlip;
    }

    /**
     * Use before adding wheels, this is the default used when adding wheels.
     * After adding the wheel, use direct wheel access.<br>
     * The coefficient of friction between the tyre and the ground.
     * Should be about 0.8 for realistic cars, but can be increased for better handling.
     * Set large (10000.0) for kart racers.
     * @param frictionSlip the frictionSlip to set
     */
    public void setFrictionSlip(float frictionSlip) {
        this.frictionSlip = frictionSlip;
    }

    /**
     * The coefficient of friction between the tyre and the ground.
     * Should be about 0.8 for realistic cars, but can be increased for better handling.
     * Set large (10000.0) for kart racers.
     *
     * @param wheel the index of the wheel to modify (&ge;0, &lt;count)
     * @param frictionSlip the desired coefficient of friction between tyre and
     * ground (0.8&rarr;realistic car, 10000&rarr;kart racer, default=10.5)
     */
    public void setFrictionSlip(int wheel, float frictionSlip) {
        wheels.get(wheel).setFrictionSlip(frictionSlip);
    }

    /**
     * Reduces the rolling torque applied from the wheels that cause the vehicle to roll over.
     * This is a bit of a hack, but it's quite effective. 0.0 = no roll, 1.0 = physical behaviour.
     * If m_frictionSlip is too high, you'll need to reduce this to stop the vehicle rolling over.
     * You should also try lowering the vehicle's centre of mass
     *
     * @param wheel the index of the wheel to modify (&ge;0, &lt;count)
     * @param rollInfluence the desired roll-influence factor (0&rarr;no roll
     * torque, 1&rarr;realistic behavior, default=1)
     */
    public void setRollInfluence(int wheel, float rollInfluence) {
        wheels.get(wheel).setRollInfluence(rollInfluence);
    }

    /**
     * @return the maxSuspensionTravelCm
     */
    public float getMaxSuspensionTravelCm() {
        return maxSuspensionTravelCm;
    }

    /**
     * Use before adding wheels, this is the default used when adding wheels.
     * After adding the wheel, use direct wheel access.<br>
     * The maximum distance the suspension can be compressed (centimetres)
     * @param maxSuspensionTravelCm the maxSuspensionTravelCm to set
     */
    public void setMaxSuspensionTravelCm(float maxSuspensionTravelCm) {
        this.maxSuspensionTravelCm = maxSuspensionTravelCm;
    }

    /**
     * The maximum distance the suspension can be compressed (centimetres)
     *
     * @param wheel the index of the wheel to modify (&ge;0, &lt;count)
     * @param maxSuspensionTravelCm the desired maximum amount a suspension can
     * be compressed or expanded, relative to its rest length (in hundredths of
     * a physics-space unit, default=500)
     */
    public void setMaxSuspensionTravelCm(int wheel, float maxSuspensionTravelCm) {
        wheels.get(wheel).setMaxSuspensionTravelCm(maxSuspensionTravelCm);
    }

    public float getMaxSuspensionForce() {
        return maxSuspensionForce;
    }

    /**
     * This value caps the maximum suspension force, raise this above the default 6000 if your suspension cannot
     * handle the weight of your vehicle.
     *
     * @param maxSuspensionForce the desired maximum force per wheel
     * (default=6000)
     */
    public void setMaxSuspensionForce(float maxSuspensionForce) {
        this.maxSuspensionForce = maxSuspensionForce;
    }

    /**
     * This value caps the maximum suspension force, raise this above the default 6000 if your suspension cannot
     * handle the weight of your vehicle.
     *
     * @param wheel the index of the wheel to modify (&ge;0, &lt;count)
     * @param maxSuspensionForce the desired maximum force per wheel
     * (default=6000)
     */
    public void setMaxSuspensionForce(int wheel, float maxSuspensionForce) {
        wheels.get(wheel).setMaxSuspensionForce(maxSuspensionForce);
    }

    /**
     * @return the suspensionCompression
     */
    public float getSuspensionCompression() {
        return suspensionCompression;
    }

    /**
     * Use before adding wheels, this is the default used when adding wheels.
     * After adding the wheel, use direct wheel access.<br>
     * The damping coefficient for when the suspension is compressed.
     * Set to k * 2.0 * FastMath.sqrt(m_suspensionStiffness) so k is proportional to critical damping.<br>
     * k = 0.0 undamped/bouncy, k = 1.0 critical damping<br>
     * 0.1 to 0.3 are good values
     * @param suspensionCompression the suspensionCompression to set
     */
    public void setSuspensionCompression(float suspensionCompression) {
        this.suspensionCompression = suspensionCompression;
    }

    /**
     * The damping coefficient for when the suspension is compressed.
     * Set to k * 2.0 * FastMath.sqrt(m_suspensionStiffness) so k is proportional to critical damping.<br>
     * k = 0.0 undamped/bouncy, k = 1.0 critical damping<br>
     * 0.1 to 0.3 are good values
     *
     * @param wheel the index of the wheel to modify (&ge;0, &lt;count)
     * @param suspensionCompression the desired damping coefficient
     * (default=4.4)
     */
    public void setSuspensionCompression(int wheel, float suspensionCompression) {
        wheels.get(wheel).setWheelsDampingCompression(suspensionCompression);
    }

    /**
     * @return the suspensionDamping
     */
    public float getSuspensionDamping() {
        return suspensionDamping;
    }

    /**
     * Use before adding wheels, this is the default used when adding wheels.
     * After adding the wheel, use direct wheel access.<br>
     * The damping coefficient for when the suspension is expanding.
     * See the comments for setSuspensionCompression for how to set k.
     * @param suspensionDamping the suspensionDamping to set
     */
    public void setSuspensionDamping(float suspensionDamping) {
        this.suspensionDamping = suspensionDamping;
    }

    /**
     * The damping coefficient for when the suspension is expanding.
     * See the comments for setSuspensionCompression for how to set k.
     *
     * @param wheel the index of the wheel to modify (&ge;0, &lt;count)
     * @param suspensionDamping the desired damping coefficient (default=2.3)
     */
    public void setSuspensionDamping(int wheel, float suspensionDamping) {
        wheels.get(wheel).setWheelsDampingRelaxation(suspensionDamping);
    }

    /**
     * @return the suspensionStiffness
     */
    public float getSuspensionStiffness() {
        return suspensionStiffness;
    }

    /**
     * Use before adding wheels, this is the default used when adding wheels.
     * After adding the wheel, use direct wheel access.<br>
     * The stiffness constant for the suspension.  10.0 - Off-road buggy, 50.0 - Sports car, 200.0 - F1 Car
     *
     * @param suspensionStiffness the desired stiffness coefficient
     * (10&rarr;off-road buggy, 50&rarr;sports car, 200&rarr;Formula-1 race car,
     * default=5.88)
     */
    public void setSuspensionStiffness(float suspensionStiffness) {
        this.suspensionStiffness = suspensionStiffness;
    }

    /**
     * The stiffness constant for the suspension.  10.0 - Off-road buggy, 50.0 - Sports car, 200.0 - F1 Car
     *
     * @param wheel the index of the wheel to modify (&ge;0, &lt;count)
     * @param suspensionStiffness the desired stiffness coefficient
     * (10&rarr;off-road buggy, 50&rarr;sports car, 200&rarr;Formula-1 race car,
     * default=5.88)
     */
    public void setSuspensionStiffness(int wheel, float suspensionStiffness) {
        wheels.get(wheel).setSuspensionStiffness(suspensionStiffness);
    }

    /**
     * Reset the suspension
     */
    public void resetSuspension() {
        for (VehicleWheel wheel : wheels) {
            wheel.resetSuspension();
        }
    }

    /**
     * Apply the given engine force to all wheels, works continuously
     * @param force the force
     */
    public void accelerate(float force) {
        for (int i = 0; i < wheels.size(); i++) {
            wheels.get(i).engineForce = force;
        }
    }

    /**
     * Apply the given engine force, works continuously
     * @param wheel the wheel to apply the force on
     * @param force the force
     */
    public void accelerate(int wheel, float force) {
        wheels.get(wheel).engineForce = force;
    }

    /**
     * Set the given steering value to all front wheels (0 = forward)
     * @param value the steering angle of the front wheels (Pi = 360deg)
     */
    public void steer(float value) {
        for (int i = 0; i < wheels.size(); i++) {
            if (getWheel(i).isFrontWheel()) {
                wheels.get(i).steering = value;
            }
        }
    }

    /**
     * Set the given steering value to the given wheel (0 = forward)
     * @param wheel the wheel to set the steering on
     * @param value the steering angle of the front wheels (Pi = 360deg)
     */
    public void steer(int wheel, float value) {
        wheels.get(wheel).steering = value;
    }

    /**
     * Apply the given brake force to all wheels, works continuously
     * @param force the force
     */
    public void brake(float force) {
        for (int i = 0; i < wheels.size(); i++) {
            wheels.get(i).brake = force;
        }
    }

    /**
     * Apply the given brake force, works continuously
     * @param wheel the wheel to apply the force on
     * @param force the force
     */
    public void brake(int wheel, float force) {
        wheels.get(wheel).brake = force;
    }

    /**
     * Get the current speed of the vehicle in km/h
     * @return the speed
     */
    public float getCurrentVehicleSpeedKmHour() {
        return currentSpeedKmHour;
    }

    /**
     * Get the current forward vector of the vehicle in world coordinates
     * @param vector The object to write the forward vector values to.
     * Passing null will cause a new {@link Vector3f} to be created.
     * @return The forward vector
     */
    public Vector3f getForwardVector(Vector3f vector) {
        if (vector == null) {
            vector = new Vector3f();
        }
        return getJoltBody().getRotation().mult(Vector3f.UNIT_Z, vector);
    }

    /**
     * used internally
     *
     * @return the address of the native body, or 0 while it doesn't exist
     */
    public long getVehicleId() {
        return getObjectId();
    }

    @Override
    public void destroy() {
        super.destroy();
    }

    @Override
    @SuppressWarnings("unchecked")
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        frictionSlip = capsule.readFloat("frictionSlip", 10.5f);
        maxSuspensionTravelCm = capsule.readFloat("maxSuspensionTravelCm", 500f);
        maxSuspensionForce = capsule.readFloat("maxSuspensionForce", 6000f);
        suspensionCompression = capsule.readFloat("suspensionCompression", 0.83f);
        suspensionDamping = capsule.readFloat("suspensionDamping", 0.88f);
        suspensionStiffness = capsule.readFloat("suspensionStiffness", 5.88f);
        wheels = capsule.readSavableArrayList("wheelsList", new ArrayList<VehicleWheel>());
        motionState.setVehicle(this);
        super.read(im);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(frictionSlip, "frictionSlip", 10.5f);
        capsule.write(maxSuspensionTravelCm, "maxSuspensionTravelCm", 500f);
        capsule.write(maxSuspensionForce, "maxSuspensionForce", 6000f);
        capsule.write(suspensionCompression, "suspensionCompression", 0.83f);
        capsule.write(suspensionDamping, "suspensionDamping", 0.88f);
        capsule.write(suspensionStiffness, "suspensionStiffness", 5.88f);
        capsule.writeSavableArrayList(wheels, "wheelsList", new ArrayList<VehicleWheel>());
        super.write(ex);
    }

    // *************************************************************************
    // The simulation of the wheels follows the raycast vehicle of the Bullet
    // physics library by Erwin Coumans, http://bulletphysics.com, so that
    // vehicles handle the same as in jme3-jbullet.

    /**
     * Used internally: moves the wheels and applies their forces to the vehicle.
     *
     * @param queries finds the ground (not null)
     * @param timeStep the duration of the simulation step (in seconds, &gt;0)
     */
    public void simulate(JoltQueries queries, float timeStep) {
        JoltBody chassis = getJoltBody();
        Vector3f center = chassis.getLocation();
        Quaternion rotation = chassis.getRotation();
        Vector3f forward = rotation.mult(Vector3f.UNIT_Z);
        Vector3f velocity = chassis.getLinearVelocity();
        currentSpeedKmHour = 3.6f * velocity.length();
        if (forward.dot(velocity) < 0f) {
            currentSpeedKmHour = -currentSpeedKmHour;
        }

        for (VehicleWheel wheel : wheels) {
            findGround(queries, wheel, center, rotation);
        }
        boolean dynamic = mass > 0f && !kinematic;
        for (VehicleWheel wheel : wheels) {
            wheel.suspensionForce = 0f;
            if (wheel.groundObject != null && dynamic) {
                float damping = wheel.suspensionVelocity < 0f
                        ? wheel.getWheelsDampingCompression() : wheel.getWheelsDampingRelaxation();
                float force = wheel.getSuspensionStiffness()
                        * (wheel.getRestLength() - wheel.suspensionLength) * wheel.clippedInverse
                        - damping * wheel.suspensionVelocity;
                wheel.suspensionForce = Math.max(0f, force * mass);
                float applied = Math.min(wheel.suspensionForce, wheel.getMaxSuspensionForce());
                applyWheelImpulse(chassis, wheel.contactPoint.subtract(center),
                        wheel.contactNormal, applied * timeStep);
            }
        }
        if (dynamic) {
            applyFriction(chassis, center, rotation, timeStep);
            chassis.flushVelocities();
        }

        Vector3f pointVelocity = new Vector3f();
        for (VehicleWheel wheel : wheels) {
            if (wheel.groundObject != null) {
                Vector3f offset = rotation.mult(wheel.getLocation());
                chassis.getPointVelocity(offset, pointVelocity);
                Vector3f normal = wheel.contactNormal;
                Vector3f along = forward.subtract(normal.mult(forward.dot(normal)));
                wheel.deltaRotation = along.dot(pointVelocity) * timeStep / wheel.getRadius();
            }
            wheel.rotation = FastMath.normalize(wheel.rotation + wheel.deltaRotation,
                    -FastMath.PI, FastMath.PI);
            wheel.deltaRotation *= 0.99f; // for wheels in the air
        }
    }

    private void findGround(JoltQueries queries, VehicleWheel wheel, Vector3f center, Quaternion rotation) {
        JoltBody chassis = getJoltBody();
        Vector3f start = rotation.mult(wheel.getLocation()).addLocal(center);
        Vector3f direction = rotation.mult(wheel.getDirection());
        float length = wheel.getRestLength() + wheel.getRadius();
        Vector3f end = start.add(direction.mult(length));

        wheel.groundObject = null;
        List<JoltQueries.Hit> hits = queries.castRay(start, end, chassis);
        for (JoltQueries.Hit hit : hits) {
            PhysicsCollisionObject object = hit.body.getOwner();
            if (!(object instanceof PhysicsRigidBody) || !hit.body.isContactResponse()) {
                continue;
            }
            wheel.groundObject = object;
            wheel.contactPoint.interpolateLocal(start, end, hit.fraction);
            wheel.contactNormal.set(hit.normal);
            float travel = 0.01f * wheel.getMaxSuspensionTravelCm();
            wheel.suspensionLength = FastMath.clamp(length * hit.fraction - wheel.getRadius(),
                    wheel.getRestLength() - travel, wheel.getRestLength() + travel);

            float slope = hit.normal.dot(direction);
            if (slope >= -0.1f) {
                wheel.suspensionVelocity = 0f;
                wheel.clippedInverse = 10f;
            } else {
                Vector3f velocity = chassis.getPointVelocity(
                        wheel.contactPoint.subtract(center), new Vector3f());
                wheel.clippedInverse = -1f / slope;
                wheel.suspensionVelocity = hit.normal.dot(velocity) * wheel.clippedInverse;
            }
            return;
        }

        // It hangs in the air.
        wheel.contactPoint.set(end);
        wheel.contactNormal.set(direction).negateLocal();
        wheel.suspensionLength = wheel.getRestLength();
        wheel.suspensionVelocity = 0f;
        wheel.clippedInverse = 1f;
    }

    private void applyFriction(JoltBody chassis, Vector3f center, Quaternion rotation, float timeStep) {
        int numWheels = wheels.size();
        Vector3f[] sideways = new Vector3f[numWheels];
        Vector3f[] along = new Vector3f[numWheels];
        float[] sideImpulses = new float[numWheels];
        float[] alongImpulses = new float[numWheels];
        Vector3f velocity = new Vector3f();
        boolean sliding = false;

        // Find all impulses first, since they must not depend on each other.
        for (int i = 0; i < numWheels; ++i) {
            VehicleWheel wheel = wheels.get(i);
            wheel.skidInfo = 1f;
            if (wheel.groundObject == null) {
                wheel.skidInfo = 0f;
                continue;
            }
            Vector3f normal = wheel.contactNormal;
            Vector3f offset = wheel.contactPoint.subtract(center);
            chassis.getPointVelocity(offset, velocity);

            Vector3f side = getSteeredAxle(wheel, rotation);
            side.subtractLocal(normal.mult(side.dot(normal))).normalizeLocal();
            Vector3f ahead = normal.cross(side).normalizeLocal();
            sideways[i] = side;
            along[i] = ahead;
            sideImpulses[i] = -0.2f * side.dot(velocity) / chassis.getImpulseResponse(offset, side);

            float impulse;
            if (wheel.engineForce != 0f) {
                impulse = wheel.engineForce * timeStep;
            } else {
                impulse = -ahead.dot(velocity) / chassis.getImpulseResponse(offset, ahead);
                impulse = FastMath.clamp(impulse, -wheel.brake, wheel.brake);
            }
            alongImpulses[i] = impulse;

            float maxImpulse = wheel.suspensionForce * timeStep * wheel.getFrictionSlip();
            float wanted = FastMath.sqrt(FastMath.sqr(0.5f * impulse) + FastMath.sqr(sideImpulses[i]));
            if (wanted > maxImpulse) {
                sliding = true;
                wheel.skidInfo *= maxImpulse / wanted;
            }
        }

        Vector3f up = rotation.mult(Vector3f.UNIT_Y);
        for (int i = 0; i < numWheels; ++i) {
            VehicleWheel wheel = wheels.get(i);
            if (wheel.groundObject == null) {
                continue;
            }
            if (sliding && sideImpulses[i] != 0f && wheel.skidInfo < 1f) {
                alongImpulses[i] *= wheel.skidInfo;
                sideImpulses[i] *= wheel.skidInfo;
            }
            Vector3f offset = wheel.contactPoint.subtract(center);
            if (alongImpulses[i] != 0f) {
                applyWheelImpulse(chassis, offset, along[i], alongImpulses[i]);
            }
            if (sideImpulses[i] != 0f) {
                // The roll influence reduces the leverage of the wheel.
                float height = up.dot(offset) * (1f - wheel.getRollInfluence());
                offset.subtractLocal(up.mult(height));
                applyWheelImpulse(chassis, offset, sideways[i], sideImpulses[i]);
            }
        }
    }

    private static Vector3f getSteeredAxle(VehicleWheel wheel, Quaternion rotation) {
        Vector3f up = rotation.mult(wheel.getDirection()).negateLocal();
        Vector3f axle = rotation.mult(wheel.getAxle());
        return new Quaternion().fromAngleAxis(wheel.steering, up).mult(axle);
    }

    private static void applyWheelImpulse(JoltBody chassis, Vector3f offset, Vector3f direction, float size) {
        Vector3f impulse = direction.mult(size);
        chassis.changeVelocity(impulse, offset.cross(impulse));
    }
}
