/*
 * Copyright (c) 2026 jMonkeyEngine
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
package com.jme3.scene.mesh;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.Vector4f;
import com.jme3.util.BufferUtils;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The triangles of a mesh, split into small clusters (meshlets) at several
 * levels of detail. Renderers that support it can cull and pick the detail of
 * each meshlet on its own. Every other renderer ignores this data and draws
 * the index buffer or LOD levels of the mesh, which always stay in place.
 * <p>
 * The data is held in three little-endian direct buffers that can be uploaded
 * unchanged as std430 storage buffers:
 * <ul>
 * <li><b>vertices</b>: one uint per entry, an index into the vertex buffers
 * of the mesh.</li>
 * <li><b>triangles</b>: one uint per triangle, holding three 8-bit indices
 * into the vertices of the meshlet. The first index is in the lowest byte,
 * and the top byte is 0.</li>
 * <li><b>meshlets</b>: one record of {@value #MESHLET_STRIDE} bytes per
 * meshlet:</li>
 * </ul>
 * <pre>
 * struct Meshlet {
 *     uint  vertexOffset;    // first entry in "vertices"
 *     uint  triangleOffset;  // first entry in "triangles"
 *     uint  counts;          // vertexCount | triangleCount &lt;&lt; 16
 *     uint  lodLevel;        // 0 is full detail
 *     vec4  boundingSphere;  // center, radius
 *     vec4  cone;            // axis, cutoff; cutoff 1 means never cull
 *     vec4  lodSphere;       // center, radius
 *     vec4  parentLodSphere; // center, radius
 *     float lodError;
 *     float parentLodError;  // infinite if there is no coarser version
 *     float spare0, spare1;  // 0
 * };
 * </pre>
 * All positions, sizes and errors are in mesh space.
 * <p>
 * To draw the mesh with varying detail, project the error of each meshlet to
 * the screen using its LOD sphere, and do the same for the error of its
 * parent. Draw the meshlet if its own projected error is at or below the
 * accepted error and its parent's is above. Meshlets that were simplified
 * together share the same values, and both error and sphere only grow towards
 * coarser levels, so the result covers the surface exactly once and has no
 * cracks. To draw the mesh at full detail, draw the meshlets of LOD level 0.
 * <p>
 * This data describes the vertex buffers it was built from. After changing
 * the vertices or triangles of a mesh, rebuild it or remove it with
 * {@link com.jme3.scene.Mesh#setMeshletData(MeshletData)}.
 */
public class MeshletData implements Savable, Cloneable {

    /**
     * The most vertices a meshlet can have.
     */
    public static final int MAX_VERTICES = 64;
    /**
     * The most triangles a meshlet can have.
     */
    public static final int MAX_TRIANGLES = 124;
    /**
     * The size of one meshlet record, in bytes.
     */
    public static final int MESHLET_STRIDE = 96;

    /**
     * Byte offset of the first vertex entry in a meshlet record.
     */
    public static final int OFFSET_VERTEX_OFFSET = 0;
    /**
     * Byte offset of the first triangle entry in a meshlet record.
     */
    public static final int OFFSET_TRIANGLE_OFFSET = 4;
    /**
     * Byte offset of the vertex and triangle counts in a meshlet record.
     */
    public static final int OFFSET_COUNTS = 8;
    /**
     * Byte offset of the LOD level in a meshlet record.
     */
    public static final int OFFSET_LOD_LEVEL = 12;
    /**
     * Byte offset of the bounding sphere in a meshlet record.
     */
    public static final int OFFSET_BOUNDING_SPHERE = 16;
    /**
     * Byte offset of the backface cone in a meshlet record.
     */
    public static final int OFFSET_CONE = 32;
    /**
     * Byte offset of the LOD sphere in a meshlet record.
     */
    public static final int OFFSET_LOD_SPHERE = 48;
    /**
     * Byte offset of the parent's LOD sphere in a meshlet record.
     */
    public static final int OFFSET_PARENT_LOD_SPHERE = 64;
    /**
     * Byte offset of the LOD error in a meshlet record.
     */
    public static final int OFFSET_LOD_ERROR = 80;
    /**
     * Byte offset of the parent's LOD error in a meshlet record.
     */
    public static final int OFFSET_PARENT_LOD_ERROR = 84;

    private ByteBuffer vertices;
    private ByteBuffer triangles;
    private ByteBuffer meshlets;
    private boolean bindPoseBounds;
    private transient int numLodLevels;

    /**
     * For serialization only. Do not use.
     */
    protected MeshletData() {
    }

    /**
     * Creates meshlet data from filled buffers, laid out as described in the
     * class documentation. The buffers are used as they are, not copied, from
     * index 0 to their limit. They must not be changed afterwards.
     *
     * @param vertices the vertex entries (direct)
     * @param triangles the triangle entries (direct)
     * @param meshlets the meshlet records (direct)
     * @param bindPoseBounds true if the mesh is deformed when drawn, so that
     * the spheres and cones only hold for its bind pose
     * @throws IllegalArgumentException if the buffers are not direct or their
     * content is inconsistent
     */
    public MeshletData(ByteBuffer vertices, ByteBuffer triangles, ByteBuffer meshlets,
            boolean bindPoseBounds) {
        if (!vertices.isDirect() || !triangles.isDirect() || !meshlets.isDirect()) {
            throw new IllegalArgumentException("Meshlet buffers must be direct.");
        }
        this.vertices = view(vertices);
        this.triangles = view(triangles);
        this.meshlets = view(meshlets);
        this.bindPoseBounds = bindPoseBounds;
        validate();
    }

    /**
     * Returns the vertex entries, ready to upload.
     *
     * @return a new little-endian view of the shared data, from position 0
     */
    public ByteBuffer getVertices() {
        return view(vertices);
    }

    /**
     * Returns the triangle entries, ready to upload.
     *
     * @return a new little-endian view of the shared data, from position 0
     */
    public ByteBuffer getTriangles() {
        return view(triangles);
    }

    /**
     * Returns the meshlet records, ready to upload.
     *
     * @return a new little-endian view of the shared data, from position 0
     */
    public ByteBuffer getMeshlets() {
        return view(meshlets);
    }

    /**
     * Tells whether the spheres and cones only hold for the bind pose, because
     * the mesh is skinned or morphed. If so, a renderer must enlarge the
     * bounds before culling with them, or not cull at all.
     *
     * @return true if the bounds are for the bind pose
     */
    public boolean isBindPoseBounds() {
        return bindPoseBounds;
    }

    /**
     * Returns the number of meshlets in all LOD levels together.
     *
     * @return the number of meshlets
     */
    public int getNumMeshlets() {
        return meshlets.limit() / MESHLET_STRIDE;
    }

    /**
     * Returns the number of LOD levels, including full detail.
     *
     * @return the number of levels
     */
    public int getNumLodLevels() {
        return numLodLevels;
    }

    /**
     * Returns the first vertex entry of a meshlet.
     *
     * @param meshlet the index of the meshlet
     * @return an index into the vertex entries
     */
    public int getVertexOffset(int meshlet) {
        return getInt(meshlet, OFFSET_VERTEX_OFFSET);
    }

    /**
     * Returns the first triangle entry of a meshlet.
     *
     * @param meshlet the index of the meshlet
     * @return an index into the triangle entries
     */
    public int getTriangleOffset(int meshlet) {
        return getInt(meshlet, OFFSET_TRIANGLE_OFFSET);
    }

    /**
     * Returns the number of vertices of a meshlet.
     *
     * @param meshlet the index of the meshlet
     * @return the number of vertices
     */
    public int getVertexCount(int meshlet) {
        return getInt(meshlet, OFFSET_COUNTS) & 0xffff;
    }

    /**
     * Returns the number of triangles of a meshlet.
     *
     * @param meshlet the index of the meshlet
     * @return the number of triangles
     */
    public int getTriangleCount(int meshlet) {
        return getInt(meshlet, OFFSET_COUNTS) >>> 16;
    }

    /**
     * Returns the LOD level of a meshlet.
     *
     * @param meshlet the index of the meshlet
     * @return the level, 0 for full detail
     */
    public int getLodLevel(int meshlet) {
        return getInt(meshlet, OFFSET_LOD_LEVEL);
    }

    /**
     * Returns the sphere around the triangles of a meshlet.
     *
     * @param meshlet the index of the meshlet
     * @param store storage for the result, or null to create a new vector
     * @return the center (x, y, z) and radius (w)
     */
    public Vector4f getBoundingSphere(int meshlet, Vector4f store) {
        return getVector(meshlet, OFFSET_BOUNDING_SPHERE, store);
    }

    /**
     * Returns the backface cone of a meshlet. The meshlet faces away from the
     * camera if <code>dot(center - camera, axis) &gt;= cutoff *
     * length(center - camera) + radius</code>, with the center and radius of
     * the bounding sphere.
     *
     * @param meshlet the index of the meshlet
     * @param store storage for the result, or null to create a new vector
     * @return the axis (x, y, z) and cutoff (w); a cutoff of 1 means that the
     * meshlet must never be culled this way
     */
    public Vector4f getCone(int meshlet, Vector4f store) {
        return getVector(meshlet, OFFSET_CONE, store);
    }

    /**
     * Returns the sphere at which the error of a meshlet is projected.
     *
     * @param meshlet the index of the meshlet
     * @param store storage for the result, or null to create a new vector
     * @return the center (x, y, z) and radius (w)
     */
    public Vector4f getLodSphere(int meshlet, Vector4f store) {
        return getVector(meshlet, OFFSET_LOD_SPHERE, store);
    }

    /**
     * Returns the sphere at which the error of the next coarser version of a
     * meshlet is projected.
     *
     * @param meshlet the index of the meshlet
     * @param store storage for the result, or null to create a new vector
     * @return the center (x, y, z) and radius (w)
     */
    public Vector4f getParentLodSphere(int meshlet, Vector4f store) {
        return getVector(meshlet, OFFSET_PARENT_LOD_SPHERE, store);
    }

    /**
     * Returns how far a meshlet is from the original surface.
     *
     * @param meshlet the index of the meshlet
     * @return the error, 0 at full detail
     */
    public float getLodError(int meshlet) {
        return meshlets.getFloat(address(meshlet, OFFSET_LOD_ERROR));
    }

    /**
     * Returns how far the next coarser version of a meshlet is from the
     * original surface.
     *
     * @param meshlet the index of the meshlet
     * @return the error, infinite if there is no coarser version
     */
    public float getParentLodError(int meshlet) {
        return meshlets.getFloat(address(meshlet, OFFSET_PARENT_LOD_ERROR));
    }

    /**
     * Returns the mesh vertex used by a corner of a triangle.
     *
     * @param meshlet the index of the meshlet
     * @param triangle the index of the triangle within the meshlet
     * @param corner the corner: 0, 1 or 2
     * @return an index into the vertex buffers of the mesh
     */
    public int getVertexIndex(int meshlet, int triangle, int corner) {
        if (triangle < 0 || triangle >= getTriangleCount(meshlet)) {
            throw new IndexOutOfBoundsException("triangle " + triangle);
        }
        if (corner < 0 || corner > 2) {
            throw new IndexOutOfBoundsException("corner " + corner);
        }
        int packed = triangles.getInt((getTriangleOffset(meshlet) + triangle) * 4);
        int local = (packed >>> (corner * 8)) & 0xff;
        return vertices.getInt((getVertexOffset(meshlet) + local) * 4);
    }

    /**
     * Creates a copy with its own buffers.
     *
     * @return the copy
     */
    @Override
    public MeshletData clone() {
        try {
            MeshletData clone = (MeshletData) super.clone();
            clone.vertices = copy(vertices);
            clone.triangles = copy(triangles);
            clone.meshlets = copy(meshlets);
            return clone;
        } catch (CloneNotSupportedException ex) {
            throw new AssertionError(ex);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule out = ex.getCapsule(this);
        out.write(getVertices(), "vertices", null);
        out.write(getTriangles(), "triangles", null);
        out.write(getMeshlets(), "meshlets", null);
        out.write(bindPoseBounds, "bindPoseBounds", false);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule in = im.getCapsule(this);
        ByteBuffer readVertices = in.readByteBuffer("vertices", null);
        ByteBuffer readTriangles = in.readByteBuffer("triangles", null);
        ByteBuffer readMeshlets = in.readByteBuffer("meshlets", null);
        if (readVertices == null || readTriangles == null || readMeshlets == null) {
            throw new IOException("Meshlet data is incomplete.");
        }
        vertices = view(readVertices);
        triangles = view(readTriangles);
        meshlets = view(readMeshlets);
        bindPoseBounds = in.readBoolean("bindPoseBounds", false);
        try {
            validate();
        } catch (IllegalArgumentException ex) {
            throw new IOException("Meshlet data is damaged.", ex);
        }
    }

    /**
     * Checks everything a GPU would otherwise read out of bounds.
     */
    private void validate() {
        check(vertices.limit() % 4 == 0, "Incomplete vertex entry.");
        check(triangles.limit() % 4 == 0, "Incomplete triangle entry.");
        check(meshlets.limit() % MESHLET_STRIDE == 0, "Incomplete meshlet record.");
        int numVertices = vertices.limit() / 4;
        int numTriangles = triangles.limit() / 4;
        for (int i = 0; i < numVertices; i++) {
            check(vertices.getInt(i * 4) >= 0, "Bad vertex index.");
        }

        int maxLevel = -1;
        int count = getNumMeshlets();
        for (int i = 0; i < count; i++) {
            int vertexOffset = getVertexOffset(i);
            int vertexCount = getVertexCount(i);
            check(vertexCount > 0 && vertexCount <= MAX_VERTICES, "Bad vertex count.");
            check(vertexOffset >= 0 && vertexOffset <= numVertices - vertexCount,
                    "Vertices out of range.");

            int triangleOffset = getTriangleOffset(i);
            int triangleCount = getTriangleCount(i);
            check(triangleCount > 0 && triangleCount <= MAX_TRIANGLES, "Bad triangle count.");
            check(triangleOffset >= 0 && triangleOffset <= numTriangles - triangleCount,
                    "Triangles out of range.");
            for (int t = 0; t < triangleCount; t++) {
                int packed = triangles.getInt((triangleOffset + t) * 4);
                check((packed & 0xff) < vertexCount
                        && (packed >>> 8 & 0xff) < vertexCount
                        && (packed >>> 16) < vertexCount, "Bad triangle.");
            }

            int level = getLodLevel(i);
            // Every level holds at least one meshlet.
            check(level >= 0 && level < count, "Bad LOD level.");
            maxLevel = Math.max(maxLevel, level);

            float error = getLodError(i);
            // Written so that NaN fails too.
            check(error >= 0f && error < Float.POSITIVE_INFINITY, "Bad LOD error.");
            check(getParentLodError(i) >= error, "LOD error shrinks towards the parent.");
        }
        numLodLevels = maxLevel + 1;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    private int address(int meshlet, int offset) {
        return meshlet * MESHLET_STRIDE + offset;
    }

    private int getInt(int meshlet, int offset) {
        return meshlets.getInt(address(meshlet, offset));
    }

    private Vector4f getVector(int meshlet, int offset, Vector4f store) {
        Vector4f result = store != null ? store : new Vector4f();
        int address = address(meshlet, offset);
        return result.set(meshlets.getFloat(address), meshlets.getFloat(address + 4),
                meshlets.getFloat(address + 8), meshlets.getFloat(address + 12));
    }

    private static ByteBuffer view(ByteBuffer buffer) {
        ByteBuffer view = buffer.duplicate();
        view.rewind();
        return view.order(ByteOrder.LITTLE_ENDIAN);
    }

    private static ByteBuffer copy(ByteBuffer buffer) {
        ByteBuffer copy = BufferUtils.createByteBuffer(buffer.limit());
        copy.put(view(buffer));
        return view(copy);
    }
}
