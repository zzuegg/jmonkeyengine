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

import com.github.stephengold.joltjni.CapsuleShape;
import com.github.stephengold.joltjni.ConvexHullShapeSettings;
import com.github.stephengold.joltjni.RotatedTranslatedShape;
import com.github.stephengold.joltjni.ShapeRefC;
import com.github.stephengold.joltjni.SphereShape;
import com.github.stephengold.joltjni.TriangleShape;
import com.jme3.bullet.util.Converter;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.io.IOException;

/**
 * A simple point, line, triangle or quad collisionShape based on one to four points
 *
 * @author normenhansen
 */
public class SimplexCollisionShape extends CollisionShape {

    private Vector3f vector1;
    private Vector3f vector2;
    private Vector3f vector3;
    private Vector3f vector4;

    /**
     * No-argument constructor needed by SavableClassUtil. Do not invoke
     * directly!
     */
    protected SimplexCollisionShape() {
    }

    /**
     * Instantiate a tetrahedral collision shape based on the specified points.
     *
     * @param point1 the coordinates of 1st point (not null, alias created)
     * @param point2 the coordinates of 2nd point (not null, alias created)
     * @param point3 the coordinates of 3rd point (not null, alias created)
     * @param point4 the coordinates of 4th point (not null, alias created)
     */
    public SimplexCollisionShape(Vector3f point1, Vector3f point2, Vector3f point3, Vector3f point4) {
        vector1 = point1;
        vector2 = point2;
        vector3 = point3;
        vector4 = point4;
    }

    /**
     * Instantiate a triangular collision shape based on the specified points.
     *
     * @param point1 the coordinates of 1st point (not null, alias created)
     * @param point2 the coordinates of 2nd point (not null, alias created)
     * @param point3 the coordinates of 3rd point (not null, alias created)
     */
    public SimplexCollisionShape(Vector3f point1, Vector3f point2, Vector3f point3) {
        this(point1, point2, point3, null);
    }

    /**
     * Instantiate a line-segment collision shape based on the specified points.
     *
     * @param point1 the coordinates of 1st point (not null, alias created)
     * @param point2 the coordinates of 2nd point (not null, alias created)
     */
    public SimplexCollisionShape(Vector3f point1, Vector3f point2) {
        this(point1, point2, null, null);
    }

    /**
     * Instantiate a point collision shape based on the specified points.
     *
     * @param point1 the coordinates of point (not null, alias created)
     */
    public SimplexCollisionShape(Vector3f point1) {
        this(point1, null, null, null);
    }

    @Override
    protected ShapeRefC createNativeShape(boolean dynamic) {
        float radius = Math.max(margin, 1e-3f);
        if (vector4 != null) {
            return build(new ConvexHullShapeSettings(Converter.toVec3(vector1),
                    Converter.toVec3(vector2), Converter.toVec3(vector3), Converter.toVec3(vector4)));
        } else if (vector3 != null) {
            return new TriangleShape(Converter.toVec3(vector1), Converter.toVec3(vector2),
                    Converter.toVec3(vector3), radius).toRefC();
        }
        Vector3f center = vector1.clone();
        Quaternion rotation = new Quaternion();
        ShapeRefC shape;
        Vector3f direction = vector2 == null ? new Vector3f() : vector2.subtract(vector1);
        float length = direction.length();
        if (length > 1e-4f) {
            center.addLocal(vector2).multLocal(0.5f);
            direction.divideLocal(length);
            Vector3f axis = Vector3f.UNIT_Y.cross(direction);
            if (axis.lengthSquared() > 1e-10f) {
                rotation.fromAngleAxis(FastMath.acos(direction.y), axis);
            }
            shape = new CapsuleShape(0.5f * length, radius).toRefC();
        } else {
            shape = new SphereShape(radius).toRefC();
        }
        return new RotatedTranslatedShape(
                Converter.toVec3(center), Converter.toQuat(rotation), shape).toRefC();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(vector1, "simplexPoint1", null);
        capsule.write(vector2, "simplexPoint2", null);
        capsule.write(vector3, "simplexPoint3", null);
        capsule.write(vector4, "simplexPoint4", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        vector1 = (Vector3f) capsule.readSavable("simplexPoint1", null);
        vector2 = (Vector3f) capsule.readSavable("simplexPoint2", null);
        vector3 = (Vector3f) capsule.readSavable("simplexPoint3", null);
        vector4 = (Vector3f) capsule.readSavable("simplexPoint4", null);
    }
}
