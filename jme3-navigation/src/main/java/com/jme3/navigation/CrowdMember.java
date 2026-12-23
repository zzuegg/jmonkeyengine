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

import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * What the {@link Crowd} knows about an agent.
 */
final class CrowdMember {

    private static final AtomicLong nextId = new AtomicLong();

    final NavAgent agent;
    /** In the order of creation, so that results don't depend on threads. */
    final long id = nextId.getAndIncrement();
    /** From 0 to 1, different for each agent and always the same. Negative before it is known. */
    float individuality = -1f;

    // Whether it takes part
    /** Set when the scene updates the agent. */
    volatile boolean updated;
    volatile boolean joined;
    int missedUpdates;

    // Where it is
    /** Whether it is on the navigation mesh or on a link. */
    boolean placed;
    float x;
    float y;
    float z;
    float velocityX;
    float velocityY;
    float velocityZ;
    /** Where it would go without the others. */
    float wishX;
    float wishZ;
    float nextWishX;
    float nextWishZ;
    float nextVelocityX;
    float nextVelocityZ;
    /** Where the spatial was put, to find out if something else has moved it. */
    final Vector3f appliedPosition = new Vector3f(Float.NaN, Float.NaN, Float.NaN);
    /** Where something else has put the spatial. */
    Vector3f externalPosition;

    // Where it goes
    Vector3f goal;
    /** Where it stopped the last time, or null if it walks or was told to stop. */
    Vector3f reachedGoal;
    boolean goalReachable = true;
    boolean goalChanged;
    /** Whether to check its place and its path even if the navigation mesh is the same. */
    boolean recheck;
    boolean pathWanted;
    float timeSincePath;
    /** The polygons to walk over. The first one is where it is, or where the current link ends. */
    List<Long> path = new ArrayList<>();
    /** The goal on the navigation mesh. */
    float[] target = new float[3];
    /** The target when the path was found. It may have moved a bit since then. */
    float[] plannedTarget = target;
    /** The version of the navigation mesh in which the path was found. */
    int checkedPathVersion;
    /** The version of the navigation mesh for which the path is known to exist. */
    int checkedVersion;
    float shortcutTimer;
    boolean arriving;
    boolean arrived;

    // Links
    /** Whether it is close to a link that it wants to use. */
    boolean linkWanted;
    boolean atLink;
    /** Whether it has to let others pass first. */
    boolean linkBlocked;
    /** Whether others use the link at the moment. */
    boolean linkBusy;
    float linkWaitTime;
    /** For how long only somebody at the other end was in the way. */
    float exitWaitTime;
    /** The closest end of a link that it left halfway, or null. */
    Vector3f linkEscape;
    NavLink link;
    NavLinkMotion linkMotion;
    boolean linkForward;
    /** Where the link is in the path. */
    int linkIndex;
    boolean linkFinished;
    final Vector3f linkFrom = new Vector3f();
    final Vector3f linkTo = new Vector3f();
    float linkTime;
    float linkDuration;

    // Walls nearby: x1, z1, x2, z2, and the normal that points away from the ground
    float[] walls = new float[0];
    int numWalls;
    float wallsX;
    float wallsZ;
    int wallsVersion;
    boolean wallsKnown;

    float stuckTime;

    // Copied from the agent before each update
    float radius;
    float height;
    float maxSpeed;
    float weight;
    boolean avoiding;
    NavFilter filter;
    boolean uniformFilter;

    CrowdMember(NavAgent agent) {
        this.agent = agent;
    }

    void requestGoal(Vector3f newGoal) {
        if (goal == null) {
            goalReachable = true;
            pathWanted = true;
        }
        goal = newGoal.clone();
        goalChanged = true;
        if (reachedGoal != null && reachedGoal.distanceSquared(goal) > radius * radius) {
            reachedGoal = null; // otherwise it still stands there
        }
        arrived = false;
    }

    /**
     * Returns whether one of the neighbors stands at the goal and is in the way. Then this is as
     * close as it gets.
     */
    boolean reachedByNeighbor(CrowdMember[] neighbors, int count) {
        if (!goalReachable || pathWanted && reachedGoal == null) {
            return false;
        }
        for (int i = 0; i < count; ++i) {
            CrowdMember other = neighbors[i];
            float touching = radius + other.radius;
            boolean standing = other.goal == null
                    || other.reachedGoal != null && other.wishX == 0f && other.wishZ == 0f;
            if (!standing) {
                continue;
            }
            boolean sameGoal = other.reachedGoal != null
                    && other.reachedGoal.distanceSquared(goal) < touching * touching;
            float otherX = goal.x - other.x;
            float otherZ = goal.z - other.z;
            boolean onGoal = otherX * otherX + otherZ * otherZ < touching * touching;
            if (!sameGoal && !(onGoal && stuckTime > 0.5f)) {
                continue;
            }
            float dx = other.x - x;
            float dz = other.z - z;
            float goalX = goal.x - x;
            float goalZ = goal.z - z;
            if (dx * dx + dz * dz < touching * touching * 1.3f && dx * goalX + dz * goalZ > 0f) {
                return true;
            }
        }
        return false;
    }

    void requestNewPath() {
        pathWanted = goal != null;
        wallsKnown = false;
        recheck = true;
    }

    void requestStop() {
        goal = null;
        reachedGoal = null;
        goalReachable = true;
        goalChanged = false;
        pathWanted = false;
        arrived = false;
        linkWanted = false;
        linkBlocked = false;
        if (path.size() > 1) {
            path.subList(1, path.size()).clear();
        }
    }
}
