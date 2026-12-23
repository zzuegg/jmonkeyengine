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
package com.jme3.bullet.jolt;

import com.github.stephengold.joltjni.AaBox;
import com.github.stephengold.joltjni.BatchBodyInterface;
import com.github.stephengold.joltjni.BodyIdArray;
import com.github.stephengold.joltjni.BodyIdVector;
import com.github.stephengold.joltjni.BroadPhaseLayerFilter;
import com.github.stephengold.joltjni.CollisionGroup;
import com.github.stephengold.joltjni.CombineFunction;
import com.github.stephengold.joltjni.GroupFilterTable;
import com.github.stephengold.joltjni.Jolt;
import com.github.stephengold.joltjni.ObjectLayerFilter;
import com.github.stephengold.joltjni.PhysicsSettings;
import com.github.stephengold.joltjni.PhysicsSystem;
import com.github.stephengold.joltjni.TempAllocator;
import com.github.stephengold.joltjni.TempAllocatorImplWithMallocFallback;
import com.github.stephengold.joltjni.Vec3;
import com.github.stephengold.joltjni.enumerate.EBodyType;
import com.github.stephengold.joltjni.enumerate.EPhysicsUpdateError;
import com.github.stephengold.joltjni.readonly.ConstAaBox;
import com.jme3.bullet.collision.ContactPoint;
import com.jme3.math.Vector3f;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Runs the simulation of a physics space in fixed steps, and keeps the Java
 * objects up to date.
 */
public final class JoltWorld {

    static final float MAX_LINEAR_VELOCITY = 5000f;
    /**
     * more than half a turn per step can't be told from a turn in the other
     * direction
     */
    static final float MAX_ANGULAR_VELOCITY = 0.5f * (float) Math.PI * 60f;
    private static final int TEMP_MEMORY = 32 * 1024 * 1024;
    private static final Logger logger = Logger.getLogger(JoltWorld.class.getName());

    /**
     * Is told about each step.
     */
    public interface StepListener {

        /**
         * Called before each step.
         *
         * @param timeStep the duration of the step (in seconds, &gt;0)
         */
        void beforeStep(float timeStep);

        /**
         * Called after the bodies have moved.
         *
         * @param timeStep the duration of the step (in seconds, &gt;0)
         */
        void afterStep(float timeStep);
    }

    final PhysicsSystem system;
    final BatchBodyInterface bodies;
    final CollisionLayers layers;
    final List<JoltBody> forcedBodies = new ArrayList<>();
    final List<JoltBody> movingKinematics = new ArrayList<>();
    private final Set<JoltBody> groupedBodies = Collections.newSetFromMap(new IdentityHashMap<>());
    private int nextGroupId = 1;
    private boolean updating;
    private boolean destroyed;
    boolean constraintsDirty;
    boolean collisionGroupsDirty;

    private final StepListener stepListener;
    private final JoltQueries queries;
    private final JoltContacts contacts;
    private final TempAllocator tempAllocator;
    private final int maxBodies;
    private final Vector3f gravity = new Vector3f(0f, -9.81f, 0f);
    private final Set<JoltBody> customGravityBodies = new HashSet<>();
    private final Set<JoltConstraint> constraints = new java.util.LinkedHashSet<>();
    private final JoltBody.PublishBuffer publishBuffer = new JoltBody.PublishBuffer();
    private ContactHandler contactHandler;
    private CollisionFilter collisionFilter;
    private MotionSmoothing smoothing = MotionSmoothing.Extrapolate;

    // bodies by slot
    private JoltBody[] bodyBySlot = new JoltBody[256];
    private int numSlots;
    private final ArrayDeque<Integer> freeSlots = new ArrayDeque<>();

    // the bodies that were active during the latest step
    private ArrayList<JoltBody> activeBodies = new ArrayList<>();
    private ArrayList<JoltBody> spareList = new ArrayList<>();
    private final ArrayList<JoltBody> restingBodies = new ArrayList<>();

    // buffers to read the state of all active bodies at once
    private final BodyIdVector activeIds;
    private LongBuffer slotBuffer;
    private DoubleBuffer locationBuffer;
    private FloatBuffer rotationBuffer;
    private FloatBuffer linearBuffer;
    private FloatBuffer angularBuffer;
    private long[] slotArray = new long[0];
    private double[] locationArray = new double[0];
    private float[] rotationArray = new float[0];
    private float[] linearArray = new float[0];
    private float[] angularArray = new float[0];

    private float fixedTimeStep = 1f / 60f;
    // As in Bullet, the first update always makes a step.
    private float unusedTime = fixedTimeStep;
    /**
     * the time since the latest step, as a fraction of the time between steps
     */
    float drawFraction;
    private long stepCount;
    private int remainingSteps;
    private boolean inTick;
    private boolean bodiesAdded;
    private int reportedErrors;

    /**
     * Creates an empty world.
     *
     * @param stepListener is told about each step (not null, alias created)
     */
    public JoltWorld(StepListener stepListener) {
        JoltRuntime.initialize();
        layers = new CollisionLayers();
        this.stepListener = stepListener;
        this.maxBodies = JoltRuntime.getMaxBodies();
        int maxPairs = maxBodies;
        int maxContacts = maxBodies;
        system = new PhysicsSystem();
        system.init(maxBodies, 0, maxPairs, maxContacts,
                layers.getLayerMap(), layers.getBroadPhaseFilter(), layers.getPairFilter());
        system.setGravity(gravity.x, gravity.y, gravity.z);
        system.setCombineFriction(CombineFunction.product(true));
        system.setCombineRestitution(CombineFunction.product(false));
        PhysicsSettings settings = system.getPhysicsSettings();
        // Let bodies sink in less than by default, since Bullet allows almost
        // nothing and players see it.
        settings.setPenetrationSlop(0.005f);
        system.setPhysicsSettings(settings);
        bodies = system.getBodyInterface();
        tempAllocator = new TempAllocatorImplWithMallocFallback(TEMP_MEMORY);
        activeIds = new BodyIdVector();
        resizeBuffers(256);
        queries = new JoltQueries(this);
        contacts = new JoltContacts(this);
    }

    /**
     * Returns the object that is told about each step.
     *
     * @return the pre-existing instance (not null)
     */
    public StepListener getStepListener() {
        return stepListener;
    }

    /**
     * Removes everything from the world and frees its memory. The world can't
     * be used any more.
     */
    public void destroy() {
        for (JoltConstraint constraint : new ArrayList<>(constraints)) {
            removeConstraint(constraint);
        }
        for (int i = 0; i < numSlots; ++i) {
            if (bodyBySlot[i] != null) {
                removeBody(bodyBySlot[i]);
            }
        }
        system.setContactListener(null);
        system.forgetMe();
        destroyed = true;
        if (!updating) {
            freeMemory();
        }
    }

    private void freeMemory() {
        contacts.close();
        tempAllocator.close();
    }

    /**
     * Returns the native physics system, for features that jMonkeyEngine has no
     * API for.
     *
     * @return the pre-existing instance (not null)
     */
    public PhysicsSystem getSystem() {
        return system;
    }

    public JoltQueries getQueries() {
        return queries;
    }

    /**
     * Decides which bodies collide, in addition to their collision groups.
     */
    public interface CollisionFilter {

        /**
         * Called during a step for each pair of bodies that are close to each
         * other.
         *
         * @param bodyA the first body (not null)
         * @param bodyB the other body (not null)
         * @return true to let them collide, otherwise false
         */
        boolean collide(JoltBody bodyA, JoltBody bodyB);
    }

    /**
     * Is told about contacts.
     */
    public interface ContactHandler {

        /**
         * Called after a step for each contact.
         *
         * @param bodyA the first body (not null)
         * @param bodyB the other body (not null)
         * @param point describes the contact (not null)
         */
        void onContact(JoltBody bodyA, JoltBody bodyB, ContactPoint point);
    }

    /**
     * Sets who decides which bodies collide.
     *
     * @param filter the filter (alias created) or null for none
     */
    public void setCollisionFilter(CollisionFilter filter) {
        collisionFilter = filter;
        contacts.setFiltering(filter != null);
        updateContactListener();
    }

    boolean hasCollisionFilter() {
        return collisionFilter != null;
    }

    boolean canCollide(JoltBody bodyA, JoltBody bodyB) {
        CollisionFilter filter = collisionFilter;
        return filter == null || filter.collide(bodyA, bodyB);
    }

    ContactHandler getContactHandler() {
        return contactHandler;
    }

    /**
     * Sets who is told about contacts.
     *
     * @param handler the handler (alias created) or null for none
     */
    public void setContactHandler(ContactHandler handler) {
        contactHandler = handler;
        contacts.setRecording(handler != null);
        updateContactListener();
    }

    private void updateContactListener() {
        system.setContactListener(contacts.isNeeded() ? contacts : null);
    }

    public CollisionLayers getLayers() {
        return layers;
    }

    public TempAllocator getTempAllocator() {
        return tempAllocator;
    }

    int getMaxBodies() {
        return maxBodies;
    }

    // *************************************************************************
    // bodies and constraints

    /**
     * Adds a body.
     *
     * @param body the body to add (not null, not in a world)
     */
    public void addBody(JoltBody body) {
        if (body.world != null) {
            throw new IllegalStateException("The object is already in a physics space.");
        }
        Integer free = freeSlots.poll();
        body.slot = free != null ? free : numSlots++;
        if (body.slot >= bodyBySlot.length) {
            bodyBySlot = Arrays.copyOf(bodyBySlot, 2 * bodyBySlot.length);
        }
        bodyBySlot[body.slot] = body;
        body.world = this;
        try {
            createNative(body);
        } catch (RuntimeException exception) {
            forget(body);
            throw exception;
        }
        body.getOwner().getCollisionShape().addUser(body.getOwner());
    }

    private void forget(JoltBody body) {
        bodyBySlot[body.slot] = null;
        freeSlots.add(body.slot);
        body.slot = -1;
        body.world = null;
        body.setLayer(null);
    }

    private void createNative(JoltBody body) {
        body.create(bodies);
        bodiesAdded = true;
        if (body.active) {
            body.active = false;
            markActive(body);
        }
        if (!body.constraints.isEmpty()) {
            constraintsDirty = true;
            collisionGroupsDirty = true;
        }
    }

    /**
     * Removes a body.
     *
     * @param body the body to remove (not null, in this world)
     */
    public void removeBody(JoltBody body) {
        if (body.world != this) {
            throw new IllegalStateException("The object isn't in this physics space.");
        }
        destroyNative(body);
        body.getOwner().getCollisionShape().removeUser(body.getOwner());
        forget(body);
    }

    private void destroyNative(JoltBody body) {
        for (JoltConstraint constraint : body.constraints) {
            constraint.removeNative();
            constraintsDirty = true;
            collisionGroupsDirty = true;
        }
        if (body.body != null) { // else it couldn't be created
            wakeNeighbors(body);
            bodies.removeBody(body.id);
            bodies.destroyBody(body.id);
            body.body = null;
        }
        body.setLayer(null);
        groupedBodies.remove(body);
        if (body.hasCustomGravity) {
            customGravityBodies.remove(body);
            body.hasCustomGravity = false;
        }
        forcedBodies.remove(body);
        if (body.moving || body.targetPending) {
            movingKinematics.remove(body);
            body.moving = false;
            body.targetPending = false;
        }
        body.active = false;
        activeBodies.remove(body);
    }

    /**
     * Replaces the native body, because of a change that can't be made to an
     * existing one.
     */
    void recreate(JoltBody body) {
        destroyNative(body);
        createNative(body);
        constraintsDirty = true;
    }

    /**
     * Wakes the bodies that touch the specified one, since it's about to move
     * or to disappear.
     */
    void wakeNeighbors(JoltBody body) {
        if (body.body != null && bodies.isAdded(body.id)) {
            ConstAaBox bounds = body.body.getWorldSpaceBounds();
            Vec3 min = bounds.getMin();
            Vec3 max = bounds.getMax();
            float margin = 0.05f;
            AaBox box = new AaBox(
                    new Vec3(min.getX() - margin, min.getY() - margin, min.getZ() - margin),
                    new Vec3(max.getX() + margin, max.getY() + margin, max.getZ() + margin));
            bodies.activateBodiesInAaBox(box, new BroadPhaseLayerFilter(), new ObjectLayerFilter());
        }
    }

    void markActive(JoltBody body) {
        if (!body.active) {
            body.active = true;
            body.lastActiveStep = stepCount;
            activeBodies.add(body);
        }
    }

    /**
     * Adds a constraint. It takes effect once both bodies are in this world.
     *
     * @param constraint the constraint to add (not null, not in a world)
     */
    public void addConstraint(JoltConstraint constraint) {
        if (constraint.world != null) {
            throw new IllegalStateException("The joint is already in a physics space.");
        }
        constraint.world = this;
        constraints.add(constraint);
        constraint.bodyA.constraints.add(constraint);
        constraint.bodyB.constraints.add(constraint);
        constraintsDirty = true;
        collisionGroupsDirty = true;
    }

    /**
     * Removes a constraint.
     *
     * @param constraint the constraint to remove (not null, in this world)
     */
    public void removeConstraint(JoltConstraint constraint) {
        if (constraint.world != this) {
            throw new IllegalStateException("The joint isn't in this physics space.");
        }
        constraint.removeNative();
        constraints.remove(constraint);
        constraint.bodyA.constraints.remove(constraint);
        constraint.bodyB.constraints.remove(constraint);
        constraint.world = null;
        collisionGroupsDirty = true;
        constraint.bodyA.activate();
        constraint.bodyB.activate();
    }

    /**
     * Finds the body with the specified native id.
     *
     * @param bodyId the id of a native body
     * @return the pre-existing instance, or null if the body isn't one of
     * jMonkeyEngine's
     */
    public JoltBody findBody(int bodyId) {
        return findBySlot(bodies.getUserData(bodyId));
    }

    JoltBody findBySlot(long slot) {
        return slot >= 0 && slot < numSlots ? bodyBySlot[(int) slot] : null;
    }

    /**
     * Turns off collisions between bodies that are linked by a constraint, if
     * the constraint asks for it.
     */
    private void updateCollisionGroups() {
        Map<JoltBody, List<JoltConstraint>> links = new IdentityHashMap<>();
        for (JoltConstraint constraint : constraints) {
            if (!constraint.isCollisionBetweenLinkedBodies() && constraint.getNative() != null) {
                links.computeIfAbsent(constraint.bodyA, b -> new ArrayList<>()).add(constraint);
                links.computeIfAbsent(constraint.bodyB, b -> new ArrayList<>()).add(constraint);
            }
        }
        Set<JoltBody> oldBodies = new HashSet<>(groupedBodies);
        groupedBodies.clear();

        Map<JoltBody, Integer> indices = new IdentityHashMap<>();
        for (JoltBody start : links.keySet()) {
            if (indices.containsKey(start)) {
                continue;
            }
            List<JoltBody> group = new ArrayList<>();
            group.add(start);
            indices.put(start, 0);
            for (int i = 0; i < group.size(); ++i) {
                JoltBody body = group.get(i);
                for (JoltConstraint constraint : links.get(body)) {
                    JoltBody other = constraint.bodyA == body ? constraint.bodyB : constraint.bodyA;
                    if (!indices.containsKey(other)) {
                        indices.put(other, group.size());
                        group.add(other);
                    }
                }
            }
            GroupFilterTable table = new GroupFilterTable(group.size());
            for (JoltBody body : group) {
                for (JoltConstraint constraint : links.get(body)) {
                    if (constraint.bodyA == body && constraint.bodyB != body) {
                        table.disableCollision(indices.get(body), indices.get(constraint.bodyB));
                    }
                }
            }
            int groupId = nextGroupId++;
            for (int i = 0; i < group.size(); ++i) {
                group.get(i).setCollisionGroup(new CollisionGroup(table, groupId, i));
            }
            groupedBodies.addAll(group);
        }
        oldBodies.removeAll(groupedBodies);
        for (JoltBody body : oldBodies) {
            body.setCollisionGroup(new CollisionGroup());
        }
    }

    // *************************************************************************
    // settings

    public Vector3f getGravity() {
        return gravity;
    }

    /**
     * Alters the gravity of the world and of all bodies in it.
     *
     * @param value the acceleration (not null, unaffected)
     */
    public void setGravity(Vector3f value) {
        gravity.set(value);
        system.setGravity(value.x, value.y, value.z);
        for (int i = 0; i < numSlots; ++i) {
            JoltBody body = bodyBySlot[i];
            if (body != null && body.getKind() == CollisionLayers.Kind.Moving) {
                body.setGravity(value);
            }
        }
    }

    /**
     * Finds out how to give a body its own gravity.
     *
     * @return the factor for the gravity of the world
     */
    float updateGravity(JoltBody body) {
        float factor;
        float square = gravity.lengthSquared();
        float dot = gravity.dot(body.gravity);
        float bodySquare = body.gravity.lengthSquared();
        boolean custom = false;
        if (bodySquare == 0f) {
            factor = 0f;
        } else if (body.gravity.equals(gravity)) {
            factor = 1f;
        } else if (square > 0f && Math.abs(dot * dot - square * bodySquare) <= 1e-6f * square * bodySquare) {
            factor = dot / square;
        } else {
            factor = 0f;
            custom = true;
        }
        if (custom != body.hasCustomGravity) {
            body.hasCustomGravity = custom;
            if (custom) {
                customGravityBodies.add(body);
            } else {
                customGravityBodies.remove(body);
            }
        }
        return factor;
    }

    /**
     * Converts a Bullet damping, which is the fraction of the velocity lost
     * per second, to a Jolt damping, which is applied linearly per step.
     */
    float convertDamping(float damping) {
        float clamped = Math.max(0f, Math.min(1f, damping));
        return (float) ((1 - Math.pow(1 - clamped, fixedTimeStep)) / fixedTimeStep);
    }

    /**
     * Alters the duration of a step.
     *
     * @param value the duration (in seconds, &gt;0)
     */
    public void setFixedTimeStep(float value) {
        if (value != fixedTimeStep) {
            fixedTimeStep = value;
            for (int i = 0; i < numSlots; ++i) {
                if (bodyBySlot[i] != null) {
                    bodyBySlot[i].updateDamping();
                }
            }
        }
    }

    public int getNumSolverIterations() {
        return system.getPhysicsSettings().getNumVelocitySteps();
    }

    public void setNumSolverIterations(int count) {
        PhysicsSettings settings = system.getPhysicsSettings();
        settings.setNumVelocitySteps(Math.max(2, count));
        system.setPhysicsSettings(settings);
    }

    public MotionSmoothing getMotionSmoothing() {
        return smoothing;
    }

    public void setMotionSmoothing(MotionSmoothing value) {
        smoothing = value;
    }

    // *************************************************************************
    // simulation

    /**
     * Tests whether a tick listener is running.
     *
     * @return true during the callbacks before and after a step
     */
    boolean isInTick() {
        return inTick;
    }

    /**
     * Advances the simulation.
     *
     * @param time the time since the previous call (in seconds, &ge;0)
     * @param maxSteps the maximum number of steps (&ge;1) or 0 for a single
     * step as long as the specified time
     */
    public void update(float time, int maxSteps) {
        updating = true;
        try {
            simulate(time, maxSteps);
        } finally {
            updating = false;
            if (destroyed) { // by a listener
                freeMemory();
            }
        }
    }

    private void simulate(float time, int maxSteps) {
        float timeStep;
        int numSteps;
        if (maxSteps > 0) {
            timeStep = fixedTimeStep;
            unusedTime += time;
            int due = 0;
            if (unusedTime >= timeStep) {
                due = (int) (unusedTime / timeStep);
                unusedTime = Math.max(0f, unusedTime - due * timeStep);
            }
            numSteps = Math.min(due, maxSteps);
        } else {
            timeStep = time;
            unusedTime = 0f;
            numSteps = Math.abs(time) < 1e-7f ? 0 : 1;
        }

        if (numSteps > 0) {
            for (int i = 0; i < numSteps; ++i) {
                remainingSteps = numSteps - i;
                step(timeStep);
                if (destroyed) {
                    return;
                }
            }
            for (JoltBody body : forcedBodies) {
                body.hasForces = false;
                body.force.zero();
                body.torque.zero();
            }
            forcedBodies.clear();
        }

        float fraction = timeStep > 0f && maxSteps > 0 ? unusedTime / timeStep : 0f;
        if (maxSteps == 0 && smoothing == MotionSmoothing.Interpolate) {
            fraction = 1f;
        }
        drawFraction = fraction;
        for (JoltBody body : activeBodies) {
            body.publish(smoothing, fraction, timeStep, publishBuffer);
        }
        for (JoltBody body : restingBodies) {
            if (!body.active && body.body != null) {
                body.publish(MotionSmoothing.None, 0f, timeStep, publishBuffer);
            }
        }
        restingBodies.clear();
    }

    private void step(float timeStep) {
        inTick = true;
        try {
            stepListener.beforeStep(timeStep);
        } finally {
            inTick = false;
        }
        if (destroyed) {
            return;
        }
        if (constraintsDirty) {
            constraintsDirty = false;
            for (JoltConstraint constraint : constraints) {
                constraint.refresh();
            }
            collisionGroupsDirty = true;
        }
        if (collisionGroupsDirty) {
            collisionGroupsDirty = false;
            updateCollisionGroups();
        }
        for (JoltConstraint constraint : constraints) {
            if (constraint.getNative() != null) {
                constraint.preStep(timeStep);
            }
        }
        moveKinematics(timeStep);
        applyForces();
        if (bodiesAdded) {
            bodiesAdded = false;
            if (stepCount == 0) {
                system.optimizeBroadPhase();
            }
        }

        int errors = system.update(timeStep, 1, tempAllocator, JoltRuntime.getJobSystem());
        reportErrors(errors);
        ++stepCount;
        readActiveBodies();
        if (contactHandler != null) {
            for (JoltContacts.Contact contact : contacts.takeContacts()) {
                contactHandler.onContact(contact.bodyA, contact.bodyB, contact.point);
            }
        }

        inTick = true;
        try {
            stepListener.afterStep(timeStep);
        } finally {
            inTick = false;
        }
    }

    private void moveKinematics(float timeStep) {
        for (int i = movingKinematics.size() - 1; i >= 0; --i) {
            JoltBody body = movingKinematics.get(i);
            if (body.targetPending && body.isKinematic()) {
                int numSteps = body.targetSetInTick ? 1 : remainingSteps;
                body.arrivalStep = stepCount + numSteps;
                body.startMove(numSteps * timeStep);
                markActive(body);
            } else if (body.moving && stepCount >= body.arrivalStep) {
                body.stopMove();
            }
            if (!body.moving) {
                movingKinematics.remove(i);
            }
        }
    }

    private void applyForces() {
        for (JoltBody body : forcedBodies) {
            if (body.isDynamic()) {
                bodies.addForce(body.id, body.force.x, body.force.y, body.force.z);
                bodies.addTorque(body.id, body.torque.x, body.torque.y, body.torque.z);
            }
        }
        for (JoltBody body : customGravityBodies) {
            if (body.active && body.isDynamic()) {
                float mass = body.getMass();
                bodies.addForce(body.id, mass * body.gravity.x, mass * body.gravity.y, mass * body.gravity.z);
            }
        }
    }

    private void readActiveBodies() {
        system.getActiveBodies(EBodyType.RigidBody, activeIds);
        int count = activeIds.size();
        ArrayList<JoltBody> old = activeBodies;
        ArrayList<JoltBody> now = spareList;
        now.clear();
        if (count > 0) {
            if (count > slotArray.length) {
                resizeBuffers(Math.max(count, 2 * slotArray.length));
            }
            BodyIdArray ids = activeIds.data();
            BatchBodyInterface unlocked = system.getBodyInterfaceNoLock();
            unlocked.getUserData(ids, slotBuffer);
            unlocked.getPositions(ids, locationBuffer);
            unlocked.getRotations(ids, rotationBuffer);
            unlocked.getLinearVelocities(ids, linearBuffer);
            unlocked.getAngularVelocities(ids, angularBuffer);
            slotBuffer.clear();
            slotBuffer.get(slotArray, 0, count);
            locationBuffer.clear();
            locationBuffer.get(locationArray, 0, 3 * count);
            rotationBuffer.clear();
            rotationBuffer.get(rotationArray, 0, 4 * count);
            linearBuffer.clear();
            linearBuffer.get(linearArray, 0, 3 * count);
            angularBuffer.clear();
            angularBuffer.get(angularArray, 0, 3 * count);

            for (int i = 0; i < count; ++i) {
                JoltBody body = findBySlot(slotArray[i]);
                if (body == null) {
                    continue;
                }
                body.lastActiveStep = stepCount;
                body.active = true;
                now.add(body);
                if (body.isKinematic()) {
                    continue; // its transform is set by the application
                }
                int i3 = 3 * i;
                int i4 = 4 * i;
                body.previousLocation.set(body.location);
                body.previousRotation.set(body.rotation);
                body.location.set((float) locationArray[i3], (float) locationArray[i3 + 1],
                        (float) locationArray[i3 + 2]);
                body.rotation.set(rotationArray[i4], rotationArray[i4 + 1],
                        rotationArray[i4 + 2], rotationArray[i4 + 3]);
                body.linearVelocity.set(linearArray[i3], linearArray[i3 + 1], linearArray[i3 + 2]);
                body.angularVelocity.set(angularArray[i3], angularArray[i3 + 1], angularArray[i3 + 2]);
            }
        }
        for (JoltBody body : old) {
            if (body.lastActiveStep != stepCount && body.active) { // it fell asleep
                body.active = false;
                if (!body.isKinematic()) {
                    body.readFinalState();
                    restingBodies.add(body);
                }
            }
        }
        activeBodies = now;
        spareList = old;
    }

    private void resizeBuffers(int count) {
        slotBuffer = Jolt.newDirectByteBuffer(8 * count).asLongBuffer();
        locationBuffer = Jolt.newDirectDoubleBuffer(3 * count);
        rotationBuffer = Jolt.newDirectFloatBuffer(4 * count);
        linearBuffer = Jolt.newDirectFloatBuffer(3 * count);
        angularBuffer = Jolt.newDirectFloatBuffer(3 * count);
        slotArray = new long[count];
        locationArray = new double[3 * count];
        rotationArray = new float[4 * count];
        linearArray = new float[3 * count];
        angularArray = new float[3 * count];
    }

    private void reportErrors(int errors) {
        if ((errors & ~reportedErrors) != 0) {
            reportedErrors |= errors;
            String what = (errors & EPhysicsUpdateError.BodyPairCacheFull) != 0
                    ? "nearby bodies" : "contacts";
            logger.log(Level.WARNING, "There are too many {0} in the physics space, so some collisions "
                    + "are ignored. JoltRuntime.setMaxBodies() raises the limit for new spaces.", what);
        }
    }
}
