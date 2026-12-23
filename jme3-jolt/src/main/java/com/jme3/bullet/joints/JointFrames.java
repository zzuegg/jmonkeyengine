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
import com.github.stephengold.joltjni.PointConstraint;
import com.github.stephengold.joltjni.RVec3;
import com.github.stephengold.joltjni.SixDofConstraint;
import com.github.stephengold.joltjni.SixDofConstraintSettings;
import com.github.stephengold.joltjni.StateRecorderImpl;
import com.github.stephengold.joltjni.TwoBodyConstraint;
import com.github.stephengold.joltjni.Vec3;
import com.github.stephengold.joltjni.enumerate.EAxis;
import com.github.stephengold.joltjni.enumerate.EConstraintSpace;
import com.github.stephengold.joltjni.enumerate.ESwingType;
import com.jme3.bullet.util.Converter;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector3f;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Helps to describe joints to the native engine.
 */
final class JointFrames {

    static final EAxis[] TRANSLATIONS = {EAxis.TranslationX, EAxis.TranslationY, EAxis.TranslationZ};
    static final EAxis[] ROTATIONS = {EAxis.RotationX, EAxis.RotationY, EAxis.RotationZ};

    /**
     * Bullet's hinge and six-dof motors apply their maximum impulse once per
     * iteration of its solver, 10 times per step. Games are tuned to that.
     */
    static final float MOTOR_STRENGTH = 10f;

    private JointFrames() {
    }

    /**
     * Converts a pivot, which is relative to the origin of a body, to a
     * position relative to the center of mass of the native body. These only
     * differ for bodies without mass.
     */
    static RVec3 toNative(Body body, Vector3f pivot) {
        Vec3 center = body.getShape().getCenterOfMass();
        return new RVec3(pivot.x - (double) center.getX(), pivot.y - (double) center.getY(),
                pivot.z - (double) center.getZ());
    }

    /**
     * Reads the impulse that keeps two bodies together. The native engine only
     * reveals it as a part of the state that it saves.
     */
    static float readImpulse(TwoBodyConstraint constraint) {
        try (StateRecorderImpl recorder = new StateRecorderImpl()) {
            constraint.saveState(recorder);
            ByteBuffer state = ByteBuffer.wrap(recorder.getData()).order(ByteOrder.nativeOrder());
            // After a flag, the state starts with the impulses along the axes.
            // PhysicsBehaviorTest notices if a new version changes that.
            Vector3f result = new Vector3f();
            if (constraint instanceof PointConstraint) {
                addImpulse(state, 0, result);
            } else if (constraint instanceof HingeConstraint) {
                addImpulse(state, 3, result);
            } else if (constraint instanceof SixDofConstraint) {
                addImpulse(state, 0, result); // along axes that are free or limited
                addImpulse(state, 3, result); // if no axis is
            }
            return result.length();
        }
    }

    private static void addImpulse(ByteBuffer state, int index, Vector3f sum) {
        int position = 1 + 4 * index;
        sum.addLocal(state.getFloat(position), state.getFloat(position + 4), state.getFloat(position + 8));
    }

    /**
     * Describes a joint whose axes all start out free.
     */
    static SixDofConstraintSettings sixDof(Body body1, Vector3f pivot1, Matrix3f rotation1,
            Body body2, Vector3f pivot2, Matrix3f rotation2, ESwingType swingType) {
        SixDofConstraintSettings settings = new SixDofConstraintSettings();
        settings.setSpace(EConstraintSpace.LocalToBodyCom);
        settings.setSwingType(swingType);
        settings.setPosition1(toNative(body1, pivot1));
        settings.setAxisX1(column(rotation1, 0));
        settings.setAxisY1(column(rotation1, 1));
        settings.setPosition2(toNative(body2, pivot2));
        settings.setAxisX2(column(rotation2, 0));
        settings.setAxisY2(column(rotation2, 1));
        for (int i = 0; i < 6; ++i) {
            settings.makeFreeAxis(i);
        }
        return settings;
    }

    private static Vec3 column(Matrix3f matrix, int index) {
        return Converter.toVec3(matrix.getColumn(index).normalizeLocal());
    }

    /**
     * Limits the motion along an axis. As in Bullet, the axis is free if the
     * lower limit is greater than the upper one.
     */
    static void limitTranslation(SixDofConstraintSettings settings, EAxis axis, float lower, float upper) {
        if (lower > upper || lower <= -1e20f && upper >= 1e20f) {
            settings.makeFreeAxis(axis);
        } else if (lower == 0f && upper == 0f) {
            settings.makeFixedAxis(axis);
        } else {
            float gap = upper - lower < 1e-4f ? 5e-5f : 0f;
            settings.setLimitedAxis(axis, Math.max(lower - gap, -1e20f), Math.min(upper + gap, 1e20f));
        }
    }

    /**
     * Limits the rotation around an axis. As in Bullet, the axis is free if the
     * lower limit is greater than the upper one.
     */
    static void limitRotation(SixDofConstraintSettings settings, EAxis axis, float lower, float upper) {
        if (lower > upper || lower <= -FastMath.PI && upper >= FastMath.PI) {
            settings.makeFreeAxis(axis);
        } else if (lower == 0f && upper == 0f) {
            settings.makeFixedAxis(axis);
        } else {
            float gap = upper - lower < 1e-3f ? 5e-4f : 0f;
            settings.setLimitedAxis(axis, FastMath.clamp(lower - gap, -FastMath.PI, FastMath.PI),
                    FastMath.clamp(upper + gap, -FastMath.PI, FastMath.PI));
        }
    }
}
