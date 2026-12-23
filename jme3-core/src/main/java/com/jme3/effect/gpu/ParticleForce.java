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
package com.jme3.effect.gpu;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.util.clone.Cloner;
import com.jme3.util.clone.JmeCloneable;
import java.io.IOException;

/**
 * A force around a point that accelerates the particles of a
 * {@link GpuParticleEmitter}. It is strongest at the center and fades to
 * nothing at its radius. Its position is in world coordinates, or in the
 * coordinates of the emitter if the emitter is not in world space.
 */
public final class ParticleForce implements Savable, JmeCloneable {

    private Vector3f position = new Vector3f();
    private Vector3f axis = new Vector3f();
    private float strength;
    private float radius;

    /**
     * For serialization only. Do not use.
     */
    protected ParticleForce() {
    }

    private ParticleForce(Vector3f position, Vector3f axis, float strength, float radius) {
        this.position.set(position);
        this.axis.set(axis);
        this.strength = strength;
        this.radius = radius;
    }

    /**
     * Creates a force that pulls particles to a point.
     *
     * @param position the center (copied)
     * @param strength the acceleration near the center, negative to push away
     * @param radius the distance where the force ends
     * @return a new force
     */
    public static ParticleForce attractor(Vector3f position, float strength, float radius) {
        return new ParticleForce(position, Vector3f.ZERO, strength, radius);
    }

    /**
     * Creates a force that swirls particles around an axis.
     *
     * @param position the center (copied)
     * @param axis the direction of the axis, not zero (copied)
     * @param strength the acceleration near the center, negative for the other
     * direction
     * @param radius the distance where the force ends
     * @return a new force
     */
    public static ParticleForce vortex(Vector3f position, Vector3f axis, float strength, float radius) {
        if (axis.lengthSquared() == 0f) {
            throw new IllegalArgumentException("The axis cannot be zero.");
        }
        return new ParticleForce(position, axis.normalize(), strength, radius);
    }

    /**
     * Returns the center.
     *
     * @return the center (not null, copy it before changing it)
     */
    public Vector3f getPosition() {
        return position;
    }

    /**
     * Moves the center.
     *
     * @param position the new center (copied)
     */
    public void setPosition(Vector3f position) {
        this.position.set(position);
    }

    /**
     * Returns the acceleration near the center.
     *
     * @return the strength
     */
    public float getStrength() {
        return strength;
    }

    /**
     * Changes the acceleration near the center.
     *
     * @param strength the strength
     */
    public void setStrength(float strength) {
        this.strength = strength;
    }

    void toUniform(Vector4f center, Vector4f direction) {
        center.set(position.x, position.y, position.z, strength);
        direction.set(axis.x, axis.y, axis.z, radius);
    }

    @Override
    public ParticleForce jmeClone() {
        try {
            return (ParticleForce) super.clone();
        } catch (CloneNotSupportedException ex) {
            throw new AssertionError(ex);
        }
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        position = cloner.clone(position);
        axis = cloner.clone(axis);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(position, "position", null);
        oc.write(axis, "axis", null);
        oc.write(strength, "strength", 0f);
        oc.write(radius, "radius", 0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        position = (Vector3f) ic.readSavable("position", new Vector3f());
        axis = (Vector3f) ic.readSavable("axis", new Vector3f());
        strength = ic.readFloat("strength", 0f);
        radius = ic.readFloat("radius", 0f);
    }
}
