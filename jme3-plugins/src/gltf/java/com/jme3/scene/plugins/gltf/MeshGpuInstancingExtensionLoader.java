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

import com.jme3.asset.AssetLoadException;
import com.jme3.material.MatParam;
import com.jme3.material.Material;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.plugins.json.JsonElement;
import com.jme3.plugins.json.JsonObject;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.control.MaterialVariantControl;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.shader.VarType;
import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Loads EXT_mesh_gpu_instancing, which draws the mesh of a node many times with different transforms.
 *
 * <p>The mesh is replaced by an {@link InstancedNode} that contains a copy of it for each instance. The copies share
 * their mesh and material. Geometries that can't be instanced, because they are animated or because their material
 * doesn't support it, are drawn one by one.
 */
public class MeshGpuInstancingExtensionLoader implements ExtensionLoader {

    private static final Logger logger = Logger.getLogger(MeshGpuInstancingExtensionLoader.class.getName());

    @Override
    public Object handleExtension(GltfLoader loader, String parentName, JsonElement parent, JsonElement extension,
            Object input) throws IOException {
        JsonObject attributes = extension.getAsJsonObject().getAsJsonObject("attributes");
        if (!(input instanceof Node) || !parent.getAsJsonObject().has("mesh") || attributes == null) {
            logger.log(Level.WARNING, "EXT_mesh_gpu_instancing is ignored, because it has no attributes or mesh");
            return input;
        }

        Integer translationIndex = GltfUtils.getAsInteger(attributes, "TRANSLATION");
        Integer rotationIndex = GltfUtils.getAsInteger(attributes, "ROTATION");
        Integer scaleIndex = GltfUtils.getAsInteger(attributes, "SCALE");
        Vector3f[] translations = translationIndex == null ? null : loader.readVectors(translationIndex);
        Quaternion[] rotations = rotationIndex == null ? null : loader.readRotations(rotationIndex);
        Vector3f[] scales = scaleIndex == null ? null : loader.readVectors(scaleIndex);
        int count = -1;
        for (Object[] values : new Object[][]{translations, rotations, scales}) {
            if (values != null) {
                if (count != -1 && count != values.length) {
                    throw new AssetLoadException("The attributes of EXT_mesh_gpu_instancing have different counts");
                }
                count = values.length;
            }
        }
        if (count == -1) {
            logger.log(Level.WARNING, "EXT_mesh_gpu_instancing is ignored, because it has no transforms");
            return input;
        }

        // The loader puts the geometries of the mesh into a node of their own.
        Node node = (Node) input;
        Node mesh = (Node) node.getChild(0);
        node.detachChild(mesh);
        prepareMaterials(mesh);

        InstancedNode instances = new InstancedNode(mesh.getName());
        for (int i = 0; i < count; i++) {
            Spatial instance = mesh.clone(false);
            if (translations != null) {
                instance.setLocalTranslation(translations[i]);
            }
            if (rotations != null) {
                instance.setLocalRotation(rotations[i]);
            }
            if (scales != null) {
                instance.setLocalScale(scales[i]);
            }
            instances.attachChild(instance);
        }
        instances.instance();
        node.attachChild(instances);
        return node;
    }

    private static void prepareMaterials(Node mesh) {
        Map<Material, Material> instanced = new IdentityHashMap<>();
        for (Spatial child : mesh.getChildren()) {
            Geometry geometry = (Geometry) child;
            MaterialVariantControl variants = geometry.getControl(MaterialVariantControl.class);
            if (!canInstance(geometry, variants)) {
                // InstancedNode leaves out geometries with this hint.
                geometry.setBatchHint(Spatial.BatchHint.Never);
                continue;
            }
            // Other nodes may use the same mesh without instancing, so the materials have to be copied.
            geometry.setMaterial(toInstanced(geometry.getMaterial(), instanced));
            if (variants != null) {
                MaterialVariantControl copy = new MaterialVariantControl(
                        toInstanced(variants.getDefaultMaterial(), instanced));
                for (String name : variants.getVariantNames()) {
                    copy.setVariant(name, toInstanced(variants.getVariant(name), instanced));
                }
                geometry.removeControl(variants);
                geometry.addControl(copy);
            }
        }
    }

    private static Material toInstanced(Material material, Map<Material, Material> instanced) {
        return instanced.computeIfAbsent(material, original -> {
            Material copy = original.clone();
            copy.setBoolean("UseInstancing", true);
            return copy;
        });
    }

    private static boolean canInstance(Geometry geometry, MaterialVariantControl variants) {
        Mesh mesh = geometry.getMesh();
        if (mesh.getBuffer(VertexBuffer.Type.BoneIndex) != null || mesh.hasMorphTargets()
                || !supportsInstancing(geometry.getMaterial())) {
            return false;
        }
        if (variants != null) {
            for (String name : variants.getVariantNames()) {
                if (!supportsInstancing(variants.getVariant(name))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean supportsInstancing(Material material) {
        MatParam param = material.getMaterialDef().getMaterialParam("UseInstancing");
        return param != null && param.getVarType() == VarType.Boolean;
    }
}
