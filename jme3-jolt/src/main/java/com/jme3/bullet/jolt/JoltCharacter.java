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
import com.jme3.bullet.collision.PhysicsCollisionObject;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;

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
    private boolean onGround;

    private CharacterVirtual character;
    private ExtendedUpdateSettings updateSettings;
    private IgnoreMultipleBodiesFilter bodyFilter;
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
        layerFilter = world.system.getDefaultLayerFilter(body.getLayer());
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
