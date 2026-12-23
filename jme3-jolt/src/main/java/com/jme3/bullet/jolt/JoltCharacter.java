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
import com.github.stephengold.joltjni.AllHitCollideShapeBodyCollector;
import com.github.stephengold.joltjni.BroadPhaseLayerFilter;
import com.github.stephengold.joltjni.CharacterVirtual;
import com.github.stephengold.joltjni.CharacterVirtualSettings;
import com.github.stephengold.joltjni.ExtendedUpdateSettings;
import com.github.stephengold.joltjni.IgnoreMultipleBodiesFilter;
import com.github.stephengold.joltjni.ObjectLayerFilter;
import com.github.stephengold.joltjni.Quat;
import com.github.stephengold.joltjni.RVec3;
import com.github.stephengold.joltjni.ShapeFilter;
import com.github.stephengold.joltjni.Vec3;
import com.github.stephengold.joltjni.enumerate.EGroundState;
import com.github.stephengold.joltjni.readonly.ConstAaBox;
import com.github.stephengold.joltjni.readonly.ConstCharacterContact;
import com.jme3.bullet.collision.ContactPoint;
import com.jme3.bullet.collision.PhysicsCollisionObject;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Moves a character that isn't simulated as a rigid body, but slides along
 * obstacles, climbs steps, and stays on the ground.
 * <p>
 * The character has a body as well, so that rays, ghost objects, and other
 * bodies can hit it.
 */
public final class JoltCharacter {

    private final JoltBody body;
    private final Vector3f walkDirection = new Vector3f();
    private final Vector3f up = new Vector3f(0f, 1f, 0f);
    /**
     * The character stays 0.02 away from obstacles.
     */
    private static final float MAX_CONTACT_DISTANCE = 0.03f;

    private float stepHeight;
    private float gravity = 9.8f * 3;
    private float fallSpeed = 55f;
    private float jumpSpeed = 10f;
    private float maxSlope = 0.25f * (float) Math.PI;
    private float verticalSpeed;
    /**
     * the way that the character has moved in the latest step
     */
    private final Vector3f latestMove = new Vector3f();
    // As in Bullet, a new character may jump at once.
    private boolean onGround = true;
    /**
     * the obstacles that the character touches, with the number of steps since
     * it began to
     */
    private Map<JoltBody, Integer> touched = new IdentityHashMap<>();

    private CharacterVirtual character;
    private ExtendedUpdateSettings updateSettings;
    private IgnoreMultipleBodiesFilter bodyFilter;
    private boolean isFiltering;
    private ObjectLayerFilter layerFilter;
    private BroadPhaseLayerFilter broadPhaseFilter;
    private ShapeFilter shapeFilter;

    /**
     * Creates the state of a character.
     *
     * @param owner the object that has the collision shape and the collision
     * groups (not null, alias created)
     */
    public JoltCharacter(PhysicsCollisionObject owner) {
        body = new JoltBody(owner, CollisionLayers.Kind.Character);
    }

    public JoltBody getBody() {
        return body;
    }

    /**
     * Must be called after the body has been added to a physics space, and
     * after changes of the shape and of the collision groups.
     */
    public void rebuild() {
        JoltWorld world = body.world;
        if (world == null) {
            character = null;
            touched.clear();
            return;
        }
        CharacterVirtualSettings settings = new CharacterVirtualSettings();
        settings.setShape(body.body.getShape());
        settings.setUp(new Vec3(up.x, up.y, up.z));
        settings.setMaxSlopeAngle(maxSlope);
        Vector3f location = body.location;
        character = new CharacterVirtual(settings, new RVec3(location.x, location.y, location.z),
                new Quat(), 0L, world.system);
        bodyFilter = new IgnoreMultipleBodiesFilter();
        bodyFilter.ignoreBody(body.id);
        layerFilter = world.system.getDefaultLayerFilter(body.body.getObjectLayer());
        broadPhaseFilter = new BroadPhaseLayerFilter();
        shapeFilter = new ShapeFilter();
        updateSettings();
    }

    private void updateSettings() {
        if (character != null) {
            updateSettings = new ExtendedUpdateSettings();
            updateSettings.setWalkStairsStepUp(new Vec3(up.x * stepHeight, up.y * stepHeight, up.z * stepHeight));
            updateSettings.setStickToFloorStepDown(
                    new Vec3(-up.x * stepHeight, -up.y * stepHeight, -up.z * stepHeight));
        }
    }

    /**
     * Moves the character.
     *
     * @param timeStep the duration of the simulation step (in seconds, &gt;0)
     */
    public void update(float timeStep) {
        if (character == null) {
            return;
        }
        verticalSpeed -= gravity * timeStep;
        if (verticalSpeed > jumpSpeed && verticalSpeed > 0f) {
            verticalSpeed = jumpSpeed;
        }
        if (verticalSpeed < -Math.abs(fallSpeed)) {
            verticalSpeed = -Math.abs(fallSpeed);
        }

        // The walk direction is the distance to move during each step.
        character.setLinearVelocity(
                walkDirection.x / timeStep + up.x * verticalSpeed,
                walkDirection.y / timeStep + up.y * verticalSpeed,
                walkDirection.z / timeStep + up.z * verticalSpeed);
        JoltWorld world = body.world;
        updateBodyFilter(timeStep);
        character.extendedUpdate(timeStep, new Vec3(-gravity * up.x, -gravity * up.y, -gravity * up.z),
                updateSettings, broadPhaseFilter, layerFilter, bodyFilter, shapeFilter, world.getTempAllocator());

        RVec3 position = character.getPosition();
        Vector3f location = body.location;
        double risen = (position.xx() - location.x) * up.x + (position.yy() - location.y) * up.y
                + (position.zz() - location.z) * up.z;
        onGround = character.getGroundState() == EGroundState.OnGround && verticalSpeed <= 0f;
        if (onGround) {
            verticalSpeed = 0f;
        } else if (verticalSpeed > 0f && risen < 0.1f * verticalSpeed * timeStep) { // hit the ceiling
            verticalSpeed = 0f;
        }
        Vector3f newLocation = new Vector3f((float) position.xx(), (float) position.yy(), (float) position.zz());
        newLocation.subtract(location, latestMove);
        body.setLocation(newLocation);
        reportContacts();
    }

    /**
     * Asks the collision-group listeners what the character may walk through.
     */
    private void updateBodyFilter(float timeStep) {
        JoltWorld world = body.world;
        if (!world.hasCollisionFilter()) {
            if (isFiltering) {
                isFiltering = false;
                bodyFilter.clear();
                bodyFilter.ignoreBody(body.id);
            }
            return;
        }
        isFiltering = true;
        bodyFilter.clear();
        bodyFilter.ignoreBody(body.id);
        float margin = walkDirection.length() + Math.abs(verticalSpeed) * timeStep + stepHeight + 0.2f;
        ConstAaBox bounds = body.body.getWorldSpaceBounds();
        Vec3 min = bounds.getMin();
        Vec3 max = bounds.getMax();
        AaBox box = new AaBox(new Vec3(min.getX() - margin, min.getY() - margin, min.getZ() - margin),
                new Vec3(max.getX() + margin, max.getY() + margin, max.getZ() + margin));
        try (AllHitCollideShapeBodyCollector collector = new AllHitCollideShapeBodyCollector()) {
            world.system.getBroadPhaseQuery().collideAaBox(box, collector, broadPhaseFilter, layerFilter);
            for (int bodyId : collector.getHits()) {
                JoltBody other = bodyId == body.id ? null : world.findBody(bodyId);
                if (other != null && !world.canCollide(body, other)) {
                    bodyFilter.ignoreBody(bodyId);
                }
            }
        }
    }

    /**
     * Tells the collision listeners about the obstacles that the character
     * touches, except for those that the simulation reports.
     */
    private void reportContacts() {
        JoltWorld.ContactHandler handler = body.world.getContactHandler();
        if (handler == null) {
            touched.clear();
            return;
        }
        Map<JoltBody, Integer> previous = touched;
        touched = new IdentityHashMap<>();
        for (ConstCharacterContact contact : character.getActiveContacts()) {
            if (contact.getDistance() > MAX_CONTACT_DISTANCE || contact.getWasDiscarded()) {
                continue;
            }
            JoltBody other = body.world.findBody(contact.getBodyB());
            if (other == null || other.isDynamic() || !other.isContactResponse()) {
                continue;
            }
            int lifeTime = previous.getOrDefault(other, 0) + 1;
            touched.put(other, lifeTime);
            ContactPoint point = new ContactPoint();
            RVec3 position = contact.getPosition();
            point.positionWorldOnB.set((float) position.xx(), (float) position.yy(), (float) position.zz());
            Vec3 normal = contact.getContactNormal();
            point.normalWorldOnB.set(normal.getX(), normal.getY(), normal.getZ());
            point.distance = contact.getDistance() - character.getCharacterPadding();
            point.positionWorldOnA.set(point.normalWorldOnB).multLocal(point.distance)
                    .addLocal(point.positionWorldOnB);
            JoltContacts.toLocal(body, point.positionWorldOnA, point.localPointA);
            JoltContacts.toLocal(other, point.positionWorldOnB, point.localPointB);
            point.partB = contact.getSubShapeIdB();
            point.combinedFriction = body.getFriction() * other.getFriction();
            point.combinedRestitution = body.getRestitution() * other.getRestitution();
            point.lifeTime = lifeTime;
            handler.onContact(body, other, point);
        }
    }

    /**
     * Determines where to draw the character.
     *
     * @param storeResult storage for the result (not null, modified)
     * @return storeResult
     */
    public Vector3f getDrawLocation(Vector3f storeResult) {
        storeResult.set(body.location);
        JoltWorld world = body.world;
        if (world == null || world.getMotionSmoothing() == MotionSmoothing.None) {
            return storeResult;
        }
        if (world.getMotionSmoothing() == MotionSmoothing.Interpolate) {
            return storeResult.scaleAdd(world.drawFraction - 1f, latestMove, storeResult);
        }
        storeResult.scaleAdd(world.drawFraction, latestMove, storeResult);
        if (onGround) { // don't go on climbing after a stair
            float climbed = latestMove.dot(up);
            float walked = FastMath.sqrt(Math.max(0f, latestMove.lengthSquared() - climbed * climbed));
            float excess = climbed - FastMath.clamp(climbed, -walked, walked);
            storeResult.scaleAdd(-excess * world.drawFraction, up, storeResult);
        }
        return storeResult;
    }

    /**
     * Moves the character at once, wherever it is.
     *
     * @param location the new location (not null, unaffected)
     */
    public void warp(Vector3f location) {
        latestMove.zero();
        body.setLocation(location);
        if (character != null) {
            character.setPosition(new RVec3(location.x, location.y, location.z));
        }
    }

    public boolean isOnGround() {
        return onGround;
    }

    /**
     * Starts a jump, unless the character is in the air.
     */
    public void jump() {
        if (onGround) {
            verticalSpeed = jumpSpeed;
            onGround = false;
        }
    }

    public void setWalkDirection(Vector3f direction) {
        walkDirection.set(direction);
    }

    public void setUp(Vector3f direction) {
        up.set(direction);
        if (character != null) {
            character.setUp(up.x, up.y, up.z);
            updateSettings();
        }
    }

    public void setStepHeight(float height) {
        stepHeight = height;
        updateSettings();
    }

    public float getGravity() {
        return gravity;
    }

    public void setGravity(float acceleration) {
        gravity = acceleration;
    }

    public void setFallSpeed(float speed) {
        fallSpeed = speed;
    }

    public void setJumpSpeed(float speed) {
        jumpSpeed = speed;
    }

    public float getMaxSlope() {
        return maxSlope;
    }

    public void setMaxSlope(float angle) {
        maxSlope = angle;
        if (character != null) {
            character.setMaxSlopeAngle(angle);
        }
    }
}
