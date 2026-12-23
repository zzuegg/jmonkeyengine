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
package com.jme3.bullet.collision;

import com.jme3.math.Vector3f;

/**
 * Describes a contact between two collision objects during a simulation step.
 */
public final class ContactPoint {

    /**
     * the point on object A (in world coordinates)
     */
    public final Vector3f positionWorldOnA = new Vector3f();
    /**
     * the point on object B (in world coordinates)
     */
    public final Vector3f positionWorldOnB = new Vector3f();
    /**
     * the point on object A (in its local coordinates)
     */
    public final Vector3f localPointA = new Vector3f();
    /**
     * the point on object B (in its local coordinates)
     */
    public final Vector3f localPointB = new Vector3f();
    /**
     * the direction from object B to object A (in world coordinates, unit
     * vector)
     */
    public final Vector3f normalWorldOnB = new Vector3f();
    /**
     * the distance between the objects (negative if they overlap)
     */
    public float distance;
    /**
     * an estimate of the impulse that keeps the objects from overlapping
     */
    public float appliedImpulse;
    public float combinedFriction;
    public float combinedRestitution;
    /**
     * the number of simulation steps since the objects touched
     */
    public int lifeTime;
    /**
     * identifies the part of a compound or mesh shape of object A
     */
    public int partA;
    /**
     * identifies the part of a compound or mesh shape of object B
     */
    public int partB;
}
