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

import com.github.stephengold.joltjni.ConvexHullShapeSettings;
import com.github.stephengold.joltjni.Quat;
import com.github.stephengold.joltjni.ShapeRefC;
import com.github.stephengold.joltjni.StaticCompoundShapeSettings;
import com.github.stephengold.joltjni.Vec3;
import com.github.stephengold.joltjni.vhacd.ConvexHull;
import com.github.stephengold.joltjni.vhacd.Decomposer;
import com.github.stephengold.joltjni.vhacd.Parameters;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * A mesh collision shape that also works for dynamic bodies. For those, the
 * mesh is split into convex parts the first time that the shape is used, which
 * takes a moment for a large mesh.
 *
 * @author normenhansen
 */
public class GImpactCollisionShape extends CollisionShape {

    /**
     * how many convex parts a mesh is split into, at most
     */
    private static final int MAX_PARTS = 32;

    protected Vector3f worldScale;
    protected int numVertices;
    protected int numTriangles;
    protected int vertexStride;
    protected int triangleIndexStride;
    protected ByteBuffer triangleIndexBase;
    protected ByteBuffer vertexBase;

    /**
     * No-argument constructor needed by SavableClassUtil. Do not invoke
     * directly!
     */
    protected GImpactCollisionShape() {
    }

    /**
     * creates a collision shape from the given Mesh
     *
     * @param mesh the Mesh to use
     */
    public GImpactCollisionShape(Mesh mesh) {
        this.worldScale = new Vector3f(1, 1, 1);
        this.numVertices = mesh.getVertexCount();
        this.numTriangles = mesh.getTriangleCount();
        this.vertexStride = TriangleData.STRIDE;
        this.triangleIndexStride = TriangleData.STRIDE;
        this.vertexBase = TriangleData.copyVertices(mesh);
        this.triangleIndexBase = TriangleData.copyIndices(mesh);
    }

    /**
     * creates a jme mesh from the collision shape, only needed for debugging
     *
     * @return a new Mesh
     */
    public Mesh createJmeMesh() {
        return TriangleData.toMesh(vertexBase, vertexStride, numVertices,
                triangleIndexBase, triangleIndexStride, numTriangles);
    }

    @Override
    public boolean isConvex() {
        return false;
    }

    @Override
    protected ShapeRefC createNativeShape(boolean dynamic) {
        float[] locations = TriangleData.locations(vertexBase, vertexStride, numVertices);
        int[] indices = TriangleData.indices(triangleIndexBase, triangleIndexStride, numTriangles);
        if (!dynamic) {
            return TriangleData.createMeshShape(locations, indices);
        }

        Parameters parameters = new Parameters()
                .setMaxConvexHulls(MAX_PARTS)
                .setMaxNumVerticesPerCh(32)
                .setMinimumVolumePercentErrorAllowed(2.0);
        List<ShapeRefC> parts = new ArrayList<>();
        for (ConvexHull hull : new Decomposer().decompose(locations, indices, parameters)) {
            FloatBuffer points = hull.getPointsAsBuffer();
            parts.add(build(new ConvexHullShapeSettings(hull.countPoints(), points, Math.max(0f, margin))));
        }
        if (parts.isEmpty()) { // for example, a flat mesh
            return new HullCollisionShape(locations).createNativeShape(true);
        }
        if (parts.size() == 1) {
            return parts.get(0);
        }
        StaticCompoundShapeSettings settings = new StaticCompoundShapeSettings();
        for (ShapeRefC part : parts) {
            settings.addShape(new Vec3(), new Quat(), part);
        }
        return build(settings);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(worldScale, "worldScale", new Vector3f(1, 1, 1));
        capsule.write(numVertices, "numVertices", 0);
        capsule.write(numTriangles, "numTriangles", 0);
        capsule.write(vertexStride, "vertexStride", 0);
        capsule.write(triangleIndexStride, "triangleIndexStride", 0);

        capsule.write(triangleIndexBase.array(), "triangleIndexBase", new byte[0]);
        capsule.write(vertexBase.array(), "vertexBase", new byte[0]);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        worldScale = (Vector3f) capsule.readSavable("worldScale", new Vector3f(1, 1, 1));
        numVertices = capsule.readInt("numVertices", 0);
        numTriangles = capsule.readInt("numTriangles", 0);
        vertexStride = capsule.readInt("vertexStride", 0);
        triangleIndexStride = capsule.readInt("triangleIndexStride", 0);

        triangleIndexBase = ByteBuffer.wrap(capsule.readByteArray("triangleIndexBase", new byte[0]));
        vertexBase = ByteBuffer.wrap(capsule.readByteArray("vertexBase", new byte[0]));
    }
}
