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
import com.github.stephengold.joltjni.HingeConstraint;
import com.github.stephengold.joltjni.HingeConstraintSettings;
import com.github.stephengold.joltjni.SixDofConstraint;
import com.github.stephengold.joltjni.SixDofConstraintSettings;
import com.github.stephengold.joltjni.TwoBodyConstraint;
import com.github.stephengold.joltjni.enumerate.EAxis;
import com.github.stephengold.joltjni.enumerate.EConstraintSpace;
import com.github.stephengold.joltjni.enumerate.EMotorState;
import com.github.stephengold.joltjni.enumerate.ESwingType;
import com.jme3.bullet.objects.PhysicsRigidBody;
import com.jme3.bullet.util.Converter;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.io.IOException;

/**
 * <i>From bullet manual:</i><br>
 * Hinge constraint, or revolute joint restricts two additional angular degrees of freedom,
 * so the body can only rotate around one axis, the hinge axis.
 * This can be useful to represent doors or wheels rotating around one axis.
 * The user can specify limits and motor for the hinge.
 *
 * @author normenhansen
 */
public class HingeJoint extends PhysicsJoint {

    protected Vector3f axisA;
    protected Vector3f axisB;
    protected boolean angularOnly = false;
    protected float biasFactor = 0.3f;
    protected float relaxationFactor = 1.0f;
    protected float limitSoftness = 0.9f;
    private float lowerLimit = 1e30f;
    private float upperLimit = -1e30f;
    private boolean motorEnabled;
    private float motorTargetVelocity;
    private float maxMotorImpulse;
    private boolean motorChanged;
    private float motorTimeStep;

    /**
     * No-argument constructor needed by SavableClassUtil. Do not invoke
     * directly!
     */
    protected HingeJoint() {
    }

    /**
     * Creates a new HingeJoint
     *
     * @param nodeA the 1st body to be joined (not null, alias created)
     * @param nodeB the 2nd body to be joined (not null, alias created)
     * @param pivotA local translation of the joint connection point in node A
     * @param pivotB local translation of the joint connection point in node B
     * @param axisA the joint axis in A's local coordinates (unit vector, not
     * null, alias created)
     * @param axisB the joint axis in B's local coordinates (unit vector, not
     * null, alias created)
     */
    public HingeJoint(PhysicsRigidBody nodeA, PhysicsRigidBody nodeB, Vector3f pivotA, Vector3f pivotB,
            Vector3f axisA, Vector3f axisB) {
        super(nodeA, nodeB, pivotA, pivotB);
        this.axisA = axisA;
        this.axisB = axisB;
    }

    /**
     * Enable or disable this joint's motor.
     *
     * @param enable true to enable, false to disable
     * @param targetVelocity the desired target velocity
     * @param maxMotorImpulse the desired maximum rotational force
     */
    public void enableMotor(boolean enable, float targetVelocity, float maxMotorImpulse) {
        this.motorEnabled = enable;
        this.motorTargetVelocity = targetVelocity;
        this.maxMotorImpulse = maxMotorImpulse;
        motorChanged = true;
    }

    /**
     * Sets the limits of this joint.
     *
     * @param low the low limit in radians.
     * @param high the high limit in radians.
     */
    public void setLimit(float low, float high) {
        lowerLimit = low;
        upperLimit = high;
        invalidate();
    }

    /**
     * Sets the limits of this joint. The factors are settings of Bullet's
     * solver, which have no effect in this module.
     *
     * @param low the low limit in radians.
     * @param high the high limit in radians.
     * @param _softness the factor at which the velocity error correction starts
     * @param _biasFactor the magnitude of the position correction
     * @param _relaxationFactor the rate at which velocity errors are corrected
     */
    public void setLimit(float low, float high, float _softness, float _biasFactor, float _relaxationFactor) {
        biasFactor = _biasFactor;
        relaxationFactor = _relaxationFactor;
        limitSoftness = _softness;
        setLimit(low, high);
    }

    /**
     * Read the upper limit of the hinge angle.
     *
     * @return angle (in radians)
     */
    public float getUpperLimit() {
        return upperLimit;
    }

    /**
     * Read the lower limit of the hinge angle.
     *
     * @return angle (in radians)
     */
    public float getLowerLimit() {
        return lowerLimit;
    }

    /**
     * Alter whether this joint is angular only.
     *
     * @param angularOnly the desired setting (default=false)
     */
    public void setAngularOnly(boolean angularOnly) {
        this.angularOnly = angularOnly;
        invalidate();
    }

    /**
     * Read the hinge angle.
     *
     * @return angle (in radians)
     */
    public float getHingeAngle() {
        Vector3f referenceA = getReferenceA();
        Quaternion rotationA = nodeA.getPhysicsRotation();
        Vector3f axis = rotationA.mult(axisA);
        rotationA.mult(referenceA, referenceA);
        Vector3f referenceB = nodeB.getPhysicsRotation().mult(getReferenceB());
        // Bullet measures how far body A has turned relative to body B.
        return -FastMath.atan2(referenceA.cross(referenceB).dot(axis), referenceA.dot(referenceB));
    }

    /**
     * Returns a direction perpendicular to the axis.
     */
    private Vector3f getReferenceA() {
        Vector3f result = Math.abs(axisA.x) < 0.9f ? new Vector3f(1f, 0f, 0f) : new Vector3f(0f, 0f, 1f);
        Vector3f unitAxis = axisA.normalize();
        return result.subtractLocal(unitAxis.mult(result.dot(unitAxis))).normalizeLocal();
    }

    /**
     * Returns the same direction for the other body, turned along with the
     * axis.
     */
    private Vector3f getReferenceB() {
        Vector3f from = axisA.normalize();
        Vector3f to = axisB.normalize();
        Vector3f cross = from.cross(to);
        float dot = from.dot(to);
        Quaternion arc;
        if (dot < -0.99999f) { // any perpendicular axis will do
            arc = new Quaternion().fromAngleAxis(FastMath.PI, getReferenceA());
        } else {
            arc = new Quaternion(cross.x, cross.y, cross.z, 1f + dot).normalizeLocal();
        }
        return arc.mult(getReferenceA());
    }

    @Override
    protected TwoBodyConstraint createConstraint(Body nativeA, Body nativeB) {
        if (angularOnly) {
            return createAngularConstraint(nativeA, nativeB);
        }
        HingeConstraintSettings settings = new HingeConstraintSettings();
        settings.setSpace(EConstraintSpace.LocalToBodyCom);
        settings.setPoint1(JointFrames.toNative(nativeA, pivotA));
        settings.setPoint2(JointFrames.toNative(nativeB, pivotB));
        settings.setHingeAxis1(Converter.toVec3(axisA.normalize()));
        settings.setHingeAxis2(Converter.toVec3(axisB.normalize()));
        Vector3f normalA = getReferenceA();
        if (lowerLimit <= upperLimit && upperLimit - lowerLimit < FastMath.TWO_PI) {
            // Jolt measures the angle in the opposite direction, and its limits
            // must include 0.
            float min = -upperLimit;
            float max = -lowerLimit;
            if (min > 0f || max < 0f || min < -FastMath.PI || max > FastMath.PI) {
                float middle = 0.5f * (min + max);
                normalA = new Quaternion().fromAngleAxis(middle, axisA).mult(normalA);
                min -= middle;
                max -= middle;
            }
            settings.setLimitsMin(min);
            settings.setLimitsMax(max);
        }
        settings.setNormalAxis1(Converter.toVec3(normalA));
        settings.setNormalAxis2(Converter.toVec3(getReferenceB()));
        motorChanged = true;
        return settings.create(nativeA, nativeB);
    }

    /**
     * Creates a joint that lets the bodies move apart, but keeps their axes
     * parallel.
     */
    private TwoBodyConstraint createAngularConstraint(Body nativeA, Body nativeB) {
        SixDofConstraintSettings settings = JointFrames.sixDof(
                nativeA, pivotA, createFrame(axisA, getReferenceA()),
                nativeB, pivotB, createFrame(axisB, getReferenceB()), ESwingType.Pyramid);
        JointFrames.limitRotation(settings, EAxis.RotationX, -upperLimit, -lowerLimit);
        settings.makeFixedAxis(EAxis.RotationY);
        settings.makeFixedAxis(EAxis.RotationZ);
        motorChanged = true;
        return settings.create(nativeA, nativeB);
    }

    private static Matrix3f createFrame(Vector3f axis, Vector3f reference) {
        Vector3f unitAxis = axis.normalize();
        Matrix3f result = new Matrix3f();
        result.fromAxes(unitAxis, reference, unitAxis.cross(reference));
        return result;
    }

    @Override
    protected void preStep(TwoBodyConstraint constraint, float timeStep) {
        if (motorChanged || timeStep != motorTimeStep) {
            motorChanged = false;
            motorTimeStep = timeStep;
            // Bullet limits the impulse per step rather than the torque.
            float maxTorque = JointFrames.MOTOR_STRENGTH * maxMotorImpulse / timeStep;
            EMotorState state = motorEnabled ? EMotorState.Velocity : EMotorState.Off;
            if (constraint instanceof SixDofConstraint) {
                SixDofConstraint sixDof = (SixDofConstraint) constraint;
                sixDof.getMotorSettings(EAxis.RotationX).setTorqueLimit(maxTorque);
                sixDof.setTargetAngularVelocityCs(-motorTargetVelocity, 0f, 0f);
                sixDof.setMotorState(EAxis.RotationX, state);
            } else {
                HingeConstraint hinge = (HingeConstraint) constraint;
                hinge.getMotorSettings().setTorqueLimit(maxTorque);
                hinge.setTargetAngularVelocity(-motorTargetVelocity);
                hinge.setMotorState(state);
            }
            if (motorEnabled) {
                nodeA.activate();
                nodeB.activate();
            }
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(axisA, "axisA", new Vector3f());
        capsule.write(axisB, "axisB", new Vector3f());

        capsule.write(angularOnly, "angularOnly", false);

        capsule.write(lowerLimit, "lowerLimit", 1e30f);
        capsule.write(upperLimit, "upperLimit", -1e30f);

        capsule.write(biasFactor, "biasFactor", 0.3f);
        capsule.write(relaxationFactor, "relaxationFactor", 1f);
        capsule.write(limitSoftness, "limitSoftness", 0.9f);

        capsule.write(motorEnabled, "enableAngularMotor", false);
        capsule.write(motorTargetVelocity, "targetVelocity", 0.0f);
        capsule.write(maxMotorImpulse, "maxMotorImpulse", 0.0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        this.axisA = (Vector3f) capsule.readSavable("axisA", new Vector3f());
        this.axisB = (Vector3f) capsule.readSavable("axisB", new Vector3f());

        this.angularOnly = capsule.readBoolean("angularOnly", false);
        this.lowerLimit = capsule.readFloat("lowerLimit", 1e30f);
        this.upperLimit = capsule.readFloat("upperLimit", -1e30f);

        this.biasFactor = capsule.readFloat("biasFactor", 0.3f);
        this.relaxationFactor = capsule.readFloat("relaxationFactor", 1f);
        this.limitSoftness = capsule.readFloat("limitSoftness", 0.9f);

        this.motorEnabled = capsule.readBoolean("enableAngularMotor", false);
        this.motorTargetVelocity = capsule.readFloat("targetVelocity", 0.0f);
        this.maxMotorImpulse = capsule.readFloat("maxMotorImpulse", 0.0f);
    }
}
