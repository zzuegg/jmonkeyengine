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
package com.jme3.bullet.util;

import com.github.stephengold.joltjni.readonly.ConstShape;
import com.jme3.bullet.collision.shapes.CollisionShape;
import com.jme3.bullet.collision.shapes.CompoundCollisionShape;
import com.jme3.bullet.collision.shapes.PlaneCollisionShape;
import com.jme3.bullet.collision.shapes.infos.ChildCollisionShape;
import com.jme3.math.Plane;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.util.BufferUtils;
import java.nio.FloatBuffer;

/**
 * Creates wireframes that show the collision shapes.
 *
 * @author CJ Hare, normenhansen
 */
public class DebugShapeFactory {

    /**
     * half the size of the square that stands for an infinite plane
     */
    private static final float PLANE_SIZE = 100f;

    /**
     * A private constructor to inhibit instantiation of this class.
     */
    private DebugShapeFactory() {
    }

    /**
     * Creates a debug shape from the given collision shape. This is mostly used internally.<br>
     * To attach a debug shape to a physics object, call <code>attachDebugShape(AssetManager manager);</code> on it.
     *
     * @param collisionShape the shape to visualize (may be null, unaffected)
     * @return a new tree of geometries, or null
     */
    public static Spatial getDebugShape(CollisionShape collisionShape) {
        if (collisionShape == null) {
            return null;
        }
        Spatial debugShape;
        if (collisionShape instanceof CompoundCollisionShape) {
            CompoundCollisionShape shape = (CompoundCollisionShape) collisionShape;
            Node node = new Node("DebugShapeNode");
            for (ChildCollisionShape child : shape.getChildren()) {
                Geometry geometry = createDebugShape(child.shape);
                geometry.setLocalTranslation(child.location);
                geometry.setLocalRotation(child.rotation);
                node.attachChild(geometry);
            }
            debugShape = node;
        } else {
            debugShape = createDebugShape(collisionShape);
        }
        debugShape.updateGeometricState();
        return debugShape;
    }

    private static Geometry createDebugShape(CollisionShape shape) {
        Geometry geom = new Geometry();
        geom.setMesh(DebugShapeFactory.getDebugMesh(shape));
        geom.updateModelBound();
        return geom;
    }

    /**
     * Constructs the wireframe of a shape.
     *
     * @param shape the shape to visualize (not null, unaffected)
     * @return a new mesh in Lines mode
     */
    public static Mesh getDebugMesh(CollisionShape shape) {
        FloatBuffer lines;
        if (shape instanceof PlaneCollisionShape) {
            lines = createPlane(((PlaneCollisionShape) shape).getPlane());
        } else {
            lines = createLines(shape.getNativeShape(false));
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, lines);
        mesh.setMode(Mesh.Mode.Lines);
        mesh.updateCounts();
        mesh.updateBound();
        return mesh;
    }

    private static FloatBuffer createLines(ConstShape shape) {
        int numTriangles = shape.countDebugTriangles();
        FloatBuffer triangles = BufferUtils.createFloatBuffer(9 * numTriangles);
        shape.copyDebugTriangles(triangles);
        com.github.stephengold.joltjni.Vec3 center = shape.getCenterOfMass();

        FloatBuffer lines = BufferUtils.createFloatBuffer(18 * numTriangles);
        for (int triangle = 0; triangle < numTriangles; ++triangle) {
            for (int corner = 0; corner < 3; ++corner) {
                putCorner(triangles, triangle, corner, center, lines);
                putCorner(triangles, triangle, (corner + 1) % 3, center, lines);
            }
        }
        lines.flip();
        return lines;
    }

    private static void putCorner(FloatBuffer triangles, int triangle, int corner,
            com.github.stephengold.joltjni.Vec3 center, FloatBuffer lines) {
        int index = 9 * triangle + 3 * corner;
        lines.put(triangles.get(index) + center.getX());
        lines.put(triangles.get(index + 1) + center.getY());
        lines.put(triangles.get(index + 2) + center.getZ());
    }

    private static FloatBuffer createPlane(Plane plane) {
        Vector3f normal = plane.getNormal().normalize();
        Vector3f center = plane.getNormal().mult(plane.getConstant() / plane.getNormal().lengthSquared());
        Vector3f u = new Vector3f();
        Vector3f v = new Vector3f();
        Vector3f.generateOrthonormalBasis(u, v, normal);
        int numLines = 21;
        FloatBuffer lines = BufferUtils.createFloatBuffer(12 * numLines);
        for (int i = 0; i < numLines; ++i) {
            float offset = PLANE_SIZE * (2f * i / (numLines - 1) - 1f);
            putLine(lines, center, u, v, offset);
            putLine(lines, center, v, u, offset);
        }
        lines.flip();
        return lines;
    }

    private static void putLine(FloatBuffer lines, Vector3f center, Vector3f along, Vector3f across, float offset) {
        for (int sign = -1; sign <= 1; sign += 2) {
            Vector3f end = center.add(along.mult(sign * PLANE_SIZE)).addLocal(across.mult(offset));
            lines.put(end.x).put(end.y).put(end.z);
        }
    }
}
