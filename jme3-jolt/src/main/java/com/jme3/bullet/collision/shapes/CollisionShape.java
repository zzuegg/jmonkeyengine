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
package com.jme3.bullet.collision.shapes;

import com.github.stephengold.joltjni.OffsetCenterOfMassShape;
import com.github.stephengold.joltjni.ScaledShape;
import com.github.stephengold.joltjni.ShapeRefC;
import com.github.stephengold.joltjni.ShapeResult;
import com.github.stephengold.joltjni.ShapeSettings;
import com.github.stephengold.joltjni.Vec3;
import com.github.stephengold.joltjni.readonly.ConstShape;
import com.jme3.bullet.collision.PhysicsCollisionObject;
import com.jme3.bullet.jolt.JoltRuntime;
import com.jme3.bullet.util.Converter;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.Vector3f;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * This Object holds information about a jbullet CollisionShape to be able to reuse
 * CollisionShapes (as suggested in bullet manuals)
 * TODO: add static methods to create shapes from nodes (like jbullet-jme constructor)
 */
public abstract class CollisionShape implements Savable {

    /**
     * default margin for new shapes (in physics-space units, &gt;0,
     * default=0.04)
     */
    private static float defaultMargin = 0.04f;

    /**
     * copy of scale factors: one for each local axis (default=1,1,1)
     */
    protected Vector3f scale = new Vector3f(1, 1, 1);
    /**
     * copy of collision margin (in physics-space units, &gt;0, default=0.04)
     */
    protected float margin = defaultMargin;

    private ShapeRefC staticShape;
    private ShapeRefC movingShape;
    /**
     * the objects that need to know when this shape changes
     */
    private Set<PhysicsCollisionObject> users;
    /**
     * the compound shapes whose native shapes contain the one of this shape
     */
    private Set<CollisionShape> parents;

    /**
     * No-argument constructor for serialization purposes only. Do not invoke
     * directly!
     */
    protected CollisionShape() {
    }

    /**
     * Builds the native shape, without the scale factors.
     *
     * @param dynamic true for a body that's moved by forces, false for one that
     * isn't
     * @return a reference to the native shape (not null)
     */
    protected abstract ShapeRefC createNativeShape(boolean dynamic);

    /**
     * Returns the native shape, which is created on first use.
     *
     * @param dynamic true for a body that's moved by forces, false for one that
     * isn't
     * @return the native shape (not null)
     */
    public synchronized ConstShape getNativeShape(boolean dynamic) {
        ShapeRefC result = dynamic ? movingShape : staticShape;
        if (result == null) {
            JoltRuntime.initialize();
            result = applyScale(createNativeShape(dynamic));
            if (dynamic) {
                result = centerMass(result);
                movingShape = result;
            } else {
                staticShape = result;
            }
        }
        return result;
    }

    private ShapeRefC applyScale(ShapeRefC shape) {
        if (scale.x == 1f && scale.y == 1f && scale.z == 1f) {
            return shape;
        }
        // Some shapes, such as spheres, only support some kinds of scaling.
        Vec3 valid = shape.makeScaleValid(Converter.toVec3(scale));
        return new ScaledShape(shape, valid).toRefC();
    }

    /**
     * In jMonkeyEngine a body rotates around the origin of its shape, wherever
     * the volume is. Games rely on it, for example to lower the center of mass
     * of a vehicle.
     */
    private static ShapeRefC centerMass(ShapeRefC shape) {
        Vec3 center = shape.getCenterOfMass();
        if (center.lengthSq() < 1e-12f) {
            return shape;
        }
        return new OffsetCenterOfMassShape(
                shape, -center.getX(), -center.getY(), -center.getZ()).toRefC();
    }

    /**
     * Builds a shape from settings.
     *
     * @param settings the settings (not null)
     * @return a reference to the new native shape (not null)
     */
    protected static ShapeRefC build(ShapeSettings settings) {
        try (ShapeResult result = settings.create()) {
            if (result.hasError()) {
                throw new IllegalArgumentException("Invalid collision shape: " + result.getError());
            }
            return result.get();
        }
    }

    /**
     * Must be called after every change to this shape. Updates all bodies that
     * use it.
     */
    protected void onChanged() {
        List<PhysicsCollisionObject> notify;
        List<CollisionShape> outdated;
        synchronized (this) {
            staticShape = null;
            movingShape = null;
            notify = users == null ? Collections.<PhysicsCollisionObject>emptyList() : new ArrayList<>(users);
            outdated = parents == null ? Collections.<CollisionShape>emptyList() : new ArrayList<>(parents);
            parents = null;
        }
        for (CollisionShape parent : outdated) {
            parent.onChanged();
        }
        for (PhysicsCollisionObject user : notify) {
            if (user.getCollisionShape() == this) {
                user.onShapeChanged();
            }
        }
    }

    /**
     * Registers a shape whose native shape contains the one of this shape.
     *
     * @param parent the shape to update when this shape changes (not null)
     */
    synchronized void addParent(CollisionShape parent) {
        if (parents == null) {
            parents = Collections.newSetFromMap(new WeakHashMap<CollisionShape, Boolean>());
        }
        parents.add(parent);
    }

    /**
     * Used internally: registers an object that is in a physics space.
     *
     * @param user the object to update when this shape changes (not null)
     */
    public synchronized void addUser(PhysicsCollisionObject user) {
        if (users == null) {
            users = Collections.newSetFromMap(new WeakHashMap<PhysicsCollisionObject, Boolean>());
        }
        users.add(user);
    }

    /**
     * Used internally: forgets an object registered with
     * {@link #addUser(com.jme3.bullet.collision.PhysicsCollisionObject)}.
     *
     * @param user the object to forget (not null)
     */
    public synchronized void removeUser(PhysicsCollisionObject user) {
        if (users != null) {
            users.remove(user);
        }
    }

    /**
     * Tests whether the shape is convex, so that it can be used for sweep tests
     * and characters.
     *
     * @return true if convex, false for meshes, planes, and compounds
     */
    public boolean isConvex() {
        return true;
    }

    /**
     * Tests whether the shape can only be used for static and kinematic bodies.
     *
     * @return true if the shape can't be used for a body with mass
     */
    public boolean isStaticOnly() {
        return false;
    }

    /**
     * Returns the radius by which the edges of convex shapes are rounded.
     *
     * @param smallestHalfExtent the distance from the center to the nearest
     * face
     * @return the radius
     */
    protected float convexRadius(float smallestHalfExtent) {
        return Math.max(0f, Math.min(margin, 0.5f * smallestHalfExtent));
    }

    /**
     * Alter the scaling factors of this shape. CAUTION: Not all shapes can be
     * scaled.
     * <p>
     * Note that if the shape is shared (between collision objects and/or
     * compound shapes) changes can have unintended consequences.
     *
     * @param scale the desired scaling factor for each local axis (not null, no
     * negative component, unaffected, default=1,1,1)
     */
    public void setScale(Vector3f scale) {
        if (!this.scale.equals(scale)) {
            this.scale = scale.clone();
            onChanged();
        }
    }

    /**
     * Read the collision margin for this shape.
     *
     * @return the margin distance (in physics-space units, &gt;0)
     */
    public float getMargin() {
        return margin;
    }

    /**
     * Alter the default margin for new shapes.
     *
     * @param margin the desired margin distance (in physics-space units, &gt;0,
     * default=0.04)
     */
    public static void setDefaultMargin(float margin) {
        defaultMargin = margin;
    }

    /**
     * Read the default margin for new shapes.
     *
     * @return margin the default margin distance (in physics-space units,
     * &gt;0)
     */
    public static float getDefaultMargin() {
        return defaultMargin;
    }

    /**
     * Alter the collision margin of this shape, which rounds the edges of
     * boxes, cylinders, and hulls. The shape doesn't get larger.
     *
     * @param margin the desired margin distance (in physics-space units, &gt;0,
     * default=0.04)
     */
    public void setMargin(float margin) {
        if (this.margin != margin) {
            this.margin = margin;
            onChanged();
        }
    }

    /**
     * Access the scaling factors.
     *
     * @return the pre-existing vector (not null)
     */
    public Vector3f getScale() {
        return scale;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(scale, "scale", new Vector3f(1, 1, 1));
        capsule.write(getMargin(), "margin", 0.0f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        this.scale = (Vector3f) capsule.readSavable("scale", new Vector3f(1, 1, 1));
        this.margin = capsule.readFloat("margin", 0.0f);
    }
}
