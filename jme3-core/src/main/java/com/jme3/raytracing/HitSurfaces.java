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

import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.shader.VarType;
import com.jme3.texture.Texture;
import com.jme3.texture.TextureTable;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * What shaders can find out about a surface that a ray hits, beside its distance. The shader
 * side is Common/ShaderLib/HitSurfaces.slang, with the same layouts.
 */
final class HitSurfaces {

    /** Words for each object: indices, vertices, material, texture coordinates per length unit. */
    private static final int OBJECT_SIZE = 4;
    /** Words for each vertex: texture coordinates. */
    private static final int VERTEX_SIZE = 2;
    /** Words for each material: alpha, alpha threshold, color texture, alpha texture. */
    private static final int MATERIAL_SIZE = 4;
    private static final int NO_TEXTURE = -1;
    /** How many frames meshes and materials are kept after their last use. */
    private static final int LIFETIME = 300;

    /** Where a mesh is stored. */
    private static final class Shape {
        int start;
        int size;
        int vertices;
        float density;
        VertexBuffer texCoords;
        VertexBuffer indices;
        int texCoordUpdates;
        int indexUpdates;
        long lastFrame = -1;
    }

    /** Where a material is stored. */
    private static final class Surface {
        int start;
        Texture color;
        Texture alpha;
        long lastFrame = -1;
    }

    private static final class TextureUse {
        int number;
        int count;
    }

    private final WordBuffer objects = new WordBuffer("Ray tracing objects", 256 * OBJECT_SIZE);
    private final WordBuffer geometry = new WordBuffer("Ray tracing geometry", 1 << 16);
    private final WordBuffer materials = new WordBuffer("Ray tracing materials", 64 * MATERIAL_SIZE);
    private final TextureTable textures = new TextureTable();
    private final Map<Texture, TextureUse> textureUses = new IdentityHashMap<>();
    private final Map<Mesh, Shape> shapes = new IdentityHashMap<>();
    private final Map<Material, Surface> surfaces = new IdentityHashMap<>();
    private long frame;

    /** Returns a number for a new object, for {@link RayTracingScene.Instance#setCustomId(int)}. */
    int createObject() {
        return objects.allocate(OBJECT_SIZE) / OBJECT_SIZE;
    }

    void releaseObject(int object) {
        objects.release(object * OBJECT_SIZE, OBJECT_SIZE);
    }

    /** Stores what an object looks like, as far as that has changed. */
    void update(int object, Mesh mesh, Material material) {
        Shape shape = getShape(mesh);
        int place = object * OBJECT_SIZE;
        objects.put(place, shape.start);
        objects.put(place + 1, shape.vertices);
        objects.put(place + 2, getSurface(material).start / MATERIAL_SIZE);
        objects.put(place + 3, shape.density);
    }

    /** Forgets meshes and materials that were not used for a while. */
    void endFrame() {
        frame++;
        if (frame % LIFETIME != 0) {
            return;
        }
        for (Iterator<Shape> it = shapes.values().iterator(); it.hasNext();) {
            Shape shape = it.next();
            if (shape.lastFrame < frame - LIFETIME) {
                geometry.release(shape.start, shape.size);
                it.remove();
            }
        }
        for (Iterator<Surface> it = surfaces.values().iterator(); it.hasNext();) {
            Surface surface = it.next();
            if (surface.lastFrame < frame - LIFETIME) {
                materials.release(surface.start, MATERIAL_SIZE);
                release(surface.color);
                release(surface.alpha);
                it.remove();
            }
        }
    }

    /** Passes everything to a material whose shader imports Common.ShaderLib.HitSurfaces. */
    void apply(Material material) {
        material.setShaderStorageBufferObject("HitObjects", objects.getBuffer());
        material.setShaderStorageBufferObject("HitGeometry", geometry.getBuffer());
        material.setShaderStorageBufferObject("HitMaterials", materials.getBuffer());
        material.setParam("Textures", VarType.TextureTable, textures);
    }

    void dispose() {
        objects.dispose();
        geometry.dispose();
        materials.dispose();
        textures.dispose();
    }

    private Shape getShape(Mesh mesh) {
        Shape shape = shapes.get(mesh);
        if (shape == null) {
            shape = new Shape();
            shapes.put(mesh, shape);
        }
        if (shape.lastFrame == frame) {
            return shape;
        }
        shape.lastFrame = frame;
        VertexBuffer texCoords = mesh.getBuffer(VertexBuffer.Type.TexCoord);
        VertexBuffer indices = mesh.getBuffer(VertexBuffer.Type.Index);
        int texCoordUpdates = texCoords == null ? 0 : texCoords.getUpdateCount();
        int indexUpdates = indices == null ? 0 : indices.getUpdateCount();
        if (shape.size == 0 || shape.texCoords != texCoords || shape.indices != indices
                || shape.texCoordUpdates != texCoordUpdates || shape.indexUpdates != indexUpdates) {
            shape.texCoords = texCoords;
            shape.indices = indices;
            shape.texCoordUpdates = texCoordUpdates;
            shape.indexUpdates = indexUpdates;
            store(shape, mesh);
        }
        return shape;
    }

    private void store(Shape shape, Mesh mesh) {
        // The same order as the one that rays report, see RayTracingMesh.getTriangleIndices().
        IndexBuffer indices = mesh.getIndicesAsList();
        int indexCount = indices.size() / 3 * 3;
        int vertexCount = mesh.getVertexCount();
        int size = indexCount + vertexCount * VERTEX_SIZE;
        if (size != shape.size) {
            if (shape.size > 0) {
                geometry.release(shape.start, shape.size);
            }
            shape.size = size;
            shape.start = geometry.allocate(size);
        }
        shape.vertices = shape.start + indexCount;
        for (int i = 0; i < indexCount; i++) {
            geometry.put(shape.start + i, indices.get(i));
        }
        float[] texCoords = readTexCoords(mesh, vertexCount);
        for (int i = 0; i < texCoords.length; i++) {
            geometry.put(shape.vertices + i, texCoords[i]);
        }
        shape.density = findDensity(mesh.getFloatBuffer(VertexBuffer.Type.Position), indices, indexCount, texCoords);
    }

    private static float[] readTexCoords(Mesh mesh, int vertexCount) {
        float[] result = new float[vertexCount * VERTEX_SIZE];
        VertexBuffer source = mesh.getBuffer(VertexBuffer.Type.TexCoord);
        if (source == null || source.getData() == null) {
            return result;
        }
        int components = Math.min(2, source.getNumComponents());
        for (int i = 0; i < vertexCount; i++) {
            for (int c = 0; c < components; c++) {
                result[i * VERTEX_SIZE + c] = read(source, i, c);
            }
        }
        return result;
    }

    private static float read(VertexBuffer source, int vertex, int component) {
        if (source.getFormat() == VertexBuffer.Format.Half) {
            ByteBuffer data = (ByteBuffer) source.getDataReadOnly();
            return FastMath.convertHalfToFloat(
                    data.getShort((vertex * source.getNumComponents() + component) * 2));
        }
        float value = ((Number) source.getElementComponent(vertex, component)).floatValue();
        float scale = source.isNormalized() ? 1f : 0f;
        switch (source.getFormat()) {
            case UnsignedByte:
                value = (int) value & 0xff;
                return scale == 0f ? value : value / 255f;
            case UnsignedShort:
                value = (int) value & 0xffff;
                return scale == 0f ? value : value / 65535f;
            case Byte:
                return scale == 0f ? value : Math.max(-1f, value / 127f);
            case Short:
                return scale == 0f ? value : Math.max(-1f, value / 32767f);
            default:
                return value;
        }
    }

    /**
     * Returns how many times a texture fits into one length unit of the mesh on average, which
     * tells the mipmap level.
     */
    private static float findDensity(FloatBuffer positions, IndexBuffer indices, int indexCount, float[] texCoords) {
        if (positions == null) {
            return 0f; // interleaved with other data
        }
        Vector3f a = new Vector3f();
        Vector3f b = new Vector3f();
        Vector3f c = new Vector3f();
        double area = 0;
        double textureArea = 0;
        for (int i = 0; i < indexCount; i += 3) {
            int ia = indices.get(i);
            int ib = indices.get(i + 1);
            int ic = indices.get(i + 2);
            BufferUtils.populateFromBuffer(a, positions, ia);
            BufferUtils.populateFromBuffer(b, positions, ib);
            BufferUtils.populateFromBuffer(c, positions, ic);
            area += b.subtractLocal(a).crossLocal(c.subtractLocal(a)).length();
            float u = texCoords[ia * VERTEX_SIZE];
            float v = texCoords[ia * VERTEX_SIZE + 1];
            textureArea += Math.abs((texCoords[ib * VERTEX_SIZE] - u) * (texCoords[ic * VERTEX_SIZE + 1] - v)
                    - (texCoords[ic * VERTEX_SIZE] - u) * (texCoords[ib * VERTEX_SIZE + 1] - v));
        }
        return area > 0 ? (float) Math.sqrt(textureArea / area) : 0f;
    }

    private Surface getSurface(Material material) {
        Surface surface = surfaces.get(material);
        if (surface == null) {
            surface = new Surface();
            surface.start = materials.allocate(MATERIAL_SIZE);
            surfaces.put(material, surface);
        }
        if (surface.lastFrame == frame) {
            return surface;
        }
        surface.lastFrame = frame;
        ColorRGBA color = getColor(material);
        Texture oldColor = surface.color;
        Texture oldAlpha = surface.alpha;
        surface.color = getTexture(material, "BaseColorMap", "DiffuseMap", "ColorMap");
        surface.alpha = getTexture(material, "AlphaMap");
        materials.put(surface.start, color == null ? 1f : color.a);
        materials.put(surface.start + 1, getAlphaThreshold(material));
        materials.put(surface.start + 2, use(surface.color));
        materials.put(surface.start + 3, use(surface.alpha));
        // After the new ones, so that those that stay keep their place.
        release(oldColor);
        release(oldAlpha);
        return surface;
    }

    /** Returns the alpha value below which a material has holes, or 0 for none. */
    static float getAlphaThreshold(Material material) {
        Object threshold = material == null ? null : getValue(material, "AlphaDiscardThreshold");
        return threshold instanceof Float ? (Float) threshold : 0f;
    }

    private static ColorRGBA getColor(Material material) {
        Object color = getValue(material, "BaseColor");
        if (color == null) {
            color = getValue(material, "Color");
        }
        if (color == null && Boolean.TRUE.equals(getValue(material, "UseMaterialColors"))) {
            color = getValue(material, "Diffuse");
        }
        return color instanceof ColorRGBA ? (ColorRGBA) color : null;
    }

    private static Object getValue(Material material, String name) {
        MatParam param = material.getParam(name);
        return param == null ? null : param.getValue();
    }

    /** Returns the first texture that is there and fits into a table, or null. */
    private static Texture getTexture(Material material, String... names) {
        for (String name : names) {
            Object value = getValue(material, name);
            if (value instanceof Texture) {
                Texture texture = (Texture) value;
                if (texture.getType() == Texture.Type.TwoDimensional && texture.getImage() != null
                        && texture.getImage().getMultiSamples() <= 1) {
                    return texture;
                }
            }
        }
        return null;
    }

    private int use(Texture texture) {
        if (texture == null) {
            return NO_TEXTURE;
        }
        TextureUse use = textureUses.get(texture);
        if (use == null) {
            use = new TextureUse();
            use.number = textures.add(texture);
            textureUses.put(texture, use);
        }
        use.count++;
        return use.number;
    }

    private void release(Texture texture) {
        if (texture != null) {
            TextureUse use = textureUses.get(texture);
            use.count--;
            if (use.count == 0) {
                textures.remove(texture);
                textureUses.remove(texture);
            }
        }
    }
}
