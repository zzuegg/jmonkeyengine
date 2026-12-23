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
package com.jme3.bullet;

import com.github.stephengold.joltjni.PhysicsSystem;
import com.jme3.app.AppTask;
import com.jme3.bullet.collision.ContactPoint;
import com.jme3.bullet.collision.PhysicsCollisionEvent;
import com.jme3.bullet.collision.PhysicsCollisionEventFactory;
import com.jme3.bullet.collision.PhysicsCollisionGroupListener;
import com.jme3.bullet.collision.PhysicsCollisionListener;
import com.jme3.bullet.collision.PhysicsCollisionObject;
import com.jme3.bullet.collision.PhysicsRayTestResult;
import com.jme3.bullet.collision.PhysicsSweepTestResult;
import com.jme3.bullet.collision.shapes.CollisionShape;
import com.jme3.bullet.control.PhysicsControl;
import com.jme3.bullet.control.RigidBodyControl;
import com.jme3.bullet.jolt.JoltBody;
import com.jme3.bullet.jolt.JoltConstraint;
import com.jme3.bullet.jolt.JoltQueries;
import com.jme3.bullet.jolt.JoltWorld;
import com.jme3.bullet.jolt.MotionSmoothing;
import com.jme3.bullet.joints.PhysicsJoint;
import com.jme3.bullet.objects.PhysicsCharacter;
import com.jme3.bullet.objects.PhysicsGhostObject;
import com.jme3.bullet.objects.PhysicsRigidBody;
import com.jme3.bullet.objects.PhysicsVehicle;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.util.SafeArrayList;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Future;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * <p>PhysicsSpace - The central physics space</p>
 * @author normenhansen
 */
public class PhysicsSpace {

    /**
     * message logger for this class
     */
    private static final Logger logger = Logger.getLogger(PhysicsSpace.class.getName());
    /**
     * index of the X axis
     */
    public static final int AXIS_X = 0;
    /**
     * index of the Y axis
     */
    public static final int AXIS_Y = 1;
    /**
     * index of the Z axis
     */
    public static final int AXIS_Z = 2;
    private static ThreadLocal<ConcurrentLinkedQueue<AppTask<?>>> pQueueTL =
            new ThreadLocal<ConcurrentLinkedQueue<AppTask<?>>>() {

                @Override
                protected ConcurrentLinkedQueue<AppTask<?>> initialValue() {
                    return new ConcurrentLinkedQueue<AppTask<?>>();
                }
            };
    private ConcurrentLinkedQueue<AppTask<?>> pQueue = new ConcurrentLinkedQueue<>();
    private static ThreadLocal<PhysicsSpace> physicsSpaceTL = new ThreadLocal<PhysicsSpace>();
    private JoltWorld world;
    private MotionSmoothing motionSmoothing = MotionSmoothing.Extrapolate;
    private BroadphaseType broadphaseType = BroadphaseType.DBVT;
    private final Set<PhysicsGhostObject> physicsGhostObjects = newSet();
    private final Set<PhysicsCharacter> physicsCharacters = newSet();
    private final Set<PhysicsRigidBody> physicsBodies = newSet();
    private final Set<PhysicsJoint> physicsJoints = newSet();
    private final Set<PhysicsVehicle> physicsVehicles = newSet();
    /**
     * map from collision groups to registered group listeners
     */
    private Map<Integer, PhysicsCollisionGroupListener> collisionGroupListeners = new ConcurrentHashMap<>();
    /**
     * queue of registered tick listeners
     */
    private ConcurrentLinkedQueue<PhysicsTickListener> tickListeners = new ConcurrentLinkedQueue<>();
    /**
     * list of registered collision listeners
     */
    final private List<PhysicsCollisionListener> collisionListeners
            = new SafeArrayList<>(PhysicsCollisionListener.class);
    /**
     * queue of collision events not yet distributed to listeners
     */
    private ArrayDeque<PhysicsCollisionEvent> collisionEvents = new ArrayDeque<>();
    private PhysicsCollisionEventFactory eventFactory = new PhysicsCollisionEventFactory();
    /**
     * copy of minimum coordinate values when using AXIS_SWEEP broadphase
     * algorithms
     */
    private Vector3f worldMin = new Vector3f(-10000f, -10000f, -10000f);
    /**
     * copy of maximum coordinate values when using AXIS_SWEEP broadphase
     * algorithms
     */
    private Vector3f worldMax = new Vector3f(10000f, 10000f, 10000f);
    /**
     * physics time step (in seconds, &gt;0)
     */
    private float accuracy = 1f / 60f;
    /**
     * maximum number of physics steps per frame (&ge;0, default=4)
     */
    private int maxSubSteps = 4;

    private static <T> Set<T> newSet() {
        return Collections.synchronizedSet(new LinkedHashSet<>());
    }

    /**
     * Get the current PhysicsSpace <b>running on this thread</b><br>
     * For parallel physics, this can also be called from the OpenGL thread to receive the PhysicsSpace
     * @return the PhysicsSpace running on this thread
     */
    public static PhysicsSpace getPhysicsSpace() {
        return physicsSpaceTL.get();
    }

    /**
     * Used internally
     *
     * @param space which space to simulate on the current thread
     */
    public static void setLocalThreadPhysicsSpace(PhysicsSpace space) {
        physicsSpaceTL.set(space);
    }

    public PhysicsSpace() {
        this(new Vector3f(-10000f, -10000f, -10000f), new Vector3f(10000f, 10000f, 10000f), BroadphaseType.DBVT);
    }

    public PhysicsSpace(BroadphaseType broadphaseType) {
        this(new Vector3f(-10000f, -10000f, -10000f), new Vector3f(10000f, 10000f, 10000f), broadphaseType);
    }

    public PhysicsSpace(Vector3f worldMin, Vector3f worldMax) {
        this(worldMin, worldMax, BroadphaseType.AXIS_SWEEP_3);
    }

    public PhysicsSpace(Vector3f worldMin, Vector3f worldMax, BroadphaseType broadphaseType) {
        this.worldMin.set(worldMin);
        this.worldMax.set(worldMax);
        this.broadphaseType = broadphaseType;
        create();
    }

    /**
     * Has to be called from the (designated) physics thread
     */
    public void create() {
        pQueueTL.set(pQueue);

        world = new JoltWorld(new Steps());
        world.setFixedTimeStep(accuracy);
        world.setMotionSmoothing(motionSmoothing);
        updateListeners();
        physicsSpaceTL.set(this);
    }

    /**
     * Does the work of this space before and after each simulation step.
     */
    private final class Steps implements JoltWorld.StepListener {

        @Override
        public void beforeStep(float timeStep) {
            runTasks();
            for (PhysicsTickListener listener : tickListeners) {
                listener.prePhysicsTick(PhysicsSpace.this, timeStep);
            }
        }

        @Override
        public void afterStep(float timeStep) {
            for (PhysicsCharacter character : getCharacterList()) {
                character.getJoltCharacter().update(timeStep);
            }
            for (PhysicsVehicle vehicle : getVehicleList()) {
                vehicle.simulate(world.getQueries(), timeStep);
            }
            for (PhysicsTickListener listener : tickListeners) {
                listener.physicsTick(PhysicsSpace.this, timeStep);
            }
        }

        PhysicsSpace getSpace() {
            return PhysicsSpace.this;
        }
    }

    private void runTasks() {
        AppTask<?> task = pQueue.poll();
        while (task != null) {
            if (!task.isCancelled()) {
                try {
                    task.invoke();
                } catch (Exception ex) {
                    logger.log(Level.SEVERE, null, ex);
                }
            }
            task = pQueue.poll();
        }
    }

    private boolean askGroupListeners(JoltBody bodyA, JoltBody bodyB) {
        PhysicsCollisionObject objectA = bodyA.getOwner();
        PhysicsCollisionObject objectB = bodyB.getOwner();
        int groupA = objectA.getCollisionGroup();
        int groupB = objectB.getCollisionGroup();
        boolean collides = true;
        PhysicsCollisionGroupListener listener = collisionGroupListeners.get(groupA);
        if (listener != null) {
            collides = listener.collide(objectA, objectB);
        }
        listener = collisionGroupListeners.get(groupB);
        if (listener != null && groupA != groupB) {
            collides = listener.collide(objectA, objectB) && collides;
        }
        return collides;
    }

    private void queueEvent(JoltBody bodyA, JoltBody bodyB, ContactPoint point) {
        collisionEvents.add(eventFactory.getEvent(
                PhysicsCollisionEvent.TYPE_PROCESSED, bodyA.getOwner(), bodyB.getOwner(), point));
    }

    /**
     * Contacts and collision filters cost time, so the engine is only asked for
     * them while there is a listener.
     */
    private void updateListeners() {
        if (world != null) {
            world.setContactHandler(collisionListeners.isEmpty() ? null : this::queueEvent);
            world.setCollisionFilter(collisionGroupListeners.isEmpty() ? null : this::askGroupListeners);
        }
    }

    /**
     * updates the physics space
     * @param time the current time value
     */
    public void update(float time) {
        update(time, maxSubSteps);
    }

    /**
     * updates the physics space, uses maxSteps<br>
     * @param time the current time value
     * @param maxSteps the maximum number of steps of size accuracy (&ge;1) or 0
     * for a single step of size timeInterval
     */
    public void update(float time, int maxSteps) {
        if (world != null) {
            world.update(time, maxSteps);
        }
    }

    public void distributeEvents() {
        //add collision callbacks
        int cListSize = collisionListeners.size();
        while( collisionEvents.isEmpty() == false ) {
            PhysicsCollisionEvent physicsCollisionEvent = collisionEvents.pop();
            for(int i=0;i<cListSize;i++) {
                collisionListeners.get(i).collision(physicsCollisionEvent);
            }
            //recycle events
            eventFactory.recycle(physicsCollisionEvent);
        }
    }

    public static <V> Future<V> enqueueOnThisThread(Callable<V> callable) {
        AppTask<V> task = new AppTask<>(callable);
        pQueueTL.get().add(task);
        return task;
    }

    /**
     * calls the callable on the next physics tick (ensuring e.g. force applying)
     *
     * @param <V> the return type of the Callable
     * @param callable the Callable to invoke
     * @return a new AppTask
     */
    public <V> Future<V> enqueue(Callable<V> callable) {
        AppTask<V> task = new AppTask<>(callable);
        pQueue.add(task);
        return task;
    }

    /**
     * adds an object to the physics space
     * @param obj the PhysicsControl or Spatial with PhysicsControl to add
     */
    public void add(Object obj) {
        if (obj == null) return;
        if (obj instanceof PhysicsControl) {
            ((PhysicsControl) obj).setPhysicsSpace(this);
        } else if (obj instanceof Spatial) {
            Spatial node = (Spatial) obj;
            for (int i = 0; i < node.getNumControls(); i++) {
                if (node.getControl(i) instanceof PhysicsControl) {
                    add(node.getControl(i));
                }
            }
        } else if (obj instanceof PhysicsCollisionObject) {
            addCollisionObject((PhysicsCollisionObject) obj);
        } else if (obj instanceof PhysicsJoint) {
            addJoint((PhysicsJoint) obj);
        } else {
            throw (new UnsupportedOperationException("Cannot add this kind of object to the physics space."));
        }
    }

    public void addCollisionObject(PhysicsCollisionObject obj) {
        if (obj instanceof PhysicsGhostObject) {
            addGhostObject((PhysicsGhostObject) obj);
        } else if (obj instanceof PhysicsRigidBody) {
            addRigidBody((PhysicsRigidBody) obj);
        } else if (obj instanceof PhysicsCharacter) {
            addCharacter((PhysicsCharacter) obj);
        }
    }

    /**
     * removes an object from the physics space
     *
     * @param obj the PhysicsControl or Spatial with PhysicsControl to remove
     */
    public void remove(Object obj) {
        if (obj == null) return;
        if (obj instanceof PhysicsControl) {
            ((PhysicsControl) obj).setPhysicsSpace(null);
        } else if (obj instanceof Spatial) {
            Spatial node = (Spatial) obj;
            for (int i = 0; i < node.getNumControls(); i++) {
                if (node.getControl(i) instanceof PhysicsControl) {
                    remove(node.getControl(i));
                }
            }
        } else if (obj instanceof PhysicsCollisionObject) {
            removeCollisionObject((PhysicsCollisionObject) obj);
        } else if (obj instanceof PhysicsJoint) {
            removeJoint((PhysicsJoint) obj);
        } else {
            throw (new UnsupportedOperationException("Cannot remove this kind of object from the physics space."));
        }
    }

    public void removeCollisionObject(PhysicsCollisionObject obj) {
        if (obj instanceof PhysicsGhostObject) {
            removeGhostObject((PhysicsGhostObject) obj);
        } else if (obj instanceof PhysicsRigidBody) {
            removeRigidBody((PhysicsRigidBody) obj);
        } else if (obj instanceof PhysicsCharacter) {
            removeCharacter((PhysicsCharacter) obj);
        }
    }

    /**
     * adds all physics controls and joints in the given spatial node to the physics space
     * (e.g. after loading from disk) - recursive if node
     * @param spatial the rootnode containing the physics objects
     */
    public void addAll(Spatial spatial) {
        add(spatial);

        if (spatial.getControl(RigidBodyControl.class) != null) {
            RigidBodyControl physicsNode = spatial.getControl(RigidBodyControl.class);
            //add joints with physicsNode as BodyA
            List<PhysicsJoint> joints = physicsNode.getJoints();
            for (Iterator<PhysicsJoint> it1 = joints.iterator(); it1.hasNext();) {
                PhysicsJoint physicsJoint = it1.next();
                if (physicsNode.equals(physicsJoint.getBodyA())) {
                    //add(physicsJoint.getBodyB());
                    add(physicsJoint);
                }
            }
        }
        //recursion
        if (spatial instanceof Node) {
            List<Spatial> children = ((Node) spatial).getChildren();
            for (Iterator<Spatial> it = children.iterator(); it.hasNext();) {
                Spatial spat = it.next();
                addAll(spat);
            }
        }
    }

    /**
     * Removes all physics controls and joints in the given spatial from the physics space
     * (e.g. before saving to disk) - recursive if node
     * @param spatial the rootnode containing the physics objects
     */
    public void removeAll(Spatial spatial) {
        if (spatial.getControl(RigidBodyControl.class) != null) {
            RigidBodyControl physicsNode = spatial.getControl(RigidBodyControl.class);
            //remove joints with physicsNode as BodyA
            List<PhysicsJoint> joints = physicsNode.getJoints();
            for (Iterator<PhysicsJoint> it1 = joints.iterator(); it1.hasNext();) {
                PhysicsJoint physicsJoint = it1.next();
                if (physicsNode.equals(physicsJoint.getBodyA())) {
                    removeJoint(physicsJoint);
                    //remove(physicsJoint.getBodyB());
                }
            }
        }
        
        remove(spatial);
        //recursion
        if (spatial instanceof Node) {
            List<Spatial> children = ((Node) spatial).getChildren();
            for (Iterator<Spatial> it = children.iterator(); it.hasNext();) {
                Spatial spat = it.next();
                removeAll(spat);
            }
        }
    }

    private void addGhostObject(PhysicsGhostObject node) {
        if (add(physicsGhostObjects, node, "GhostObject")) {
            addBody(physicsGhostObjects, node, node.getJoltBody());
        }
    }

    private void removeGhostObject(PhysicsGhostObject node) {
        if (remove(physicsGhostObjects, node, "GhostObject")) {
            world.removeBody(node.getJoltBody());
        }
    }

    private void addCharacter(PhysicsCharacter node) {
        if (add(physicsCharacters, node, "Character")) {
            addBody(physicsCharacters, node, node.getJoltCharacter().getBody());
            node.getJoltCharacter().rebuild();
        }
    }

    private void removeCharacter(PhysicsCharacter node) {
        if (remove(physicsCharacters, node, "Character")) {
            world.removeBody(node.getJoltCharacter().getBody());
            node.getJoltCharacter().rebuild();
        }
    }

    private void addRigidBody(PhysicsRigidBody node) {
        if (!add(physicsBodies, node, "RigidBody")) {
            return;
        }
        if (node.getMass() > 0f) {
            node.setGravity(world.getGravity());
        }
        addBody(physicsBodies, node, node.getJoltBody());
        if (node instanceof PhysicsVehicle) {
            PhysicsVehicle vehicle = (PhysicsVehicle) node;
            vehicle.createVehicle(this);
            physicsVehicles.add(vehicle);
        }
    }

    private void removeRigidBody(PhysicsRigidBody node) {
        if (!remove(physicsBodies, node, "RigidBody")) {
            return;
        }
        if (node instanceof PhysicsVehicle) {
            physicsVehicles.remove((PhysicsVehicle) node);
        }
        world.removeBody(node.getJoltBody());
    }

    private void addJoint(PhysicsJoint joint) {
        if (add(physicsJoints, joint, "Joint")) {
            JoltConstraint constraint = joint.getJoltConstraint();
            if (constraint.getWorld() != null) {
                logger.log(Level.WARNING, "Joint {0} moves here from another PhysicsSpace.", joint);
                getSpace(constraint.getWorld()).removeJoint(joint);
            }
            world.addConstraint(constraint);
        }
    }

    private void removeJoint(PhysicsJoint joint) {
        if (remove(physicsJoints, joint, "Joint")) {
            world.removeConstraint(joint.getJoltConstraint());
        }
    }

    private <T extends PhysicsCollisionObject> void addBody(Set<T> set, T object, JoltBody body) {
        if (body.getWorld() != null) {
            logger.log(Level.WARNING, "{0} moves here from another PhysicsSpace.", object);
            getSpace(body.getWorld()).removeCollisionObject(object);
        }
        try {
            world.addBody(body);
        } catch (RuntimeException exception) {
            set.remove(object);
            throw exception;
        }
    }

    private static PhysicsSpace getSpace(JoltWorld world) {
        return ((Steps) world.getStepListener()).getSpace();
    }

    private static <T> boolean add(Set<T> set, T object, String kind) {
        if (!set.add(object)) {
            logger.log(Level.WARNING, "{0} {1} already exists in PhysicsSpace, cannot add.",
                    new Object[]{kind, object});
            return false;
        }
        logger.log(Level.FINE, "Adding {0} {1} to physics space.", new Object[]{kind, object});
        return true;
    }

    private static <T> boolean remove(Set<T> set, T object, String kind) {
        if (!set.remove(object)) {
            logger.log(Level.WARNING, "{0} {1} does not exist in PhysicsSpace, cannot remove.",
                    new Object[]{kind, object});
            return false;
        }
        logger.log(Level.FINE, "Removing {0} {1} from physics space.", new Object[]{kind, object});
        return true;
    }

    private static <T> Collection<T> copy(Set<T> set) {
        synchronized (set) {
            return new ArrayList<>(set);
        }
    }

    public Collection<PhysicsRigidBody> getRigidBodyList(){
        return copy(physicsBodies);
    }

    public Collection<PhysicsGhostObject> getGhostObjectList(){
        return copy(physicsGhostObjects);
    }

    public Collection<PhysicsCharacter> getCharacterList(){
        return copy(physicsCharacters);
    }

    public Collection<PhysicsJoint> getJointList(){
        return copy(physicsJoints);
    }

    public Collection<PhysicsVehicle> getVehicleList(){
        return copy(physicsVehicles);
    }

    /**
     * Sets the gravity of the PhysicsSpace, set before adding physics objects!
     *
     * @param gravity the desired acceleration vector
     * (in physics-space coordinates, not null, unaffected, default=0,-10,0)
     */
    public void setGravity(Vector3f gravity) {
        world.setGravity(gravity);
    }

    /**
     * Gets the gravity of the PhysicsSpace
     *
     * @param gravity storage for the result (modified if not null)
     * @return the acceleration vector (in physics-space coordinates, either
     * gravity or a new instance)
     */
    public Vector3f getGravity(Vector3f gravity) {
        return gravity.set(world.getGravity());
    }

    /**
     * applies gravity value to all objects
     */
    public void applyGravity() {
        for (PhysicsRigidBody body : getRigidBodyList()) {
            if (body.getMass() > 0f && !body.isKinematic()) {
                body.applyCentralForce(body.getGravity().multLocal(body.getMass()));
            }
        }
    }

    /**
     * clears forces of all objects
     */
    public void clearForces() {
        for (PhysicsRigidBody body : getRigidBodyList()) {
            body.clearForces();
        }
    }

    /**
     * Adds the specified listener to the physics tick listeners.
     * The listeners are called on each physics step, which is not necessarily
     * each frame but is determined by the accuracy of the physics space.
     *
     * @param listener the listener to register (not null, alias created)
     */
    public void addTickListener(PhysicsTickListener listener) {
        tickListeners.add(listener);
    }

    public void removeTickListener(PhysicsTickListener listener) {
        tickListeners.remove(listener);
    }

    /**
     * Adds a CollisionListener that will be informed about collision events
     * @param listener the CollisionListener to add
     */
    public void addCollisionListener(PhysicsCollisionListener listener) {
        collisionListeners.add(listener);
        updateListeners();
    }

    /**
     * Removes a CollisionListener from the list
     * @param listener the CollisionListener to remove
     */
    public void removeCollisionListener(PhysicsCollisionListener listener) {
        collisionListeners.remove(listener);
        updateListeners();
    }

    /**
     * Adds a listener for a specific collision group, such a listener can disable collisions when they happen.<br>
     * There can be only one listener per collision group.
     *
     * @param listener the listener to register (not null, alias created)
     * @param collisionGroup which group it should listen for (bitmask with
     * exactly one bit set)
     */
    public void addCollisionGroupListener(PhysicsCollisionGroupListener listener, int collisionGroup) {
        collisionGroupListeners.put(collisionGroup, listener);
        updateListeners();
    }

    public void removeCollisionGroupListener(int collisionGroup) {
        collisionGroupListeners.remove(collisionGroup);
        updateListeners();
    }

    /**
     * Performs a ray collision test and returns the results as a list of PhysicsRayTestResults
     *
     * @param from the starting location (physics-space coordinates, not null,
     * unaffected)
     * @param to the ending location (in physics-space coordinates, not null,
     * unaffected)
     * @return a new list of results (not null)
     */
    public List<PhysicsRayTestResult> rayTest(Vector3f from, Vector3f to) {
        return rayTest(from, to, new ArrayList<>());
    }

    /**
     * Performs a ray collision test and returns the results as a list of PhysicsRayTestResults
     *
     * @param from the starting location (in physics-space coordinates, not
     * null, unaffected)
     * @param to the ending location (in physics-space coordinates, not null,
     * unaffected)
     * @param results the list to hold results (not null, modified)
     * @return results
     */
    public List<PhysicsRayTestResult> rayTest(Vector3f from, Vector3f to, List<PhysicsRayTestResult> results) {
        results.clear();
        for (JoltQueries.Hit hit : world.getQueries().castRay(from, to, null)) {
            results.add(new PhysicsRayTestResult(hit.body.getOwner(), hit.normal, hit.fraction, true));
        }
        return results;
    }

    /**
     * Performs a sweep collision test and returns the results as a list of PhysicsSweepTestResults<br>
     * You have to use different Transforms for start and end (at least distance greater than 0.4f).
     * SweepTest will not see a collision if it starts INSIDE an object and is moving AWAY from its center.
     *
     * @param shape the shape to sweep (not null, convex, unaffected)
     * @param start the starting physics-space transform (not null, unaffected)
     * @param end the ending physics-space transform (not null, unaffected)
     * @return a new list of results
     */
    public List<PhysicsSweepTestResult> sweepTest(CollisionShape shape, Transform start, Transform end) {
        return sweepTest(shape, start, end, new ArrayList<>());
    }

    /**
     * Performs a sweep collision test and returns the results as a list of PhysicsSweepTestResults<br>
     * You have to use different Transforms for start and end (at least distance greater than 0.4f).
     * SweepTest will not see a collision if it starts INSIDE an object and is moving AWAY from its center.
     * 
     * @param shape the shape to sweep (not null, convex, unaffected)
     * @param start the starting physics-space transform (not null, unaffected)
     * @param end the ending physics-space transform (not null, unaffected)
     * @param results the list to hold results (not null, modified)
     * @return results
     */
    public List<PhysicsSweepTestResult> sweepTest(CollisionShape shape, Transform start, Transform end, List<PhysicsSweepTestResult> results) {
        results.clear();
        if (!shape.isConvex()) {
            logger.log(Level.WARNING, "Trying to sweep test with incompatible mesh shape!");
            return results;
        }
        List<JoltQueries.Hit> hits = world.getQueries().castShape(shape.getNativeShape(true), start, end, null);
        for (JoltQueries.Hit hit : hits) {
            results.add(new PhysicsSweepTestResult(hit.body.getOwner(), hit.normal, hit.fraction, true));
        }
        return results;
    }

    /**
     * destroys the current PhysicsSpace so that a new one can be created
     */
    public void destroy() {
        Collection<PhysicsCharacter> characters = getCharacterList();
        physicsBodies.clear();
        physicsVehicles.clear();
        physicsGhostObjects.clear();
        physicsCharacters.clear();
        physicsJoints.clear();
        collisionEvents.clear();

        world.destroy();
        world = null;
        for (PhysicsCharacter character : characters) {
            character.getJoltCharacter().rebuild();
        }
    }

    /**
     * Returns the native simulation, for features that this class has no
     * methods for. Its bodies must not be removed or destroyed directly.
     *
     * @return the pre-existing instance (not null)
     */
    public PhysicsSystem getPhysicsSystem() {
        return world.getSystem();
    }

    /**
     * Used internally: accesses the simulation.
     *
     * @return the pre-existing instance, or null after this space has been
     * destroyed
     */
    public JoltWorld getJoltWorld() {
        return world;
    }

    /**
     * Returns how the motion between two simulation steps is drawn.
     *
     * @return the setting (default=Extrapolate)
     */
    public MotionSmoothing getMotionSmoothing() {
        return motionSmoothing;
    }

    /**
     * Alters how the motion between two simulation steps is drawn.
     *
     * @param smoothing the desired setting (not null)
     */
    public void setMotionSmoothing(MotionSmoothing smoothing) {
        motionSmoothing = smoothing;
        world.setMotionSmoothing(smoothing);
    }

    public BroadphaseType getBroadphaseType() {
        return broadphaseType;
    }

    public void setBroadphaseType(BroadphaseType broadphaseType) {
        this.broadphaseType = broadphaseType;
    }

    /**
     * Sets the maximum amount of extra steps that will be used to step the physics
     * when the fps is below the physics fps. Doing this maintains determinism in physics.
     * For example a maximum number of 2 can compensate for frame rates as low as 30fps
     * when the physics has the default accuracy of 60 fps. Note that setting this
     * value too high can make the physics drive down its own fps in case it's overloaded.
     * @param steps The maximum number of extra steps, default is 4.
     */
    public void setMaxSubSteps(int steps) {
        maxSubSteps = steps;
    }

    /**
     * get the current accuracy of the physics computation
     * @return the current accuracy
     */
    public float getAccuracy() {
        return accuracy;
    }

    /**
     * sets the accuracy of the physics computation, default=1/60s<br>
     *
     * @param accuracy the desired time step (in seconds, default=1/60)
     */
    public void setAccuracy(float accuracy) {
        this.accuracy = accuracy;
        world.setFixedTimeStep(accuracy);
    }

    public Vector3f getWorldMin() {
        return worldMin;
    }

    /**
     * only applies for AXIS_SWEEP broadphase
     *
     * @param worldMin the desired minimum coordinates values (not null,
     * unaffected, default=-10k,-10k,-10k)
     */
    public void setWorldMin(Vector3f worldMin) {
        this.worldMin.set(worldMin);
    }

    public Vector3f getWorldMax() {
        return worldMax;
    }

    /**
     * only applies for AXIS_SWEEP broadphase
     *
     * @param worldMax the desired maximum coordinates values (not null,
     * unaffected, default=10k,10k,10k)
     */
    public void setWorldMax(Vector3f worldMax) {
        this.worldMax.set(worldMax);
    }
    
    /**
     * Set the number of iterations used by the contact solver.
     * 
     * The default is 10. Use 4 for low quality, 20 for high quality.
     * 
     * @param numIterations The number of iterations used by the contact and constraint solver.
     */
    public void setSolverNumIterations(int numIterations) {
        world.setNumSolverIterations(numIterations);
    }

    public int getSolverNumIterations() {
        return world.getNumSolverIterations();
    }
    
    /**
     * interface with Broadphase types
     */
    public enum BroadphaseType {

        /**
         * basic Broadphase
         */
        SIMPLE,
        /**
         * better Broadphase, needs worldBounds , max Object number = 16384
         */
        AXIS_SWEEP_3,
        /**
         * better Broadphase, needs worldBounds , max Object number = 65536
         */
        AXIS_SWEEP_3_32,
        /**
         * Broadphase allowing quicker adding/removing of physics objects
         */
        DBVT;
    }
}
