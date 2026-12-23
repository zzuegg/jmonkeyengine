/*
 * Copyright (c) 2026 jMonkeyEngine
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
package com.jme3.anim.graph;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;

/**
 * Bends a limb of 2 bones, such as an arm or a leg, so that its end reaches a
 * position.
 */
final class LimbSolver {

    /**
     * the part of the limb's length in which it stretches more and more slowly.
     * Without this, a knee snaps when the target moves out of reach.
     */
    private static final float SOFTNESS = 0.03f;

    private final int upper;
    private final int lower;
    private final int end;

    private final Vector3f a = new Vector3f();
    private final Vector3f b = new Vector3f();
    private final Vector3f c = new Vector3f();
    private final Vector3f direction = new Vector3f();
    private final Vector3f bend = new Vector3f();
    private final Vector3f tmp = new Vector3f();
    private final Vector3f goal = new Vector3f();
    private final Quaternion rotation = new Quaternion();

    /**
     * @param end the index of the joint at the end of the limb, for example the
     * hand
     */
    LimbSolver(PoseLayout layout, int end) {
        this.end = end;
        this.lower = layout.getParent(end);
        this.upper = lower < 0 ? -1 : layout.getParent(lower);
        if (upper < 0) {
            throw new IllegalArgumentException("A limb needs 2 joints above its end.");
        }
    }

    int getEnd() {
        return end;
    }

    /**
     * Changes the rotations of the 2 upper joints. All vectors are in the space
     * of the armature. The end keeps its rotation relative to its parent.
     *
     * @param target where the end should be (not null, unaffected)
     * @param pole a position toward which to bend the limb, or null to bend it
     * the same way as now
     * @param fallbackBend the direction to bend a limb that is straight (not
     * null, unaffected)
     */
    void solve(ModelPose pose, Vector3f target, Vector3f pole, Vector3f fallbackBend) {
        pose.getPosition(upper, a);
        pose.getPosition(lower, b);
        pose.getPosition(end, c);
        float upperLength = a.distance(b);
        float lowerLength = b.distance(c);
        float length = upperLength + lowerLength;
        target.subtract(a, goal);
        float distance = goal.length();
        if (!(upperLength > 0f && lowerLength > 0f) || distance < 1e-6f * length) {
            return;
        }
        goal.divideLocal(distance);

        // Turn the whole limb toward the target, without changing the bend.
        c.subtract(a, direction);
        float currentDistance = direction.length();
        if (currentDistance < 1e-4f * length) {
            b.subtract(a, direction);
        }
        pose.rotate(upper, ModelPose.arc(direction, goal, rotation));
        rotation.multLocal(b.subtractLocal(a)).addLocal(a);

        findBend(pole, fallbackBend);
        if (pole != null) {
            // Turn around the axis of the limb until it bends toward the pole.
            perpendicular(b.subtract(a, tmp));
            if (tmp.length() > 1e-3f * length) {
                turnAroundGoal(pose);
            }
        }

        // Bend or stretch it by the law of cosines.
        distance = limitDistance(distance, currentDistance, upperLength, lowerLength);
        float cos = (upperLength * upperLength + distance * distance - lowerLength * lowerLength)
                / (2f * upperLength * distance);
        cos = FastMath.clamp(cos, -1f, 1f);
        float sin = FastMath.sqrt(1f - cos * cos);
        Vector3f newB = goal.mult(upperLength * cos, direction)
                .addLocal(bend.x * upperLength * sin, bend.y * upperLength * sin, bend.z * upperLength * sin);
        pose.rotate(upper, ModelPose.arc(b.subtract(a, tmp), newB, rotation));

        pose.getPosition(lower, b);
        pose.getPosition(end, c);
        c.subtractLocal(b);
        goal.multLocal(distance).addLocal(a).subtractLocal(b);
        pose.rotate(lower, ModelPose.arc(c, goal, rotation));
    }

    /**
     * Calculates the unit vector toward which the middle joint sticks out.
     */
    private void findBend(Vector3f pole, Vector3f fallbackBend) {
        if (pole != null) {
            perpendicular(pole.subtract(a, bend));
            if (bend.length() > 1e-4f) {
                bend.normalizeLocal();
                return;
            }
        }
        float upperLength = b.subtract(a, bend).length();
        perpendicular(bend);
        if (bend.length() < 0.01f * upperLength) {
            perpendicular(bend.set(fallbackBend));
        }
        if (bend.length() < 1e-4f) {
            perpendicular(bend.set(Math.abs(goal.y) < 0.9f ? Vector3f.UNIT_Y : Vector3f.UNIT_X));
        }
        bend.normalizeLocal();
    }

    private void turnAroundGoal(ModelPose pose) {
        // The signed angle also works for opposite directions.
        float x = tmp.dot(bend);
        float y = goal.dot(tmp.cross(bend, direction));
        rotation.fromAngleNormalAxis(FastMath.atan2(y, x), goal);
        pose.rotate(upper, rotation);
        rotation.multLocal(b.subtractLocal(a)).addLocal(a);
    }

    private void perpendicular(Vector3f vector) {
        float along = vector.dot(goal);
        vector.subtractLocal(goal.x * along, goal.y * along, goal.z * along);
    }

    private static float limitDistance(float distance, float currentDistance, float upperLength, float lowerLength) {
        float length = upperLength + lowerLength;
        float shortest = Math.abs(upperLength - lowerLength) + 1e-3f * length;
        // Never bend a limb that already is where it should be.
        float soft = Math.min(SOFTNESS * length, length - currentDistance);
        float limit = length - soft;
        if (distance > limit) {
            distance = soft < 1e-6f * length
                    ? length : length - soft * FastMath.exp(-(distance - limit) / soft);
        }
        return Math.max(distance, shortest);
    }
}
