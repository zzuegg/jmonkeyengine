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
package com.jme3.scene.plugins.gltf;

import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.texture.Texture;
import com.jme3.util.BufferUtils;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Where a texture of a glTF material is on the mesh: the set of texture coordinates, and the transform from
 * KHR_texture_transform.
 */
final class TextureTransform {

    private static final Logger logger = Logger.getLogger(TextureTransform.class.getName());

    private static final String USE_PARAM = "UseTextureTransforms";
    private static final String OCCLUSION_PARAM = "LightMap";
    private static final List<String> TANGENT_PARAMS = Arrays.asList("NormalMap", "ClearcoatNormalMap",
            "AnisotropyMap");

    /** The material parameter of the texture, or null if the material doesn't use it. */
    private String materialParam;
    private int texCoord;
    private Matrix3f matrix = new Matrix3f();
    private final boolean animated;
    private Texture texture;

    /**
     * @param animated true if an animation can change the transforms of the material
     */
    TextureTransform(int texCoord, boolean animated) {
        this.texCoord = texCoord;
        this.animated = animated;
    }

    void setTexCoord(int texCoord) {
        this.texCoord = texCoord;
    }

    void setMatrix(Matrix3f matrix) {
        this.matrix = matrix;
    }

    void setTexture(Texture texture) {
        this.texture = texture;
    }

    private static String getDataName(String textureName) {
        return textureName + "Info.transform";
    }

    /**
     * Stores the transform with the texture that it belongs to.
     *
     * @param textureName the name of the texture in the material data
     */
    void store(GltfMaterialData data, String textureName) {
        data.setGltfParam(getDataName(textureName), this);
    }

    /**
     * Sets which parameter of the material the texture is used for.
     *
     * @param textureName the name of the texture in the material data
     */
    static void use(GltfMaterialData data, String textureName, String materialParam) {
        TextureTransform transform = (TextureTransform) data.getGltfParam(getDataName(textureName));
        if (transform != null) {
            transform.materialParam = materialParam;
        }
    }

    /**
     * Tests whether 2 textures always have the same place on the mesh.
     */
    static boolean isSame(GltfMaterialData data, String textureName1, String textureName2) {
        TextureTransform first = (TextureTransform) data.getGltfParam(getDataName(textureName1));
        TextureTransform second = (TextureTransform) data.getGltfParam(getDataName(textureName2));
        return first == null || second == null || first.isSame(second);
    }

    private boolean isSame(TextureTransform other) {
        return !animated && !other.animated && texCoord == other.texCoord && matrix.equals(other.matrix);
    }

    /**
     * Places the textures of a material on the mesh. If they have the same place, or if the material doesn't
     * support transforms, this changes the texture coordinates of the mesh. Otherwise the material gets the
     * transforms.
     *
     * @param transforms the transforms of all textures that were loaded for the material
     * @param needsTangents true if the mesh should have tangents
     */
    static void apply(List<TextureTransform> transforms, Geometry geometry, boolean needsTangents) {
        Material material = geometry.getMaterial();
        Mesh mesh = geometry.getMesh();
        TextureTransform tangents = null;
        boolean isSupported = isDeclared(material, USE_PARAM);
        List<TextureTransform> used = findUsed(transforms, material, isSupported);
        if (used.isEmpty()) {
            transformSets(transforms, mesh);
        } else if (!applyToMesh(used, material, mesh)) {
            if (isSupported) {
                moveToMesh(used, mesh);
                for (TextureTransform transform : used) {
                    transform.applyToMaterial(material, mesh);
                }
                material.setBoolean(USE_PARAM, true);
                tangents = findTangents(used);
            } else {
                TextureTransform first = used.get(0);
                for (TextureTransform transform : used) {
                    if (transform.texCoord != first.texCoord || !transform.matrix.equals(first.matrix)) {
                        logger.log(Level.WARNING, "The material {0} doesn''t support different transforms or"
                                + " coordinates for its textures. It uses those of the first texture.",
                                material.getMaterialDef().getAssetName());
                        break;
                    }
                }
                first.applyToMesh(mesh, VertexBuffer.Type.TexCoord);
            }
        }
        if (needsTangents && mesh.getBuffer(VertexBuffer.Type.Tangent) == null) {
            generateTangents(mesh, tangents);
        }
    }

    /**
     * Finds the textures whose material parameter is known. Returns none for materials of custom factories that
     * don't support transforms.
     */
    private static List<TextureTransform> findUsed(List<TextureTransform> transforms, Material material,
            boolean isSupported) {
        Set<String> params = new HashSet<>();
        for (TextureTransform transform : transforms) {
            params.add(transform.materialParam);
        }
        params.remove(null);
        List<TextureTransform> result = new ArrayList<>();
        if (params.isEmpty() && !isSupported) {
            return result;
        }
        for (TextureTransform transform : transforms) {
            if (transform.materialParam == null) {
                // Set by a custom factory
                for (MatParam param : material.getParams()) {
                    if (param.getValue() == transform.texture && transform.texture != null
                            && params.add(param.getName())) {
                        transform.materialParam = param.getName();
                        break;
                    }
                }
            }
            if (transform.materialParam != null) {
                result.add(transform);
            }
        }
        return result;
    }

    /**
     * Applies the first transform of each set of texture coordinates.
     */
    private static void transformSets(List<TextureTransform> transforms, Mesh mesh) {
        Map<Integer, TextureTransform> sets = new HashMap<>();
        for (TextureTransform transform : transforms) {
            TextureTransform first = sets.putIfAbsent(transform.texCoord, transform);
            if (first == null) {
                if (!transform.matrix.isIdentity()) {
                    transform.applyToMesh(mesh, GltfUtils.getVertexBufferType("TEXCOORD_" + transform.texCoord));
                }
            } else if (!first.matrix.equals(transform.matrix)) {
                logger.log(Level.WARNING, "Different transforms of textures are not supported by this material.");
            }
        }
    }

    private static boolean isDeclared(Material material, String param) {
        return material.getMaterialDef().getMaterialParam(param) != null;
    }

    /**
     * Changes the texture coordinates, if that is enough for all textures.
     *
     * @return true if successful
     */
    private static boolean applyToMesh(List<TextureTransform> transforms, Material material, Mesh mesh) {
        TextureTransform occlusion = null;
        TextureTransform others = null;
        boolean isSame = true;
        for (TextureTransform transform : transforms) {
            if (OCCLUSION_PARAM.equals(transform.materialParam)) {
                occlusion = transform;
            } else {
                others = others == null ? transform : others;
                isSame &= transform.isSame(others);
            }
        }
        if (!isSame || occlusion != null && occlusion.animated) {
            return false;
        }
        if (others == null || occlusion == null || occlusion.isSame(others)) {
            (others == null ? occlusion : others).applyToMesh(mesh, VertexBuffer.Type.TexCoord);
            return true;
        }
        if (others.texCoord == 0 && occlusion.isSecondSet(mesh) && isDeclared(material, "SeparateTexCoord")) {
            others.applyToMesh(mesh, VertexBuffer.Type.TexCoord);
            occlusion.applyToMesh(mesh, VertexBuffer.Type.TexCoord2);
            material.setBoolean("SeparateTexCoord", true);
            return true;
        }
        return false;
    }

    /**
     * Applies the transform of the most important texture to the mesh, and adapts the others. So it is also right
     * where the transforms of the material are not supported, as in the GLSL shaders.
     */
    private static void moveToMesh(List<TextureTransform> transforms, Mesh mesh) {
        TextureTransform main = transforms.get(0);
        for (TextureTransform transform : transforms) {
            if ("BaseColorMap".equals(transform.materialParam)) {
                main = transform;
            }
        }
        Matrix3f mainMatrix = main.matrix;
        // Animations replace the transforms of the material, so they need the original coordinates.
        if (main.animated || main.texCoord != 0 || mainMatrix.isIdentity()
                || Math.abs(mainMatrix.determinant()) < FastMath.FLT_EPSILON) {
            return;
        }
        main.applyToMesh(mesh, VertexBuffer.Type.TexCoord);
        Matrix3f inverse = mainMatrix.invert();
        for (TextureTransform transform : transforms) {
            if (transform.texCoord == 0) {
                transform.matrix = transform.matrix.equals(mainMatrix) ? new Matrix3f()
                        : transform.matrix.mult(inverse);
            }
        }
    }

    private boolean isSecondSet(Mesh mesh) {
        if (texCoord > 1) {
            logger.log(Level.WARNING, "Only 2 sets of texture coordinates are supported, but a material uses"
                    + " number {0}.", texCoord);
        }
        return texCoord == 1 && mesh.getBuffer(VertexBuffer.Type.TexCoord2) != null;
    }

    private void applyToMaterial(Material material, Mesh mesh) {
        if (!matrix.isIdentity()) {
            material.setParam(materialParam + "Transform", matrix);
        }
        if (isSecondSet(mesh)) {
            if (materialParam.equals(OCCLUSION_PARAM)) {
                material.setBoolean("SeparateTexCoord", true);
            } else {
                material.setInt(materialParam + "TexCoord", 1);
            }
        }
    }

    private void applyToMesh(Mesh mesh, VertexBuffer.Type target) {
        VertexBuffer.Type source = GltfUtils.getVertexBufferType("TEXCOORD_" + texCoord);
        if (source == target && matrix.isIdentity()) {
            return;
        }
        FloatBuffer transformed = transform(mesh, source);
        VertexBuffer buffer = mesh.getBuffer(target);
        if (transformed != null && buffer != null) {
            // The data may be shared with other meshes that read the same accessor, so it is replaced.
            buffer.updateData(transformed);
        }
    }

    /**
     * Returns transformed texture coordinates, or null if the mesh doesn't have any.
     */
    private FloatBuffer transform(Mesh mesh, VertexBuffer.Type type) {
        VertexBuffer buffer = type == null ? null : mesh.getBuffer(type);
        if (buffer == null) {
            logger.log(Level.WARNING, "A texture is misplaced, because the mesh has no texture coordinates {0}.",
                    texCoord);
            return null;
        }
        if (buffer.getFormat() != VertexBuffer.Format.Float) {
            throw new UnsupportedOperationException("Only float texture coord format is supported");
        }
        if (buffer.getNumComponents() != 2) {
            throw new UnsupportedOperationException("Only 2D texture coords are supported");
        }
        FloatBuffer source = (FloatBuffer) buffer.getData();
        FloatBuffer result = BufferUtils.createFloatBuffer(source.limit());
        Vector3f v = new Vector3f();
        for (int i = 0; i < source.limit(); i += 2) {
            matrix.mult(v.set(source.get(i), source.get(i + 1), 1), v);
            result.put(i, v.x);
            result.put(i + 1, v.y);
        }
        return result;
    }

    /**
     * Finds the texture that the tangents belong to.
     */
    private static TextureTransform findTangents(List<TextureTransform> transforms) {
        for (String param : TANGENT_PARAMS) {
            for (TextureTransform transform : transforms) {
                if (param.equals(transform.materialParam)) {
                    return transform;
                }
            }
        }
        return null;
    }

    /**
     * Generates tangents with MikktSpace.
     *
     * @param transform for the texture coordinates, or null to use them as they are
     */
    private static void generateTangents(Mesh mesh, TextureTransform transform) {
        VertexBuffer original = mesh.getBuffer(VertexBuffer.Type.TexCoord);
        FloatBuffer transformed = null;
        if (transform != null && original != null && (transform.texCoord == 1 || !transform.matrix.isIdentity())) {
            transformed = transform.transform(mesh, GltfUtils.getVertexBufferType("TEXCOORD_" + transform.texCoord));
        }
        if (transformed == null) {
            MikktspaceTangentGenerator.generate(mesh);
            return;
        }
        VertexBuffer temporary = new VertexBuffer(VertexBuffer.Type.TexCoord);
        temporary.setupData(VertexBuffer.Usage.Static, 2, VertexBuffer.Format.Float, transformed);
        mesh.clearBuffer(VertexBuffer.Type.TexCoord);
        mesh.setBuffer(temporary);
        MikktspaceTangentGenerator.generate(mesh);
        mesh.clearBuffer(VertexBuffer.Type.TexCoord);
        mesh.setBuffer(original);
    }
}
