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
package com.jme3.navigation;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;

/**
 * How a {@link NavAgent} moves over a {@link NavLink}, for example along an arc. Choose it with
 * {@link NavAgent#setLinkMotion(String, NavLinkMotion)}.
 *
 * <p>Several agents can use the same motion at the same time, and it is called from several threads.
 * So it should have no state, and must not change the scene or the navigation mesh.
 */
public interface NavLinkMotion {

    /**
     * An arc like that of a thrown stone. Good for jumps and drops.
     */
    public static final NavLinkMotion JUMP = new NavLinkMotion() {
        private static final float GRAVITY = 9.81f;

        private float getPeak(Vector3f from, Vector3f to) {
            float x = to.x - from.x;
            float z = to.z - from.z;
            return Math.max(from.y, to.y) + 0.2f + 0.15f * FastMath.sqrt(x * x + z * z);
        }

        @Override
        public float getDuration(NavAgent agent, Vector3f from, Vector3f to) {
            float peak = getPeak(from, to);
            float time = FastMath.sqrt(2f * (peak - from.y) / GRAVITY)
                    + FastMath.sqrt(2f * (peak - to.y) / GRAVITY);
            float x = to.x - from.x;
            float z = to.z - from.z;
            // Long jumps are slower than real ones, instead of faster than the character can be
            return Math.max(time, FastMath.sqrt(x * x + z * z) / (1.5f * agent.getMaxSpeed()));
        }

        @Override
        public Vector3f getPosition(Vector3f from, Vector3f to, float progress, Vector3f store) {
            float up = FastMath.sqrt(getPeak(from, to) - from.y);
            float down = FastMath.sqrt(getPeak(from, to) - to.y);
            float t = progress * (up + down) - up; // 0 at the peak
            store.interpolateLocal(from, to, progress);
            store.y = getPeak(from, to) - t * t;
            return store;
        }
    };

    /**
     * Straight up or down at half speed, and over the edge at the upper end. Good for ladders.
     */
    public static final NavLinkMotion CLIMB = new NavLinkMotion() {
        @Override
        public float getDuration(NavAgent agent, Vector3f from, Vector3f to) {
            return getLength(from, to) / (0.5f * agent.getMaxSpeed());
        }

        private float getLength(Vector3f from, Vector3f to) {
            return Math.abs(to.y - from.y) + getEdge(from, to);
        }

        private float getEdge(Vector3f from, Vector3f to) {
            float x = to.x - from.x;
            float z = to.z - from.z;
            return FastMath.sqrt(x * x + z * z);
        }

        @Override
        public Vector3f getPosition(Vector3f from, Vector3f to, float progress, Vector3f store) {
            float edge = getEdge(from, to) / Math.max(getLength(from, to), 1e-6f);
            float over; // how far it is over the edge
            float climbed;
            if (to.y >= from.y) {
                climbed = edge >= 1f ? 1f : Math.min(1f, progress / (1f - edge));
                over = edge <= 0f ? 1f : Math.max(0f, (progress - (1f - edge)) / edge);
            } else {
                over = edge <= 0f ? 1f : Math.min(1f, progress / edge);
                climbed = edge >= 1f ? 1f : Math.max(0f, (progress - edge) / (1f - edge));
            }
            store.interpolateLocal(from, to, over);
            store.y = FastMath.interpolateLinear(climbed, from.y, to.y);
            return store;
        }
    };

    /**
     * A straight line at full speed. Good for bridges, planks and ropes.
     */
    public static final NavLinkMotion STRAIGHT = new NavLinkMotion() {
        @Override
        public float getDuration(NavAgent agent, Vector3f from, Vector3f to) {
            return from.distance(to) / agent.getMaxSpeed();
        }

        @Override
        public Vector3f getPosition(Vector3f from, Vector3f to, float progress, Vector3f store) {
            return store.interpolateLocal(from, to, progress);
        }
    };

    /**
     * Returns how long the agent needs.
     *
     * @param agent the agent (not null)
     * @param from where it starts in world space (not null, unaffected)
     * @param to where it arrives in world space (not null, unaffected)
     * @return the time in seconds (&ge;0). With 0, it is there at once, as for a teleporter.
     */
    public float getDuration(NavAgent agent, Vector3f from, Vector3f to);

    /**
     * Returns where the agent is.
     *
     * @param from where it starts in world space (not null, unaffected)
     * @param to where it arrives in world space (not null, unaffected)
     * @param progress which part of the time has passed (from 0 to 1)
     * @param store storage for the result (not null)
     * @return the position in world space (either store or a new vector)
     */
    public Vector3f getPosition(Vector3f from, Vector3f to, float progress, Vector3f store);
}
