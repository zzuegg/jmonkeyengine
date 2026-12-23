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
package com.jme3.meshopt;

import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_generateVertexRemapMulti;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_optimizeOverdraw;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_optimizeVertexCache;
import static org.lwjgl.util.meshoptimizer.MeshOptimizer.meshopt_optimizeVertexFetchRemap;

import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Format;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.VertexBuffer.Usage;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.scene.mesh.MorphTarget;
import com.jme3.util.BufferUtils;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.lwjgl.util.meshoptimizer.MeshoptStream;

/**
 * An editable copy of the triangles and vertices of a {@link Mesh}. Nothing
 * changes in the mesh until {@link #store()}.
 */
final class TriangleMesh {

    /**
     * How much worse the vertex cache may get in exchange for less overdraw.
     */
    private static final float OVERDRAW_THRESHOLD = 1.05f;
    /**
     * The most streams meshoptimizer accepts at once.
     */
    private static final int MAX_STREAMS = 16;

    /**
     * The values of one vertex attribute, tightly packed.
     */
    private static final class Attribute {

        /**
         * Null for the buffers of a morph target.
         */
        private final VertexBuffer source;
        private final MorphTarget target;
        private final Type type;
        private final boolean direct;
        private final int stride;
        private byte[] data;

        private Attribute(VertexBuffer source, MorphTarget target, Type type, Buffer buffer,
                int stride, int vertexCount) {
            this.source = source;
            this.target = target;
            this.type = type;
            this.direct = buffer.isDirect();
            this.stride = stride;
            // Leave out padding at the end.
            this.data = Arrays.copyOf(toBytes(buffer), Math.multiplyExact(stride, vertexCount));
        }
    }

    private final Mesh mesh;
    private final List<Attribute> attributes = new ArrayList<>();
    private int vertexCount;
    private int[] indices;
    private int[][] lods;

    private TriangleMesh(Mesh mesh) {
        this.mesh = mesh;
    }

    /**
     * Reads a mesh.
     *
     * @param mesh the mesh to read
     * @return the copy
     * @throws UnsupportedMeshException if the mesh can't be optimized
     */
    static TriangleMesh load(Mesh mesh) throws UnsupportedMeshException {
        switch (mesh.getMode()) {
            case Triangles:
            case TriangleStrip:
            case TriangleFan:
                break;
            default:
                throw new UnsupportedMeshException("it is not made of triangles");
        }
        VertexBuffer positions = mesh.getBuffer(Type.Position);
        if (positions == null || positions.getData() == null) {
            throw new UnsupportedMeshException("it has no positions");
        }
        if (positions.getNumComponents() != 3) {
            throw new UnsupportedMeshException("its positions do not have 3 components");
        }

        TriangleMesh result = new TriangleMesh(mesh);
        result.vertexCount = positions.getNumElements();
        if (result.vertexCount == 0) {
            throw new UnsupportedMeshException("it has no vertices");
        }
        if (mesh.getMode() != Mesh.Mode.Triangles && mesh.getNumLodLevels() > 1) {
            throw new UnsupportedMeshException("its levels of detail are strips or fans");
        }
        for (VertexBuffer buffer : mesh.getBufferList()) {
            if (isPerVertex(buffer)) {
                if (buffer.getOffset() != 0 || buffer.getStride() != 0
                        || buffer.getBufferType() == Type.InterleavedData) {
                    throw new UnsupportedMeshException("its vertex buffers are interleaved");
                }
                if (buffer.getNumElements() != result.vertexCount) {
                    throw new UnsupportedMeshException("its vertex buffers differ in length");
                }
                Attribute attribute = new Attribute(buffer, null, buffer.getBufferType(),
                        buffer.getData(),
                        buffer.getNumComponents() * buffer.getFormat().getComponentSize(),
                        result.vertexCount);
                if (isPosition(attribute.type) && buffer.getFormat() == Format.Float) {
                    clearNegativeZeros(attribute.data);
                }
                result.attributes.add(attribute);
            }
        }
        for (MorphTarget target : mesh.getMorphTargets()) {
            for (Type type : target.getBuffers().keySet()) {
                FloatBuffer buffer = target.getBuffer(type);
                if (buffer.limit() == 0 || buffer.limit() % result.vertexCount != 0) {
                    throw new UnsupportedMeshException("its morph targets differ in length");
                }
                int stride = buffer.limit() / result.vertexCount * Float.BYTES;
                result.attributes.add(
                        new Attribute(null, target, type, buffer, stride, result.vertexCount));
            }
        }

        IndexBuffer list = mesh.getIndicesAsList();
        result.indices = result.readIndices(list);
        result.lods = result.readLods();
        for (float value : result.getPositions()) {
            if (Float.isNaN(value) || Float.isInfinite(value)) {
                throw new UnsupportedMeshException("it has positions that are not finite");
            }
        }
        return result;
    }

    private static boolean isPerVertex(VertexBuffer buffer) {
        return buffer.getBufferType() != Type.Index && !buffer.isInstanced()
                && buffer.getData() != null;
    }

    private static boolean isPosition(Type type) {
        return type == Type.Position || type == Type.BindPosePosition;
    }

    /**
     * Turns -0 into 0, so that mirrored halves can be welded where they meet.
     */
    private static void clearNegativeZeros(byte[] data) {
        FloatBuffer values = ByteBuffer.wrap(data).order(ByteOrder.nativeOrder()).asFloatBuffer();
        for (int i = 0; i < values.limit(); i++) {
            values.put(i, values.get(i) + 0f);
        }
    }

    private int[] readIndices(IndexBuffer buffer) throws UnsupportedMeshException {
        int count = Math.max(buffer.size(), 0) / 3 * 3;
        int[] result = new int[count];
        for (int i = 0; i < count; i++) {
            result[i] = buffer.get(i);
            if (result[i] < 0 || result[i] >= vertexCount) {
                throw new UnsupportedMeshException("its indices are out of range");
            }
        }
        return dropDegenerate(result);
    }

    /**
     * Reads the coarser levels, without the first one, which repeats the
     * index buffer.
     */
    private int[][] readLods() throws UnsupportedMeshException {
        if (mesh.getNumLodLevels() < 2) {
            return new int[0][];
        }
        int[][] result = new int[mesh.getNumLodLevels() - 1][];
        for (int i = 0; i < result.length; i++) {
            Buffer data = mesh.getLodLevel(i + 1).getData();
            result[i] = readIndices(IndexBuffer.wrapIndexBuffer(data));
        }
        return result;
    }

    /**
     * Removes triangles that use a vertex twice, and so cover no area.
     */
    private static int[] dropDegenerate(int[] indices) {
        int[] result = new int[indices.length];
        int count = 0;
        for (int i = 0; i < indices.length; i += 3) {
            int a = indices[i];
            int b = indices[i + 1];
            int c = indices[i + 2];
            if (a != b && b != c && c != a) {
                result[count++] = a;
                result[count++] = b;
                result[count++] = c;
            }
        }
        return Arrays.copyOf(result, count);
    }

    int getVertexCount() {
        return vertexCount;
    }

    int[] getIndices() {
        return indices;
    }

    /**
     * Replaces the coarser levels of detail.
     *
     * @param lods the index lists, from fine to coarse
     */
    void setLods(int[][] lods) {
        this.lods = lods;
    }

    /**
     * Tells whether vertices move relative to each other when drawn.
     */
    boolean isDeformed() {
        return mesh.isAnimated() || mesh.hasMorphTargets();
    }

    /**
     * Returns the positions in mesh space, of the bind pose if there is one.
     */
    float[] getPositions() {
        float[] bindPose = getValues(Type.BindPosePosition, 3);
        return bindPose != null ? bindPose : getValues(Type.Position, 3);
    }

    /**
     * Returns the values of an attribute the way a shader sees them.
     *
     * @param type the attribute
     * @param components how many components to return per vertex. Missing ones
     * are 0, except for the fourth, which is 1.
     * @return the values, or null if the mesh doesn't have the attribute
     */
    float[] getValues(Type type, int components) {
        for (Attribute attribute : attributes) {
            if (attribute.type == type && attribute.source != null) {
                return decode(attribute, components);
            }
        }
        return null;
    }

    private float[] decode(Attribute attribute, int components) {
        Format format = attribute.source.getFormat();
        boolean normalized = attribute.source.isNormalized();
        int stored = attribute.source.getNumComponents();
        ByteBuffer data = ByteBuffer.wrap(attribute.data).order(ByteOrder.nativeOrder());
        float[] result = new float[Math.multiplyExact(vertexCount, components)];
        for (int v = 0; v < vertexCount; v++) {
            for (int c = 0; c < components; c++) {
                float value = c == 3 ? 1f : 0f;
                if (c < stored) {
                    int address = v * attribute.stride + c * format.getComponentSize();
                    value = decode(data, address, format, normalized);
                }
                result[v * components + c] = value;
            }
        }
        return result;
    }

    private static float decode(ByteBuffer data, int address, Format format, boolean normalized) {
        switch (format) {
            case Float:
                return data.getFloat(address);
            case Double:
                return (float) data.getDouble(address);
            case Half:
                return com.jme3.math.FastMath.convertHalfToFloat(data.getShort(address));
            case Byte:
                return normalized ? Math.max(data.get(address) / 127f, -1f) : data.get(address);
            case UnsignedByte:
                return (data.get(address) & 0xff) / (normalized ? 255f : 1f);
            case Short:
                return normalized ? Math.max(data.getShort(address) / 32767f, -1f)
                        : data.getShort(address);
            case UnsignedShort:
                return (data.getShort(address) & 0xffff) / (normalized ? 65535f : 1f);
            case Int:
                return data.getInt(address);
            case UnsignedInt:
                return data.getInt(address) & 0xffffffffL;
            default:
                throw new IllegalArgumentException("Unknown format " + format);
        }
    }

    /**
     * Compares everything that must not be blended between two vertices at
     * the same position, such as texture coordinates and bone weights.
     * Normals and tangent directions may differ, as on any hard edge.
     *
     * @return true if the vertices belong to different sides of a seam
     */
    boolean isSeam(int vertex1, int vertex2) {
        for (Attribute attribute : attributes) {
            int first = 0;
            if (attribute.source != null && isPosition(attribute.type)) {
                continue;
            }
            switch (attribute.type) {
                case Normal:
                case BindPoseNormal:
                case Binormal:
                    continue;
                case Tangent:
                case BindPoseTangent:
                    if (attribute.source == null || attribute.source.getNumComponents() < 4) {
                        continue;
                    }
                    // Only the last component, the side the bitangent is on.
                    first = 3 * attribute.source.getFormat().getComponentSize();
                    break;
                default:
                    break;
            }
            int start1 = vertex1 * attribute.stride;
            int start2 = vertex2 * attribute.stride;
            if (!Arrays.equals(attribute.data, start1 + first, start1 + attribute.stride,
                    attribute.data, start2 + first, start2 + attribute.stride)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Merges vertices that are the same in every attribute. This changes
     * nothing visible, and the other steps depend on it.
     */
    void weld() {
        if (indices.length == 0) {
            return;
        }
        try (NativeArena arena = new NativeArena()) {
            IntBuffer nativeIndices = arena.ints(allIndices());
            IntBuffer remap = null;
            long count = 0;
            int next = 0;
            while (next < attributes.size()) {
                // Take the result of the previous round along as a stream.
                boolean chained = remap != null;
                int streamCount = Math.min(MAX_STREAMS, attributes.size() - next + (chained ? 1 : 0));
                try (MeshoptStream.Buffer streams = MeshoptStream.malloc(streamCount)) {
                    int stream = 0;
                    if (chained) {
                        ByteBuffer previous = arena.bytes(vertexCount * Integer.BYTES);
                        previous.asIntBuffer().put(remap.duplicate());
                        streams.get(stream++).set(previous, Integer.BYTES, Integer.BYTES);
                    }
                    while (stream < streamCount) {
                        Attribute attribute = attributes.get(next++);
                        ByteBuffer data = arena.bytes(attribute.data.length);
                        data.put(attribute.data).flip();
                        streams.get(stream++).set(data, attribute.stride, attribute.stride);
                    }
                    IntBuffer result = arena.ints(vertexCount);
                    count = meshopt_generateVertexRemapMulti(
                            result, nativeIndices, vertexCount, streams);
                    remap = result;
                }
            }
            remapVertices(remap, (int) count);
        }
        indices = dropDegenerate(indices);
        for (int i = 0; i < lods.length; i++) {
            lods[i] = dropDegenerate(lods[i]);
        }
    }

    /**
     * Orders the triangles of all levels for the GPU's vertex cache and for
     * little overdraw, then the vertices in the order they are first used.
     */
    void optimizeOrder() {
        try (NativeArena arena = new NativeArena()) {
            FloatBuffer positions = arena.floats(getPositions());
            optimizeTriangles(arena, positions, indices);
            for (int[] lod : lods) {
                optimizeTriangles(arena, positions, lod);
            }

            IntBuffer remap = arena.ints(vertexCount);
            long count = meshopt_optimizeVertexFetchRemap(remap, arena.ints(allIndices()));
            remapVertices(remap, (int) count);
        }
    }

    private void optimizeTriangles(NativeArena arena, FloatBuffer positions, int[] triangles) {
        if (triangles.length == 0) {
            return;
        }
        IntBuffer source = arena.ints(triangles);
        IntBuffer ordered = arena.ints(triangles.length);
        meshopt_optimizeVertexCache(ordered, source, vertexCount);
        meshopt_optimizeOverdraw(source, ordered, positions, vertexCount, 3 * Float.BYTES,
                OVERDRAW_THRESHOLD);
        source.duplicate().get(triangles);
    }

    private int[] allIndices() {
        int length = indices.length;
        for (int[] lod : lods) {
            length = Math.addExact(length, lod.length);
        }
        int[] result = Arrays.copyOf(indices, length);
        int position = indices.length;
        for (int[] lod : lods) {
            System.arraycopy(lod, 0, result, position, lod.length);
            position += lod.length;
        }
        return result;
    }

    private void remapVertices(IntBuffer remap, int newCount) {
        for (Attribute attribute : attributes) {
            int stride = attribute.stride;
            byte[] data = new byte[newCount * stride];
            for (int v = 0; v < vertexCount; v++) {
                int target = remap.get(v);
                // Unused vertices have no target.
                if (target >= 0) {
                    System.arraycopy(attribute.data, v * stride, data, target * stride, stride);
                }
            }
            attribute.data = data;
        }
        remapIndices(indices, remap);
        for (int[] lod : lods) {
            remapIndices(lod, remap);
        }
        vertexCount = newCount;
    }

    private static void remapIndices(int[] indices, IntBuffer remap) {
        for (int i = 0; i < indices.length; i++) {
            indices[i] = remap.get(indices[i]);
        }
    }

    /**
     * Writes everything back to the mesh. It gets new vertex buffers and morph
     * targets, because other meshes may share the old ones.
     */
    void store() {
        List<VertexBuffer> buffers = new ArrayList<>(mesh.getBufferList());
        Usage indexUsage = Usage.Static;
        VertexBuffer oldIndex = mesh.getBuffer(Type.Index);
        if (oldIndex != null) {
            indexUsage = oldIndex.getUsage();
        }
        for (VertexBuffer buffer : buffers) {
            mesh.clearBuffer(buffer.getBufferType());
        }

        for (MorphTarget target : mesh.getMorphTargets()) {
            MorphTarget copy = new MorphTarget(target.getName());
            for (Attribute attribute : attributes) {
                if (attribute.target == target) {
                    copy.setBuffer(attribute.type,
                            (FloatBuffer) toBuffer(attribute, Format.Float));
                }
            }
            mesh.removeMorphTarget(target);
            mesh.addMorphTarget(copy);
        }
        for (VertexBuffer buffer : buffers) {
            if (isPerVertex(buffer)) {
                mesh.setBuffer(copyOf(buffer));
            } else if (buffer.getBufferType() != Type.Index) {
                mesh.setBuffer(buffer);
            }
        }

        VertexBuffer index = createIndexBuffer(indices, indexUsage);
        mesh.setLodLevels(null);
        mesh.setBuffer(index);
        mesh.setMode(Mesh.Mode.Triangles);
        if (lods.length > 0) {
            VertexBuffer[] levels = new VertexBuffer[lods.length + 1];
            levels[0] = index;
            for (int i = 0; i < lods.length; i++) {
                levels[i + 1] = createIndexBuffer(lods[i], indexUsage);
            }
            mesh.setLodLevels(levels);
        }
        mesh.clearCollisionData();
        mesh.setMeshletData(null);
    }

    private VertexBuffer copyOf(VertexBuffer buffer) {
        for (Attribute attribute : attributes) {
            if (attribute.source == buffer) {
                VertexBuffer copy = new VertexBuffer(buffer.getBufferType());
                copy.setupData(buffer.getUsage(), buffer.getNumComponents(), buffer.getFormat(),
                        toBuffer(attribute, buffer.getFormat()));
                copy.setNormalized(buffer.isNormalized());
                copy.setName(buffer.getName());
                return copy;
            }
        }
        throw new AssertionError(buffer);
    }

    private VertexBuffer createIndexBuffer(int[] list, Usage usage) {
        VertexBuffer result = new VertexBuffer(Type.Index);
        if (vertexCount <= 65535) {
            ShortBuffer data = BufferUtils.createShortBuffer(list.length);
            for (int index : list) {
                data.put((short) index);
            }
            data.flip();
            result.setupData(usage, 3, Format.UnsignedShort, data);
        } else {
            result.setupData(usage, 3, Format.UnsignedInt, BufferUtils.createIntBuffer(list));
        }
        return result;
    }

    private static byte[] toBytes(Buffer buffer) {
        // Work on a view, so that the position of the original stays.
        if (buffer instanceof ByteBuffer) {
            ByteBuffer view = ((ByteBuffer) buffer).duplicate();
            view.rewind();
            byte[] result = new byte[view.remaining()];
            view.get(result);
            return result;
        }
        ByteBuffer result;
        if (buffer instanceof FloatBuffer) {
            result = allocate(buffer.limit(), Float.BYTES);
            FloatBuffer view = ((FloatBuffer) buffer).duplicate();
            view.rewind();
            result.asFloatBuffer().put(view);
        } else if (buffer instanceof ShortBuffer) {
            result = allocate(buffer.limit(), Short.BYTES);
            ShortBuffer view = ((ShortBuffer) buffer).duplicate();
            view.rewind();
            result.asShortBuffer().put(view);
        } else if (buffer instanceof IntBuffer) {
            result = allocate(buffer.limit(), Integer.BYTES);
            IntBuffer view = ((IntBuffer) buffer).duplicate();
            view.rewind();
            result.asIntBuffer().put(view);
        } else {
            result = allocate(buffer.limit(), Double.BYTES);
            DoubleBuffer view = ((DoubleBuffer) buffer).duplicate();
            view.rewind();
            result.asDoubleBuffer().put(view);
        }
        return result.array();
    }

    private static ByteBuffer allocate(int count, int size) {
        return ByteBuffer.allocate(Math.multiplyExact(count, size)).order(ByteOrder.nativeOrder());
    }

    /**
     * Creates the kind of buffer the attribute was read from: software
     * skinning needs heap buffers, everything else direct ones.
     */
    private static Buffer toBuffer(Attribute attribute, Format format) {
        int count = attribute.data.length / format.getComponentSize();
        ByteBuffer bytes = ByteBuffer.wrap(attribute.data).order(ByteOrder.nativeOrder());
        boolean direct = attribute.direct;
        switch (format) {
            case Byte:
            case UnsignedByte:
            case Half: {
                ByteBuffer result = direct ? BufferUtils.createByteBuffer(attribute.data.length)
                        : ByteBuffer.allocate(attribute.data.length);
                result.put(bytes).flip();
                return result;
            }
            case Short:
            case UnsignedShort: {
                ShortBuffer result = direct ? BufferUtils.createShortBuffer(count)
                        : ShortBuffer.allocate(count);
                result.put(bytes.asShortBuffer()).flip();
                return result;
            }
            case Int:
            case UnsignedInt: {
                IntBuffer result = direct ? BufferUtils.createIntBuffer(count)
                        : IntBuffer.allocate(count);
                result.put(bytes.asIntBuffer()).flip();
                return result;
            }
            case Float: {
                FloatBuffer result = direct ? BufferUtils.createFloatBuffer(count)
                        : FloatBuffer.allocate(count);
                result.put(bytes.asFloatBuffer()).flip();
                return result;
            }
            case Double: {
                DoubleBuffer result = direct ? BufferUtils.createDoubleBuffer(count)
                        : DoubleBuffer.allocate(count);
                result.put(bytes.asDoubleBuffer()).flip();
                return result;
            }
            default:
                throw new IllegalArgumentException("Unknown format " + format);
        }
    }
}
