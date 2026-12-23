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
import com.github.stephengold.joltjni.MotorSettings;
import com.github.stephengold.joltjni.SixDofConstraint;
import com.github.stephengold.joltjni.SixDofConstraintSettings;
import com.github.stephengold.joltjni.TwoBodyConstraint;
import com.github.stephengold.joltjni.enumerate.EAxis;
import com.github.stephengold.joltjni.enumerate.EMotorState;
import com.github.stephengold.joltjni.enumerate.ESwingType;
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
 * The slider constraint allows the body to rotate around one axis and translate along this axis.
 * @author normenhansen
 */
public class SliderJoint extends PhysicsJoint {
    protected Matrix3f rotA, rotB;
    protected boolean useLinearReferenceFrameA;
    // Apart from the limits and the motors, these settings of Bullet's solver
    // have no effect here. They are only kept for saving and loading.
    private float lowerLinLimit = 1f;
    private float upperLinLimit = -1f;
    private float lowerAngLimit;
    private float upperAngLimit;
    private float softnessDirLin = 1f;
    private float restitutionDirLin = 0.7f;
    private float dampingDirLin;
    private float softnessDirAng = 1f;
    private float restitutionDirAng = 0.7f;
    private float dampingDirAng;
    private float softnessLimLin = 1f;
    private float restitutionLimLin = 0.7f;
    private float dampingLimLin = 1f;
    private float softnessLimAng = 1f;
    private float restitutionLimAng = 0.7f;
    private float dampingLimAng = 1f;
    private float softnessOrthoLin = 1f;
    private float restitutionOrthoLin = 0.7f;
    private float dampingOrthoLin = 1f;
    private float softnessOrthoAng = 1f;
    private float restitutionOrthoAng = 0.7f;
    private float dampingOrthoAng = 1f;
    private boolean poweredLinMotor;
    private float targetLinMotorVelocity;
    private float maxLinMotorForce;
    private boolean poweredAngMotor;
    private float targetAngMotorVelocity;
    private float maxAngMotorForce;
    private boolean motorsChanged;
    private float motorTimeStep;

    protected SliderJoint() {
    }

    /**
     * @param nodeA the body for the A end (not null, alias created)
     * @param nodeB the body for the B end (not null, alias created)
     * @param pivotA local translation of the joint connection point in node A
     * @param pivotB local translation of the joint connection point in node B
     * @param rotA the joint orientation in A's local coordinates (not null,
     * alias unaffected)
     * @param rotB the joint orientation in B's local coordinates (not null,
     * alias unaffected)
     * @param useLinearReferenceFrameA true&rarr;use body A, false&rarr;use body
     * B
     */
    public SliderJoint(PhysicsRigidBody nodeA, PhysicsRigidBody nodeB, Vector3f pivotA, Vector3f pivotB, Matrix3f rotA, Matrix3f rotB, boolean useLinearReferenceFrameA) {
        super(nodeA, nodeB, pivotA, pivotB);
        this.rotA=rotA;
        this.rotB=rotB;
        this.useLinearReferenceFrameA=useLinearReferenceFrameA;
    }

    /**
     * @param nodeA the body for the A end (not null, alias created)
     * @param nodeB the body for the B end (not null, alias created)
     * @param pivotA local translation of the joint connection point in node A
     * @param pivotB local translation of the joint connection point in node B
     * @param useLinearReferenceFrameA true&rarr;use body A, false&rarr;use body
     * B
     */
    public SliderJoint(PhysicsRigidBody nodeA, PhysicsRigidBody nodeB, Vector3f pivotA, Vector3f pivotB, boolean useLinearReferenceFrameA) {
        super(nodeA, nodeB, pivotA, pivotB);
        this.rotA=new Matrix3f();
        this.rotB=new Matrix3f();
        this.useLinearReferenceFrameA=useLinearReferenceFrameA;
    }

    public float getLowerLinLimit() {
        return lowerLinLimit;
    }

    public void setLowerLinLimit(float lowerLinLimit) {
        this.lowerLinLimit = lowerLinLimit;
        invalidate();
    }

    public float getUpperLinLimit() {
        return upperLinLimit;
    }

    public void setUpperLinLimit(float upperLinLimit) {
        this.upperLinLimit = upperLinLimit;
        invalidate();
    }

    public float getLowerAngLimit() {
        return lowerAngLimit;
    }

    public void setLowerAngLimit(float lowerAngLimit) {
        this.lowerAngLimit = lowerAngLimit;
        invalidate();
    }

    public float getUpperAngLimit() {
        return upperAngLimit;
    }

    public void setUpperAngLimit(float upperAngLimit) {
        this.upperAngLimit = upperAngLimit;
        invalidate();
    }

    public float getSoftnessDirLin() {
        return softnessDirLin;
    }

    public void setSoftnessDirLin(float softnessDirLin) {
        this.softnessDirLin = softnessDirLin;
    }

    public float getRestitutionDirLin() {
        return restitutionDirLin;
    }

    public void setRestitutionDirLin(float restitutionDirLin) {
        this.restitutionDirLin = restitutionDirLin;
    }

    public float getDampingDirLin() {
        return dampingDirLin;
    }

    public void setDampingDirLin(float dampingDirLin) {
        this.dampingDirLin = dampingDirLin;
    }

    public float getSoftnessDirAng() {
        return softnessDirAng;
    }

    public void setSoftnessDirAng(float softnessDirAng) {
        this.softnessDirAng = softnessDirAng;
    }

    public float getRestitutionDirAng() {
        return restitutionDirAng;
    }

    public void setRestitutionDirAng(float restitutionDirAng) {
        this.restitutionDirAng = restitutionDirAng;
    }

    public float getDampingDirAng() {
        return dampingDirAng;
    }

    public void setDampingDirAng(float dampingDirAng) {
        this.dampingDirAng = dampingDirAng;
    }

    public float getSoftnessLimLin() {
        return softnessLimLin;
    }

    public void setSoftnessLimLin(float softnessLimLin) {
        this.softnessLimLin = softnessLimLin;
    }

    public float getRestitutionLimLin() {
        return restitutionLimLin;
    }

    public void setRestitutionLimLin(float restitutionLimLin) {
        this.restitutionLimLin = restitutionLimLin;
    }

    public float getDampingLimLin() {
        return dampingLimLin;
    }

    public void setDampingLimLin(float dampingLimLin) {
        this.dampingLimLin = dampingLimLin;
    }

    public float getSoftnessLimAng() {
        return softnessLimAng;
    }

    public void setSoftnessLimAng(float softnessLimAng) {
        this.softnessLimAng = softnessLimAng;
    }

    public float getRestitutionLimAng() {
        return restitutionLimAng;
    }

    public void setRestitutionLimAng(float restitutionLimAng) {
        this.restitutionLimAng = restitutionLimAng;
    }

    public float getDampingLimAng() {
        return dampingLimAng;
    }

    public void setDampingLimAng(float dampingLimAng) {
        this.dampingLimAng = dampingLimAng;
    }

    public float getSoftnessOrthoLin() {
        return softnessOrthoLin;
    }

    public void setSoftnessOrthoLin(float softnessOrthoLin) {
        this.softnessOrthoLin = softnessOrthoLin;
    }

    public float getRestitutionOrthoLin() {
        return restitutionOrthoLin;
    }

    public void setRestitutionOrthoLin(float restitutionOrthoLin) {
        this.restitutionOrthoLin = restitutionOrthoLin;
    }

    public float getDampingOrthoLin() {
        return dampingOrthoLin;
    }

    public void setDampingOrthoLin(float dampingOrthoLin) {
        this.dampingOrthoLin = dampingOrthoLin;
    }

    public float getSoftnessOrthoAng() {
        return softnessOrthoAng;
    }

    public void setSoftnessOrthoAng(float softnessOrthoAng) {
        this.softnessOrthoAng = softnessOrthoAng;
    }

    public float getRestitutionOrthoAng() {
        return restitutionOrthoAng;
    }

    public void setRestitutionOrthoAng(float restitutionOrthoAng) {
        this.restitutionOrthoAng = restitutionOrthoAng;
    }

    public float getDampingOrthoAng() {
        return dampingOrthoAng;
    }

    public void setDampingOrthoAng(float dampingOrthoAng) {
        this.dampingOrthoAng = dampingOrthoAng;
    }

    public boolean isPoweredLinMotor() {
        return poweredLinMotor;
    }

    public void setPoweredLinMotor(boolean poweredLinMotor) {
        this.poweredLinMotor = poweredLinMotor;
        motorsChanged = true;
    }

    public float getTargetLinMotorVelocity() {
        return targetLinMotorVelocity;
    }

    public void setTargetLinMotorVelocity(float targetLinMotorVelocity) {
        this.targetLinMotorVelocity = targetLinMotorVelocity;
        motorsChanged = true;
    }

    public float getMaxLinMotorForce() {
        return maxLinMotorForce;
    }

    public void setMaxLinMotorForce(float maxLinMotorForce) {
        this.maxLinMotorForce = maxLinMotorForce;
        motorsChanged = true;
    }

    public boolean isPoweredAngMotor() {
        return poweredAngMotor;
    }

    public void setPoweredAngMotor(boolean poweredAngMotor) {
        this.poweredAngMotor = poweredAngMotor;
        motorsChanged = true;
    }

    public float getTargetAngMotorVelocity() {
        return targetAngMotorVelocity;
    }

    public void setTargetAngMotorVelocity(float targetAngMotorVelocity) {
        this.targetAngMotorVelocity = targetAngMotorVelocity;
        motorsChanged = true;
    }

    public float getMaxAngMotorForce() {
        return maxAngMotorForce;
    }

    public void setMaxAngMotorForce(float maxAngMotorForce) {
        this.maxAngMotorForce = maxAngMotorForce;
        motorsChanged = true;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        //TODO: standard values..
        capsule.write(dampingDirAng, "dampingDirAng", 0f);
        capsule.write(dampingDirLin, "dampingDirLin", 0f);
        capsule.write(dampingLimAng, "dampingLimAng", 0f);
        capsule.write(dampingLimLin, "dampingLimLin", 0f);
        capsule.write(dampingOrthoAng, "dampingOrthoAng", 0f);
        capsule.write(dampingOrthoLin, "dampingOrthoLin", 0f);
        capsule.write(lowerAngLimit, "lowerAngLimit", 0f);
        capsule.write(lowerLinLimit, "lowerLinLimit", 0f);
        capsule.write(maxAngMotorForce, "maxAngMotorForce", 0f);
        capsule.write(maxLinMotorForce, "maxLinMotorForce", 0f);
        capsule.write(poweredAngMotor, "poweredAngMotor", false);
        capsule.write(poweredLinMotor, "poweredLinMotor", false);
        capsule.write(restitutionDirAng, "restitutionDirAng", 0f);
        capsule.write(restitutionDirLin, "restitutionDirLin", 0f);
        capsule.write(restitutionLimAng, "restitutionLimAng", 0f);
        capsule.write(restitutionLimLin, "restitutionLimLin", 0f);
        capsule.write(restitutionOrthoAng, "restitutionOrthoAng", 0f);
        capsule.write(restitutionOrthoLin, "restitutionOrthoLin", 0f);

        capsule.write(softnessDirAng, "softnessDirAng", 0f);
        capsule.write(softnessDirLin, "softnessDirLin", 0f);
        capsule.write(softnessLimAng, "softnessLimAng", 0f);
        capsule.write(softnessLimLin, "softnessLimLin", 0f);
        capsule.write(softnessOrthoAng, "softnessOrthoAng", 0f);
        capsule.write(softnessOrthoLin, "softnessOrthoLin", 0f);

        capsule.write(targetAngMotorVelocity, "targetAngMotorVelicoty", 0f);
        capsule.write(targetLinMotorVelocity, "targetLinMotorVelicoty", 0f);

        capsule.write(upperAngLimit, "upperAngLimit", 0f);
        capsule.write(upperLinLimit, "upperLinLimit", 0f);

        capsule.write(rotA, "rotA", new Matrix3f());
        capsule.write(rotB, "rotB", new Matrix3f());
        capsule.write(useLinearReferenceFrameA, "useLinearReferenceFrameA", false);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        dampingDirAng = capsule.readFloat("dampingDirAng", 0f);
        dampingDirLin = capsule.readFloat("dampingDirLin", 0f);
        dampingLimAng = capsule.readFloat("dampingLimAng", 0f);
        dampingLimLin = capsule.readFloat("dampingLimLin", 0f);
        dampingOrthoAng = capsule.readFloat("dampingOrthoAng", 0f);
        dampingOrthoLin = capsule.readFloat("dampingOrthoLin", 0f);
        lowerAngLimit = capsule.readFloat("lowerAngLimit", 0f);
        lowerLinLimit = capsule.readFloat("lowerLinLimit", 0f);
        maxAngMotorForce = capsule.readFloat("maxAngMotorForce", 0f);
        maxLinMotorForce = capsule.readFloat("maxLinMotorForce", 0f);
        poweredAngMotor = capsule.readBoolean("poweredAngMotor", false);
        poweredLinMotor = capsule.readBoolean("poweredLinMotor", false);
        restitutionDirAng = capsule.readFloat("restitutionDirAng", 0f);
        restitutionDirLin = capsule.readFloat("restitutionDirLin", 0f);
        restitutionLimAng = capsule.readFloat("restitutionLimAng", 0f);
        restitutionLimLin = capsule.readFloat("restitutionLimLin", 0f);
        restitutionOrthoAng = capsule.readFloat("restitutionOrthoAng", 0f);
        restitutionOrthoLin = capsule.readFloat("restitutionOrthoLin", 0f);

        softnessDirAng = capsule.readFloat("softnessDirAng", 0f);
        softnessDirLin = capsule.readFloat("softnessDirLin", 0f);
        softnessLimAng = capsule.readFloat("softnessLimAng", 0f);
        softnessLimLin = capsule.readFloat("softnessLimLin", 0f);
        softnessOrthoAng = capsule.readFloat("softnessOrthoAng", 0f);
        softnessOrthoLin = capsule.readFloat("softnessOrthoLin", 0f);

        targetAngMotorVelocity = capsule.readFloat("targetAngMotorVelicoty", 0f);
        targetLinMotorVelocity = capsule.readFloat("targetLinMotorVelicoty", 0f);

        upperAngLimit = capsule.readFloat("upperAngLimit", 0f);
        upperLinLimit = capsule.readFloat("upperLinLimit", 0f);

        rotA = (Matrix3f) capsule.readSavable("rotA", new Matrix3f());
        rotB = (Matrix3f) capsule.readSavable("rotB", new Matrix3f());
        useLinearReferenceFrameA = capsule.readBoolean("useLinearReferenceFrameA", false);





    }

    @Override
    protected TwoBodyConstraint createConstraint(Body nativeA, Body nativeB) {
        SixDofConstraintSettings settings;
        // The axis belongs to the first native body.
        if (useLinearReferenceFrameA) {
            settings = JointFrames.sixDof(nativeA, pivotA, rotA, nativeB, pivotB, rotB, ESwingType.Pyramid);
        } else {
            settings = JointFrames.sixDof(nativeB, pivotB, rotB, nativeA, pivotA, rotA, ESwingType.Pyramid);
        }
        JointFrames.limitTranslation(settings, EAxis.TranslationX, lowerLinLimit, upperLinLimit);
        settings.makeFixedAxis(EAxis.TranslationY);
        settings.makeFixedAxis(EAxis.TranslationZ);
        JointFrames.limitRotation(settings, EAxis.RotationX, lowerAngLimit, upperAngLimit);
        settings.makeFixedAxis(EAxis.RotationY);
        settings.makeFixedAxis(EAxis.RotationZ);
        motorsChanged = true;
        return useLinearReferenceFrameA
                ? settings.create(nativeA, nativeB) : settings.create(nativeB, nativeA);
    }

    @Override
    protected void preStep(TwoBodyConstraint constraint, float timeStep) {
        if (!motorsChanged && timeStep == motorTimeStep) {
            return;
        }
        motorsChanged = false;
        motorTimeStep = timeStep;
        SixDofConstraint sixDof = (SixDofConstraint) constraint;
        // Bullet limits the impulse per step rather than the force.
        MotorSettings linear = sixDof.getMotorSettings(EAxis.TranslationX);
        linear.setForceLimit(maxLinMotorForce / timeStep);
        MotorSettings angular = sixDof.getMotorSettings(EAxis.RotationX);
        angular.setTorqueLimit(maxAngMotorForce / timeStep);
        sixDof.setTargetVelocityCs(targetLinMotorVelocity, 0f, 0f);
        sixDof.setTargetAngularVelocityCs(-targetAngMotorVelocity, 0f, 0f);
        sixDof.setMotorState(EAxis.TranslationX, poweredLinMotor ? EMotorState.Velocity : EMotorState.Off);
        sixDof.setMotorState(EAxis.RotationX, poweredAngMotor ? EMotorState.Velocity : EMotorState.Off);
        if (poweredLinMotor || poweredAngMotor) {
            nodeA.activate();
            nodeB.activate();
        }
    }
}
