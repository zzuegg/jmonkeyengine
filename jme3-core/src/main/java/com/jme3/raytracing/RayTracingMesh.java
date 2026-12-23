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
package com.jme3.raytracing;

import com.jme3.renderer.Renderer;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.util.BufferUtils;
import com.jme3.util.NativeObject;
import java.nio.IntBuffer;
import java.util.Objects;

/**
 * The triangles of a {@link Mesh} in a form that rays can hit. Any number of
 * instances in one or more {@link RayTracingScene}s can share it.
 * <p>
 * The renderer notices when the mesh gets new buffers or new positions, and
 * updates this object the next time a scene that contains it is updated.
 */
public class RayTracingMesh extends NativeObject {

    /** The size of one position in a buffer given to {@link #setPositions(BufferObject)}. */
    public static final int POSITION_STRIDE = 16;

    private final Mesh mesh;
    private BufferObject positions;
    private boolean deforming;
    private VertexBuffer listSource;
    private Mesh.Mode listMode;
    private VertexBuffer list;

    /**
     * Creates the ray tracing version of a mesh.
     *
     * @param mesh a mesh for which {@link #isSupported(Mesh)} is true (not null,
     *     alias created)
     */
    public RayTracingMesh(Mesh mesh) {
        this.mesh = Objects.requireNonNull(mesh, "mesh");
        if (!isSupported(mesh)) {
            throw new IllegalArgumentException("Rays can only hit triangles with 3D positions, not " + mesh);
        }
        VertexBuffer.Usage usage = mesh.getBuffer(VertexBuffer.Type.Position).getUsage();
        deforming = usage == VertexBuffer.Usage.Dynamic || usage == VertexBuffer.Usage.Stream;
    }

    /** For {@link #createDestructableClone()}. */
    private RayTracingMesh(int id) {
        super(id);
        mesh = null;
    }

    /**
     * Tests whether rays can hit a mesh. They can't hit points, lines, patches
     * and meshes without positions.
     *
     * @param mesh the mesh to test (not null)
     * @return true if it consists of triangles
     */
    public static boolean isSupported(Mesh mesh) {
        VertexBuffer position = mesh.getBuffer(VertexBuffer.Type.Position);
        if (position == null || position.getNumComponents() < 3
                || position.getFormat() != VertexBuffer.Format.Float) {
            return false;
        }
        switch (mesh.getMode()) {
            case Triangles:
            case TriangleStrip:
            case TriangleFan:
                return true;
            default:
                return false;
        }
    }

    public Mesh getMesh() {
        return mesh;
    }

    /**
     * Replaces the positions of the mesh, usually with ones that a compute
     * shader writes. There must be one position for each vertex, with
     * {@link #POSITION_STRIDE} bytes, of which the first 12 are X, Y and Z. Call
     * {@link #setUpdateNeeded()} whenever the contents change.
     *
     * @param positions the buffer, or null to use the positions of the mesh
     *     (alias created)
     */
    public void setPositions(BufferObject positions) {
        this.positions = positions;
        if (positions != null) {
            deforming = true;
        }
        setUpdateNeeded();
    }

    public BufferObject getPositions() {
        return positions;
    }

    /**
     * Tells the renderer to prefer fast updates over fast rays, because the
     * positions change often. This is the default for meshes whose positions
     * have the usage Dynamic or Stream, and with
     * {@link #setPositions(BufferObject)}.
     *
     * @param deforming true if the positions change often
     */
    public void setDeforming(boolean deforming) {
        if (this.deforming != deforming) {
            this.deforming = deforming;
            setUpdateNeeded();
        }
    }

    public boolean isDeforming() {
        return deforming;
    }

    /**
     * Returns the indices of all triangles, three for each. Strips and fans are
     * converted. Meant for renderers.
     *
     * @return the index buffer, or null if every three vertices form a triangle
     */
    public VertexBuffer getTriangleIndices() {
        VertexBuffer source = mesh.getBuffer(VertexBuffer.Type.Index);
        if (mesh.getMode() == Mesh.Mode.Triangles) {
            return source;
        }
        boolean changed = source != null && source.isUpdateNeeded();
        if (list == null || listSource != source || listMode != mesh.getMode() || changed || updateNeeded) {
            IndexBuffer indices = mesh.getIndicesAsList();
            IntBuffer data = BufferUtils.createIntBuffer(indices.size() / 3 * 3);
            for (int i = 0; i < data.capacity(); i++) {
                data.put(i, indices.get(i));
            }
            if (list == null || !sameContents(data, (IntBuffer) list.getData())) {
                list = new VertexBuffer(VertexBuffer.Type.Index);
                list.setupData(VertexBuffer.Usage.Static, 3, VertexBuffer.Format.UnsignedInt, data);
            }
            listSource = source;
            listMode = mesh.getMode();
        }
        return list;
    }

    private static boolean sameContents(IntBuffer a, IntBuffer b) {
        b.rewind();
        return a.equals(b);
    }

    @Override
    public void resetObject() {
        id = INVALID_ID;
        setUpdateNeeded();
    }

    @Override
    public void deleteObject(Object rendererObject) {
        ((Renderer) rendererObject).deleteRayTracingMesh(this);
    }

    @Override
    public NativeObject createDestructableClone() {
        return new RayTracingMesh(id);
    }

    @Override
    public long getUniqueId() {
        return ((long) OBJTYPE_RAYTRACINGMESH << 32) | (0xffffffffL & (long) id);
    }
}
