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

import com.github.stephengold.joltjni.BoxShape;
import com.github.stephengold.joltjni.ConvexHullShapeSettings;
import com.github.stephengold.joltjni.Jolt;
import com.github.stephengold.joltjni.Quat;
import com.github.stephengold.joltjni.RotatedTranslatedShape;
import com.github.stephengold.joltjni.ShapeRefC;
import com.jme3.bullet.util.Converter;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import java.io.IOException;
import java.nio.FloatBuffer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The smallest convex shape that contains a set of points.
 */
public class HullCollisionShape extends CollisionShape {

    private static final Logger logger = Logger.getLogger(HullCollisionShape.class.getName());

    private float[] points;

    /**
     * No-argument constructor needed by SavableClassUtil. Do not invoke
     * directly!
     */
    protected HullCollisionShape() {
    }

    /**
     * Instantiate a collision shape based on the specified JME mesh. For best
     * performance and stability, use the mesh should have no more than 100
     * vertices.
     *
     * @param mesh a mesh on which to base the shape (not null)
     */
    public HullCollisionShape(Mesh mesh) {
        this.points = getPoints(mesh);
    }

    /**
     * Instantiate a collision shape based on the specified array of
     * coordinates.
     *
     * @param points an array of coordinates on which to base the shape (not
     * null, length a multiple of 3)
     */
    public HullCollisionShape(float[] points) {
        this.points = points;
    }

    @Override
    protected ShapeRefC createNativeShape(boolean dynamic) {
        FloatBuffer buffer = Jolt.newDirectFloatBuffer(points.length);
        buffer.put(points);
        try {
            return build(new ConvexHullShapeSettings(points.length / 3, buffer, Math.max(0f, margin)));
        } catch (IllegalArgumentException exception) {
            logger.log(Level.WARNING, "The points are too close to a line for a hull, so a box replaces it: {0}",
                    exception.getMessage());
            return createBox();
        }
    }

    /**
     * Bullet accepts hulls without volume, so some games have them.
     */
    private ShapeRefC createBox() {
        Vector3f min = new Vector3f(Vector3f.POSITIVE_INFINITY);
        Vector3f max = new Vector3f(Vector3f.NEGATIVE_INFINITY);
        Vector3f point = new Vector3f();
        for (int i = 0; i + 2 < points.length; i += 3) {
            point.set(points[i], points[i + 1], points[i + 2]);
            min.minLocal(point);
            max.maxLocal(point);
        }
        if (points.length < 3) {
            min.zero();
            max.zero();
        }
        float thickness = Math.max(0.01f, margin);
        Vector3f half = max.subtract(min).multLocal(0.5f).maxLocal(new Vector3f(thickness, thickness, thickness));
        BoxShape box = new BoxShape(half.x, half.y, half.z, 0f);
        return new RotatedTranslatedShape(Converter.toVec3(min.addLocal(max).multLocal(0.5f)),
                new Quat(), box).toRefC();
    }

    /**
     * Extract coordinates from a JME mesh.
     *
     * @param mesh the mesh to read (not null)
     * @return a new array (not null, length a multiple of 3)
     */
    protected float[] getPoints(Mesh mesh) {
        FloatBuffer vertices = mesh.getFloatBuffer(Type.Position);
        float[] pointsArray = new float[mesh.getVertexCount() * 3];
        for (int i = 0; i < pointsArray.length; ++i) {
            pointsArray[i] = vertices.get(i);
        }
        return pointsArray;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(points, "points", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);

        // for backwards compatability
        Mesh mesh = (Mesh) capsule.readSavable("hullMesh", null);
        if (mesh != null) {
            this.points = getPoints(mesh);
        } else {
            this.points = capsule.readFloatArray("points", null);
        }
    }
}
