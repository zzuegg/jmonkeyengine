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

import com.github.stephengold.joltjni.Body;
import com.github.stephengold.joltjni.CollideShapeResult;
import com.github.stephengold.joltjni.CollisionEstimationResult;
import com.github.stephengold.joltjni.ContactManifold;
import com.github.stephengold.joltjni.ContactSettings;
import com.github.stephengold.joltjni.CustomContactListener;
import com.github.stephengold.joltjni.MiscUtil;
import com.github.stephengold.joltjni.SubShapeIdPair;
import com.github.stephengold.joltjni.Vec3;
import com.github.stephengold.joltjni.enumerate.ValidateResult;
import com.jme3.bullet.collision.ContactPoint;
import com.jme3.math.Vector3f;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Collects the contacts of a step for the collision listeners, and lets the
 * collision-group listeners reject collisions.
 * <p>
 * The native engine calls it from its worker threads. It only does so if there
 * are listeners, because each call takes a detour through the Java VM.
 */
final class JoltContacts extends CustomContactListener {

    /**
     * A contact between two bodies during a step.
     */
    static final class Contact implements Comparable<Contact> {

        final Key key;
        final JoltBody bodyA;
        final JoltBody bodyB;
        final ContactPoint point;

        Contact(Key key, JoltBody bodyA, JoltBody bodyB, ContactPoint point) {
            this.key = key;
            this.bodyA = bodyA;
            this.bodyB = bodyB;
            this.point = point;
        }

        @Override
        public int compareTo(Contact other) {
            // The order must not depend on the timing of the threads.
            return key.compareTo(other.key);
        }
    }

    /**
     * Identifies a contact for as long as it lasts.
     */
    static final class Key implements Comparable<Key> {

        final int body1;
        final int body2;
        final int part1;
        final int part2;

        Key(int body1, int body2, int part1, int part2) {
            this.body1 = body1;
            this.body2 = body2;
            this.part1 = part1;
            this.part2 = part2;
        }

        @Override
        public boolean equals(Object object) {
            if (!(object instanceof Key)) {
                return false;
            }
            Key other = (Key) object;
            return body1 == other.body1 && body2 == other.body2
                    && part1 == other.part1 && part2 == other.part2;
        }

        @Override
        public int hashCode() {
            return ((body1 * 31 + body2) * 31 + part1) * 31 + part2;
        }

        @Override
        public int compareTo(Key other) {
            int result = Integer.compare(body1, other.body1);
            if (result == 0) {
                result = Integer.compare(body2, other.body2);
            }
            if (result == 0) {
                result = Integer.compare(part1, other.part1);
            }
            if (result == 0) {
                result = Integer.compare(part2, other.part2);
            }
            return result;
        }
    }

    /**
     * Where two parts touch, before the solver knows about it.
     */
    private static final class Touch {

        float depth;
        final Vector3f point1 = new Vector3f();
        final Vector3f point2 = new Vector3f();
    }

    /**
     * The native engine keeps this object alive until it is closed. So don't
     * keep a world alive that the application has forgotten to destroy.
     */
    private final WeakReference<JoltWorld> world;
    private final Map<Key, ContactPoint> knownContacts = new ConcurrentHashMap<>();
    private final Map<Key, Touch> touches = new ConcurrentHashMap<>();
    // Not thread-local, since native threads get a new Java thread per callback.
    private final Queue<CollisionEstimationResult> estimates = new ConcurrentLinkedQueue<>();
    private final Object filterLock = new Object();
    private List<Contact> contacts = new ArrayList<>();
    private boolean filtering;
    private boolean recording;

    JoltContacts(JoltWorld world) {
        this.world = new WeakReference<>(world);
    }

    void setFiltering(boolean filtering) {
        this.filtering = filtering;
    }

    void setRecording(boolean recording) {
        this.recording = recording;
        if (!recording) {
            knownContacts.clear();
        }
    }

    boolean isNeeded() {
        return recording || filtering;
    }

    /**
     * Returns the contacts of the latest step, in an order that doesn't depend
     * on the number of threads.
     *
     * @return a list that is only valid until the next call
     */
    synchronized List<Contact> takeContacts() {
        List<Contact> result = contacts;
        contacts = new ArrayList<>();
        Collections.sort(result);
        touches.clear();
        return result;
    }

    @Override
    public int onContactValidate(long body1Va, long body2Va, double baseOffsetX, double baseOffsetY,
            double baseOffsetZ, long collisionResultVa) {
        if (filtering) {
            JoltBody body1 = findBody(new Body(body1Va));
            JoltBody body2 = findBody(new Body(body2Va));
            if (body1 != null && body2 != null) {
                boolean collide;
                synchronized (filterLock) { // most listeners aren't thread-safe
                    collide = world.get().canCollide(body1, body2);
                }
                if (!collide) {
                    return ValidateResult.RejectAllContactsForThisBodyPair.ordinal();
                }
            }
        }
        if (!recording) {
            return ValidateResult.AcceptAllContactsForThisBodyPair.ordinal();
        }

        // The manifold doesn't reveal the points of contact. It has the ids of
        // the parts that touch the deepest, so remember the points by them.
        CollideShapeResult result = new CollideShapeResult(collisionResultVa);
        int id1 = new Body(body1Va).getId();
        int id2 = new Body(body2Va).getId();
        boolean ordered = id1 <= id2;
        Key key = ordered
                ? new Key(id1, id2, result.getSubShapeId1(), result.getSubShapeId2())
                : new Key(id2, id1, result.getSubShapeId2(), result.getSubShapeId1());
        float depth = result.getPenetrationDepth();
        Touch known = touches.get(key);
        if (known == null || depth > known.depth) {
            Touch touch = new Touch();
            touch.depth = depth;
            set(ordered ? touch.point1 : touch.point2,
                    baseOffsetX, baseOffsetY, baseOffsetZ, result.getContactPointOn1());
            set(ordered ? touch.point2 : touch.point1,
                    baseOffsetX, baseOffsetY, baseOffsetZ, result.getContactPointOn2());
            touches.put(key, touch);
        }
        return ValidateResult.AcceptContact.ordinal();
    }

    private static void set(Vector3f store, double x, double y, double z, Vec3 offset) {
        store.set((float) (x + offset.getX()), (float) (y + offset.getY()), (float) (z + offset.getZ()));
    }

    @Override
    public void onContactAdded(long body1Va, long body2Va, long manifoldVa, long settingsVa) {
        record(body1Va, body2Va, manifoldVa, settingsVa);
    }

    @Override
    public void onContactPersisted(long body1Va, long body2Va, long manifoldVa, long settingsVa) {
        record(body1Va, body2Va, manifoldVa, settingsVa);
    }

    @Override
    public void onContactRemoved(long pairVa) {
        if (recording) {
            SubShapeIdPair pair = new SubShapeIdPair(pairVa);
            knownContacts.remove(new Key(pair.getBody1Id(), pair.getBody2Id(),
                    pair.getSubShapeId1(), pair.getSubShapeId2()));
        }
    }

    private void record(long body1Va, long body2Va, long manifoldVa, long settingsVa) {
        if (!recording) {
            return;
        }
        Body native1 = new Body(body1Va);
        Body native2 = new Body(body2Va);
        JoltBody body1 = findBody(native1);
        JoltBody body2 = findBody(native2);
        if (body1 == null || body2 == null || isLeftToCharacter(body1, body2) || isLeftToCharacter(body2, body1)) {
            return;
        }
        ContactManifold manifold = new ContactManifold(manifoldVa);
        ContactSettings settings = new ContactSettings(settingsVa);

        Key key = new Key(body1.id, body2.id, manifold.getSubShapeId1(), manifold.getSubShapeId2());
        ContactPoint known = knownContacts.get(key);
        ContactPoint point = new ContactPoint();
        Touch touch = touches.get(key);
        if (touch != null) {
            point.positionWorldOnA.set(touch.point1);
            point.positionWorldOnB.set(touch.point2);
            toLocal(body1, point.positionWorldOnA, point.localPointA);
            toLocal(body2, point.positionWorldOnB, point.localPointB);
        } else if (known != null) { // neither body has moved much
            point.localPointA.set(known.localPointA);
            point.localPointB.set(known.localPointB);
            toWorld(body1, point.localPointA, point.positionWorldOnA);
            toWorld(body2, point.localPointB, point.positionWorldOnB);
        } else {
            set(point.positionWorldOnA, manifold.getBaseOffset().xx(), manifold.getBaseOffset().yy(),
                    manifold.getBaseOffset().zz(), new Vec3());
            point.positionWorldOnB.set(point.positionWorldOnA);
            toLocal(body1, point.positionWorldOnA, point.localPointA);
            toLocal(body2, point.positionWorldOnB, point.localPointB);
        }
        // Jolt's normal points from the first body to the second one.
        Vec3 normal = manifold.getWorldSpaceNormal();
        point.normalWorldOnB.set(-normal.getX(), -normal.getY(), -normal.getZ());
        point.distance = -manifold.getPenetrationDepth();
        point.partA = key.part1;
        point.partB = key.part2;
        point.combinedFriction = settings.getCombinedFriction();
        point.combinedRestitution = settings.getCombinedRestitution();
        point.lifeTime = known == null ? 1 : known.lifeTime + 1;
        if (!settings.getIsSensor() && (body1.isDynamic() || body2.isDynamic())) {
            CollisionEstimationResult estimate = estimates.poll();
            if (estimate == null) {
                estimate = new CollisionEstimationResult();
            }
            MiscUtil.estimateCollisionResponse(native1, native2, manifold, estimate, settings);
            float sum = 0f;
            for (float impulse : estimate.getContactImpulses()) {
                sum += impulse;
            }
            point.appliedImpulse = sum;
            estimates.add(estimate);
        }
        knownContacts.put(key, point);

        Contact contact = new Contact(key, body1, body2, point);
        synchronized (this) {
            contacts.add(contact);
        }
    }

    /**
     * Tests whether JoltCharacter reports the contacts, since it keeps
     * characters from touching obstacles.
     */
    private static boolean isLeftToCharacter(JoltBody character, JoltBody other) {
        return character.getKind() == CollisionLayers.Kind.Character
                && !other.isDynamic() && other.isContactResponse();
    }

    private JoltBody findBody(Body body) {
        return world.get().findBySlot(body.getUserData());
    }

    static void toLocal(JoltBody body, Vector3f point, Vector3f store) {
        store.set(point).subtractLocal(body.location);
        body.rotation.inverse().multLocal(store);
    }

    private static void toWorld(JoltBody body, Vector3f point, Vector3f store) {
        body.rotation.mult(point, store);
        store.addLocal(body.location);
    }
}
