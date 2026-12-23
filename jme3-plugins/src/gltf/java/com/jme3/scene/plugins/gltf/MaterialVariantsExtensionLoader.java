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
import com.jme3.material.Material;
import com.jme3.plugins.json.JsonArray;
import com.jme3.plugins.json.JsonElement;
import com.jme3.plugins.json.JsonObject;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.control.MaterialVariantControl;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads KHR_materials_variants. Each geometry that has variants gets a {@link MaterialVariantControl}, which can
 * switch between them.
 */
public class MaterialVariantsExtensionLoader implements ExtensionLoader {

    static final String EXTENSION_NAME = "KHR_materials_variants";

    @Override
    public Object handleExtension(GltfLoader loader, String parentName, JsonElement parent, JsonElement extension,
            Object input) {
        // The variants belong to the geometry, which doesn't exist yet when the extensions of a primitive are read.
        return input;
    }

    /**
     * Reads the variants of a primitive. Called once its geometry has a material.
     *
     * @param originalMesh a copy of the mesh that no material has changed yet
     */
    void readVariants(GltfLoader loader, JsonObject primitive, JsonObject extension, Geometry geometry,
            Mesh originalMesh, boolean useVertexColors) throws IOException {
        JsonArray mappings = extension.getAsJsonArray("mappings");
        if (mappings == null) {
            return;
        }
        JsonObject definitions = loader.getDocRoot().getAsJsonObject("extensions");
        definitions = definitions == null ? null : definitions.getAsJsonObject(EXTENSION_NAME);
        JsonArray names = definitions == null ? null : definitions.getAsJsonArray("variants");
        GltfUtils.assertNotNull(names, EXTENSION_NAME + " doesn't define any variants");

        MaterialVariantControl control = new MaterialVariantControl(geometry.getMaterial());
        Map<Integer, Material> materials = new HashMap<>();
        Map<Integer, Mesh> meshes = new HashMap<>();
        materials.put(GltfUtils.getAsInteger(primitive, "material"), geometry.getMaterial());
        for (JsonElement element : mappings) {
            JsonObject mapping = element.getAsJsonObject();
            int materialIndex = GltfUtils.getAsInt(mapping, "material variant", "material");
            Material material = materials.get(materialIndex);
            if (material == null) {
                // The material can transform the texture coordinates of this mesh, or need tangents.
                Mesh mesh = GltfUtils.copyTextureCoordinates(originalMesh);
                loader.addToCache("mesh", 0, mesh, 1);
                material = loader.readMaterial(new Geometry(null, mesh), materialIndex, useVertexColors);
                loader.addToCache("mesh", 0, geometry.getMesh(), 1);
                materials.put(materialIndex, material);
                if (!GltfUtils.canShareMesh(mesh, geometry.getMesh())) {
                    meshes.put(materialIndex, mesh);
                }
            }
            JsonArray variants = mapping.getAsJsonArray("variants");
            GltfUtils.assertNotNull(variants, "No variants defined for a material variant");
            for (JsonElement variant : variants) {
                int index = variant.getAsInt();
                if (index < 0 || index >= names.size()) {
                    throw new AssetLoadException("There is no material variant " + index);
                }
                String name = GltfUtils.getAsString(names.get(index).getAsJsonObject(), "name");
                control.setVariant(name != null ? name : "variant" + index, material, meshes.get(materialIndex));
            }
        }
        geometry.addControl(control);
    }
}
