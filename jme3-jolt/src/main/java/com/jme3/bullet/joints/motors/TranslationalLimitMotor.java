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

import com.jme3.math.Vector3f;

/**
 * A motor based on a constraint, for translation along three axes.
 *
 * @author normenhansen
 */
public class TranslationalLimitMotor {

    private final Runnable onLimitChange;
    private final Vector3f lowerLimit = new Vector3f();
    private final Vector3f upperLimit = new Vector3f();
    private final Vector3f accumulatedImpulse = new Vector3f();
    private float limitSoftness = 0.7f;
    private float damping = 1f;
    private float restitution = 0.5f;

    /**
     * Used internally: instantiate a motor for a joint.
     *
     * @param onLimitChange invoked after a change of the limits (not null)
     */
    public TranslationalLimitMotor(Runnable onLimitChange) {
        this.onLimitChange = onLimitChange;
    }

    /**
     * Copy this motor's constraint lower limits.
     *
     * @return a new vector (not null)
     */
    public Vector3f getLowerLimit() {
        return lowerLimit.clone();
    }

    /**
     * Alter the constraint lower limits.
     *
     * @param lowerLimit (unaffected, not null)
     */
    public void setLowerLimit(Vector3f lowerLimit) {
        this.lowerLimit.set(lowerLimit);
        onLimitChange.run();
    }

    /**
     * Copy this motor's constraint upper limits.
     *
     * @return a new vector (not null)
     */
    public Vector3f getUpperLimit() {
        return upperLimit.clone();
    }

    /**
     * Alter the constraint upper limits.
     *
     * @param upperLimit (unaffected, not null)
     */
    public void setUpperLimit(Vector3f upperLimit) {
        this.upperLimit.set(upperLimit);
        onLimitChange.run();
    }

    /**
     * Copy the accumulated impulse. Not used in this module.
     *
     * @return a new vector (not null)
     */
    public Vector3f getAccumulatedImpulse() {
        return accumulatedImpulse.clone();
    }

    /**
     * Alter the accumulated impulse. Not used in this module.
     *
     * @param accumulatedImpulse the desired vector (not null, unaffected)
     */
    public void setAccumulatedImpulse(Vector3f accumulatedImpulse) {
        this.accumulatedImpulse.set(accumulatedImpulse);
    }

    /**
     * Read this motor's limit softness. Has no effect in this module.
     *
     * @return the softness
     */
    public float getLimitSoftness() {
        return limitSoftness;
    }

    /**
     * Alter the limit softness. Has no effect in this module.
     *
     * @param limitSoftness the desired limit softness (default=0.7)
     */
    public void setLimitSoftness(float limitSoftness) {
        this.limitSoftness = limitSoftness;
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
     * @param damping the desired viscous damping ratio (default=1)
     */
    public void setDamping(float damping) {
        this.damping = damping;
    }

    /**
     * Read this motor's restitution. Has no effect in this module.
     *
     * @return the restitution (bounce) factor
     */
    public float getRestitution() {
        return restitution;
    }

    /**
     * Alter this motor's restitution. Has no effect in this module.
     *
     * @param restitution the desired restitution (bounce) factor (default=0.5)
     */
    public void setRestitution(float restitution) {
        this.restitution = restitution;
    }
}
