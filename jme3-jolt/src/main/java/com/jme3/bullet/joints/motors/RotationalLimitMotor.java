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
package com.jme3.bullet.joints.motors;

/**
 * A motor based on a constraint, for rotation around one axis.
 *
 * @author normenhansen
 */
public class RotationalLimitMotor {

    private final Runnable onLimitChange;
    private final Runnable onMotorChange;
    private float loLimit = -1e30f;
    private float hiLimit = 1e30f;
    private float targetVelocity;
    private float maxMotorForce = 0.1f;
    private float maxLimitForce = 300f;
    private float damping = 1f;
    private float limitSoftness = 0.5f;
    private float erp = 0.5f;
    private float bounce;
    private boolean enableMotor;

    /**
     * Used internally: instantiate a motor for a joint.
     *
     * @param onLimitChange invoked after a change of the limits (not null)
     * @param onMotorChange invoked after a change of the motor (not null)
     */
    public RotationalLimitMotor(Runnable onLimitChange, Runnable onMotorChange) {
        this.onLimitChange = onLimitChange;
        this.onMotorChange = onMotorChange;
    }

    /**
     * Read this motor's constraint lower limit.
     *
     * @return the limit value
     */
    public float getLoLimit() {
        return loLimit;
    }

    /**
     * Alter this motor's constraint lower limit.
     *
     * @param loLimit the desired limit value
     */
    public void setLoLimit(float loLimit) {
        this.loLimit = loLimit;
        onLimitChange.run();
    }

    /**
     * Read this motor's constraint upper limit.
     *
     * @return the limit value
     */
    public float getHiLimit() {
        return hiLimit;
    }

    /**
     * Alter this motor's constraint upper limit.
     *
     * @param hiLimit the desired limit value
     */
    public void setHiLimit(float hiLimit) {
        this.hiLimit = hiLimit;
        onLimitChange.run();
    }

    /**
     * Read this motor's target velocity.
     *
     * @return the target velocity (in radians per second)
     */
    public float getTargetVelocity() {
        return targetVelocity;
    }

    /**
     * Alter this motor's target velocity.
     *
     * @param targetVelocity the desired velocity (in radians per second)
     */
    public void setTargetVelocity(float targetVelocity) {
        this.targetVelocity = targetVelocity;
        onMotorChange.run();
    }

    /**
     * Read this motor's maximum force.
     *
     * @return the maximum force
     */
    public float getMaxMotorForce() {
        return maxMotorForce;
    }

    /**
     * Alter this motor's maximum force.
     *
     * @param maxMotorForce the desired maximum force on the motor
     */
    public void setMaxMotorForce(float maxMotorForce) {
        this.maxMotorForce = maxMotorForce;
        onMotorChange.run();
    }

    /**
     * Read the limit's maximum force. Has no effect in this module, where the
     * limits are always kept.
     *
     * @return the maximum force on the limit
     */
    public float getMaxLimitForce() {
        return maxLimitForce;
    }

    /**
     * Alter the limit's maximum force. Has no effect in this module, where the
     * limits are always kept.
     *
     * @param maxLimitForce the desired maximum force on the limit
     */
    public void setMaxLimitForce(float maxLimitForce) {
        this.maxLimitForce = maxLimitForce;
    }

    /**
     * Read this motor's damping. Has no effect in this module.
     *
     * @return the viscous damping ratio
     */
    public float getDamping() {
        return damping;
    }

    /**
     * Alter this motor's damping. Has no effect in this module.
     *
     * @param damping the desired viscous damping ratio
     */
    public void setDamping(float damping) {
        this.damping = damping;
    }

    /**
     * Read this motor's constraint limit softness. Has no effect in this
     * module.
     *
     * @return the limit softness
     */
    public float getLimitSoftness() {
        return limitSoftness;
    }

    /**
     * Alter this motor's constraint limit softness. Has no effect in this
     * module.
     *
     * @param limitSoftness the desired limit softness
     */
    public void setLimitSoftness(float limitSoftness) {
        this.limitSoftness = limitSoftness;
    }

    /**
     * Read this motor's error tolerance at limits. Has no effect in this
     * module.
     *
     * @return the error tolerance (&ge;0)
     */
    public float getERP() {
        return erp;
    }

    /**
     * Alter this motor's error tolerance at limits. Has no effect in this
     * module.
     *
     * @param ERP the desired error tolerance (&ge;0)
     */
    public void setERP(float ERP) {
        this.erp = ERP;
    }

    /**
     * Read this motor's bounce. Has no effect in this module.
     *
     * @return the bounce (restitution factor)
     */
    public float getBounce() {
        return bounce;
    }

    /**
     * Alter this motor's bounce. Has no effect in this module.
     *
     * @param bounce the desired bounce (restitution factor)
     */
    public void setBounce(float bounce) {
        this.bounce = bounce;
    }

    /**
     * Test whether this motor is enabled.
     *
     * @return true if enabled, otherwise false
     */
    public boolean isEnableMotor() {
        return enableMotor;
    }

    /**
     * Enable or disable this motor.
     *
     * @param enableMotor true&rarr;enable, false&rarr;disable
     */
    public void setEnableMotor(boolean enableMotor) {
        this.enableMotor = enableMotor;
        onMotorChange.run();
    }
}
