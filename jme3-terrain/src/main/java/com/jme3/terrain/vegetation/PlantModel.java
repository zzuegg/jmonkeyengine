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
package com.jme3.terrain.vegetation;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamTexture;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.texture.Texture;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.logging.Logger;
import jme3tools.optimize.GeometryBatchFactory;

/**
 * A model in the form in which it is drawn: with as few meshes as possible, all in the space of
 * the model, and with materials for plants.
 */
final class PlantModel {

    private static final Logger logger = Logger.getLogger(PlantModel.class.getName());

    static final String MATERIAL_DEFINITION = "Common/MatDefs/Vegetation/Vegetation.j3md";

    /** What a material for plants takes over from the original one. */
    private static final String[] COPIED_PARAMETERS = {
        "BaseColor", "BaseColorMap", "Metallic", "Roughness", "MetallicMap", "RoughnessMap",
        "MetallicRoughnessMap", "AoPackedInMRMap", "AoStrength", "Emissive", "EmissiveMap",
        "EmissivePower", "EmissiveIntensity", "NormalMap", "NormalType", "NormalScale",
        "AlphaDiscardThreshold", "UseVertexColor", "HSVOffset", "UseSpecularAA",
        "SpecularAASigma", "SpecularAAKappa", "Blades", "FixedNormals"
    };
    private static final String[] FOG_PARAMETERS = {
        "UseFog", "FogColor", "LinearFog", "ExpFog", "ExpSqFog"
    };

    /** The meshes, each with its material. */
    final List<Geometry> parts;
    /** The bounds in model space. */
    final BoundingBox bounds;

    private PlantModel(List<Geometry> parts) {
        this.parts = parts;
        this.bounds = new BoundingBox(new Vector3f(), 0f, 0f, 0f);
        boolean first = true;
        for (Geometry part : parts) {
            part.updateModelBound();
            Mesh mesh = part.getMesh();
            mesh.updateBound();
            BoundingBox box = (BoundingBox) mesh.getBound();
            if (first) {
                bounds.setCenter(box.getCenter());
                bounds.setXExtent(box.getXExtent());
                bounds.setYExtent(box.getYExtent());
                bounds.setZExtent(box.getZExtent());
                first = false;
            } else {
                bounds.mergeLocal(box);
            }
        }
    }

    /**
     * Converts a model.
     *
     * @param model the model (unaffected)
     * @param meshLod the level of detail of the meshes
     */
    static PlantModel create(AssetManager assetManager, Spatial model, int meshLod) {
        // Transforms above the model don't belong to it.
        Spatial copy = model.clone(false);
        copy.updateGeometricState();
        List<Geometry> geometries = new ArrayList<>();
        copy.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry && ((Geometry) spatial).getMesh() != null
                    && ((Geometry) spatial).getTriangleCount() > 0) {
                geometries.add((Geometry) spatial);
            }
        });

        List<List<Geometry>> groups = new ArrayList<>();
        for (Geometry geometry : geometries) {
            geometry.setMesh(addIndex(selectLod(geometry.getMesh(), meshLod)));
            List<Geometry> group = null;
            for (List<Geometry> candidate : groups) {
                if (canMerge(candidate.get(0), geometry)) {
                    group = candidate;
                    break;
                }
            }
            if (group == null) {
                group = new ArrayList<>();
                groups.add(group);
            }
            group.add(geometry);
        }

        List<Geometry> parts = new ArrayList<>();
        for (List<Geometry> group : groups) {
            Mesh mesh = new Mesh();
            GeometryBatchFactory.mergeGeometries(group, mesh);
            transformTexCoords(group.get(0).getMaterial(), mesh);
            mesh.setStatic();
            Geometry part = new Geometry(group.get(0).getName(), mesh);
            part.setMaterial(convertMaterial(assetManager, group.get(0).getMaterial()));
            parts.add(part);
        }
        return new PlantModel(parts);
    }

    /**
     * Returns the distance from a point to the farthest vertex.
     */
    float getRadius(Vector3f center) {
        float result = 0f;
        Vector3f position = new Vector3f();
        for (Geometry part : parts) {
            VertexBuffer positions = part.getMesh().getBuffer(VertexBuffer.Type.Position);
            for (int i = 0; i < positions.getNumElements(); i++) {
                position.set((Float) positions.getElementComponent(i, 0),
                        (Float) positions.getElementComponent(i, 1),
                        (Float) positions.getElementComponent(i, 2));
                result = Math.max(result, position.distance(center));
            }
        }
        return result;
    }

    /**
     * Creates the quad on which an impostor is drawn. The vertex shader puts it in place.
     *
     * @param model the model that the impostor replaces, whose fog it takes over, or null
     */
    static PlantModel createImpostor(AssetManager assetManager, Impostor impostor,
            PlantModel model) {
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3,
                new float[]{-1f, -1f, 0f, 1f, -1f, 0f, 1f, 1f, 0f, -1f, 1f, 0f});
        mesh.setBuffer(VertexBuffer.Type.Index, 3, new short[]{0, 1, 2, 0, 2, 3});
        mesh.setStatic();

        Material material = new Material(assetManager, MATERIAL_DEFINITION);
        material.setTexture("ImpostorColorMap", impostor.getColorMap());
        material.setTexture("ImpostorSurfaceMap", impostor.getSurfaceMap());
        material.setFloat("ImpostorFrames", impostor.getFramesPerSide());
        Vector3f center = impostor.getCenter();
        float radius = impostor.getRadius();
        material.setVector4("ImpostorSphere", new Vector4f(center.x, center.y, center.z, radius));
        material.setFloat("Roughness", impostor.getRoughness());
        material.setFloat("Metallic", 0f);
        if (model != null && !model.parts.isEmpty()) {
            copyFog(model.parts.get(0).getMaterial(), material);
        }
        material.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);

        Geometry part = new Geometry("impostor", mesh);
        part.setMaterial(material);
        List<Geometry> parts = new ArrayList<>();
        parts.add(part);
        PlantModel result = new PlantModel(parts);
        result.bounds.setCenter(center);
        result.bounds.setXExtent(radius);
        result.bounds.setYExtent(radius);
        result.bounds.setZExtent(radius);
        return result;
    }

    /**
     * Gives an index to a mesh that has none, because such meshes can't be merged.
     */
    private static Mesh addIndex(Mesh mesh) {
        if (mesh.getBuffer(VertexBuffer.Type.Index) != null || mesh.getMode() == Mesh.Mode.Hybrid) {
            return mesh;
        }
        int[] indices = new int[mesh.getVertexCount()];
        for (int i = 0; i < indices.length; i++) {
            indices[i] = i;
        }
        Mesh result = mesh.clone();
        result.setBuffer(VertexBuffer.Type.Index, 3, indices);
        result.updateCounts();
        return result;
    }

    private static Mesh selectLod(Mesh mesh, int lod) {
        if (mesh.getNumLodLevels() == 0) {
            return mesh;
        }
        Mesh result = mesh.clone();
        VertexBuffer indices = mesh.getLodLevel(Math.min(lod, mesh.getNumLodLevels() - 1));
        result.clearBuffer(VertexBuffer.Type.Index);
        result.setBuffer(indices.clone());
        result.setLodLevels(null);
        result.updateCounts();
        return result;
    }

    private static boolean canMerge(Geometry a, Geometry b) {
        return a.getMesh().getMode() == b.getMesh().getMode()
                && getFormat(a.getMesh()).equals(getFormat(b.getMesh()))
                && a.getMaterial().contentEquals(b.getMaterial());
    }

    private static Collection<String> getFormat(Mesh mesh) {
        TreeSet<String> result = new TreeSet<>();
        for (VertexBuffer buffer : mesh.getBufferList()) {
            if (buffer.getBufferType() != VertexBuffer.Type.Index) {
                result.add(buffer.getBufferType() + " " + buffer.getFormat() + " "
                        + buffer.getNumComponents() + " " + buffer.isNormalized());
            }
        }
        return result;
    }

    /**
     * Applies what a material does to its texture coordinates to a mesh. The materials for
     * plants can't do it. All textures get the coordinates of the color.
     */
    private static void transformTexCoords(Material material, Mesh mesh) {
        if (!Boolean.TRUE.equals(getValue(material, "UseTextureTransforms"))) {
            return;
        }
        String map = "BaseColorMap";
        for (String name : COPIED_PARAMETERS) {
            if (getValue(material, name) instanceof Texture) {
                if (getValue(material, map) == null) {
                    map = name;
                } else if (!Objects.equals(getValue(material, map + "Transform"),
                        getValue(material, name + "Transform"))
                        || usesSecondSet(material, map) != usesSecondSet(material, name)) {
                    logger.log(Level.WARNING, "The textures of a plant can''t be placed "
                            + "separately: {0} is placed like {1}.", new Object[]{name, map});
                }
            }
        }

        VertexBuffer texCoords = mesh.getBuffer(usesSecondSet(material, map)
                ? VertexBuffer.Type.TexCoord2 : VertexBuffer.Type.TexCoord);
        Object transform = getValue(material, map + "Transform");
        if (texCoords == null) {
            return;
        }
        Matrix3f matrix = transform == null ? Matrix3f.IDENTITY : (Matrix3f) transform;
        float[] moved = new float[2 * texCoords.getNumElements()];
        Vector3f texCoord = new Vector3f();
        for (int i = 0; i < texCoords.getNumElements(); i++) {
            texCoord.set(read(texCoords, i, 0), read(texCoords, i, 1), 1f);
            matrix.mult(texCoord, texCoord);
            moved[2 * i] = texCoord.x;
            moved[2 * i + 1] = texCoord.y;
        }
        mesh.clearBuffer(VertexBuffer.Type.TexCoord);
        mesh.setBuffer(VertexBuffer.Type.TexCoord, 2, moved);
    }

    private static float read(VertexBuffer source, int vertex, int component) {
        if (source.getFormat() == VertexBuffer.Format.Half) {
            ByteBuffer data = (ByteBuffer) source.getDataReadOnly();
            return FastMath.convertHalfToFloat(
                    data.getShort((vertex * source.getNumComponents() + component) * 2));
        }
        float value = ((Number) source.getElementComponent(vertex, component)).floatValue();
        float largest;
        switch (source.getFormat()) {
            case UnsignedByte:
                value = (int) value & 0xff;
                largest = 255f;
                break;
            case UnsignedShort:
                value = (int) value & 0xffff;
                largest = 65535f;
                break;
            case Byte:
                largest = 127f;
                break;
            case Short:
                largest = 32767f;
                break;
            default:
                return value;
        }
        return source.isNormalized() ? Math.max(-1f, value / largest) : value;
    }

    private static boolean usesSecondSet(Material material, String map) {
        return Integer.valueOf(1).equals(getValue(material, map + "TexCoord"));
    }

    private static Object getValue(Material material, String name) {
        MatParam param = material.getParam(name);
        return param == null ? null : param.getValue();
    }

    /**
     * Creates a material for plants that looks like another one.
     */
    static Material convertMaterial(AssetManager assetManager, Material source) {
        Material result = new Material(assetManager, MATERIAL_DEFINITION);
        for (String name : COPIED_PARAMETERS) {
            copyParameter(source, name, result, name);
        }
        boolean ignoreAlpha = Boolean.TRUE.equals(getValue(source, "IgnoreAlpha"));
        if (ignoreAlpha) {
            result.clearParam("AlphaDiscardThreshold");
        }
        copyFog(source, result);
        String color = null;
        if (source.getParam("DiffuseMap") != null || source.getParam("Diffuse") != null
                || source.getParam("Shininess") != null) {
            copyParameter(source, "DiffuseMap", result, "BaseColorMap");
            MatParam useColors = source.getParam("UseMaterialColors");
            if (useColors != null && Boolean.TRUE.equals(useColors.getValue())) {
                color = "Diffuse";
            }
            result.setFloat("Roughness", 0.8f);
            result.setFloat("Metallic", 0f);
        } else if (source.getMaterialDef().getMaterialParam("ColorMap") != null) {
            copyParameter(source, "ColorMap", result, "BaseColorMap");
            copyParameter(source, "VertexColor", result, "UseVertexColor");
            color = "Color";
            result.setFloat("Roughness", 0.8f);
            result.setFloat("Metallic", 0f);
        }
        if (color != null) {
            copyParameter(source, color, result, "BaseColor");
        }

        result.getAdditionalRenderState().setFaceCullMode(
                source.getAdditionalRenderState().getFaceCullMode());
        boolean blended = source.isTransparent()
                || source.getAdditionalRenderState().getBlendMode() != RenderState.BlendMode.Off;
        if (blended && !ignoreAlpha && result.getTextureParam("BaseColorMap") != null
                && result.getParam("AlphaDiscardThreshold") == null) {
            // Instances can't be sorted, so they can't be blended.
            result.setFloat("AlphaDiscardThreshold", 0.5f);
        }
        if (isLeaf(result)) {
            result.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
        }
        return result;
    }

    private static void copyFog(Material source, Material target) {
        for (String name : FOG_PARAMETERS) {
            copyParameter(source, name, target, name);
        }
    }

    /**
     * Returns whether a material is that of leaves or blades, which are thin and flutter.
     */
    static boolean isLeaf(Material material) {
        return Boolean.TRUE.equals(material.getParamValue("Blades"))
                || (material.getParam("AlphaDiscardThreshold") != null
                && material.getTextureParam("BaseColorMap") != null);
    }

    private static void copyParameter(Material source, String sourceName, Material target,
            String targetName) {
        MatParam param = source.getParam(sourceName);
        if (param == null || param.getValue() == null) {
            return;
        }
        if (param instanceof MatParamTexture) {
            target.setTexture(targetName, (Texture) param.getValue());
        } else if (param.getValue() instanceof ColorRGBA) {
            target.setColor(targetName, ((ColorRGBA) param.getValue()).clone());
        } else {
            target.setParam(targetName, param.getVarType(), param.getValue());
        }
    }
}
