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
package com.jme3.scene.control;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Spatial;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Switches a geometry between several materials, for example the colors in which
 * a product is available. The glTF loader adds it to the geometries of models that
 * contain material variants.
 *
 * <p>Usually, all geometries of a model are switched together:
 * <pre>
 * Set&lt;String&gt; names = MaterialVariantControl.findVariants(model);
 * MaterialVariantControl.selectVariant(model, "blue");
 * </pre>
 */
public class MaterialVariantControl extends AbstractControl {

    private Material defaultMaterial;
    private Map<String, Material> variants = new LinkedHashMap<>();
    /**
     * The meshes of variants which don't use the default mesh
     */
    private Map<String, Mesh> meshes = new HashMap<>();
    /**
     * null if no variant has a mesh of its own
     */
    private Mesh defaultMesh;
    private String selected;

    /**
     * For serialization only. Do not use.
     */
    protected MaterialVariantControl() {
    }

    /**
     * Creates a control without variants.
     *
     * @param defaultMaterial the material to use if no variant is selected, or if the selected variant is
     *     unknown (not null)
     */
    public MaterialVariantControl(Material defaultMaterial) {
        if (defaultMaterial == null) {
            throw new IllegalArgumentException("The default material cannot be null");
        }
        this.defaultMaterial = defaultMaterial;
    }

    /**
     * Finds the names of all variants in a model.
     *
     * @param model the model (not null)
     * @return a new set with the names, in the order in which they are found
     */
    public static Set<String> findVariants(Spatial model) {
        Set<String> names = new LinkedHashSet<>();
        model.depthFirstTraversal(spatial -> {
            MaterialVariantControl control = spatial.getControl(MaterialVariantControl.class);
            if (control != null) {
                names.addAll(control.variants.keySet());
            }
        });
        return names;
    }

    /**
     * Selects a variant for all geometries of a model.
     *
     * @param model the model (not null)
     * @param name the name of the variant, or null for the default materials. Geometries that don't have this
     *     variant get their default material.
     */
    public static void selectVariant(Spatial model, String name) {
        model.depthFirstTraversal(spatial -> {
            MaterialVariantControl control = spatial.getControl(MaterialVariantControl.class);
            if (control != null) {
                control.selectVariant(name);
            }
        });
    }

    /**
     * Selects a variant for the controlled geometry. A geometry whose new material is transparent moves to
     * the transparent bucket, and leaves it when the new material is opaque.
     *
     * @param name the name of the variant, or null for the default material. The default material is also used
     *     if there is no variant with this name.
     */
    public void selectVariant(String name) {
        selected = name;
        Geometry geometry = (Geometry) spatial;
        if (geometry == null) {
            return;
        }
        Material material = variants.getOrDefault(name, defaultMaterial);

        // An instanced geometry reads the bucket when the material changes.
        BlendMode blendMode = material.getAdditionalRenderState().getBlendMode();
        if (blendMode == BlendMode.Alpha || blendMode == BlendMode.AlphaAdditive
                || blendMode == BlendMode.PremultAlpha) {
            geometry.setQueueBucket(Bucket.Transparent);
        } else if (geometry.getLocalQueueBucket() == Bucket.Transparent) {
            geometry.setQueueBucket(Bucket.Inherit);
        }
        geometry.setMaterial(material);

        if (!meshes.isEmpty()) {
            Mesh mesh = meshes.get(name);
            if (defaultMesh == null) {
                defaultMesh = geometry.getMesh();
            }
            geometry.setMesh(mesh != null ? mesh : defaultMesh);
        }
    }

    /**
     * @return the name that was last selected, or null for the default material
     */
    public String getSelectedVariant() {
        return selected;
    }

    /**
     * Adds or replaces a variant. This doesn't change the current material.
     *
     * @param name the name of the variant (not null)
     * @param material the material of the variant (not null)
     */
    public void setVariant(String name, Material material) {
        if (name == null || material == null) {
            throw new IllegalArgumentException("The name and the material of a variant cannot be null");
        }
        variants.put(name, material);
        meshes.remove(name);
    }

    /**
     * Adds or replaces a variant which also has a mesh of its own, for example with other texture coordinates. This
     * doesn't change the current material and mesh.
     *
     * @param name the name of the variant (not null)
     * @param material the material of the variant (not null)
     * @param mesh the mesh of the variant, or null to use the default mesh. That is the mesh of the geometry
     *     when a variant is selected for the first time.
     */
    public void setVariant(String name, Material material, Mesh mesh) {
        setVariant(name, material);
        if (mesh != null) {
            meshes.put(name, mesh);
        }
    }

    /**
     * @param name the name of a variant
     * @return the material of the variant, or null if there is no such variant
     */
    public Material getVariant(String name) {
        return variants.get(name);
    }

    /**
     * @return an unmodifiable view of the names of all variants of this geometry
     */
    public Set<String> getVariantNames() {
        return Collections.unmodifiableSet(variants.keySet());
    }

    /**
     * @return the material that is used if no variant is selected (not null)
     */
    public Material getDefaultMaterial() {
        return defaultMaterial;
    }

    @Override
    public void setSpatial(Spatial spatial) {
        if (spatial != null && !(spatial instanceof Geometry)) {
            throw new IllegalArgumentException("Material variants can only be added to a geometry");
        }
        super.setSpatial(spatial);
    }

    @Override
    protected void controlUpdate(float tpf) {
    }

    @Override
    protected void controlRender(RenderManager rm, ViewPort vp) {
    }

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        defaultMaterial = cloner.clone(defaultMaterial);
        Map<String, Material> clones = new LinkedHashMap<>();
        variants.forEach((name, material) -> clones.put(name, cloner.clone(material)));
        variants = clones;
        defaultMesh = cloner.clone(defaultMesh);
        Map<String, Mesh> meshClones = new HashMap<>();
        meshes.forEach((name, mesh) -> meshClones.put(name, cloner.clone(mesh)));
        meshes = meshClones;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(defaultMaterial, "defaultMaterial", null);
        capsule.write(variants.keySet().toArray(new String[0]), "variantNames", null);
        capsule.writeSavableArrayList(new ArrayList<>(variants.values()), "variantMaterials", null);
        capsule.write(selected, "selected", null);
        capsule.write(defaultMesh, "defaultMesh", null);
        capsule.write(meshes.keySet().toArray(new String[0]), "meshNames", null);
        capsule.writeSavableArrayList(new ArrayList<>(meshes.values()), "meshes", null);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        defaultMaterial = (Material) capsule.readSavable("defaultMaterial", null);
        String[] names = capsule.readStringArray("variantNames", new String[0]);
        List<Material> materials = capsule.readSavableArrayList("variantMaterials", new ArrayList<Material>());
        for (int i = 0; i < names.length; i++) {
            variants.put(names[i], materials.get(i));
        }
        selected = capsule.readString("selected", null);
        defaultMesh = (Mesh) capsule.readSavable("defaultMesh", null);
        names = capsule.readStringArray("meshNames", new String[0]);
        List<Mesh> savedMeshes = capsule.readSavableArrayList("meshes", new ArrayList<Mesh>());
        for (int i = 0; i < names.length; i++) {
            meshes.put(names[i], savedMeshes.get(i));
        }
    }
}
