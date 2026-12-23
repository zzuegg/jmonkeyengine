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
package com.jme3.bullet.objects;

import com.github.stephengold.joltjni.Body;
import com.jme3.bullet.collision.PhysicsCollisionObject;
import com.jme3.bullet.collision.shapes.CollisionShape;
import com.jme3.bullet.jolt.CollisionLayers;
import com.jme3.bullet.jolt.JoltBody;
import com.jme3.bullet.jolt.JoltWorld;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.Matrix3f;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import java.io.IOException;
import java.util.LinkedList;
import java.util.List;

/**
 * <i>From Bullet manual:</i><br>
 * GhostObject can keep track of all objects that are overlapping.
 * This is useful for creating a character controller, collision sensors/triggers, explosions etc.<br>
 *
 * @author normenhansen
 */
public class PhysicsGhostObject extends PhysicsCollisionObject {

    protected final Quaternion tmp_inverseWorldRotation = new Quaternion();
    private final JoltBody body = new JoltBody(this, CollisionLayers.Kind.Ghost);
    private final Transform physicsLocation = new Transform();
    private final List<PhysicsCollisionObject> overlappingObjects = new LinkedList<>();
    private float ccdMotionThreshold;
    private float ccdSweptSphereRadius;

    /**
     * No-argument constructor needed by SavableClassUtil. Do not invoke
     * directly!
     */
    protected PhysicsGhostObject() {
    }

    /**
     * Instantiate an object with the specified collision shape.
     *
     * @param shape the desired shape (not null, alias created)
     */
    public PhysicsGhostObject(CollisionShape shape) {
        collisionShape = shape;
    }

    /**
     * Instantiate an object with the specified collision shape.
     *
     * @param child unused
     * @param shape the desired shape (not null, alias created)
     */
    public PhysicsGhostObject(Spatial child, CollisionShape shape) {
        collisionShape = shape;
    }

    /**
     * Used internally: accesses the state of this object.
     *
     * @return the pre-existing instance (not null)
     */
    public final JoltBody getJoltBody() {
        return body;
    }

    @Override
    public void onShapeChanged() {
        body.onShapeChanged();
    }

    @Override
    protected void onGroupsChanged() {
        body.onGroupsChanged();
    }

    @Override
    public void setCollisionShape(CollisionShape collisionShape) {
        CollisionShape oldShape = this.collisionShape;
        super.setCollisionShape(collisionShape);
        if (body.getWorld() != null) {
            oldShape.removeUser(this);
            collisionShape.addUser(this);
            body.onShapeChanged();
        }
    }

    /**
     * Sets the physics object location
     *
     * @param location the location of the actual physics object
     */
    public void setPhysicsLocation(Vector3f location) {
        body.setLocation(location);
    }

    /**
     * Sets the physics object rotation
     *
     * @param rotation the rotation of the actual physics object
     */
    public void setPhysicsRotation(Matrix3f rotation) {
        body.setRotation(new Quaternion().fromRotationMatrix(rotation));
    }

    /**
     * Sets the physics object rotation
     *
     * @param rotation the rotation of the actual physics object
     */
    public void setPhysicsRotation(Quaternion rotation) {
        body.setRotation(rotation);
    }

    /**
     * @return the physicsLocation
     */
    public Transform getPhysicsTransform() {
        getPhysicsLocation();
        getPhysicsRotation();
        return physicsLocation;
    }

    /**
     * @param trans storage for the result (modified if not null)
     * @return the physicsLocation (either the provided storage or a new vector)
     */
    public Vector3f getPhysicsLocation(Vector3f trans) {
        if (trans == null) {
            trans = new Vector3f();
        }
        return trans.set(body.getLocation());
    }

    /**
     * @param rot storage for the result (modified if not null)
     * @return the physicsLocation (either the provided storage or a new
     * quaternion)
     */
    public Quaternion getPhysicsRotation(Quaternion rot) {
        if (rot == null) {
            rot = new Quaternion();
        }
        return rot.set(body.getRotation());
    }

    /**
     * @param rot storage for the result (modified if not null)
     * @return the physicsLocation (either the provided storage or a new matrix)
     */
    public Matrix3f getPhysicsRotationMatrix(Matrix3f rot) {
        if (rot == null) {
            rot = new Matrix3f();
        }
        return rot.set(body.getRotation());
    }

    /**
     * @return the physicsLocation
     */
    public Vector3f getPhysicsLocation() {
        return physicsLocation.getTranslation().set(body.getLocation());
    }

    /**
     * @return the physicsLocation
     */
    public Quaternion getPhysicsRotation() {
        return physicsLocation.getRotation().set(body.getRotation());
    }

    /**
     * @return the physicsLocation
     */
    public Matrix3f getPhysicsRotationMatrix() {
        return body.getRotation().toRotationMatrix();
    }

    /**
     * used internally
     *
     * @return the address of the native body, or 0 while this object isn't in a
     * physics space
     */
    public long getObjectId() {
        Body nativeBody = body.getBody();
        return nativeBody == null ? 0L : nativeBody.va();
    }

    /**
     * destroys this PhysicsGhostNode and removes it from memory
     */
    public void destroy() {
        // Native memory is freed when the object is removed from its space.
    }

    /**
     * Another Object is overlapping with this GhostNode,
     * if and only if their CollisionShapes overlap.
     *
     * @return All CollisionObjects overlapping with this GhostNode.
     */
    public List<PhysicsCollisionObject> getOverlappingObjects() {
        overlappingObjects.clear();
        JoltWorld world = body.getWorld();
        if (world != null) {
            for (JoltBody other : world.getQueries().findOverlaps(body)) {
                overlappingObjects.add(other.getOwner());
            }
        }
        return overlappingObjects;
    }

    /**
     * @return With how many other CollisionObjects this GhostNode is currently overlapping.
     */
    public int getOverlappingCount() {
        JoltWorld world = body.getWorld();
        return world == null ? 0 : world.getQueries().findOverlaps(body).size();
    }

    /**
     * @param index The index of the overlapping Node to retrieve, in the list
     * that the latest call to {@link #getOverlappingObjects()} returned.
     * @return The Overlapping CollisionObject at the given index.
     */
    public PhysicsCollisionObject getOverlapping(int index) {
        return overlappingObjects.get(index);
    }

    /**
     * Stores the swept-sphere radius, which has no effect on ghost objects.
     *
     * @param radius the desired radius (&ge;0, default=0)
     */
    public void setCcdSweptSphereRadius(float radius) {
        ccdSweptSphereRadius = radius;
    }

    /**
     * Stores the motion threshold, which has no effect on ghost objects.
     *
     * @param threshold the desired threshold (&ge;0, default=0)
     */
    public void setCcdMotionThreshold(float threshold) {
        ccdMotionThreshold = threshold;
    }

    public float getCcdSweptSphereRadius() {
        return ccdSweptSphereRadius;
    }

    public float getCcdMotionThreshold() {
        return ccdMotionThreshold;
    }

    public float getCcdSquareMotionThreshold() {
        return ccdMotionThreshold * ccdMotionThreshold;
    }

    @Override
    public void write(JmeExporter e) throws IOException {
        super.write(e);
        OutputCapsule capsule = e.getCapsule(this);
        capsule.write(getPhysicsLocation(new Vector3f()), "physicsLocation", new Vector3f());
        capsule.write(getPhysicsRotationMatrix(new Matrix3f()), "physicsRotation", new Matrix3f());
        capsule.write(getCcdMotionThreshold(), "ccdMotionThreshold", 0);
        capsule.write(getCcdSweptSphereRadius(), "ccdSweptSphereRadius", 0);
    }

    @Override
    public void read(JmeImporter importer) throws IOException {
        super.read(importer);
        InputCapsule capsule = importer.getCapsule(this);
        setPhysicsLocation((Vector3f) capsule.readSavable("physicsLocation", new Vector3f()));
        setPhysicsRotation(((Matrix3f) capsule.readSavable("physicsRotation", new Matrix3f())));
        setCcdMotionThreshold(capsule.readFloat("ccdMotionThreshold", 0));
        setCcdSweptSphereRadius(capsule.readFloat("ccdSweptSphereRadius", 0));
    }
}
