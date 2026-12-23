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

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import com.jme3.scene.control.ParallelControl;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Lets a character walk to its goal, around obstacles and other agents, and over links.
 *
 * <pre>
 * NavAgent agent = new NavAgent(navigation);
 * character.addControl(agent);
 * agent.moveTo(goal);
 * </pre>
 *
 * <p>Agents take part while they are enabled and their spatial is attached to a scene that is
 * updated. The attached {@link NavigationState} moves all of them together.
 *
 * <p>By default, the agent places the spatial on the navigation mesh, whose heights are not exact,
 * and turns it into the direction in which it walks (its positive Z axis points forward). A
 * character that is moved by something else, such as physics, can use {@link #getVelocity()}
 * instead, see {@link #setMovingSpatial(boolean)}. You can always place the spatial somewhere else
 * yourself: the agent goes on from there.
 */
public class NavAgent extends AbstractControl implements ParallelControl {

    private NavigationState navigation;
    /** What the crowd knows about this agent. */
    CrowdMember member = new CrowdMember(this);
    private List<NavAgentListener> listeners = new CopyOnWriteArrayList<>();
    private Map<String, NavLinkMotion> linkMotions = new HashMap<>();

    private float maxSpeed = 3.5f;
    private float maxAcceleration = 12f;
    private float turnSpeed = 8f;
    private float radius = 0f;
    private float height = 0f;
    private float stopDistance = 0.1f;
    private float weight = 1f;
    private boolean avoiding = true;
    private boolean movingSpatial = true;
    private NavFilter filter = new NavFilter();

    /**
     * For serialization only. Call {@link #setNavigation} after loading an agent.
     */
    protected NavAgent() {
    }

    /**
     * Creates an agent that stands still.
     *
     * @param navigation what moves the agent (not null, alias created)
     */
    public NavAgent(NavigationState navigation) {
        setNavigation(navigation);
    }

    /**
     * Sets what moves the agent. It isn't saved with the agent, so set it after loading one. The
     * agent keeps its goal.
     *
     * @param navigation the state (not null, alias created)
     */
    public final void setNavigation(NavigationState navigation) {
        if (navigation == null) {
            throw new IllegalArgumentException("The navigation state must not be null");
        }
        if (this.navigation != navigation) {
            this.navigation = navigation;
            Vector3f goal = member.goal;
            member = new CrowdMember(this);
            if (goal != null) {
                member.requestGoal(goal);
            }
        }
    }

    /**
     * Returns what moves the agent.
     *
     * @return the state, or null after loading
     */
    public NavigationState getNavigation() {
        return navigation;
    }

    // ---------------------------------------------------------------- what it does

    /**
     * Sends the agent to a goal. It starts within some frames, and keeps going to its old goal
     * until then. If there is no way to the goal, it goes to the closest place that it can reach.
     * To follow something that moves, call this again whenever it has moved. Listeners hear about
     * each arrival, also if the agent was there already.
     *
     * @param goal the goal in world space (not null, unaffected). It should be on the navigation
     *     mesh or close to it.
     */
    public void moveTo(Vector3f goal) {
        if (!Vector3f.isValidVector(goal)) {
            throw new IllegalArgumentException("The goal must be a valid vector");
        }
        member.requestGoal(goal);
    }

    /**
     * Stops the agent and forgets the goal. If it is on a link, it stops at the end of it.
     */
    public void stop() {
        member.requestStop();
    }

    /**
     * Returns whether the agent is on the way to a goal.
     *
     * @return true from {@link #moveTo} until it arrives or is stopped
     */
    public boolean isMoving() {
        return member.goal != null;
    }

    /**
     * Returns where the agent goes.
     *
     * @return a new vector in world space, or null if it has no goal
     */
    public Vector3f getGoal() {
        return member.goal == null ? null : member.goal.clone();
    }

    /**
     * Returns whether there is a way to the goal, as far as it is known.
     *
     * @return false if the agent has a goal that it can't reach
     */
    public boolean isGoalReachable() {
        return member.goal == null || member.goalReachable;
    }

    /**
     * Returns how the agent moves.
     *
     * @return a new vector in world units per second
     */
    public Vector3f getVelocity() {
        return new Vector3f(member.velocityX, member.velocityY, member.velocityZ);
    }

    /**
     * Returns where the agent is, or where it should be if something else moves the spatial.
     *
     * @return a new vector in world space
     */
    public Vector3f getPosition() {
        return new Vector3f(member.x, member.y, member.z);
    }

    /**
     * Returns whether the agent has found the navigation mesh. Otherwise, it doesn't move.
     *
     * @return true if it is on the navigation mesh or on a link
     */
    public boolean isOnNavMesh() {
        return member.placed;
    }

    /**
     * Returns which link the agent uses at the moment.
     *
     * @return the pre-existing instance, or null if it is on the ground
     */
    public NavLink getLink() {
        return member.link;
    }

    // ---------------------------------------------------------------- what it is like

    /**
     * Sets how fast the agent walks if nothing is in its way.
     *
     * @param maxSpeed the speed in world units per second (&gt;0, default=3.5)
     */
    public void setMaxSpeed(float maxSpeed) {
        this.maxSpeed = checkPositive(maxSpeed);
    }

    /**
     * Returns how fast the agent walks if nothing is in its way.
     *
     * @return the speed in world units per second
     */
    public float getMaxSpeed() {
        return maxSpeed;
    }

    /**
     * Sets how fast the agent can change its speed and its direction.
     *
     * @param maxAcceleration the acceleration in world units per second squared (&gt;0,
     *     default=12)
     */
    public void setMaxAcceleration(float maxAcceleration) {
        this.maxAcceleration = checkPositive(maxAcceleration);
    }

    /**
     * Returns how fast the agent can change its speed and its direction.
     *
     * @return the acceleration in world units per second squared
     */
    public float getMaxAcceleration() {
        return maxAcceleration;
    }

    /**
     * Sets how fast the spatial turns into the direction in which the agent walks.
     *
     * @param turnSpeed the speed in radians per second (&ge;0, default=8), or 0 to never turn it
     */
    public void setTurnSpeed(float turnSpeed) {
        this.turnSpeed = checkNotNegative(turnSpeed);
    }

    /**
     * Returns how fast the spatial turns.
     *
     * @return the speed in radians per second
     */
    public float getTurnSpeed() {
        return turnSpeed;
    }

    /**
     * Sets how much space other agents leave. The distance from walls depends on
     * {@link NavMeshSettings#setAgentRadius(float)} instead.
     *
     * @param radius the radius in world units (&gt;0), or 0 for the one of the navigation mesh
     *     (default)
     */
    public void setRadius(float radius) {
        this.radius = checkNotNegative(radius);
    }

    /**
     * Returns how much space other agents leave.
     *
     * @return the radius in world units
     */
    public float getRadius() {
        return radius > 0f || navigation == null ? radius
                : navigation.getAgentRadius();
    }

    /**
     * Sets how tall the agent is. Agents ignore others that are above or below them.
     *
     * @param height the height in world units (&gt;0), or 0 for the one of the navigation mesh
     *     (default)
     */
    public void setHeight(float height) {
        this.height = checkNotNegative(height);
    }

    /**
     * Returns how tall the agent is.
     *
     * @return the height in world units
     */
    public float getHeight() {
        return height > 0f || navigation == null ? height
                : navigation.getAgentHeight();
    }

    /**
     * Sets how close to the goal is close enough. If many agents have the same goal, those that
     * come later stop next to those that are there already.
     *
     * @param stopDistance the distance in world units (&ge;0, default=0.1)
     */
    public void setStopDistance(float stopDistance) {
        this.stopDistance = checkNotNegative(stopDistance);
    }

    /**
     * Returns how close to the goal is close enough.
     *
     * @return the distance in world units
     */
    public float getStopDistance() {
        return stopDistance;
    }

    /**
     * Sets how hard it is to push the agent aside. Two agents with the same weight both step aside
     * by half. If one is 9 times as heavy, the other one does 90% of it.
     *
     * @param weight the weight compared with others (&gt;0, default=1)
     */
    public void setWeight(float weight) {
        this.weight = checkPositive(weight);
    }

    /**
     * Returns how hard it is to push the agent aside.
     *
     * @return the weight compared with others
     */
    public float getWeight() {
        return weight;
    }

    /**
     * Sets whether the agent steps aside for others. Others always step aside for it.
     *
     * @param avoiding true to step aside (default), false to walk straight ahead, such as a boss
     */
    public void setAvoiding(boolean avoiding) {
        this.avoiding = avoiding;
    }

    /**
     * Returns whether the agent steps aside for others.
     *
     * @return true if it does
     */
    public boolean isAvoiding() {
        return avoiding;
    }

    /**
     * Sets who moves the spatial. With false, the agent only follows it and tells where to go with
     * {@link #getVelocity()} and {@link #getPosition()}, for example to a character of the physics
     * engine. Links then only end when the time of their {@link NavLinkMotion} is over, so bring the
     * spatial to the other side meanwhile.
     *
     * @param movingSpatial true if the agent moves and turns the spatial (default)
     */
    public void setMovingSpatial(boolean movingSpatial) {
        this.movingSpatial = movingSpatial;
    }

    /**
     * Returns who moves the spatial.
     *
     * @return true if the agent does
     */
    public boolean isMovingSpatial() {
        return movingSpatial;
    }

    /**
     * Sets where the agent can go and what it prefers. If it stands where it can't go anymore, it is
     * put on the closest ground that is allowed. If there is none nearby, it doesn't move.
     *
     * @param filter the areas and their costs (copied), or null for the shortest path
     */
    public void setFilter(NavFilter filter) {
        this.filter = filter == null ? new NavFilter() : filter.clone();
        member.requestNewPath();
    }

    /**
     * Returns where the agent can go and what it prefers.
     *
     * @return a new object
     */
    public NavFilter getFilter() {
        return filter.clone();
    }

    NavFilter getOwnFilter() {
        return filter;
    }

    /**
     * Sets how the agent moves over links of a type. By default, it climbs links that are steep,
     * and jumps over all others.
     *
     * @param linkType the type, see {@link NavLink#getType()} (not null)
     * @param motion the motion (alias created), or null for the default. It isn't saved.
     */
    public void setLinkMotion(String linkType, NavLinkMotion motion) {
        if (motion == null) {
            linkMotions.remove(linkType);
        } else {
            linkMotions.put(linkType, motion);
        }
    }

    NavLinkMotion getLinkMotion(NavLink link, Vector3f from, Vector3f to) {
        NavLinkMotion motion = linkMotions.get(link.getType());
        if (motion == null) {
            float x = to.x - from.x;
            float z = to.z - from.z;
            boolean steep = Math.abs(to.y - from.y) > 1.5f * FastMath.sqrt(x * x + z * z);
            motion = steep ? NavLinkMotion.CLIMB : NavLinkMotion.JUMP;
        }
        return motion;
    }

    private static float checkPositive(float value) {
        if (!(value > 0f) || Float.isInfinite(value)) {
            throw new IllegalArgumentException("The value must be a positive number");
        }
        return value;
    }

    private static float checkNotNegative(float value) {
        if (!(value >= 0f) || Float.isInfinite(value)) {
            throw new IllegalArgumentException("The value must not be negative");
        }
        return value;
    }

    /**
     * Adds a listener.
     *
     * @param listener the listener to add (not null, alias created). It isn't saved.
     */
    public void addListener(NavAgentListener listener) {
        listeners.add(listener);
    }

    /**
     * Removes a listener.
     *
     * @param listener the listener to remove
     */
    public void removeListener(NavAgentListener listener) {
        listeners.remove(listener);
    }

    List<NavAgentListener> getListeners() {
        return listeners;
    }

    // ---------------------------------------------------------------- the spatial

    /**
     * Moves the spatial. Override this to do it in another way, for example to put the feet on the
     * exact height of the ground.
     *
     * @param position where the agent is in world space (not null, may be modified)
     * @param direction the direction in which it walks, horizontal and of length 1, or null if it
     *     stands or if the spatial shouldn't turn
     * @param tpf the time since the last frame in seconds
     */
    protected void moveSpatial(Vector3f position, Vector3f direction, float tpf) {
        if (spatial.getParent() != null) {
            spatial.getParent().worldToLocal(position, position);
        }
        spatial.setLocalTranslation(position);
        if (direction != null) {
            Quaternion rotation = spatial.getWorldRotation().clone();
            Vector3f forward = rotation.mult(Vector3f.UNIT_Z);
            float angle = FastMath.atan2(direction.x, direction.z)
                    - FastMath.atan2(forward.x, forward.z);
            angle = FastMath.normalize(angle, -FastMath.PI, FastMath.PI);
            // Slows down before it is there, so that small changes of direction look calm
            float turn = angle * Math.min(1f, tpf * 10f);
            turn = FastMath.clamp(turn, -turnSpeed * tpf, turnSpeed * tpf);
            rotation = new Quaternion().fromAngleAxis(turn, Vector3f.UNIT_Y).multLocal(rotation);
            if (spatial.getParent() != null) {
                rotation = spatial.getParent().getWorldRotation().inverse().multLocal(rotation);
            }
            spatial.setLocalRotation(rotation.normalizeLocal());
        }
    }

    @Override
    protected void controlUpdate(float tpf) {
        member.updated = true;
        if (navigation != null && !member.joined) {
            member.joined = true;
            navigation.join(member);
        }
    }

    @Override
    protected void controlRender(RenderManager rm, ViewPort vp) {
        // nothing to do
    }

    @Override
    public boolean canUpdateInParallel() {
        return getClass() == NavAgent.class;
    }

    // ---------------------------------------------------------------- copying and saving

    /**
     * The copy starts without a goal and without listeners.
     */
    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        member = new CrowdMember(this);
        listeners = new CopyOnWriteArrayList<>();
        linkMotions = new HashMap<>(linkMotions);
        filter = filter.clone();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule out = ex.getCapsule(this);
        out.write(maxSpeed, "maxSpeed", 3.5f);
        out.write(maxAcceleration, "maxAcceleration", 12f);
        out.write(turnSpeed, "turnSpeed", 8f);
        out.write(radius, "radius", 0f);
        out.write(height, "height", 0f);
        out.write(stopDistance, "stopDistance", 0.1f);
        out.write(weight, "weight", 1f);
        out.write(avoiding, "avoiding", true);
        out.write(movingSpatial, "movingSpatial", true);
        float[] costs = new float[NavArea.MAX + 1];
        boolean[] allowed = new boolean[NavArea.MAX + 1];
        for (int area = 0; area <= NavArea.MAX; ++area) {
            costs[area] = filter.getCost(area);
            allowed[area] = filter.isAllowed(area);
        }
        out.write(costs, "costs", null);
        out.write(allowed, "allowed", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule in = im.getCapsule(this);
        maxSpeed = in.readFloat("maxSpeed", 3.5f);
        maxAcceleration = in.readFloat("maxAcceleration", 12f);
        turnSpeed = in.readFloat("turnSpeed", 8f);
        radius = in.readFloat("radius", 0f);
        height = in.readFloat("height", 0f);
        stopDistance = in.readFloat("stopDistance", 0.1f);
        weight = in.readFloat("weight", 1f);
        avoiding = in.readBoolean("avoiding", true);
        movingSpatial = in.readBoolean("movingSpatial", true);
        float[] costs = in.readFloatArray("costs", new float[0]);
        boolean[] allowed = in.readBooleanArray("allowed", new boolean[0]);
        for (int area = 0; area < costs.length; ++area) {
            filter.setCost(area, costs[area]);
            filter.setAllowed(area, allowed[area]);
        }
    }

    /**
     * Returns the spatial that is moved.
     */
    Spatial getMovedSpatial() {
        return spatial;
    }
}
