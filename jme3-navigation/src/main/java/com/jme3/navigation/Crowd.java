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
import com.jme3.parallel.ParallelExecutor;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.recast4j.detour.ClosestPointOnPolyResult;
import org.recast4j.detour.FindLocalNeighbourhoodResult;
import org.recast4j.detour.FindNearestPolyResult;
import org.recast4j.detour.GetPolyWallSegmentsResult;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.MoveAlongSurfaceResult;
import org.recast4j.detour.NavMeshQuery;
import org.recast4j.detour.Poly;
import org.recast4j.detour.QueryFilter;
import org.recast4j.detour.RaycastHit;
import org.recast4j.detour.Result;
import org.recast4j.detour.StraightPathItem;
import org.recast4j.detour.Tupple2;

/**
 * Moves all agents of a {@link NavigationState}.
 *
 * <p>Each step first finds the next velocity of all agents and then moves them. Both can be done on
 * several threads, because an agent only reads what the others did in the step before. So the
 * result doesn't depend on the number of threads.
 */
final class Crowd {

    /** How many long searches there are in each frame. */
    private static final int PATHS_PER_FRAME = 32;
    private static final int MAX_NEIGHBORS = 10;
    /** For how long there should be no collision, in seconds. */
    private static final float HORIZON = 1.5f;
    /** Agents look for others that they could meet within this time, in seconds. */
    private static final float LOOK_AHEAD = 1f;
    private static final float WALL_HORIZON = 0.3f;
    /** In which time agents that touch should separate, in seconds. */
    private static final float SEPARATION_TIME = 0.1f;
    /** The longest step, in seconds. */
    private static final float MAX_STEP = 0.034f;
    private static final int MAX_STEPS = 6;
    /** How many polygons to look at for the next corners. */
    private static final int STEERING_POLYGONS = 64;
    private static final float SHORTCUT_INTERVAL = 0.25f;
    /** After this time, those who wait at the other end of a link go first. */
    private static final float MAX_LINK_WAIT = 4f;
    /** How far agents step to the right for others that come towards them, in radians. */
    private static final float KEEP_RIGHT = 0.5f;
    /**
     * How much closer agents that block each other's way can get after some time, compared with
     * their radius. Much later they can pass through each other, because standing there forever
     * would look worse.
     */
    private static final float SQUEEZE = 0.6f;
    /** The same for agents that have about the same direction. */
    private static final float SQUEEZE_ASIDE = 0.25f;
    /** After this time, agents squeeze as much as they can, in seconds. */
    private static final float SQUEEZE_TIME = 3f;
    /** After this time, agents can pass through each other, in seconds. */
    private static final float MAX_STUCK_TIME = 6f;
    /** The horizon of agents that don't get on. */
    private static final float STUCK_HORIZON = 0.3f;
    private static final int GRAIN = 16;
    /** At how many moments to check if two agents would meet on a link. */
    private static final int LINK_SAMPLES = 12;

    /**
     * Something to do for one agent.
     */
    private interface Task {
        void run(CrowdMember member, int index, NavMeshQuery query, Scratch scratch);
    }

    /**
     * What a thread needs for its calculations.
     */
    private static final class Scratch {
        final VelocitySolver solver = new VelocitySolver();
        final CrowdMember[] neighbors = new CrowdMember[MAX_NEIGHBORS];
        final float[] distances = new float[MAX_NEIGHBORS];
        int numNeighbors;
        final Vector3f vector = new Vector3f();
    }

    private final NavMesh navMesh;
    private final ConcurrentLinkedQueue<CrowdMember> newMembers = new ConcurrentLinkedQueue<>();
    private final List<CrowdMember> members = new ArrayList<>();
    private final ConcurrentLinkedQueue<Scratch> scratches = new ConcurrentLinkedQueue<>();
    private final Map<NavLink, List<CrowdMember>> linkUsers = new IdentityHashMap<>();
    private ParallelExecutor executor;
    private long numIndividuals;

    // A grid of all agents: the agents of each bucket follow each other
    private float cellSize;
    private float maxRadius;
    private int[] bucketStart = new int[1];
    private CrowdMember[] sorted = new CrowdMember[0];
    private int[] cellX = new int[0];
    private int[] cellZ = new int[0];

    Crowd(NavMesh navMesh) {
        this.navMesh = navMesh;
    }

    void join(CrowdMember member) {
        newMembers.add(member);
    }

    int size() {
        return members.size();
    }

    /**
     * Moves all agents.
     *
     * @param executor what runs parallel work, or null for none
     */
    void update(float tpf, ParallelExecutor executor) {
        this.executor = executor;
        collectMembers();
        if (members.isEmpty()) {
            sorted = new CrowdMember[0]; // so that they can be collected
        }
        if (members.isEmpty() || !(tpf > 0f)) {
            return;
        }
        for (CrowdMember member : members) {
            readAgent(member);
        }
        int version = navMesh.getVersion();
        forEach(members, (member, index, query, scratch) -> prepare(member, version, tpf, query));
        findPaths();

        float time = Math.min(tpf, MAX_STEP * MAX_STEPS);
        int steps = Math.max(1, (int) Math.ceil(time / MAX_STEP - 1e-3f));
        for (int i = 0; i < steps; ++i) {
            step(time / steps);
        }
        for (CrowdMember member : members) {
            writeAgent(member, tpf);
        }
    }

    private void collectMembers() {
        List<CrowdMember> added = new ArrayList<>();
        for (CrowdMember member = newMembers.poll(); member != null; member = newMembers.poll()) {
            member.missedUpdates = 0;
            if (takesPart(member)) {
                added.add(member);
            } else {
                member.joined = false;
            }
        }
        for (Iterator<CrowdMember> it = members.iterator(); it.hasNext();) {
            CrowdMember member = it.next();
            member.missedUpdates = member.updated ? 0 : member.missedUpdates + 1;
            member.updated = false;
            if (member.missedUpdates > 1 || !takesPart(member)) {
                it.remove();
                leaveLink(member);
                stop(member);
                member.joined = false;
            }
        }
        if (!added.isEmpty()) {
            added.sort(Comparator.comparingLong(member -> member.id));
            for (CrowdMember member : added) {
                if (member.individuality < 0f) {
                    member.individuality = (float) (++numIndividuals * 0.6180339887498949 % 1.0);
                }
            }
            members.addAll(added);
            members.sort(Comparator.comparingLong(member -> member.id));
        }
    }

    private static boolean takesPart(CrowdMember member) {
        NavAgent agent = member.agent;
        return agent.member == member && agent.isEnabled() && agent.getMovedSpatial() != null;
    }

    private static void stop(CrowdMember member) {
        member.velocityX = 0f;
        member.velocityY = 0f;
        member.velocityZ = 0f;
    }

    /**
     * Tells everybody who asks that all agents stand still, because nobody moves them for now.
     */
    void pause() {
        for (CrowdMember member : members) {
            stop(member);
        }
    }

    private void forEach(List<CrowdMember> list, Task task) {
        if (executor == null || list.size() <= GRAIN) {
            forRange(list, 0, list.size(), task);
        } else {
            executor.parallelFor(list.size(), GRAIN, (from, to) -> forRange(list, from, to, task));
        }
    }

    private void forRange(List<CrowdMember> list, int from, int to, Task task) {
        Scratch pooled = scratches.poll();
        Scratch scratch = pooled == null ? new Scratch() : pooled;
        navMesh.read(query -> {
            for (int i = from; i < to; ++i) {
                task.run(list.get(i), i, query, scratch);
            }
            return null;
        });
        java.util.Arrays.fill(scratch.neighbors, null);
        scratches.add(scratch);
    }

    // ---------------------------------------------------------------- agents and their spatials

    private void readAgent(CrowdMember member) {
        NavAgent agent = member.agent;
        member.radius = agent.getRadius();
        member.height = agent.getHeight();
        member.maxSpeed = agent.getMaxSpeed();
        member.weight = agent.getWeight();
        member.avoiding = agent.isAvoiding();
        if (member.filter != agent.getOwnFilter()) {
            member.filter = agent.getOwnFilter();
            member.uniformFilter = member.filter.isUniform();
        }

        Vector3f position = agent.getMovedSpatial().getWorldTranslation();
        if (member.link != null && !agent.isMovingSpatial()) {
            return; // somewhere between both ends
        }
        float tolerance = 1e-3f + 1e-5f * (Math.abs(position.x) + Math.abs(position.y)
                + Math.abs(position.z));
        boolean unchanged = position.distance(member.appliedPosition) <= tolerance;
        member.externalPosition = unchanged ? null : position.clone();
        if (!unchanged && Vector3f.isValidVector(position)) {
            if (member.link != null) {
                leaveLink(member);
            }
            member.appliedPosition.set(position);
        }
    }

    private void writeAgent(CrowdMember member, float tpf) {
        NavAgent agent = member.agent;
        Spatial spatial = agent.getMovedSpatial();
        if (!agent.isMovingSpatial() || !member.placed || !takesPart(member)
                || member.missedUpdates > 0) {
            return; // or a listener has just changed that
        }
        float directionX = member.velocityX;
        float directionZ = member.velocityZ;
        float minSpeed = 0.15f * member.maxSpeed;
        if (member.link != null) {
            directionX = member.linkTo.x - member.linkFrom.x;
            directionZ = member.linkTo.z - member.linkFrom.z;
            minSpeed = 1e-3f;
        }
        float length = FastMath.sqrt(directionX * directionX + directionZ * directionZ);
        Vector3f direction = length <= minSpeed || agent.getTurnSpeed() == 0f ? null
                : new Vector3f(directionX / length, 0f, directionZ / length);
        Vector3f position = new Vector3f(member.x, member.y, member.z);
        if (direction != null || position.distanceSquared(member.appliedPosition) > 1e-10f) {
            agent.moveSpatial(position, direction, tpf);
            member.appliedPosition.set(spatial.getWorldTranslation());
        }
    }

    // ---------------------------------------------------------------- places and paths

    /**
     * Follows changes of the spatial, the navigation mesh and the goal.
     */
    private void prepare(CrowdMember member, int version, float tpf, NavMeshQuery query) {
        QueryFilter filter = member.filter.getDetourFilter();
        member.timeSincePath += tpf;
        boolean changed = member.checkedVersion != version || member.recheck;
        if (member.externalPosition != null) {
            Vector3f position = member.externalPosition;
            member.externalPosition = null;
            if (!member.placed || !isValid(query, filter, member.path.get(0))
                    || !slideTo(member, position, query, filter)) {
                place(member, position, query, filter);
            }
        } else if (!member.placed && changed) {
            place(member, new Vector3f(member.x, member.y, member.z), query, filter);
            if (!member.placed && member.linkEscape != null) {
                place(member, member.linkEscape, query, filter);
            }
        }
        member.linkEscape = null;
        if (!member.placed) {
            member.checkedVersion = version;
            member.recheck = false;
            return;
        }

        if (changed && member.link == null) {
            member.checkedVersion = version;
            member.recheck = false;
            if (!isValid(query, filter, member.path.get(0))) {
                place(member, new Vector3f(member.x, member.y, member.z), query, filter);
                if (!member.placed) {
                    return;
                }
            }
            cutPath(member, query, filter);
        }
        if (member.goal != null && !member.goalReachable && member.timeSincePath > 0.5f
                && member.checkedPathVersion != version) {
            member.pathWanted = true; // maybe there is a way now
        }
        if (member.goalChanged && !member.pathWanted) {
            member.pathWanted = !moveTarget(member, query, filter);
        }
        member.goalChanged = false;
    }

    /**
     * Forgets the part of a path that doesn't exist anymore.
     */
    private static void cutPath(CrowdMember member, NavMeshQuery query, QueryFilter filter) {
        for (int i = 1; i < member.path.size(); ++i) {
            if (!isValid(query, filter, member.path.get(i))) {
                member.path.subList(i, member.path.size()).clear();
                member.pathWanted = member.goal != null;
                return;
            }
        }
    }

    private static boolean isValid(NavMeshQuery query, QueryFilter filter, long ref) {
        Result<Tupple2<MeshTile, Poly>> polygon =
                query.getAttachedNavMesh().getTileAndPolyByRef(ref);
        return polygon.succeeded()
                && filter.passFilter(ref, polygon.result.first, polygon.result.second);
    }

    /**
     * Puts an agent on the navigation mesh.
     */
    private void place(CrowdMember member, Vector3f position, NavMeshQuery query,
            QueryFilter filter) {
        FindNearestPolyResult nearest = NavMesh.findNearest(query, position,
                navMesh.getSearchDistance(), filter);
        member.path.clear();
        member.wallsKnown = false;
        member.placed = nearest != null;
        member.pathWanted = member.goal != null;
        if (nearest == null) {
            member.x = position.x;
            member.y = position.y;
            member.z = position.z;
            stop(member);
        } else {
            member.path.add(nearest.getNearestRef());
            setPosition(member, nearest.getNearestPos());
        }
    }

    private static void setPosition(CrowdMember member, float[] position) {
        member.x = position[0];
        member.y = position[1];
        member.z = position[2];
    }

    /**
     * Moves an agent over the ground to a place nearby.
     *
     * @return false if it can't be reached
     */
    private boolean slideTo(CrowdMember member, Vector3f position, NavMeshQuery query,
            QueryFilter filter) {
        float distance = navMesh.getSearchDistance();
        float x = position.x - member.x;
        float z = position.z - member.z;
        if (x * x + z * z > distance * distance) {
            return false;
        }
        float oldX = member.x;
        float oldY = member.y;
        float oldZ = member.z;
        move(member, position.x, position.z, query, filter);
        x = position.x - member.x;
        z = position.z - member.z;
        boolean reached = x * x + z * z <= 0.05f * 0.05f
                && Math.abs(position.y - member.y) <= distance;
        if (!reached) {
            // It may have been pushed off the navigation mesh. Then its edge is as close as it gets.
            FindNearestPolyResult nearest = NavMesh.findNearest(query, position, distance, filter);
            reached = nearest != null && distance(nearest.getNearestPos(),
                    new float[] {member.x, member.y, member.z}) < 0.05f;
        }
        if (!reached) {
            member.x = oldX;
            member.y = oldY;
            member.z = oldZ;
            return false;
        }
        return true;
    }

    /**
     * Moves an agent as far as the ground reaches.
     */
    private static void move(CrowdMember member, float x, float z, NavMeshQuery query,
            QueryFilter filter) {
        Result<MoveAlongSurfaceResult> moved = query.moveAlongSurface(member.path.get(0),
                new float[] {member.x, member.y, member.z}, new float[] {x, member.y, z}, filter);
        if (moved.failed()) {
            return;
        }
        replaceStart(member.path, moved.result.getVisited());
        float[] position = moved.result.getResultPos();
        Result<Float> height = query.getPolyHeight(member.path.get(0), position);
        if (height.succeeded()) {
            position[1] = height.result;
        }
        setPosition(member, position);
    }

    /**
     * Changes the start of a path after the agent went over some polygons.
     *
     * @param visited the polygons from the old to the new start
     */
    private static void replaceStart(List<Long> path, List<Long> visited) {
        // The last polygon of the path that was visited
        for (int i = Math.min(path.size(), 64) - 1; i >= 0; --i) {
            int k = visited.lastIndexOf(path.get(i));
            if (k >= 0) {
                path.subList(0, i).clear();
                for (int n = k + 1; n < visited.size(); ++n) {
                    path.add(0, visited.get(n)); // the way back to the path
                }
                return;
            }
        }
    }

    /**
     * Changes the end of a path if the goal has only moved a bit.
     *
     * @return false if a new path is needed
     */
    private boolean moveTarget(CrowdMember member, NavMeshQuery query, QueryFilter filter) {
        if (!member.goalReachable) {
            return false;
        }
        FindNearestPolyResult nearest = NavMesh.findNearest(query, member.goal,
                navMesh.getSearchDistance(), filter);
        if (nearest == null) {
            return false;
        }
        float[] target = nearest.getNearestPos();
        float moved = distance(target, member.plannedTarget);
        float left = distance(target, new float[] {member.x, member.y, member.z});
        if (moved > 0.1f * left && moved > 0.5f * member.radius) {
            return false;
        }
        int index = member.path.lastIndexOf(nearest.getNearestRef());
        if (index < 0) {
            Result<MoveAlongSurfaceResult> way = query.moveAlongSurface(
                    member.path.get(member.path.size() - 1), member.target, target, filter);
            if (way.failed() || distance(way.result.getResultPos(), target) > 0.1f) {
                return false;
            }
            List<Long> visited = way.result.getVisited();
            for (int i = 1; i < visited.size(); ++i) {
                member.path.add(visited.get(i));
            }
            index = member.path.lastIndexOf(nearest.getNearestRef());
            if (index < 0) {
                return false;
            }
        }
        if (index + 1 < member.path.size()) {
            member.path.subList(index + 1, member.path.size()).clear();
        }
        member.target = target;
        return true;
    }

    private static float distance(float[] a, float[] b) {
        float x = a[0] - b[0];
        float y = a[1] - b[1];
        float z = a[2] - b[2];
        return FastMath.sqrt(x * x + y * y + z * z);
    }

    private void findPaths() {
        List<CrowdMember> waiting = new ArrayList<>();
        for (CrowdMember member : members) {
            if (member.pathWanted && member.placed) {
                waiting.add(member);
            }
        }
        if (waiting.size() > PATHS_PER_FRAME) {
            // Those whose path is the oldest. Without any path it is more urgent, but others still
            // get their turn.
            waiting.sort(Comparator.comparingDouble(member -> -member.timeSincePath
                    - (member.path.size() > 1 ? 0f : 1f)));
            waiting = waiting.subList(0, PATHS_PER_FRAME);
        }
        int version = navMesh.getVersion();
        forEach(waiting, (member, index, query, scratch) -> findPath(member, version, query));
    }

    private void findPath(CrowdMember member, int version, NavMeshQuery query) {
        QueryFilter filter = member.filter.getDetourFilter();
        member.pathWanted = false;
        member.timeSincePath = 0f;
        member.checkedPathVersion = version;
        float[] start = member.link != null ? NavFilter.toArray(member.linkTo)
                : new float[] {member.x, member.y, member.z};
        long startRef = member.path.get(0);
        if (!isValid(query, filter, startRef)) {
            member.pathWanted = true; // the end of the current link, so wait until it is over
            return;
        }

        // The goal may be somewhere without a navigation mesh. Then look around it.
        float searchDistance = navMesh.getSearchDistance();
        FindNearestPolyResult nearest =
                NavMesh.findNearest(query, member.goal, searchDistance, filter);
        boolean close = nearest != null;
        float limit = distance(start, NavFilter.toArray(member.goal));
        for (float d = searchDistance * 4f; nearest == null && d < limit * 2f; d *= 4f) {
            nearest = NavMesh.findNearest(query, member.goal, d, filter);
        }
        List<Long> path = nearest == null ? null : NavMesh.findPolygons(query, startRef, start,
                nearest.getNearestRef(), nearest.getNearestPos(), filter, member.uniformFilter);
        if (path == null) {
            member.path.subList(1, member.path.size()).clear();
            member.target = start;
            member.plannedTarget = start;
            member.goalReachable = false;
            return;
        }
        long last = path.get(path.size() - 1);
        float[] target = nearest.getNearestPos();
        boolean complete = last == nearest.getNearestRef();
        if (!complete) {
            Result<ClosestPointOnPolyResult> closest = query.closestPointOnPoly(last, target);
            target = closest.failed() ? start : closest.result.getClosest();
        }
        member.path = path;
        member.target = target;
        member.plannedTarget = target;
        member.goalReachable = complete && close;
        member.shortcutTimer = SHORTCUT_INTERVAL * member.individuality;
    }

    // ---------------------------------------------------------------- moving

    private void step(float time) {
        buildGrid();
        forEach(members, (member, index, query, scratch) -> steer(member, time, query, scratch));
        forEach(members, (member, index, query, scratch) -> advance(member, time, query, scratch));
        updateLinks(time);
        for (CrowdMember member : new ArrayList<>(members)) {
            if (member.linkFinished && member.link != null) {
                NavLink link = member.link;
                leaveLink(member, link);
            }
            if (member.arrived) {
                member.arrived = false;
                Vector3f goal = member.goal;
                boolean reachable = member.goalReachable;
                member.requestStop();
                member.reachedGoal = goal;
                for (NavAgentListener listener : member.agent.getListeners()) {
                    listener.arrived(member.agent, reachable);
                }
            }
        }
    }

    /**
     * Finds the next velocity. It must not change anything that other agents read.
     */
    private void steer(CrowdMember member, float time, NavMeshQuery query, Scratch scratch) {
        member.nextVelocityX = 0f;
        member.nextVelocityZ = 0f;
        member.nextWishX = 0f;
        member.nextWishZ = 0f;
        member.linkWanted = false;
        member.atLink = false;
        if (!member.placed || member.link != null) {
            return;
        }
        if (member.checkedVersion != navMesh.getVersion()) {
            // Changed since the update began, or while it was on a link
            if (!isValid(query, member.filter.getDetourFilter(), member.path.get(0))) {
                return;
            }
            cutPath(member, query, member.filter.getDetourFilter());
        }
        Vector3f preferred = scratch.vector.set(0f, 0f, 0f);
        boolean onTheWay = member.goal != null && !(member.pathWanted && member.path.size() == 1);
        findNeighbors(member, scratch);
        if (onTheWay) {
            findPreferredVelocity(member, time, query, preferred);
        } else if (member.goal == null && member.avoiding) {
            makeRoom(member, scratch, preferred);
        }
        member.nextWishX = preferred.x;
        member.nextWishZ = preferred.z;
        boolean standing = preferred.x == 0f && preferred.z == 0f
                && member.velocityX == 0f && member.velocityZ == 0f;
        if (member.avoiding && scratch.numNeighbors > 0) {
            if (onTheWay && member.reachedByNeighbor(scratch.neighbors, scratch.numNeighbors)) {
                member.arriving = true;
                member.nextWishX = 0f;
                member.nextWishZ = 0f;
                preferred.set(0f, 0f, 0f);
            }
            if (!standing || isTouched(member, scratch)) {
                avoid(member, preferred, query, scratch);
            }
        }

        // It can't change its velocity at once
        float x = preferred.x - member.velocityX;
        float z = preferred.z - member.velocityZ;
        float change = FastMath.sqrt(x * x + z * z);
        float maxChange = member.agent.getMaxAcceleration() * time;
        float part = change > maxChange ? maxChange / change : 1f;
        member.nextVelocityX = member.velocityX + x * part;
        member.nextVelocityZ = member.velocityZ + z * part;
    }

    private void findPreferredVelocity(CrowdMember member, float time, NavMeshQuery query,
            Vector3f store) {
        QueryFilter filter = member.filter.getDetourFilter();
        float[] position = {member.x, member.y, member.z};
        float[] end = member.target;
        List<Long> path = member.path;
        int size = Math.min(path.size(), STEERING_POLYGONS);
        boolean toLink = false;
        for (int i = 1; i < size; ++i) {
            if (NavMesh.isLink(query, path.get(i))) {
                Result<Tupple2<float[], float[]>> ends = query.getAttachedNavMesh()
                        .getOffMeshConnectionPolyEndPoints(path.get(i - 1), path.get(i));
                if (ends.succeeded()) {
                    end = ends.result.first;
                    toLink = true;
                }
                size = i;
                break;
            }
        }
        boolean toGoal = !toLink && size == path.size();

        if (size == 1) {
            // Straight ahead
            setPreferred(member, end, null, toGoal, toLink, time, store);
            return;
        }
        List<Long> part = path.subList(0, size);
        Result<List<StraightPathItem>> corners = query.findStraightPath(position, end, part, 4, 0);
        if (corners.failed()) {
            return;
        }
        float[] next = null;
        float[] afterNext = null;
        for (StraightPathItem corner : corners.result) {
            float[] place = corner.getPos();
            float x = place[0] - member.x;
            float z = place[2] - member.z;
            if (next != null) {
                afterNext = place;
                break;
            } else if (x * x + z * z > 0.01f * 0.01f) {
                next = place;
            }
        }
        if (next == null) {
            next = end;
        }
        // Whether this corner is the last one
        boolean last = afterNext == null;
        setPreferred(member, next, afterNext, toGoal && last, toLink && last, time, store);

        member.shortcutTimer -= time;
        if (member.shortcutTimer <= 0f && member.uniformFilter) {
            member.shortcutTimer = SHORTCUT_INTERVAL;
            takeShortcut(member, position, last ? next : afterNext, size, query, filter);
        }
    }

    private static void setPreferred(CrowdMember member, float[] next, float[] afterNext,
            boolean toGoal, boolean toLink, float time, Vector3f store) {
        float x = next[0] - member.x;
        float z = next[2] - member.z;
        float distance = FastMath.sqrt(x * x + z * z);
        if (toLink) {
            member.atLink = distance < Math.max(0.5f * member.radius, 0.05f);
            member.linkWanted = distance < Math.max(4f * member.radius, 0.05f);
            if (member.linkWanted && member.linkBlocked) {
                // Makes room for those who arrive here
                if (distance < 2.5f * member.radius && distance > 1e-3f) {
                    float away = -0.5f * member.maxSpeed / distance;
                    store.set(x * away, 0f, z * away);
                }
                return;
            }
        }
        float speed = member.maxSpeed;
        if (toGoal) {
            if (distance <= Math.max(member.agent.getStopDistance(), 0.01f)) {
                // Otherwise, this is only where it was sent before
                member.arriving = !member.pathWanted;
                return;
            }
            // So that it can stop there
            float braking = 0.5f * member.agent.getMaxAcceleration();
            speed = Math.min(speed, FastMath.sqrt(2f * braking * distance));
            speed = Math.min(speed, distance / time);
        } else if (toLink) {
            speed = Math.min(speed, distance / time);
        }
        if (distance < 1e-4f) {
            return;
        }
        store.set(x / distance * speed, 0f, z / distance * speed);
        if (afterNext != null) {
            // Begin the turn before the corner
            float x2 = afterNext[0] - next[0];
            float z2 = afterNext[2] - next[2];
            float length = FastMath.sqrt(x2 * x2 + z2 * z2);
            float ahead = 0.15f * speed; // where it will be soon
            if (length > 1e-4f && distance < ahead) {
                float blend = 0.5f * (1f - distance / ahead);
                float dx = (1f - blend) * x / distance + blend * x2 / length;
                float dz = (1f - blend) * z / distance + blend * z2 / length;
                float norm = FastMath.sqrt(dx * dx + dz * dz);
                if (norm > 1e-3f) {
                    store.set(dx / norm * speed, 0f, dz / norm * speed);
                }
            }
        }
    }

    /**
     * Leaves the polygons of the path if there is a straight way to one of the next corners.
     */
    private static void takeShortcut(CrowdMember member, float[] position, float[] corner,
            int size, NavMeshQuery query, QueryFilter filter) {
        Result<RaycastHit> ray = query.raycast(member.path.get(0), position, corner, filter, 0, 0L);
        if (ray.failed() || ray.result.t < 1f || ray.result.path.size() < 2) {
            return;
        }
        List<Long> way = ray.result.path;
        for (int i = size - 1; i > 0; --i) {
            int k = way.lastIndexOf(member.path.get(i));
            if (k >= 0) {
                if (k < i) {
                    List<Long> path = new ArrayList<>(way.subList(0, k));
                    path.addAll(member.path.subList(i, member.path.size()));
                    member.path = path;
                }
                return;
            }
        }
    }

    // ---------------------------------------------------------------- avoiding each other

    private void buildGrid() {
        int count = members.size();
        float sum = 0f;
        maxRadius = 0f;
        for (CrowdMember member : members) {
            maxRadius = Math.max(maxRadius, member.radius);
            sum += member.radius + member.maxSpeed * LOOK_AHEAD;
        }
        // The average, so that a single fast agent doesn't make it slow for everybody
        cellSize = Math.max(0.1f, sum / count + maxRadius);
        int numBuckets = Integer.highestOneBit(Math.max(count, 8)) * 2;
        if (bucketStart.length != numBuckets + 1) {
            bucketStart = new int[numBuckets + 1];
        } else {
            java.util.Arrays.fill(bucketStart, 0);
        }
        if (sorted.length < count || sorted.length > count * 4 + 64) {
            sorted = new CrowdMember[count];
            cellX = new int[count];
            cellZ = new int[count];
        } else {
            java.util.Arrays.fill(sorted, count, sorted.length, null);
        }
        for (CrowdMember member : members) {
            ++bucketStart[getBucket(getCell(member.x), getCell(member.z)) + 1];
        }
        for (int i = 0; i < numBuckets; ++i) {
            bucketStart[i + 1] += bucketStart[i];
        }
        // Backwards, so that each bucket keeps the order of the agents
        for (int i = count - 1; i >= 0; --i) {
            CrowdMember member = members.get(i);
            int x = getCell(member.x);
            int z = getCell(member.z);
            int index = --bucketStart[getBucket(x, z) + 1];
            sorted[index] = member;
            cellX[index] = x;
            cellZ[index] = z;
        }
        // Now the start of bucket i is at i + 1
        System.arraycopy(bucketStart, 1, bucketStart, 0, numBuckets);
        bucketStart[numBuckets] = count;
    }

    private int getCell(float coordinate) {
        return (int) Math.floor(coordinate / cellSize);
    }

    private int getBucket(int x, int z) {
        int hash = x * 0x9E3779B1 + z * 0x85EBCA77;
        return (hash ^ hash >>> 15) & bucketStart.length - 2;
    }

    private void findNeighbors(CrowdMember member, Scratch scratch) {
        scratch.numNeighbors = 0;
        int x = getCell(member.x);
        int z = getCell(member.z);
        float reach = member.radius + member.maxSpeed * LOOK_AHEAD;
        float cells = (float) Math.ceil((reach + maxRadius) / cellSize);
        if ((2f * cells + 1f) * (2f * cells + 1f) > members.size() + 9) {
            for (CrowdMember other : members) {
                checkNeighbor(member, other, reach, scratch);
            }
            return;
        }
        int range = (int) cells;
        for (int cz = z - range; cz <= z + range; ++cz) {
            for (int cx = x - range; cx <= x + range; ++cx) {
                int bucket = getBucket(cx, cz);
                for (int i = bucketStart[bucket]; i < bucketStart[bucket + 1]; ++i) {
                    if (cellX[i] == cx && cellZ[i] == cz) {
                        checkNeighbor(member, sorted[i], reach, scratch);
                    }
                }
            }
        }
    }

    private static void checkNeighbor(CrowdMember member, CrowdMember other, float reach,
            Scratch scratch) {
        if (other == member || !other.placed) {
            return;
        }
        float dx = other.x - member.x;
        float dz = other.z - member.z;
        float distance = FastMath.sqrt(dx * dx + dz * dz) - other.radius;
        if (distance < reach && other.y < member.y + member.height
                && member.y < other.y + other.height) {
            addNeighbor(scratch, other, distance);
        }
    }

    private static void addNeighbor(Scratch scratch, CrowdMember other, float distance) {
        int i = scratch.numNeighbors;
        if (i == MAX_NEIGHBORS) {
            if (distance >= scratch.distances[i - 1]) {
                return;
            }
            --i;
        } else {
            ++scratch.numNeighbors;
        }
        for (; i > 0 && scratch.distances[i - 1] > distance; --i) {
            scratch.distances[i] = scratch.distances[i - 1];
            scratch.neighbors[i] = scratch.neighbors[i - 1];
        }
        scratch.distances[i] = distance;
        scratch.neighbors[i] = other;
    }

    /**
     * Lets an agent that only stands around step aside for those who can't get past it.
     */
    private static void makeRoom(CrowdMember member, Scratch scratch, Vector3f store) {
        for (int i = 0; i < scratch.numNeighbors; ++i) {
            CrowdMember other = scratch.neighbors[i];
            float wish = FastMath.sqrt(other.wishX * other.wishX + other.wishZ * other.wishZ);
            if (other.goal == null || other.stuckTime < 0.5f || wish == 0f
                    || scratch.distances[i] > member.radius * 1.5f) {
                continue;
            }
            float dx = member.x - other.x;
            float dz = member.z - other.z;
            float side = other.wishX * dz - other.wishZ * dx;
            if (dx * other.wishX + dz * other.wishZ > 0f) {
                float speed = (side >= 0f ? 0.5f : -0.5f) * member.maxSpeed / wish;
                store.set(-other.wishZ * speed, 0f, other.wishX * speed);
                return;
            }
        }
    }

    /**
     * Returns whether anything is so close that an agent that stands must react.
     */
    private static boolean isTouched(CrowdMember member, Scratch scratch) {
        for (int i = 0; i < scratch.numNeighbors; ++i) {
            CrowdMember other = scratch.neighbors[i];
            float speed = FastMath.sqrt(other.velocityX * other.velocityX
                    + other.velocityZ * other.velocityZ);
            if (scratch.distances[i] < member.radius * 0.98f + speed * HORIZON) {
                return true;
            }
        }
        return false;
    }

    private void avoid(CrowdMember member, Vector3f preferred, NavMeshQuery query,
            Scratch scratch) {
        VelocitySolver solver = scratch.solver;
        solver.clear();
        addWalls(member, query, solver);
        float weight = getCurrentWeight(member);
        float wish = FastMath.sqrt(preferred.x * preferred.x + preferred.z * preferred.z);
        float reach = member.radius + member.maxSpeed * LOOK_AHEAD;
        float oncoming = 0f;
        for (int i = 0; i < scratch.numNeighbors; ++i) {
            CrowdMember other = scratch.neighbors[i];
            float dx = other.x - member.x;
            float dz = other.z - member.z;
            if (dx * dx + dz * dz < 1e-6f) {
                // At the same place, so each goes its own way
                float angle = (member.individuality + other.individuality) * FastMath.TWO_PI;
                float small = member.id < other.id ? 1e-3f : -1e-3f;
                dx = small * FastMath.cos(angle);
                dz = small * FastMath.sin(angle);
            }
            float radius = member.radius + other.radius;
            float otherWish = FastMath.sqrt(other.wishX * other.wishX + other.wishZ * other.wishZ);
            float horizon = HORIZON;
            if (wish > 0f && otherWish > 0f) {
                float opposed = -(preferred.x * other.wishX + preferred.z * other.wishZ)
                        / (wish * otherWish);
                // Also if they come from different sides, but want to go where the other one is
                float distance = Math.max(FastMath.sqrt(dx * dx + dz * dz), 1e-6f);
                float blocking = Math.max(opposed, Math.min(
                        (dx * preferred.x + dz * preferred.z) / (distance * wish),
                        -(dx * other.wishX + dz * other.wishZ) / (distance * otherWish)));
                float stuckTime = Math.max(member.stuckTime, other.stuckTime);
                float stuck = FastMath.saturate((stuckTime - 1f) / (SQUEEZE_TIME - 1f));
                float late = FastMath.saturate(
                        (stuckTime - SQUEEZE_TIME) / (MAX_STUCK_TIME - SQUEEZE_TIME));
                float squeeze = blocking * FastMath.interpolateLinear(late, SQUEEZE, 1f);
                float aside = FastMath.interpolateLinear(late, SQUEEZE_ASIDE, SQUEEZE);
                horizon = FastMath.interpolateLinear(stuck, HORIZON, STUCK_HORIZON);
                radius *= 1f - stuck * Math.max(aside, squeeze);
                if (opposed > 0f) {
                    if (dx * preferred.x + dz * preferred.z > 0f) {
                        float close = 1f - Math.max(0f, scratch.distances[i]) / reach;
                        oncoming = Math.max(oncoming, opposed * close);
                    }
                }
            } else if (wish > 0f && dx * preferred.x + dz * preferred.z > 0f) {
                // It stands in the way and doesn't make room
                float late = FastMath.saturate((member.stuckTime - SQUEEZE_TIME)
                        / (MAX_STUCK_TIME - SQUEEZE_TIME));
                radius *= 1f - late;
            }
            float share = 1f;
            if (other.avoiding && other.link == null) {
                float otherWeight = getCurrentWeight(other);
                share = otherWeight / (weight + otherWeight);
            }
            solver.addNeighbor(dx, dz, member.velocityX, member.velocityZ, other.velocityX,
                    other.velocityZ, radius, share, horizon, SEPARATION_TIME);
        }
        // Everybody keeps to the right, so that two groups form lanes instead of a jam. The small
        // difference between agents breaks symmetries.
        float angle = KEEP_RIGHT * oncoming + (member.individuality - 0.5f) * 0.06f;
        solver.solve(preferred.x - angle * preferred.z, preferred.z + angle * preferred.x,
                member.maxSpeed);
        preferred.set(solver.x, 0f, solver.y);
    }

    /**
     * Those who don't get on become heavier, each at its own rate, until somebody gives way.
     */
    private static float getCurrentWeight(CrowdMember member) {
        return member.weight * (1f + 3f * member.stuckTime * member.individuality);
    }

    private void addWalls(CrowdMember member, NavMeshQuery query, VelocitySolver solver) {
        float reach = member.maxSpeed * WALL_HORIZON;
        float moved = 0.5f * member.radius;
        float x = member.x - member.wallsX;
        float z = member.z - member.wallsZ;
        if (!member.wallsKnown || member.wallsVersion != member.checkedVersion
                || x * x + z * z > moved * moved) {
            findWalls(member, reach + moved, query);
        }
        for (int i = 0; i < member.numWalls; ++i) {
            float[] walls = member.walls;
            float x1 = walls[i * 6] - member.x;
            float z1 = walls[i * 6 + 1] - member.z;
            float dx = walls[i * 6 + 2] - walls[i * 6];
            float dz = walls[i * 6 + 3] - walls[i * 6 + 1];
            float t = -(x1 * dx + z1 * dz) / Math.max(dx * dx + dz * dz, 1e-9f);
            // Only walls that it stands in front of. The ends of others must not stop it, or it
            // couldn't get around corners.
            if (t > 0f && t < 1f) {
                float normalX = walls[i * 6 + 4];
                float normalZ = walls[i * 6 + 5];
                float distance = x1 * normalX + z1 * normalZ;
                // If it is behind, it is the other side of something thin
                if (distance < reach && distance > -0.05f * member.radius - 1e-3f) {
                    solver.addWall(normalX, normalZ, Math.max(0f, distance) / WALL_HORIZON);
                }
            }
        }
    }

    private static void findWalls(CrowdMember member, float reach, NavMeshQuery query) {
        QueryFilter filter = member.filter.getDetourFilter();
        member.wallsKnown = true;
        member.wallsVersion = member.checkedVersion;
        member.wallsX = member.x;
        member.wallsZ = member.z;
        member.numWalls = 0;
        Result<FindLocalNeighbourhoodResult> polygons = query.findLocalNeighbourhood(
                member.path.get(0), new float[] {member.x, member.y, member.z}, reach, filter);
        if (polygons.failed()) {
            return;
        }
        for (long ref : polygons.result.getRefs()) {
            Result<GetPolyWallSegmentsResult> segments =
                    query.getPolyWallSegments(ref, false, filter);
            if (segments.failed() || segments.result.getSegmentVerts().isEmpty()) {
                continue;
            }
            Tupple2<MeshTile, Poly> polygon =
                    query.getAttachedNavMesh().getTileAndPolyByRef(ref).result;
            float centerX = 0f;
            float centerZ = 0f;
            int corners = polygon.second.vertCount;
            for (int i = 0; i < corners; ++i) {
                int vertex = polygon.second.verts[i] * 3;
                centerX += polygon.first.data.verts[vertex] / corners;
                centerZ += polygon.first.data.verts[vertex + 2] / corners;
            }
            for (float[] segment : segments.result.getSegmentVerts()) {
                addWall(member, segment, centerX, centerZ, reach);
            }
        }
    }

    private static void addWall(CrowdMember member, float[] segment, float centerX, float centerZ,
            float reach) {
        float dx = segment[3] - segment[0];
        float dz = segment[5] - segment[2];
        float lengthSquared = dx * dx + dz * dz;
        if (lengthSquared < 1e-8f) {
            return;
        }
        float x = segment[0] - member.x;
        float z = segment[2] - member.z;
        float t = FastMath.clamp(-(x * dx + z * dz) / lengthSquared, 0f, 1f);
        x += t * dx;
        z += t * dz;
        if (x * x + z * z > reach * reach) {
            return;
        }
        float length = FastMath.sqrt(lengthSquared);
        float normalX = dz / length;
        float normalZ = -dx / length;
        if (normalX * (centerX - segment[0]) + normalZ * (centerZ - segment[2]) > 0f) {
            normalX = -normalX;
            normalZ = -normalZ;
        }
        int i = member.numWalls++ * 6;
        if (i == member.walls.length) {
            member.walls = java.util.Arrays.copyOf(member.walls, Math.max(24, i * 2));
        }
        member.walls[i] = segment[0];
        member.walls[i + 1] = segment[2];
        member.walls[i + 2] = segment[3];
        member.walls[i + 3] = segment[5];
        member.walls[i + 4] = normalX;
        member.walls[i + 5] = normalZ;
    }

    // ---------------------------------------------------------------- after that

    private void advance(CrowdMember member, float time, NavMeshQuery query, Scratch scratch) {
        if (!member.placed) {
            return;
        }
        if (member.link != null) {
            advanceOnLink(member, time, scratch);
            return;
        }
        member.arrived = member.arriving && member.goal != null;
        member.arriving = false;
        member.wishX = member.nextWishX;
        member.wishZ = member.nextWishZ;

        float speed = FastMath.sqrt(member.nextVelocityX * member.nextVelocityX
                + member.nextVelocityZ * member.nextVelocityZ);
        boolean walking = member.wishX != 0f || member.wishZ != 0f;
        boolean queueing = member.linkWanted
                && (member.linkBlocked || member.linkBusy || member.atLink);
        boolean waiting = member.goal != null && !member.arrived && !queueing && walking
                && speed < 0.25f * member.maxSpeed;
        member.stuckTime = waiting ? Math.min(MAX_STUCK_TIME, member.stuckTime + time)
                : Math.max(0f, member.stuckTime - 2f * time);
        if (speed < 1e-3f && !walking) {
            stop(member);
            return;
        }
        float oldX = member.x;
        float oldY = member.y;
        float oldZ = member.z;
        float newX = oldX + member.nextVelocityX * time;
        float newZ = oldZ + member.nextVelocityZ * time;
        move(member, newX, newZ, query, member.filter.getDetourFilter());
        member.velocityX = member.nextVelocityX;
        member.velocityY = (member.y - oldY) / time;
        member.velocityZ = member.nextVelocityZ;
        float missing = Math.abs(newX - member.x) + Math.abs(newZ - member.z);
        float rounding = 1e-6f * (Math.abs(newX) + Math.abs(newZ));
        if (missing > 0.02f * speed * time + rounding) {
            // A wall has stopped it
            member.velocityX = (member.x - oldX) / time;
            member.velocityZ = (member.z - oldZ) / time;
        }
    }

    private static void advanceOnLink(CrowdMember member, float time, Scratch scratch) {
        member.linkTime += time;
        float progress = member.linkDuration <= 0f ? 1f
                : Math.min(1f, member.linkTime / member.linkDuration);
        Vector3f position = member.linkMotion.getPosition(member.linkFrom, member.linkTo, progress,
                scratch.vector);
        if (progress >= 1f) {
            position = member.linkTo;
            member.linkFinished = true;
        }
        if (member.linkDuration > 0f) {
            member.velocityX = (position.x - member.x) / time;
            member.velocityY = (position.y - member.y) / time;
            member.velocityZ = (position.z - member.z) / time;
        }
        member.x = position.x;
        member.y = position.y;
        member.z = position.z;
    }

    /**
     * Lets agents enter links, but only so many that they don't run into each other there.
     */
    private void updateLinks(float time) {
        List<CrowdMember> waiting = null;
        for (CrowdMember member : members) {
            if (member.linkWanted && !member.arrived) {
                if (waiting == null) {
                    waiting = new ArrayList<>();
                }
                waiting.add(member);
                member.linkWaitTime += time;
            } else {
                member.linkWaitTime = 0f;
                member.linkBlocked = false;
                member.linkBusy = false;
                member.exitWaitTime = 0f;
            }
        }
        if (waiting == null) {
            return;
        }
        // First of all, find out which link each of them wants
        Map<CrowdMember, NavLink> wanted = new IdentityHashMap<>();
        List<CrowdMember> candidates = waiting;
        navMesh.read(query -> {
            for (CrowdMember member : candidates) {
                NavLink link = findNextLink(member, query);
                if (link != null) {
                    wanted.put(member, link);
                }
            }
            return null;
        });
        for (CrowdMember member : waiting) {
            NavLink link = wanted.get(member);
            if (link == null || !member.linkWanted) {
                continue; // a listener may have stopped it
            }
            member.linkBlocked = isLinkBlocked(member, link, waiting, wanted);
            member.linkBusy = linkUsers.containsKey(link);
            if (!member.linkBlocked && member.atLink) {
                NavLinkMotion motion =
                        member.agent.getLinkMotion(link, member.linkFrom, member.linkTo);
                float duration = motion.getDuration(member.agent, member.linkFrom, member.linkTo);
                if (!hasSpace(member, link, motion, duration)) {
                    continue;
                }
                member.exitWaitTime += time;
                if (member.exitWaitTime > MAX_LINK_WAIT || isExitFree(member)) {
                    enterLink(member, link, motion, duration);
                }
            }
        }
    }

    /**
     * Finds the next link of the path and both of its ends.
     */
    private NavLink findNextLink(CrowdMember member, NavMeshQuery query) {
        for (int i = 1; i < member.path.size() - 1; ++i) {
            long ref = member.path.get(i);
            if (NavMesh.isLink(query, ref)) {
                Result<Tupple2<float[], float[]>> ends = query.getAttachedNavMesh()
                        .getOffMeshConnectionPolyEndPoints(member.path.get(i - 1), ref);
                NavLink link = navMesh.getLink(ref);
                if (ends.failed() || link == null) {
                    return null;
                }
                Vector3f entry = NavFilter.toVector(ends.result.first);
                member.linkForward = entry.distanceSquared(link.getStart())
                        <= entry.distanceSquared(link.getEnd());
                member.linkFrom.set(member.x, member.y, member.z);
                member.linkTo.set(NavFilter.toVector(ends.result.second));
                member.linkIndex = i;
                return link;
            }
        }
        return null;
    }

    /**
     * Returns whether an agent must wait for others that come from the other end.
     */
    private boolean isLinkBlocked(CrowdMember member, NavLink link, List<CrowdMember> waiting,
            Map<CrowdMember, NavLink> wanted) {
        for (CrowdMember user : linkUsers.getOrDefault(link, List.of())) {
            if (user.linkForward != member.linkForward) {
                return true;
            }
        }
        for (CrowdMember other : waiting) {
            if (wanted.get(other) == link && other.linkForward != member.linkForward
                    && other.linkWaitTime > Math.max(MAX_LINK_WAIT, member.linkWaitTime)) {
                return true; // they have waited long enough
            }
        }
        return false;
    }

    /**
     * Returns whether those who went before are far enough away, and stay so until they arrive.
     */
    private boolean hasSpace(CrowdMember member, NavLink link, NavLinkMotion motion,
            float duration) {
        for (CrowdMember user : linkUsers.getOrDefault(link, List.of())) {
            float left = user.linkDuration - user.linkTime;
            if (!(left > 0f)) {
                continue; // about to leave it
            }
            for (int i = 0; i <= LINK_SAMPLES; ++i) {
                float time = left * i / LINK_SAMPLES;
                Vector3f other = i == LINK_SAMPLES ? user.linkTo : user.linkMotion.getPosition(
                        user.linkFrom, user.linkTo, (user.linkTime + time) / user.linkDuration,
                        new Vector3f());
                Vector3f own = time >= duration ? member.linkTo : motion.getPosition(
                        member.linkFrom, member.linkTo, time / duration, new Vector3f());
                if (isTooClose(own, member, other, user)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isTooClose(Vector3f a, CrowdMember first, Vector3f b,
            CrowdMember second) {
        float distance = (first.radius + second.radius) * 1.05f;
        float dx = a.x - b.x;
        float dz = a.z - b.z;
        return dx * dx + dz * dz < distance * distance && a.y < b.y + second.height
                && b.y < a.y + first.height;
    }

    /**
     * Returns whether nobody stands where a link ends.
     */
    private boolean isExitFree(CrowdMember member) {
        for (CrowdMember other : members) {
            if (other != member && other.placed && other.link == null && isTooClose(member.linkTo,
                    member, new Vector3f(other.x, other.y, other.z), other)) {
                return false;
            }
        }
        return true;
    }

    private void enterLink(CrowdMember member, NavLink link, NavLinkMotion motion,
            float duration) {
        member.link = link;
        member.linkWanted = false;
        member.linkBlocked = false;
        member.linkWaitTime = 0f;
        member.linkTime = 0f;
        member.stuckTime = 0f;
        member.path.subList(0, member.linkIndex + 1).clear();
        member.linkMotion = motion;
        member.linkDuration = duration;
        member.exitWaitTime = 0f;
        linkUsers.computeIfAbsent(link, key -> new ArrayList<>()).add(member);
        for (NavAgentListener listener : member.agent.getListeners()) {
            listener.linkStarted(member.agent, link);
        }
    }

    private void leaveLink(CrowdMember member) {
        if (member.link != null) {
            Vector3f position = new Vector3f(member.x, member.y, member.z);
            member.linkEscape = position.distanceSquared(member.linkFrom)
                    < position.distanceSquared(member.linkTo) ? member.linkFrom.clone()
                    : member.linkTo.clone();
            leaveLink(member, member.link);
            member.placed = false; // nobody knows where it is
        }
    }

    private void leaveLink(CrowdMember member, NavLink link) {
        member.link = null;
        member.linkMotion = null;
        member.linkFinished = false;
        member.wallsKnown = false;
        member.recheck = true;
        List<CrowdMember> users = linkUsers.get(link);
        users.remove(member);
        if (users.isEmpty()) {
            linkUsers.remove(link);
        }
        // It lands, and can't be faster than it can walk
        float speed = FastMath.sqrt(member.velocityX * member.velocityX
                + member.velocityZ * member.velocityZ);
        if (speed > member.maxSpeed) {
            member.velocityX *= member.maxSpeed / speed;
            member.velocityZ *= member.maxSpeed / speed;
        }
        member.velocityY = 0f;
        for (NavAgentListener listener : member.agent.getListeners()) {
            listener.linkFinished(member.agent, link);
        }
    }
}
