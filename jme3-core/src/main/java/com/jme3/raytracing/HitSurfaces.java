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
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.mesh.IndexBuffer;
import com.jme3.shader.VarType;
import com.jme3.shader.bufferobject.BufferObject;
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

    /**
     * Words for each object: indices, vertices, material, how often a texture repeats per length
     * unit, deformed normals, second texture coordinates, how often a texture repeats with those.
     */
    private static final int OBJECT_SIZE = 7;
    /** Words for each vertex: texture coordinates, normal, color. */
    private static final int VERTEX_SIZE = 4;
    /**
     * Words for each material: color (4), emission (3), roughness, metallic, reflectance, alpha
     * threshold, flags, the textures for color, alpha, roughness, metallic and emission, and
     * where their transforms are.
     */
    private static final int MATERIAL_SIZE = 18;
    private static final int TEXTURE_COUNT = 5;
    /** Words for each transform of a texture: two rows of a matrix, and the texture coordinates. */
    private static final int TRANSFORM_SIZE = 7;
    private static final int NO_TEXTURE = -1;
    /** For parts that most meshes and materials don't have. */
    private static final int NONE = -1;

    // Flags of materials
    private static final int UNSHADED = 1;
    /** Not physically based: the light of lamps is not divided by pi. */
    private static final int PHONG = 2;
    /** Roughness and metallic are the green and blue channels of the same texture. */
    private static final int PACKED = 4;
    private static final int VERTEX_COLOR = 8;
    /** The back can be seen too. */
    private static final int TWO_SIDED = 16;
    /** The back has a normal of its own. Otherwise it is lit as if it was the front. */
    private static final int TWO_NORMALS = 32;
    /** How many frames meshes and materials are kept after their last use. */
    private static final int LIFETIME = 300;

    /** Where a mesh is stored. */
    private static final class Shape {
        int start;
        int size;
        int vertices;
        float density;
        /** Where the second texture coordinates start, or NONE. */
        int texCoords2;
        float density2;
        VertexBuffer texCoords;
        VertexBuffer texCoordsSource2;
        int texCoordUpdates2;
        VertexBuffer indices;
        int texCoordUpdates;
        int indexUpdates;
        VertexBuffer normals;
        VertexBuffer colors;
        int normalUpdates;
        int colorUpdates;
        long lastFrame = -1;
    }

    /** Where a material is stored. */
    private static final class Surface {
        int start;
        /** Those for color, alpha, roughness, metallic and emission, or null. */
        Texture[] textures = new Texture[TEXTURE_COUNT];
        /** Where the transforms of the textures are among the geometry, or NONE. */
        int transforms = NONE;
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
    private final SkinnedNormals skinnedNormals = new SkinnedNormals();
    private final WordBuffer noNormals = new WordBuffer("No normals", 4);
    private long frame;

    /** Returns a number for a new object, for {@link RayTracingScene.Instance#setCustomId(int)}. */
    int createObject() {
        return objects.allocate(OBJECT_SIZE) / OBJECT_SIZE;
    }

    void releaseObject(int object) {
        objects.release(object * OBJECT_SIZE, OBJECT_SIZE);
    }

    /**
     * Stores what an object looks like, as far as that has changed.
     *
     * @param normals where its deformed normals start, or -1 to use those of the mesh
     */
    void update(int object, Mesh mesh, Material material, int normals) {
        Shape shape = getShape(mesh);
        int place = object * OBJECT_SIZE;
        objects.put(place, shape.start);
        objects.put(place + 1, shape.vertices);
        objects.put(place + 2, getSurface(material).start / MATERIAL_SIZE);
        objects.put(place + 3, shape.density);
        objects.put(place + 4, normals);
        objects.put(place + 5, shape.texCoords2);
        objects.put(place + 6, shape.density2);
    }

    SkinnedNormals getSkinnedNormals() {
        return skinnedNormals;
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
                releaseTransforms(surface);
                for (Texture texture : surface.textures) {
                    release(texture);
                }
                it.remove();
            }
        }
    }

    /** Passes everything to a material whose shader imports Common.ShaderLib.HitSurfaces. */
    void apply(Material material) {
        material.setShaderStorageBufferObject("HitObjects", objects.getBuffer());
        material.setShaderStorageBufferObject("HitGeometry", geometry.getBuffer());
        material.setShaderStorageBufferObject("HitMaterials", materials.getBuffer());
        BufferObject normals = skinnedNormals.getBuffer();
        // Finding holes doesn't take normals.
        if (material.getMaterialDef().getMaterialParam("HitNormals") != null) {
            material.setShaderStorageBufferObject("HitNormals", normals == null ? noNormals.getBuffer() : normals);
        }
        material.setParam("Textures", VarType.TextureTable, textures);
    }

    void dispose() {
        objects.dispose();
        geometry.dispose();
        materials.dispose();
        textures.dispose();
        skinnedNormals.dispose();
        noNormals.dispose();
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
        VertexBuffer texCoords2 = mesh.getBuffer(VertexBuffer.Type.TexCoord2);
        int texCoordUpdates2 = texCoords2 == null ? 0 : texCoords2.getUpdateCount();
        VertexBuffer indices = mesh.getBuffer(VertexBuffer.Type.Index);
        int texCoordUpdates = texCoords == null ? 0 : texCoords.getUpdateCount();
        int indexUpdates = indices == null ? 0 : indices.getUpdateCount();
        VertexBuffer normals = mesh.getBuffer(VertexBuffer.Type.Normal);
        VertexBuffer colors = mesh.getBuffer(VertexBuffer.Type.Color);
        int normalUpdates = normals == null ? 0 : normals.getUpdateCount();
        int colorUpdates = colors == null ? 0 : colors.getUpdateCount();
        if (shape.size == 0 || shape.texCoords != texCoords || shape.indices != indices
                || shape.texCoordUpdates != texCoordUpdates || shape.indexUpdates != indexUpdates
                || shape.texCoordsSource2 != texCoords2 || shape.texCoordUpdates2 != texCoordUpdates2
                || shape.normals != normals || shape.colors != colors
                || shape.normalUpdates != normalUpdates || shape.colorUpdates != colorUpdates) {
            shape.normals = normals;
            shape.colors = colors;
            shape.normalUpdates = normalUpdates;
            shape.colorUpdates = colorUpdates;
            shape.texCoords = texCoords;
            shape.texCoordsSource2 = texCoords2;
            shape.texCoordUpdates2 = texCoordUpdates2;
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
        boolean hasSecond = shape.texCoordsSource2 != null;
        int size = indexCount + vertexCount * (hasSecond ? VERTEX_SIZE + 2 : VERTEX_SIZE);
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
        float[] texCoords = readTexCoords(shape.texCoords, vertexCount);
        for (int i = 0; i < vertexCount; i++) {
            int place = shape.vertices + i * VERTEX_SIZE;
            geometry.put(place, texCoords[i * 2]);
            geometry.put(place + 1, texCoords[i * 2 + 1]);
            geometry.put(place + 2, readNormal(shape.normals, i));
            int color = 0;
            for (int c = 0; c < 4; c++) {
                color |= Math.round(FastMath.saturate(read(shape.colors, i, c, 1f)) * 255f) << c * 8;
            }
            geometry.put(place + 3, color);
        }
        FloatBuffer positions = mesh.getFloatBuffer(VertexBuffer.Type.Position);
        shape.density = findDensity(positions, indices, indexCount, texCoords);
        shape.texCoords2 = NONE;
        shape.density2 = 0f;
        if (hasSecond) {
            shape.texCoords2 = shape.vertices + vertexCount * VERTEX_SIZE;
            float[] second = readTexCoords(shape.texCoordsSource2, vertexCount);
            for (int i = 0; i < second.length; i++) {
                geometry.put(shape.texCoords2 + i, second[i]);
            }
            shape.density2 = findDensity(positions, indices, indexCount, second);
        }
    }

    private static float[] readTexCoords(VertexBuffer source, int vertexCount) {
        float[] result = new float[vertexCount * 2];
        for (int i = 0; i < result.length; i++) {
            result[i] = read(source, i / 2, i % 2, 0f);
        }
        return result;
    }

    /**
     * Reads a normal and maps it to an octahedron and that to a square, with 16 bits for each
     * axis. SkinPositions.slang does the same.
     *
     * @param normals the normals, or null for any direction
     */
    static int readNormal(VertexBuffer normals, int vertex) {
        float x = read(normals, vertex, 0, 0f);
        float y = read(normals, vertex, 1, 0f);
        float z = read(normals, vertex, 2, 1f);
        float sum = Math.abs(x) + Math.abs(y) + Math.abs(z);
        if (!(sum > 0f)) {
            return 0; // up the Z axis
        }
        x /= sum;
        y /= sum;
        if (z < 0f) {
            float foldedX = (1f - Math.abs(y)) * (x >= 0f ? 1f : -1f);
            y = (1f - Math.abs(x)) * (y >= 0f ? 1f : -1f);
            x = foldedX;
        }
        return Math.round(x * 32767f) & 0xffff | Math.round(y * 32767f) << 16;
    }

    private static float read(VertexBuffer source, int vertex, int component, float missing) {
        if (source == null || source.getData() == null || component >= source.getNumComponents()) {
            return missing;
        }
        if (source.getFormat() == VertexBuffer.Format.Half) {
            ByteBuffer data = (ByteBuffer) source.getDataReadOnly();
            return FastMath.convertHalfToFloat(
                    data.getShort((vertex * source.getNumComponents() + component) * 2));
        }
        float value = ((Number) source.getElementComponent(vertex, component)).floatValue();
        // Colors in whole numbers always mean 0 to 1.
        boolean normalized = source.isNormalized() || source.getBufferType() == VertexBuffer.Type.Color;
        switch (source.getFormat()) {
            case UnsignedByte:
                value = (int) value & 0xff;
                return normalized ? value / 255f : value;
            case UnsignedShort:
                value = (int) value & 0xffff;
                return normalized ? value / 65535f : value;
            case Byte:
                return normalized ? Math.max(-1f, value / 127f) : value;
            case Short:
                return normalized ? Math.max(-1f, value / 32767f) : value;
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
            float u = texCoords[ia * 2];
            float v = texCoords[ia * 2 + 1];
            textureArea += Math.abs((texCoords[ib * 2] - u) * (texCoords[ic * 2 + 1] - v)
                    - (texCoords[ic * 2] - u) * (texCoords[ib * 2 + 1] - v));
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
        write(material, surface);
        return surface;
    }

    private void write(Material material, Surface surface) {
        boolean physical = material.getMaterialDef().getMaterialParam("BaseColor") != null;
        // Anything unknown is treated as a rough surface that is lit.
        boolean unshaded = !physical && material.getMaterialDef().getMaterialParam("Diffuse") == null
                && material.getMaterialDef().getMaterialParam("Color") != null;
        int flags = unshaded ? UNSHADED : physical ? 0 : PHONG;
        Texture packed = getTexture(material, "MetallicRoughnessMap");
        if (packed != null) {
            flags |= PACKED;
        }
        if (Boolean.TRUE.equals(getValue(material, "UseVertexColor"))
                || Boolean.TRUE.equals(getValue(material, "VertexColor"))) {
            flags |= VERTEX_COLOR;
        }
        if (material.getAdditionalRenderState().getFaceCullMode() == RenderState.FaceCullMode.Off) {
            flags |= TWO_SIDED;
        }
        if (Boolean.TRUE.equals(getValue(material, "TwoSidedLighting"))
                || getValue(material, "Transmission") != null
                || getValue(material, "DiffuseTransmission") != null) {
            flags |= TWO_NORMALS;
        }
        Texture[] textures = {
            getTexture(material, "BaseColorMap", "DiffuseMap", "ColorMap", "AlbedoMap_0"),
            getTexture(material, "AlphaMap"),
            packed != null ? packed : getTexture(material, "RoughnessMap"),
            packed != null ? packed : getTexture(material, "MetallicMap"),
            getTexture(material, "EmissiveMap")
        };
        float roughness;
        float metallic = 0f;
        float reflectance = 0.04f;
        if (Boolean.TRUE.equals(getValue(material, "UseSpecGloss"))) {
            roughness = 1f - getFloat(material, "Glossiness", 1f);
            Object specular = getValue(material, "Specular");
            if (specular instanceof ColorRGBA) {
                ColorRGBA c = (ColorRGBA) specular;
                reflectance = Math.min(1f, (c.r + c.g + c.b) / 3f);
            }
        } else if (physical) {
            roughness = getFloat(material, "Roughness", 1f);
            metallic = getFloat(material, "Metallic", 1f);
        } else {
            // The width of a Phong highlight, for a similar look.
            roughness = (float) Math.pow(2.0 / (getFloat(material, "Shininess", 1f) + 2.0), 0.25);
        }

        ColorRGBA color = getColor(material);
        int place = surface.start;
        place = put(place, color.r, color.g, color.b, color.a);
        Object emissive = getValue(material, "Emissive");
        if (emissive instanceof ColorRGBA || textures[4] != null) {
            ColorRGBA glow = emissive instanceof ColorRGBA ? (ColorRGBA) emissive : ColorRGBA.White;
            float strength = getFloat(material, "EmissiveIntensity", 2f)
                    * (float) Math.pow(glow.a, getFloat(material, "EmissivePower", 3f));
            place = put(place, glow.r * strength, glow.g * strength, glow.b * strength);
        } else {
            place = put(place, 0f, 0f, 0f);
        }
        place = put(place, roughness, metallic, reflectance, getAlphaThreshold(material));
        materials.put(place++, flags);
        Texture[] old = surface.textures;
        surface.textures = textures;
        for (Texture texture : textures) {
            materials.put(place++, use(texture));
        }
        writeTransforms(material, surface, packed != null);
        materials.put(place, surface.transforms);
        // After the new ones, so that those that stay keep their place.
        for (Texture texture : old) {
            release(texture);
        }
    }

    /** Stores how each texture lies on the surface, for materials that move them. */
    private void writeTransforms(Material material, Surface surface, boolean packed) {
        if (!Boolean.TRUE.equals(getValue(material, "UseTextureTransforms"))) {
            releaseTransforms(surface);
            return;
        }
        if (surface.transforms == NONE) {
            surface.transforms = geometry.allocate(TEXTURE_COUNT * TRANSFORM_SIZE);
        }
        // In the order of Surface.textures. Materials with such transforms have no AlphaMap.
        String[] names = {
            "BaseColorMap", null, packed ? "MetallicRoughnessMap" : "RoughnessMap",
            packed ? "MetallicRoughnessMap" : "MetallicMap", "EmissiveMap"
        };
        int place = surface.transforms;
        for (String name : names) {
            Object value = name == null ? null : getValue(material, name + "Transform");
            Matrix3f transform = value instanceof Matrix3f ? (Matrix3f) value : Matrix3f.IDENTITY;
            if (transform.get(2, 2) == 0f) {
                transform = Matrix3f.IDENTITY; // as in transformTexCoord() of TextureCoord.slang
            }
            for (int i = 0; i < 6; i++) {
                geometry.put(place++, transform.get(i / 3, i % 3));
            }
            Object set = name == null ? null : getValue(material, name + "TexCoord");
            geometry.put(place++, set instanceof Integer ? (Integer) set : 0);
        }
    }

    private void releaseTransforms(Surface surface) {
        if (surface.transforms != NONE) {
            geometry.release(surface.transforms, TEXTURE_COUNT * TRANSFORM_SIZE);
            surface.transforms = NONE;
        }
    }

    private int put(int place, float... values) {
        for (float value : values) {
            materials.put(place++, value);
        }
        return place;
    }

    private static float getFloat(Material material, String name, float missing) {
        Object value = getValue(material, name);
        return value instanceof Float ? (Float) value : missing;
    }

    /** Returns the alpha value below which a material has holes, or 0 for none. */
    static float getAlphaThreshold(Material material) {
        if (material != null && Boolean.TRUE.equals(getValue(material, "IgnoreAlpha"))) {
            return 0f;
        }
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
        return color instanceof ColorRGBA ? (ColorRGBA) color : ColorRGBA.White;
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
