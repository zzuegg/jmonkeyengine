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
import com.github.stephengold.joltjni.SixDofConstraint;
import com.github.stephengold.joltjni.SixDofConstraintSettings;
import com.github.stephengold.joltjni.TwoBodyConstraint;
import com.github.stephengold.joltjni.enumerate.EMotorState;
import com.github.stephengold.joltjni.enumerate.ESwingType;
import com.jme3.bullet.joints.motors.RotationalLimitMotor;
import com.jme3.bullet.joints.motors.TranslationalLimitMotor;
import com.jme3.bullet.objects.PhysicsRigidBody;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector3f;
import java.io.IOException;

/**
 * <i>From bullet manual:</i><br>
 * This generic constraint can emulate a variety of standard constraints,
 * by configuring each of the 6 degrees of freedom (dof).
 * The first 3 dof axis are linear axis, which represent translation of rigidbodies,
 * and the latter 3 dof axis represent the angular motion. Each axis can be either locked,
 * free or limited. On construction of a new btGeneric6DofConstraint, all axis are locked.
 * Afterwards the axis can be reconfigured. Note that several combinations that
 * include free and/or limited angular degrees of freedom are undefined.
 *
 * @author normenhansen
 */
public class SixDofJoint extends PhysicsJoint {

    private Matrix3f rotA = new Matrix3f();
    private Matrix3f rotB = new Matrix3f();
    private boolean useLinearReferenceFrameA = true;
    private final RotationalLimitMotor[] rotationalMotors = new RotationalLimitMotor[3];
    private final TranslationalLimitMotor translationalMotor = new TranslationalLimitMotor(this::invalidate);
    private final Vector3f angularUpperLimit = new Vector3f(Vector3f.POSITIVE_INFINITY);
    private final Vector3f angularLowerLimit = new Vector3f(Vector3f.NEGATIVE_INFINITY);
    private final Vector3f linearUpperLimit = new Vector3f(Vector3f.POSITIVE_INFINITY);
    private final Vector3f linearLowerLimit = new Vector3f(Vector3f.NEGATIVE_INFINITY);
    private boolean motorsChanged;
    private boolean inFrameA;

    /**
     * No-argument constructor needed by SavableClassUtil. Do not invoke
     * directly!
     */
    protected SixDofJoint() {
        createMotors();
    }

    /**
     * @param nodeA the 1st body to be joined (not null, alias created)
     * @param nodeB the 2nd body to be joined (not null, alias created)
     * @param pivotA local translation of the joint connection point in node A
     * @param pivotB local translation of the joint connection point in node B
     * @param rotA the joint orientation in A's local coordinates (rotation
     * matrix, not null, unaffected)
     * @param rotB the joint orientation in B's local coordinates (rotation
     * matrix, not null, unaffected)
     * @param useLinearReferenceFrameA true&rarr;use A's node as reference for
     * the linear limits, false&rarr;use B's
     */
    public SixDofJoint(PhysicsRigidBody nodeA, PhysicsRigidBody nodeB, Vector3f pivotA, Vector3f pivotB,
            Matrix3f rotA, Matrix3f rotB, boolean useLinearReferenceFrameA) {
        super(nodeA, nodeB, pivotA, pivotB);
        this.rotA.set(rotA);
        this.rotB.set(rotB);
        this.useLinearReferenceFrameA = useLinearReferenceFrameA;
        createMotors();
    }

    /**
     * @param nodeA the 1st body to be joined (not null, alias created)
     * @param nodeB the 2nd body to be joined (not null, alias created)
     * @param pivotA local translation of the joint connection point in node A
     * @param pivotB local translation of the joint connection point in node B
     * @param useLinearReferenceFrameA true&rarr;use A's node as reference for
     * the linear limits, false&rarr;use B's
     */
    public SixDofJoint(PhysicsRigidBody nodeA, PhysicsRigidBody nodeB, Vector3f pivotA, Vector3f pivotB,
            boolean useLinearReferenceFrameA) {
        this(nodeA, nodeB, pivotA, pivotB, new Matrix3f(), new Matrix3f(), useLinearReferenceFrameA);
    }

    private void createMotors() {
        for (int i = 0; i < 3; i++) {
            rotationalMotors[i] = new RotationalLimitMotor(this::invalidate, this::changeMotors);
        }
    }

    private void changeMotors() {
        motorsChanged = true;
    }

    /**
     * returns the TranslationalLimitMotor of this 6DofJoint which allows
     * manipulating the translational axis
     *
     * @return the TranslationalLimitMotor
     */
    public TranslationalLimitMotor getTranslationalLimitMotor() {
        return translationalMotor;
    }

    /**
     * returns one of the three RotationalLimitMotors of this 6DofJoint which
     * allow manipulating the rotational axes
     *
     * @param index the index of the RotationalLimitMotor
     * @return the RotationalLimitMotor at the given index
     */
    public RotationalLimitMotor getRotationalLimitMotor(int index) {
        return rotationalMotors[index];
    }

    /**
     * Alter the joint's upper limits for translation of all 3 axes.
     *
     * @param vector the desired upper limits (not null, unaffected)
     */
    public void setLinearUpperLimit(Vector3f vector) {
        linearUpperLimit.set(vector);
        translationalMotor.setUpperLimit(vector);
    }

    /**
     * Alter the joint's lower limits for translation of all 3 axes.
     *
     * @param vector the desired lower limits (not null, unaffected)
     */
    public void setLinearLowerLimit(Vector3f vector) {
        linearLowerLimit.set(vector);
        translationalMotor.setLowerLimit(vector);
    }

    /**
     * Alter the joint's upper limits for rotation of all 3 axes.
     *
     * @param vector the desired upper limits (in radians, not null, unaffected)
     */
    public void setAngularUpperLimit(Vector3f vector) {
        angularUpperLimit.set(vector);
        for (int i = 0; i < 3; ++i) {
            rotationalMotors[i].setHiLimit(vector.get(i));
        }
    }

    /**
     * Alter the joint's lower limits for rotation of all 3 axes.
     *
     * @param vector the desired lower limits (in radians, not null, unaffected)
     */
    public void setAngularLowerLimit(Vector3f vector) {
        angularLowerLimit.set(vector);
        for (int i = 0; i < 3; ++i) {
            rotationalMotors[i].setLoLimit(vector.get(i));
        }
    }

    /**
     * Tests whether it matters which body the linear axes belong to. The native
     * engine is more stable with those of A, which is usually the heavier body.
     */
    private boolean isFrameRelevant() {
        Vector3f lower = translationalMotor.getLowerLimit();
        Vector3f upper = translationalMotor.getUpperLimit();
        boolean locked = lower.equals(Vector3f.ZERO) && upper.equals(Vector3f.ZERO);
        boolean free = lower.x > upper.x && lower.y > upper.y && lower.z > upper.z;
        boolean canTurn = false;
        for (RotationalLimitMotor motor : rotationalMotors) {
            canTurn = canTurn || motor.getLoLimit() != 0f || motor.getHiLimit() != 0f;
        }
        return canTurn && !locked && !free;
    }

    @Override
    protected TwoBodyConstraint createConstraint(Body nativeA, Body nativeB) {
        // The linear axes belong to the first native body.
        SixDofConstraintSettings settings;
        inFrameA = useLinearReferenceFrameA || !isFrameRelevant();
        if (inFrameA) {
            settings = JointFrames.sixDof(nativeA, pivotA, rotA, nativeB, pivotB, rotB, ESwingType.Pyramid);
        } else {
            settings = JointFrames.sixDof(nativeB, pivotB, rotB, nativeA, pivotA, rotA, ESwingType.Pyramid);
        }
        Vector3f lower = translationalMotor.getLowerLimit();
        Vector3f upper = translationalMotor.getUpperLimit();
        for (int i = 0; i < 3; ++i) {
            // Bullet's translation is the one of body B relative to body A, but
            // its angles are the ones of body A relative to body B.
            float low = lower.get(i);
            float high = upper.get(i);
            float loAngle = rotationalMotors[i].getLoLimit();
            float hiAngle = rotationalMotors[i].getHiLimit();
            if (inFrameA) {
                JointFrames.limitTranslation(settings, JointFrames.TRANSLATIONS[i], low, high);
                JointFrames.limitRotation(settings, JointFrames.ROTATIONS[i], -hiAngle, -loAngle);
            } else {
                JointFrames.limitTranslation(settings, JointFrames.TRANSLATIONS[i], -high, -low);
                JointFrames.limitRotation(settings, JointFrames.ROTATIONS[i], loAngle, hiAngle);
            }
        }
        motorsChanged = true;
        return inFrameA
                ? settings.create(nativeA, nativeB) : settings.create(nativeB, nativeA);
    }

    @Override
    protected void preStep(TwoBodyConstraint constraint, float timeStep) {
        if (!motorsChanged) {
            return;
        }
        motorsChanged = false;
        SixDofConstraint sixDof = (SixDofConstraint) constraint;
        float sign = inFrameA ? -1f : 1f;
        sixDof.setTargetAngularVelocityCs(sign * rotationalMotors[0].getTargetVelocity(),
                sign * rotationalMotors[1].getTargetVelocity(), sign * rotationalMotors[2].getTargetVelocity());
        for (int i = 0; i < 3; ++i) {
            RotationalLimitMotor motor = rotationalMotors[i];
            if (motor.isEnableMotor()) {
                sixDof.getMotorSettings(JointFrames.ROTATIONS[i])
                        .setTorqueLimit(JointFrames.MOTOR_STRENGTH * motor.getMaxMotorForce());
                sixDof.setMotorState(JointFrames.ROTATIONS[i], EMotorState.Velocity);
                nodeA.activate();
                nodeB.activate();
            } else {
                sixDof.setMotorState(JointFrames.ROTATIONS[i], EMotorState.Off);
            }
        }
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);

        rotA = (Matrix3f) capsule.readSavable("rotA", new Matrix3f());
        rotB = (Matrix3f) capsule.readSavable("rotB", new Matrix3f());
        useLinearReferenceFrameA = capsule.readBoolean("useLinearReferenceFrameA", true);

        setAngularUpperLimit((Vector3f) capsule.readSavable("angularUpperLimit",
                new Vector3f(Vector3f.POSITIVE_INFINITY)));
        setAngularLowerLimit((Vector3f) capsule.readSavable("angularLowerLimit",
                new Vector3f(Vector3f.NEGATIVE_INFINITY)));
        setLinearUpperLimit((Vector3f) capsule.readSavable("linearUpperLimit",
                new Vector3f(Vector3f.POSITIVE_INFINITY)));
        setLinearLowerLimit((Vector3f) capsule.readSavable("linearLowerLimit",
                new Vector3f(Vector3f.NEGATIVE_INFINITY)));

        for (int i = 0; i < 3; i++) {
            RotationalLimitMotor motor = rotationalMotors[i];
            String prefix = "rotMotor" + i;
            motor.setBounce(capsule.readFloat(prefix + "_Bounce", 0.0f));
            motor.setDamping(capsule.readFloat(prefix + "_Damping", 1.0f));
            motor.setERP(capsule.readFloat(prefix + "_ERP", 0.5f));
            motor.setHiLimit(capsule.readFloat(prefix + "_HiLimit", Float.POSITIVE_INFINITY));
            motor.setLimitSoftness(capsule.readFloat(prefix + "_LimitSoftness", 0.5f));
            motor.setLoLimit(capsule.readFloat(prefix + "_LoLimit", Float.NEGATIVE_INFINITY));
            motor.setMaxLimitForce(capsule.readFloat(prefix + "_MaxLimitForce", 300.0f));
            motor.setMaxMotorForce(capsule.readFloat(prefix + "_MaxMotorForce", 0.1f));
            motor.setTargetVelocity(capsule.readFloat(prefix + "_TargetVelocity", 0));
            motor.setEnableMotor(capsule.readBoolean(prefix + "_EnableMotor", false));
        }
        translationalMotor.setAccumulatedImpulse(
                (Vector3f) capsule.readSavable("transMotor_AccumulatedImpulse", Vector3f.ZERO.clone()));
        translationalMotor.setDamping(capsule.readFloat("transMotor_Damping", 1.0f));
        translationalMotor.setLimitSoftness(capsule.readFloat("transMotor_LimitSoftness", 0.7f));
        translationalMotor.setLowerLimit(
                (Vector3f) capsule.readSavable("transMotor_LowerLimit", Vector3f.ZERO.clone()));
        translationalMotor.setRestitution(capsule.readFloat("transMotor_Restitution", 0.5f));
        translationalMotor.setUpperLimit(
                (Vector3f) capsule.readSavable("transMotor_UpperLimit", Vector3f.ZERO.clone()));
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(rotA, "rotA", new Matrix3f());
        capsule.write(rotB, "rotB", new Matrix3f());
        capsule.write(useLinearReferenceFrameA, "useLinearReferenceFrameA", true);
        capsule.write(angularUpperLimit, "angularUpperLimit", new Vector3f(Vector3f.POSITIVE_INFINITY));
        capsule.write(angularLowerLimit, "angularLowerLimit", new Vector3f(Vector3f.NEGATIVE_INFINITY));
        capsule.write(linearUpperLimit, "linearUpperLimit", new Vector3f(Vector3f.POSITIVE_INFINITY));
        capsule.write(linearLowerLimit, "linearLowerLimit", new Vector3f(Vector3f.NEGATIVE_INFINITY));
        for (int i = 0; i < 3; ++i) {
            RotationalLimitMotor motor = rotationalMotors[i];
            String prefix = "rotMotor" + i;
            capsule.write(motor.getBounce(), prefix + "_Bounce", 0.0f);
            capsule.write(motor.getDamping(), prefix + "_Damping", 1.0f);
            capsule.write(motor.getERP(), prefix + "_ERP", 0.5f);
            capsule.write(motor.getHiLimit(), prefix + "_HiLimit", Float.POSITIVE_INFINITY);
            capsule.write(motor.getLimitSoftness(), prefix + "_LimitSoftness", 0.5f);
            capsule.write(motor.getLoLimit(), prefix + "_LoLimit", Float.NEGATIVE_INFINITY);
            capsule.write(motor.getMaxLimitForce(), prefix + "_MaxLimitForce", 300.0f);
            capsule.write(motor.getMaxMotorForce(), prefix + "_MaxMotorForce", 0.1f);
            capsule.write(motor.getTargetVelocity(), prefix + "_TargetVelocity", 0);
            capsule.write(motor.isEnableMotor(), prefix + "_EnableMotor", false);
        }
        capsule.write(translationalMotor.getAccumulatedImpulse(), "transMotor_AccumulatedImpulse", Vector3f.ZERO);
        capsule.write(translationalMotor.getDamping(), "transMotor_Damping", 1.0f);
        capsule.write(translationalMotor.getLimitSoftness(), "transMotor_LimitSoftness", 0.7f);
        capsule.write(translationalMotor.getLowerLimit(), "transMotor_LowerLimit", Vector3f.ZERO);
        capsule.write(translationalMotor.getRestitution(), "transMotor_Restitution", 0.5f);
        capsule.write(translationalMotor.getUpperLimit(), "transMotor_UpperLimit", Vector3f.ZERO);
    }
}
