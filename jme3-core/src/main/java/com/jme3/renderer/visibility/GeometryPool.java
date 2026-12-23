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
    private static final int MESHLET_SIZE = MeshletData.MESHLET_STRIDE / 4;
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
        int meshlets;
        int meshletCount;
        /** The number of triangles in all levels of detail together. */
        int triangleCount;
        private MeshletData source;
        private int version;
        private boolean brightColors;
        private int changes;
        private long lastChange;
    }

    /** Compares meshes by identity, and lets them be collected. */
    private static final class Key extends WeakReference<Mesh> {
        private final int hash;

        Key(Mesh mesh, ReferenceQueue<Mesh> queue) {
            super(mesh, queue);
            hash = System.identityHashCode(mesh);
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
    private final ReferenceQueue<Mesh> unused = new ReferenceQueue<>();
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
     * @return the place, or null if the mesh can't be stored or changes too often
     */
    Entry get(Mesh mesh) {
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
        }
        entry.version = version;
        entry.source = mesh.getMeshletData();
        if (entry.size == 0) {
            if (entry.brightColors || entry.changes > MAX_CHANGES && frame - entry.lastChange <= STABLE_FRAMES) {
                return null;
            }
            if (!store(entry, mesh)) {
                // The buffer is full. There may be space later.
                entry.changes = MAX_CHANGES + 1;
                entry.lastChange = frame;
                return null;
            }
        }
        return entry;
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
    private boolean store(Entry entry, Mesh mesh) {
        MeshletData data = mesh.getMeshletData();
        if (data == null) {
            data = SimpleMeshlets.build(mesh);
        }
        ByteBuffer meshlets = data.getMeshlets();
        ByteBuffer vertices = data.getVertices();
        ByteBuffer triangles = data.getTriangles();
        int vertexCount = mesh.getVertexCount();
        entry.meshletCount = data.getNumMeshlets();
        entry.triangleCount = triangles.remaining() / 4;
        int size = vertexCount * (POSITION_SIZE + ATTRIBUTE_SIZE) + (meshlets.remaining()
                + vertices.remaining() + triangles.remaining()) / 4;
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

        ByteBuffer out = buffer.getData();
        writeVertices(out, entry, mesh, vertexCount);
        out.position(entry.meshlets * 4);
        for (int i = 0; i < entry.meshletCount; i++) {
            for (int word = 0; word < MESHLET_SIZE; word++) {
                int value = meshlets.getInt();
                out.putInt(word == 0 ? value + firstVertex : word == 1 ? value + firstTriangle : value);
            }
        }
        while (vertices.hasRemaining()) {
            out.putInt(vertices.getInt());
        }
        while (triangles.hasRemaining()) {
            out.putInt(triangles.getInt());
        }
        out.rewind();
        dirtyStart = Math.min(dirtyStart, entry.start);
        dirtyEnd = Math.max(dirtyEnd, entry.start + entry.size);
        return true;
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
