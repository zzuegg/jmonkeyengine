/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer.visibility;

import com.jme3.bounding.BoundingSphere;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.mesh.MeshletData;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.shader.bufferobject.BufferRegion;
import com.jme3.util.BufferUtils;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Keeps the vertices and meshlets of many meshes in one buffer, so that one
 * draw call can use all of them. Everything is addressed in units of 4 bytes.
 * <p>
 * A vertex has its position in one place (3 floats), because culling and
 * drawing need nothing else, and the rest in another: normal and tangent as two
 * 16-bit numbers each, two floats of texture coordinates, and a color.
 */
final class GeometryPool {

    static final int POSITION_SIZE = 3;
    static final int ATTRIBUTE_SIZE = 5;
    /** The number of meshlets that one work group tests. */
    static final int BATCH_MESHLETS = 64;
    private static final int MESHLET_SIZE = MeshletData.MESHLET_STRIDE / 4;
    /** For each vertex, four bones and four weights, with 16 bits each. */
    private static final int SKIN_SIZE = 4;
    /** For each vertex of a blade of grass, its side and half width, and the color. */
    private static final int BLADE_SIZE = 5;
    /** The word of a meshlet that tells where the list of its bones is. */
    private static final int MESHLET_BONES = 22;
    /** In that list, for vertices without a bone. */
    private static final int NO_BONE = 0xffff;
    private static final int MIN_CAPACITY = 1 << 18;
    /** Meshes that changed this often are left out, because storing them takes long. */
    private static final int MAX_CHANGES = 3;
    /** After this many frames without a change, the count starts again. */
    private static final int STABLE_FRAMES = 200;
    /** The largest size of a buffer. */
    private static final int MAX_CAPACITY = Integer.MAX_VALUE / 4;

    /** Where a mesh is in the buffer. */
    static final class Entry {
        int start;
        int size;
        int positions;
        int attributes;
        /** Where the bones and weights of the vertices are, or 0 without bones. */
        int skin;
        /** Where the data of the blades of grass is, or 0 if it isn't grass. */
        int blades;
        int meshlets;
        int meshletCount;
        /** A sphere around the ones that decide about the detail of all meshlets. */
        final Vector3f center = new Vector3f();
        float radius;
        /** For each batch of meshlets, the largest error of a parent. */
        float[] batchErrors;
        /** The different errors of the parents of all meshlets, in rising order. */
        private float[] parentErrors;
        /** The number of meshlets and triangles whose parent has at least that error. */
        private int[] meshletCounts;
        private int[] triangleCounts;
        private MeshletData source;
        private int version;
        private boolean brightColors;
        private int changes;
        private long lastChange;

        /**
         * Returns the index for the two methods below.
         *
         * @param error the largest error that is certainly good enough for all of the mesh
         */
        int findDetail(float error) {
            // Meshlets are left out if their parents are good enough.
            int low = 0;
            int high = parentErrors.length - 1;
            while (low < high) {
                int middle = (low + high) / 2;
                if (parentErrors[middle] > error) {
                    high = middle;
                } else {
                    low = middle + 1;
                }
            }
            return low;
        }

        /** Returns how many meshlets can be drawn at most. */
        int getMeshletCount(int detail) {
            return meshletCounts[detail];
        }

        /** Returns how many triangles can be drawn at most. */
        int getTriangleCount(int detail) {
            return triangleCounts[detail];
        }
    }

    /** Compares meshes and other sources by identity, and lets them be collected. */
    private static final class Key extends WeakReference<Object> {
        private final int hash;

        Key(Object source, ReferenceQueue<Object> queue) {
            super(source, queue);
            hash = System.identityHashCode(source);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            return this == other || other instanceof Key && get() != null && ((Key) other).get() == get();
        }
    }

    private final BufferObject buffer = new BufferObject();
    private final Map<Key, Entry> entries = new HashMap<>();
    private final ReferenceQueue<Object> unused = new ReferenceQueue<>();
    /** The size of each free range by its start. */
    private final TreeMap<Integer, Integer> free = new TreeMap<>();
    private long frame;
    private int capacity;
    private int dirtyStart = Integer.MAX_VALUE;
    private int dirtyEnd;
    /** What the buffer was told to send last, in case that has not happened yet. */
    private int sentStart;
    private int sentEnd;
    private boolean partial;

    GeometryPool() {
        buffer.setName("Visibility geometry");
        buffer.setAccessHint(BufferObject.AccessHint.Static);
        grow(MIN_CAPACITY);
    }

    /**
     * Returns where a mesh is stored, after storing it if it is new or has new
     * vertices or meshlets.
     *
     * @param isGrass true if the mesh consists of blades of grass that can get wider
     * @return the place, or null if the mesh can't be stored or changes too often
     */
    Entry get(Mesh mesh, boolean isGrass) {
        Entry entry = entries.get(new Key(mesh, null));
        int version = 0;
        for (VertexBuffer vertexBuffer : mesh.getBufferList().getArray()) {
            // Buffers can be replaced as well as changed.
            version = 31 * version + System.identityHashCode(vertexBuffer) + vertexBuffer.getUpdateCount();
        }
        if (entry == null) {
            entry = new Entry();
            entry.brightColors = hasBrightColors(mesh);
            entries.put(new Key(mesh, unused), entry);
        } else if (entry.version != version || mesh.getMeshletData() != entry.source) {
            entry.changes = frame - entry.lastChange > STABLE_FRAMES ? 1 : entry.changes + 1;
            entry.lastChange = frame;
            entry.brightColors = hasBrightColors(mesh);
            release(entry);
        } else if (isGrass && entry.blades == 0) {
            release(entry); // it was stored for something else
        }
        entry.version = version;
        entry.source = mesh.getMeshletData();
        if (entry.brightColors && !isGrass) {
            return null; // only grass has space for any color
        }
        if (entry.size == 0) {
            if (entry.changes > MAX_CHANGES && frame - entry.lastChange <= STABLE_FRAMES) {
                return null;
            }
            if (!store(entry, mesh, isGrass)) {
                // The buffer is full. There may be space later.
                entry.changes = MAX_CHANGES + 1;
                entry.lastChange = frame;
                return null;
            }
        }
        return entry;
    }

    /**
     * Returns where the contents of a buffer are stored, after storing them if they are new.
     *
     * @return the place, or null if there is no space left
     */
    Entry get(BufferObject source) {
        Entry entry = getUnchanged(source, source.getUpdateCount());
        if (entry.size == 0) {
            ByteBuffer data = source.getData().duplicate();
            data.rewind();
            if (!allocate(entry, data.remaining() / 4)) {
                return null;
            }
            ByteBuffer out = buffer.getData();
            out.position(entry.start * 4);
            out.put(data);
            out.rewind();
        }
        return entry;
    }

    /**
     * Returns where the numbers of a vertex buffer are stored, after storing them if they are new.
     *
     * @param source a buffer of floats
     * @return the place, or null if there is no space left
     */
    Entry get(VertexBuffer source) {
        Entry entry = getUnchanged(source, source.getUpdateCount());
        if (entry.size == 0) {
            FloatBuffer data = ((FloatBuffer) source.getData()).duplicate();
            data.rewind();
            if (!allocate(entry, data.remaining())) {
                return null;
            }
            ByteBuffer out = buffer.getData();
            out.position(entry.start * 4);
            out.asFloatBuffer().put(data);
            out.rewind();
        }
        return entry;
    }

    /** Returns the entry of a source, which has the size 0 if it must be stored. */
    private Entry getUnchanged(Object source, int version) {
        Entry entry = entries.get(new Key(source, null));
        if (entry == null) {
            entry = new Entry();
            entries.put(new Key(source, unused), entry);
        } else if (entry.version != version) {
            release(entry);
        }
        entry.version = version;
        return entry;
    }

    /** Returns false if there is no space left. */
    private boolean allocate(Entry entry, int size) {
        int start = allocate(size);
        if (start < 0) {
            return false;
        }
        entry.start = start;
        entry.size = size;
        markDirty(entry);
        return true;
    }

    private void markDirty(Entry entry) {
        dirtyStart = Math.min(dirtyStart, entry.start);
        dirtyEnd = Math.max(dirtyEnd, entry.start + entry.size);
    }

    /** Returns the buffer with everything stored so far. */
    BufferObject getBuffer() {
        if (dirtyEnd > dirtyStart) {
            if (!buffer.isUpdateNeeded() || partial) { // otherwise all of it is new
                if (buffer.isUpdateNeeded()) {
                    dirtyStart = Math.min(dirtyStart, sentStart);
                    dirtyEnd = Math.max(dirtyEnd, sentEnd);
                }
                sentStart = dirtyStart;
                sentEnd = dirtyEnd;
                partial = true;
                // A buffer whose regions all changed is replaced, so there is one that didn't.
                BufferRegion unchanged = new BufferRegion(0, 3);
                unchanged.clearDirty();
                buffer.setRegions(Arrays.asList(
                        new BufferRegion(dirtyStart * 4, dirtyEnd * 4 - 1), unchanged));
                unchanged.clearDirty();
            }
            dirtyStart = Integer.MAX_VALUE;
            dirtyEnd = 0;
        }
        return buffer;
    }

    /** Frees the space of meshes that don't exist anymore. */
    void startFrame() {
        frame++;
        Object key;
        while ((key = unused.poll()) != null) {
            Entry entry = entries.remove(key);
            if (entry != null) {
                release(entry);
            }
        }
    }

    void dispose() {
        buffer.dispose();
        entries.clear();
    }

    /** Returns false if there is no space left. */
    private boolean store(Entry entry, Mesh mesh, boolean isGrass) {
        MeshletData data = mesh.getMeshletData();
        if (data == null) {
            data = SimpleMeshlets.build(mesh);
        }
        ByteBuffer meshlets = data.getMeshlets();
        ByteBuffer vertices = data.getVertices();
        ByteBuffer triangles = data.getTriangles();
        int vertexCount = mesh.getVertexCount();
        entry.meshletCount = data.getNumMeshlets();
        int[] skin = hasSkin(mesh) ? readSkin(mesh, vertexCount) : null;
        int[] boneStarts = new int[entry.meshletCount];
        int[] bones = skin == null ? new int[0] : findBones(data, skin, boneStarts);
        int size = vertexCount * (POSITION_SIZE + ATTRIBUTE_SIZE) + (meshlets.remaining()
                + vertices.remaining() + triangles.remaining()) / 4
                + (skin == null ? 0 : skin.length) + bones.length + (isGrass ? 1 + vertexCount * BLADE_SIZE : 0);
        int start = allocate(size);
        if (start < 0) {
            return false;
        }
        entry.size = size;
        entry.start = start;
        entry.positions = entry.start;
        entry.attributes = entry.positions + vertexCount * POSITION_SIZE;
        entry.meshlets = entry.attributes + vertexCount * ATTRIBUTE_SIZE;
        int firstVertex = entry.meshlets + entry.meshletCount * MESHLET_SIZE;
        int firstTriangle = firstVertex + vertices.remaining() / 4;
        int firstBone = firstTriangle + triangles.remaining() / 4;
        entry.skin = skin == null ? 0 : firstBone + bones.length;

        entry.blades = isGrass ? start + size - vertexCount * BLADE_SIZE : 0;

        ByteBuffer out = buffer.getData();
        writeVertices(out, entry, mesh, vertexCount);
        out.position(entry.meshlets * 4);
        for (int i = 0; i < entry.meshletCount; i++) {
            for (int word = 0; word < MESHLET_SIZE; word++) {
                int value = meshlets.getInt();
                switch (word) {
                    case 0:
                        value += firstVertex;
                        break;
                    case 1:
                        value += firstTriangle;
                        break;
                    case MESHLET_BONES:
                        value = firstBone + boneStarts[i];
                        break;
                    default:
                        break;
                }
                out.putInt(value);
            }
        }
        while (vertices.hasRemaining()) {
            out.putInt(vertices.getInt());
        }
        while (triangles.hasRemaining()) {
            out.putInt(triangles.getInt());
        }
        for (int bone : bones) {
            out.putInt(bone);
        }
        if (skin != null) {
            for (int value : skin) {
                out.putInt(value);
            }
        }
        if (isGrass) {
            writeBlades(out, mesh, vertexCount);
        }
        out.rewind();
        findDetails(entry, data.getMeshlets());
        markDirty(entry);
        return true;
    }

    /** Finds out how much of a mesh is needed for a certain error. */
    private static void findDetails(Entry entry, ByteBuffer meshlets) {
        int count = entry.meshletCount;
        TreeMap<Float, int[]> sizes = new TreeMap<>();
        entry.batchErrors = new float[(count + BATCH_MESHLETS - 1) / BATCH_MESHLETS];
        BoundingSphere bound = new BoundingSphere();
        for (int i = 0; i < count; i++) {
            int meshlet = i * MeshletData.MESHLET_STRIDE;
            float error = meshlets.getFloat(meshlet + MeshletData.OFFSET_PARENT_LOD_ERROR);
            int[] size = sizes.computeIfAbsent(error, key -> new int[2]);
            size[0]++;
            size[1] += meshlets.getInt(meshlet + MeshletData.OFFSET_COUNTS) >>> 16;
            int batch = i / BATCH_MESHLETS;
            entry.batchErrors[batch] = Math.max(entry.batchErrors[batch], error);
            BoundingSphere sphere = readSphere(meshlets, meshlet + MeshletData.OFFSET_PARENT_LOD_SPHERE);
            if (i == 0) {
                bound = sphere;
            } else {
                bound.mergeLocal(sphere);
            }
        }
        entry.center.set(bound.getCenter());
        entry.radius = bound.getRadius();

        entry.parentErrors = new float[sizes.size()];
        entry.meshletCounts = new int[sizes.size()];
        entry.triangleCounts = new int[sizes.size()];
        int index = sizes.size();
        int meshletCount = 0;
        int triangleCount = 0;
        for (Map.Entry<Float, int[]> size : sizes.descendingMap().entrySet()) {
            meshletCount += size.getValue()[0];
            triangleCount += size.getValue()[1];
            index--;
            entry.parentErrors[index] = size.getKey();
            entry.meshletCounts[index] = meshletCount;
            entry.triangleCounts[index] = triangleCount;
        }
    }

    private static BoundingSphere readSphere(ByteBuffer meshlets, int offset) {
        return new BoundingSphere(meshlets.getFloat(offset + 12), new Vector3f(meshlets.getFloat(offset),
                meshlets.getFloat(offset + 4), meshlets.getFloat(offset + 8)));
    }

    /** Tests whether a mesh has the vertex buffers for hardware skinning. */
    static boolean hasSkin(Mesh mesh) {
        return isAvailable(mesh.getBuffer(Type.HWBoneIndex)) && isAvailable(mesh.getBuffer(Type.HWBoneWeight));
    }

    private static boolean isAvailable(VertexBuffer buffer) {
        return buffer != null && buffer.getUsage() != VertexBuffer.Usage.CpuOnly && buffer.getData() != null
                && buffer.getNumComponents() == 4;
    }

    /** Returns the bones and weights of the vertices, as the shaders read them. */
    private static int[] readSkin(Mesh mesh, int vertexCount) {
        VertexBuffer indices = mesh.getBuffer(Type.HWBoneIndex);
        VertexBuffer weights = mesh.getBuffer(Type.HWBoneWeight);
        boolean bytes = indices.getFormat() == VertexBuffer.Format.UnsignedByte;
        int[] result = new int[vertexCount * SKIN_SIZE];
        for (int i = 0; i < vertexCount; i++) {
            for (int c = 0; c < 4; c++) {
                int bone = ((Number) indices.getElementComponent(i, c)).intValue() & (bytes ? 0xff : 0xffff);
                int weight = Math.round(FastMath.clamp(element(weights, i, c, 0f), 0f, 1f) * 65535f);
                int shift = (c & 1) * 16;
                result[i * SKIN_SIZE + c / 2] |= bone << shift;
                result[i * SKIN_SIZE + 2 + c / 2] |= weight << shift;
            }
        }
        return result;
    }

    /**
     * Lists the bones that move each meshlet.
     *
     * @param starts receives where the list of each meshlet starts
     * @return the lists, each with its length first
     */
    private static int[] findBones(MeshletData data, int[] skin, int[] starts) {
        ByteBuffer meshlets = data.getMeshlets();
        ByteBuffer vertices = data.getVertices();
        int[] result = new int[starts.length * 8];
        int end = 0;
        BitSet bones = new BitSet();
        for (int i = 0; i < starts.length; i++) {
            int meshlet = i * MeshletData.MESHLET_STRIDE;
            int first = meshlets.getInt(meshlet + MeshletData.OFFSET_VERTEX_OFFSET);
            int count = meshlets.getInt(meshlet + MeshletData.OFFSET_COUNTS) & 0xffff;
            bones.clear();
            for (int v = first; v < first + count; v++) {
                int vertex = vertices.getInt(v * 4) * SKIN_SIZE;
                if ((skin[vertex + 2] & 0xffff) == 0) {
                    bones.set(NO_BONE); // shaders ignore the others too then
                    continue;
                }
                for (int c = 0; c < 4; c++) {
                    int shift = (c & 1) * 16;
                    if ((skin[vertex + 2 + c / 2] >>> shift & 0xffff) != 0) {
                        bones.set(skin[vertex + c / 2] >>> shift & 0xffff);
                    }
                }
            }
            int length = bones.cardinality();
            if (end + length + 1 > result.length) {
                result = Arrays.copyOf(result, Math.max(result.length * 2, end + length + 1));
            }
            starts[i] = end;
            result[end++] = length;
            for (int bone = bones.nextSetBit(0); bone >= 0; bone = bones.nextSetBit(bone + 1)) {
                result[end++] = bone;
            }
        }
        return Arrays.copyOf(result, end);
    }

    /** Tests for vertex colors that don't fit into 8 bits for each component. */
    private static boolean hasBrightColors(Mesh mesh) {
        VertexBuffer colors = mesh.getBuffer(Type.Color);
        if (colors == null || !(colors.getData() instanceof FloatBuffer)) {
            return false;
        }
        FloatBuffer data = (FloatBuffer) colors.getData();
        for (int i = 0; i < data.limit(); i++) {
            if (data.get(i) > 1f || data.get(i) < 0f) {
                return true;
            }
        }
        return false;
    }

    private static void writeVertices(ByteBuffer out, Entry entry, Mesh mesh, int vertexCount) {
        FloatBuffer positions = mesh.getFloatBuffer(Type.Position);
        VertexBuffer normals = mesh.getBuffer(Type.Normal);
        VertexBuffer tangents = mesh.getBuffer(Type.Tangent);
        VertexBuffer texCoords = mesh.getBuffer(Type.TexCoord);
        VertexBuffer colors = mesh.getBuffer(Type.Color);
        Vector3f v = new Vector3f();
        out.position(entry.positions * 4);
        for (int i = 0; i < vertexCount; i++) {
            BufferUtils.populateFromBuffer(v, positions, i);
            out.putFloat(v.x).putFloat(v.y).putFloat(v.z);
        }
        for (int i = 0; i < vertexCount; i++) {
            v.set(element(normals, i, 0, 0f), element(normals, i, 1, 0f), element(normals, i, 2, 1f));
            out.putInt(packDirection(v));
            v.set(element(tangents, i, 0, 1f), element(tangents, i, 1, 0f), element(tangents, i, 2, 0f));
            // The lowest bit is the side of the bitangent.
            out.putInt(packDirection(v) & ~1 | (element(tangents, i, 3, 1f) < 0f ? 1 : 0));
            out.putFloat(element(texCoords, i, 0, 0f)).putFloat(element(texCoords, i, 1, 0f));
            int color = 0;
            for (int c = 0; c < 4; c++) {
                float value = element(colors, i, c, 1f);
                color |= Math.round(Math.max(0f, Math.min(1f, value)) * 255f) << c * 8;
            }
            out.putInt(color);
        }
    }

    private static void writeBlades(ByteBuffer out, Mesh mesh, int vertexCount) {
        VertexBuffer sides = mesh.getBuffer(Type.TexCoord2);
        VertexBuffer colors = mesh.getBuffer(Type.Color);
        float largest = 0f;
        for (int i = 0; i < vertexCount; i++) {
            largest = Math.max(largest, Math.abs(element(sides, i, 1, 0f)));
            largest = Math.max(largest, Math.abs(element(sides, i, 0, 0f)));
        }
        out.putFloat(largest);
        for (int i = 0; i < vertexCount; i++) {
            out.putFloat(element(sides, i, 0, 0f)).putFloat(element(sides, i, 1, 0f));
            for (int c = 0; c < 3; c++) {
                out.putFloat(element(colors, i, c, 1f));
            }
        }
    }

    private static float element(VertexBuffer source, int vertex, int component, float missing) {
        if (source == null || component >= source.getNumComponents()) {
            return missing;
        }
        float value = ((Number) source.getElementComponent(vertex, component)).floatValue();
        if (source.isNormalized() || source.getBufferType() == Type.Color
                && source.getFormat() != VertexBuffer.Format.Float) {
            switch (source.getFormat()) {
                case UnsignedByte:
                    return ((int) value & 0xff) / 255f;
                case Byte:
                    return Math.max(-1f, value / 127f);
                case UnsignedShort:
                    return ((int) value & 0xffff) / 65535f;
                case Short:
                    return Math.max(-1f, value / 32767f);
                default:
                    return value;
            }
        }
        return value;
    }

    /** Maps a direction to an octahedron and that to a square, with 16 bits for each axis. */
    private static int packDirection(Vector3f v) {
        float sum = Math.abs(v.x) + Math.abs(v.y) + Math.abs(v.z);
        if (!(sum > 0f)) {
            v.set(0f, 0f, 1f);
            sum = 1f;
        }
        float x = v.x / sum;
        float y = v.y / sum;
        if (v.z < 0f) {
            float foldedX = (1f - Math.abs(y)) * (x >= 0f ? 1f : -1f);
            y = (1f - Math.abs(x)) * (y >= 0f ? 1f : -1f);
            x = foldedX;
        }
        return Math.round(x * 32767f) & 0xffff | Math.round(y * 32767f) << 16;
    }

    /** Returns the start of an unused range, or -1 if there is no space left. */
    private int allocate(int size) {
        while (true) {
            for (Map.Entry<Integer, Integer> range : free.entrySet()) {
                int start = range.getKey();
                int available = range.getValue();
                if (available >= size) {
                    free.remove(start);
                    if (available > size) {
                        free.put(start + size, available - size);
                    }
                    return start;
                }
            }
            if (capacity == MAX_CAPACITY) {
                return -1;
            }
            grow(Math.min(Math.max(size, capacity), MAX_CAPACITY - capacity));
        }
    }

    private void release(Entry entry) {
        if (entry.size > 0) {
            addFree(entry.start, entry.size);
            entry.size = 0;
        }
    }

    private void addFree(int start, int size) {
        Integer after = free.remove(start + size);
        if (after != null) {
            size += after;
        }
        Map.Entry<Integer, Integer> before = free.floorEntry(start);
        if (before != null && before.getKey() + before.getValue() == start) {
            start = before.getKey();
            size += before.getValue();
        }
        free.put(start, size);
    }

    private void grow(int added) {
        ByteBuffer old = capacity == 0 ? null : BufferUtils.clone(buffer.getData());
        buffer.unsetRegions();
        buffer.initializeEmpty((capacity + added) * 4);
        if (old != null) {
            old.rewind();
            buffer.getData().put(old);
            BufferUtils.destroyDirectBuffer(old);
        }
        buffer.setUpdateNeeded();
        partial = false;
        capacity += added;
        addFree(capacity - added, added);
    }
}
