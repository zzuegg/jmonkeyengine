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

import com.jme3.anim.AnimComposer;
import com.jme3.anim.tween.action.BlendableAction;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.light.Light;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.technique.OpaqueScene;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.control.MaterialVariantControl;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.system.JmeSystem;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests the glTF extensions for materials and nodes, using small models that are defined in the tests.
 */
public class GltfExtensionsTest {

    private static final String IMAGE = "data:image/png;base64,"
            + "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";

    /** Positions, normals and texture coordinates of a triangle. */
    private static final float[] TRIANGLE = {0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1};

    private AssetManager assetManager;

    @BeforeEach
    public void init() {
        assetManager = JmeSystem.newAssetManager(GltfExtensionsTest.class.getResource("/com/jme3/asset/Desktop.cfg"));
    }

    @AfterEach
    public void restoreFactories() {
        GltfLoader.unregisterMaterialFactory(ExtendedFactory.class);
    }

    private static class ExtendedFactory extends PBRLightingMaterialFactory {

        @Override
        public boolean accepts(AssetKey<?> assetKey, GltfMaterialData gltfMaterialData) {
            return true;
        }

        @Override
        protected String getMaterialDefPath() {
            return "gltf/extensions/ExtendedPbr.j3md";
        }
    }

    /**
     * The loader sets the parameters that the material definition declares, with the defaults of the specification.
     */
    @Test
    public void setsDeclaredParameters() {
        GltfLoader.registerMaterialFactoryFirst(new ExtendedFactory());
        Geometry geometry = getGeometries(loadMaterials("{\"doubleSided\":true,\"extensions\":{"
                + "\"KHR_materials_clearcoat\":{\"clearcoatFactor\":0.5,"
                + "\"clearcoatNormalTexture\":{\"index\":0}},"
                + "\"KHR_materials_transmission\":{\"transmissionFactor\":0.5},"
                + "\"KHR_materials_volume\":{\"thicknessFactor\":2,\"attenuationColor\":[0.5,0.25,1]},"
                + "\"KHR_materials_ior\":{}}}")).get(0);
        Material material = geometry.getMaterial();
        Assertions.assertEquals(0.5f, material.<Float>getParamValue("Clearcoat"));
        Assertions.assertEquals(0f, material.<Float>getParamValue("ClearcoatRoughness"));
        Assertions.assertNotNull(material.getTextureParam("ClearcoatNormalMap"));
        Assertions.assertEquals(1f, material.<Float>getParamValue("ClearcoatNormalScale"));
        Assertions.assertEquals(new ColorRGBA(0.5f, 0.25f, 1f, 1f), material.getParamValue("AttenuationColor"));
        Assertions.assertNull(material.getParam("AttenuationDistance"));
        Assertions.assertEquals(1.5f, material.<Float>getParamValue("Ior"));
        Assertions.assertNull(material.getParam("Transmission"));
        Assertions.assertNull(material.getParam("TwoSidedLighting"));
        Assertions.assertNotNull(geometry.getMesh().getBuffer(VertexBuffer.Type.Tangent));
    }

    /**
     * Only materials that let light through show the scene behind them. Opaque glass ignores alpha.
     */
    @Test
    public void setsUpGlass() {
        for (float factor : new float[]{0f, 0.5f}) {
            Geometry geometry = getGeometries(loadMaterials("{\"extensions\":{\"KHR_materials_transmission\":{"
                    + "\"transmissionFactor\":" + factor + "}}}")).get(0);
            boolean isGlass = factor > 0f;
            assertGlass(isGlass, geometry);
            Assertions.assertEquals(isGlass, geometry.getMaterial().getParam("IgnoreAlpha") != null);
        }
    }

    /**
     * Glass that starts without transmission is ready for the animation.
     */
    @Test
    public void animatesGlass() {
        Spatial scene = load("\"nodes\":[{\"children\":[1]},{\"mesh\":0}],\"materials\":[{\"extensions\":{"
                + "\"KHR_materials_transmission\":{}}}],\"meshes\":[{\"primitives\":[{\"material\":0,"
                + "\"attributes\":{\"POSITION\":0,\"NORMAL\":1}}]}]," + animation(
                        pointer(3, "/materials/0/extensions/KHR_materials_transmission/transmissionFactor")),
                KEYFRAMES, floats(TRIANGLE, KEYFRAME_VALUES));
        Geometry geometry = getGeometries(scene).get(0);
        assertGlass(true, geometry);
        Assertions.assertEquals(0f, geometry.getMaterial().<Float>getParamValue("Transmission"));
        play(scene, 0.5f);
        Assertions.assertEquals(2f, geometry.getMaterial().<Float>getParamValue("Transmission"));
    }

    private static void assertGlass(boolean isGlass, Geometry geometry) {
        Material material = geometry.getMaterial();
        Assertions.assertEquals(isGlass, material.getParam("Transmission") != null);
        Assertions.assertEquals(isGlass, material.getParam(OpaqueScene.USE_PARAM) != null);
        Assertions.assertEquals(isGlass ? BlendMode.PremultAlpha : BlendMode.Off,
                material.getAdditionalRenderState().getBlendMode());
        Assertions.assertEquals(isGlass ? Bucket.Transparent : Bucket.Inherit, geometry.getLocalQueueBucket());
    }

    /**
     * Textures that the material can't use are not loaded, and don't influence the mesh.
     */
    @Test
    public void skipsTexturesOfUndeclaredParameters() {
        GltfLoader.registerMaterialFactoryFirst(new ExtendedFactory());
        Geometry geometry = getGeometries(loadMaterials("{\"extensions\":{\"KHR_materials_sheen\":{"
                + "\"sheenColorTexture\":{\"index\":1,\"extensions\":{\"KHR_texture_transform\":{\"scale\":[2,2]}}}},"
                + "\"KHR_materials_anisotropy\":{\"anisotropyStrength\":1}}}")).get(0);
        VertexBuffer texCoord = geometry.getMesh().getBuffer(VertexBuffer.Type.TexCoord);
        Assertions.assertEquals(1f, texCoord.getElementComponent(1, 0));
        Assertions.assertNull(geometry.getMesh().getBuffer(VertexBuffer.Type.Tangent));
    }

    /**
     * Variants can be selected for a whole model, also after saving and cloning it.
     */
    @Test
    public void selectsMaterialVariants() {
        Spatial loaded = loadVariants("");
        Spatial saved = BinaryExporter.saveAndLoad(assetManager, loaded);
        for (Spatial model : Arrays.asList(loaded, saved, saved.clone())) {
            Assertions.assertEquals(new LinkedHashSet<>(Arrays.asList("red", "glass", "crimson")),
                    MaterialVariantControl.findVariants(model));
            Geometry geometry = getGeometries(model).get(0);
            assertMaterial("base", Bucket.Inherit, geometry);
            MaterialVariantControl.selectVariant(model, "glass");
            assertMaterial("glass", Bucket.Transparent, geometry);
            MaterialVariantControl.selectVariant(model, "crimson");
            assertMaterial("red", Bucket.Inherit, geometry);
            MaterialVariantControl.selectVariant(model, "unknown");
            assertMaterial("base", Bucket.Inherit, geometry);
        }
        // A clone doesn't share its materials
        Spatial clone = loaded.clone();
        MaterialVariantControl.selectVariant(loaded, "red");
        MaterialVariantControl.selectVariant(clone, "red");
        Assertions.assertNotSame(getGeometries(loaded).get(0).getMaterial(),
                getGeometries(clone).get(0).getMaterial());
    }

    private static void assertMaterial(String name, Bucket bucket, Geometry geometry) {
        Assertions.assertEquals(name, geometry.getMaterial().getName());
        Assertions.assertEquals(bucket, geometry.getLocalQueueBucket());
    }

    private Spatial loadVariants(String nodeContent) {
        return load("\"extensionsRequired\":[\"KHR_materials_variants\"],"
                + "\"nodes\":[{\"mesh\":0" + nodeContent + "}],"
                + "\"extensions\":{\"KHR_materials_variants\":{\"variants\":[{\"name\":\"red\"},"
                + "{\"name\":\"glass\"},{\"name\":\"crimson\"}]}},"
                + "\"materials\":[{\"name\":\"base\"},{\"name\":\"red\"},{\"name\":\"glass\","
                + "\"extensions\":{\"KHR_materials_transmission\":{\"transmissionFactor\":1}}}],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0},\"material\":0,"
                + "\"extensions\":{\"KHR_materials_variants\":{\"mappings\":["
                + "{\"material\":1,\"variants\":[0,2]},{\"material\":2,\"variants\":[1]}]}}}]}]",
                accessor(0, 3, "VEC3") + "," + accessor(96, 3, "VEC3") + ",{\"bufferView\":0,\"byteOffset\":132,"
                + "\"componentType\":5122,\"normalized\":true,\"count\":3,\"type\":\"VEC4\"}",
                floats(TRIANGLE, 5, 0, 0, 6, 0, 0, 7, 0, 0, shorts(0, 23170), shorts(0, 23170), shorts(0, 32767),
                        shorts(0, 0), shorts(0, 0), shorts(0, 32767)));
    }

    /**
     * Two shorts, as a float with the same bits.
     */
    private static float shorts(int first, int second) {
        return Float.intBitsToFloat(first & 0xffff | second << 16);
    }

    private static final String INSTANCING = ",\"translation\":[0,1,0],\"extensions\":{\"EXT_mesh_gpu_instancing\":"
            + "{\"attributes\":{\"TRANSLATION\":1,\"ROTATION\":2,\"_ID\":1}}}";

    /**
     * Each instance has its own transform. All of them share a mesh and a material.
     */
    @Test
    public void createsInstances() {
        InstancedNode node = findInstancedNode(loadVariants(INSTANCING));
        List<Geometry> geometries = getGeometries(node);
        Assertions.assertEquals(3, geometries.size());
        for (int i = 0; i < 3; i++) {
            Geometry geometry = geometries.get(i);
            Assertions.assertTrue(geometry.isGrouped());
            Assertions.assertEquals(new Vector3f(5 + i, 1, 0), geometry.getWorldTranslation());
            Assertions.assertSame(geometries.get(0).getMesh(), geometry.getMesh());
            Assertions.assertSame(geometries.get(0).getMaterial(), geometry.getMaterial());
        }
        Quaternion quarterTurn = new Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_Y);
        Assertions.assertTrue(quarterTurn.isSimilar(geometries.get(0).getWorldRotation(), 1e-3f));
        Assertions.assertTrue(Quaternion.IDENTITY.isSimilar(geometries.get(2).getWorldRotation(), 1e-3f));
        Assertions.assertEquals(1, countInstancedGeometries(node));
    }

    /**
     * Selecting a variant keeps the instances together.
     */
    @Test
    public void selectsVariantsOfInstances() {
        InstancedNode node = findInstancedNode(loadVariants(INSTANCING));
        MaterialVariantControl.selectVariant(node, "red");
        Assertions.assertEquals(1, countInstancedGeometries(node));
        Assertions.assertEquals("red", getGeometries(node).get(1).getMaterial().getName());
        MaterialVariantControl.selectVariant(node, "glass");
        Assertions.assertEquals(1, countInstancedGeometries(node));
        for (Spatial child : node.getChildren()) {
            if (child instanceof InstancedGeometry) {
                Assertions.assertEquals(Bucket.Transparent, child.getLocalQueueBucket());
            }
        }
    }

    /**
     * A variant can transform its texture coordinates without changing those of the default material.
     */
    @Test
    public void transformsTextureOfVariant() {
        String texture = "\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0";
        Spatial loaded = load("\"nodes\":[{\"mesh\":0}],\"materials\":[{" + texture + "}}},{" + texture
                + ",\"extensions\":{\"KHR_texture_transform\":{\"offset\":[0.5,0.25]}}}}}],"
                + "\"images\":[{\"uri\":\"" + IMAGE + "\"}],\"textures\":[{\"source\":0}],"
                + "\"extensions\":{\"KHR_materials_variants\":{\"variants\":[{\"name\":\"moved\"}]}},"
                + "\"meshes\":[{\"primitives\":[{\"material\":0,"
                + "\"attributes\":{\"POSITION\":0,\"NORMAL\":1,\"TEXCOORD_0\":2},"
                + "\"extensions\":{\"KHR_materials_variants\":{\"mappings\":[{\"material\":1,\"variants\":[0]}]}}}]}]",
                accessor(0, 3, "VEC3") + "," + accessor(36, 3, "VEC3") + "," + accessor(72, 3, "VEC2"),
                floats(TRIANGLE));
        float u = getFirstU(loaded);
        Spatial saved = BinaryExporter.saveAndLoad(assetManager, loaded);
        for (Spatial model : Arrays.asList(loaded, saved, saved.clone())) {
            Assertions.assertEquals(u, getFirstU(model));
            MaterialVariantControl.selectVariant(model, "moved");
            Assertions.assertEquals(u + 0.5f, getFirstU(model), 1e-6f);
            MaterialVariantControl.selectVariant(model, null);
            Assertions.assertEquals(u, getFirstU(model));
        }
    }

    private static final String MOVED =
            ",\"extensions\":{\"KHR_texture_transform\":{\"offset\":[0.5,0.25],\"scale\":[2,2]}}";

    /**
     * Loads a mesh with 2 sets of texture coordinates. The second one contains the values of the positions.
     */
    private Geometry loadTextures(String material, String... channels) {
        Spatial model = load("\"nodes\":[{\"children\":[1]},{\"mesh\":0}],\"materials\":[" + material + "],"
                + "\"images\":[{\"uri\":\"" + IMAGE + "\"}],\"textures\":[{\"source\":0}],"
                + "\"meshes\":[{\"primitives\":[{\"material\":0,\"attributes\":{\"POSITION\":0,\"NORMAL\":1,"
                + "\"TEXCOORD_0\":6,\"TEXCOORD_1\":7}}]}]" + (channels.length == 0 ? "" : "," + animation(channels)),
                KEYFRAMES + "," + accessor(72, 3, "VEC2") + "," + accessor(0, 3, "VEC2") + ","
                        + accessor(112, 2, "VEC2"),
                floats(TRIANGLE, KEYFRAME_VALUES));
        if (channels.length > 0) {
            play(model, 0.5f);
        }
        return getGeometries(model).get(0);
    }

    /**
     * The mesh gets the transform of the base color if the textures have different places on it. The others are
     * relative to it.
     */
    @Test
    public void setsTextureTransforms() {
        Geometry geometry = loadTextures("{\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0" + MOVED
                + "}},\"emissiveTexture\":{\"index\":0,\"texCoord\":1},\"occlusionTexture\":{\"index\":0,"
                + "\"texCoord\":1},\"normalTexture\":{\"index\":0}}");
        Material material = geometry.getMaterial();
        Assertions.assertEquals(2f * TRIANGLE[18] + 0.5f, getFirstU(geometry));
        Assertions.assertEquals(true, material.getParamValue("UseTextureTransforms"));
        Assertions.assertNull(material.getParam("BaseColorMapTransform"));
        assertMatrix(new Matrix3f(0.5f, 0f, -0.25f, 0f, 0.5f, -0.125f, 0f, 0f, 1f), geometry, "NormalMapTransform");
        Assertions.assertNull(material.getParam("BaseColorMapTexCoord"));
        Assertions.assertNull(material.getParam("EmissiveMapTransform"));
        Assertions.assertEquals(1, material.<Integer>getParamValue("EmissiveMapTexCoord"));
        Assertions.assertEquals(true, material.getParamValue("SeparateTexCoord"));
    }

    /**
     * Drawing is faster without transforms in the material, so they are avoided.
     */
    @Test
    public void transformsMeshIfPossible() {
        String texture = "\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0";
        Geometry same = loadTextures("{" + texture + MOVED + "}},\"emissiveTexture\":{\"index\":0" + MOVED + "}}");
        Geometry occlusion = loadTextures("{" + texture + MOVED
                + "}},\"occlusionTexture\":{\"index\":0,\"texCoord\":1}}");
        for (Geometry geometry : Arrays.asList(same, occlusion)) {
            Assertions.assertEquals(2f * TRIANGLE[18] + 0.5f, getFirstU(geometry));
            Assertions.assertNull(geometry.getMaterial().getParam("UseTextureTransforms"));
            Assertions.assertNull(geometry.getMaterial().getParam("BaseColorMapTransform"));
            Assertions.assertEquals(geometry == occlusion, geometry.getMaterial().getParam("SeparateTexCoord") != null);
        }
        Geometry second = loadTextures("{" + texture + ",\"texCoord\":1}},"
                + "\"extensions\":{\"KHR_materials_unlit\":{}}}");
        FloatBuffer data = second.getMesh().getFloatBuffer(VertexBuffer.Type.TexCoord);
        for (int i = 0; i < 6; i++) {
            Assertions.assertEquals(TRIANGLE[i], data.get(i));
        }
    }

    /**
     * Tangents belong to the texture coordinates of the normal map.
     */
    @Test
    public void generatesTangentsForNormalMap() {
        Geometry geometry = loadTextures("{\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0}},"
                + "\"normalTexture\":{\"index\":0,\"extensions\":{\"KHR_texture_transform\":{\"rotation\":"
                + FastMath.HALF_PI + "}}}}");
        Geometry plain = loadTextures("{\"normalTexture\":{\"index\":0}}");
        FloatBuffer rotated = geometry.getMesh().getFloatBuffer(VertexBuffer.Type.Tangent);
        FloatBuffer original = plain.getMesh().getFloatBuffer(VertexBuffer.Type.Tangent);
        float dot = rotated.get(0) * original.get(0) + rotated.get(1) * original.get(1)
                + rotated.get(2) * original.get(2);
        Assertions.assertEquals(0f, dot, 1e-5f);
        Assertions.assertEquals(getFirstU(plain), getFirstU(geometry));
    }

    /**
     * Offset, rotation and scale can have different keyframes, or keep the value of the material.
     */
    @Test
    public void animatesTextureTransforms() {
        String transform = "/extensions/KHR_texture_transform/";
        String coat = "/materials/0/extensions/KHR_materials_clearcoat/clearcoatTexture" + transform;
        String material = "{\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0" + MOVED + "}},"
                + "\"extensions\":{\"KHR_materials_clearcoat\":{\"clearcoatTexture\":{\"index\":0" + MOVED
                + "}}}}";
        Geometry geometry = loadTextures(material,
                pointer(3, "/materials/0/pbrMetallicRoughness/baseColorTexture" + transform + "rotation"),
                pointer(6, coat + "offset"),
                pointer(6, coat + "scale"),
                pointer(7, coat + "rotation"));
        Assertions.assertEquals(TRIANGLE[18], getFirstU(geometry));
        // One track of the coat has steps, so its transform is sampled. The rotation is 2 and the vectors are (2, 2.5) in the middle.
        float sin = 2f * FastMath.sin(2f);
        float cos = 2f * FastMath.cos(2f);
        assertMatrix(new Matrix3f(cos, sin, 0.5f, -sin, cos, 0.25f, 0f, 0f, 1f), geometry, "BaseColorMapTransform");
        assertMatrix(new Matrix3f(2f, 0f, 2f, 0f, 2.5f, 2.5f, 0f, 0f, 1f), geometry, "ClearcoatMapTransform");
    }

    private static void assertMatrix(Matrix3f expected, Geometry geometry, String param) {
        Matrix3f actual = geometry.getMaterial().getParamValue(param);
        for (int i = 0; i < 9; i++) {
            Assertions.assertEquals(expected.get(i / 3, i % 3), actual.get(i / 3, i % 3), 1e-5f);
        }
    }

    private static float getFirstU(Spatial model) {
        return getGeometries(model).get(0).getMesh().getFloatBuffer(VertexBuffer.Type.TexCoord).get(0);
    }

    /**
     * Geometries whose material doesn't support instancing are copied.
     */
    @Test
    public void copiesGeometriesWithoutInstancingSupport() {
        GltfLoader.registerMaterialFactoryFirst(new ExtendedFactory());
        InstancedNode node = findInstancedNode(loadVariants(INSTANCING));
        Assertions.assertEquals(3, getGeometries(node).size());
        Assertions.assertEquals(0, countInstancedGeometries(node));
    }

    private static InstancedNode findInstancedNode(Spatial model) {
        InstancedNode[] result = new InstancedNode[1];
        model.depthFirstTraversal(spatial -> {
            if (spatial instanceof InstancedNode) {
                result[0] = (InstancedNode) spatial;
            }
        });
        return result[0];
    }

    private static int countInstancedGeometries(Node node) {
        int count = 0;
        for (Spatial child : node.getChildren()) {
            if (child instanceof InstancedGeometry) {
                count++;
            }
        }
        return count;
    }

    @Test
    public void hidesInvisibleNodes() {
        Node scene = (Node) load("\"extensionsRequired\":[\"KHR_node_visibility\"],\"nodes\":["
                + "{\"children\":[1,2]},{\"name\":\"hidden\",\"extensions\":{\"KHR_node_visibility\":"
                + "{\"visible\":false}}},{\"name\":\"shown\",\"extensions\":{\"KHR_node_visibility\":{}}}]",
                accessor(0, 3, "VEC3"), floats(TRIANGLE));
        Assertions.assertEquals(Spatial.CullHint.Always, scene.getChild("hidden").getCullHint());
        Assertions.assertNotEquals(Spatial.CullHint.Always, scene.getChild("shown").getCullHint());
    }

    /**
     * Two meshes share the animated material. The color keeps its alpha, and unknown properties are skipped.
     */
    @Test
    public void animatesMaterials() {
        Spatial scene = load("\"nodes\":[{\"children\":[1,2]},{\"mesh\":0},{\"mesh\":1}],\"materials\":[{},{"
                + "\"pbrMetallicRoughness\":{\"baseColorFactor\":[1,1,1,0.5]}}],"
                + "\"meshes\":[{\"primitives\":[{\"material\":1,\"attributes\":{\"POSITION\":0}},{\"material\":0,"
                + "\"attributes\":{\"POSITION\":0}}]},{\"primitives\":[{\"material\":1,\"attributes\":"
                + "{\"POSITION\":0,\"NORMAL\":1}}]}]," + animation(
                        pointer(4, "/materials/1/emissiveFactor"),
                        pointer(3, "/materials/1/pbrMetallicRoughness/roughnessFactor"),
                        pointer(3, "/materials/1/unknownFactor"),
                        pointer(4, "/nodes/1/translation")),
                KEYFRAMES, floats(TRIANGLE, KEYFRAME_VALUES));
        play(scene, 0.5f);
        List<Geometry> geometries = getGeometries(scene);
        Assertions.assertEquals(3, geometries.size());
        for (Geometry geometry : geometries) {
            boolean animated = geometry.getName() == null || !geometry.getName().endsWith("_1");
            Material material = geometry.getMaterial();
            Assertions.assertEquals(animated ? 2f : 1f, material.<Float>getParamValue("Roughness"));
            Assertions.assertEquals(animated ? new ColorRGBA(2f, 3f, 4f, 1f) : ColorRGBA.Black,
                    material.getParamValue("Emissive"));
        }
        Assertions.assertEquals(new Vector3f(2f, 3f, 4f), geometries.get(0).getWorldTranslation());
    }

    /**
     * Lights of the engine have no intensity, so it is combined with the color.
     */
    @Test
    public void animatesLights() {
        String start = "\"nodes\":[{\"children\":[1]},{\"extensions\":{\"KHR_lights_punctual\":{\"light\":0}}}],"
                + "\"extensions\":{\"KHR_lights_punctual\":{\"lights\":[{\"type\":\"point\",\"color\":[0,0.5,1],"
                + "\"intensity\":0}]}},";
        String light = "/extensions/KHR_lights_punctual/lights/0/";
        PointLight first = loadLight(start + animation(pointer(3, light + "intensity")));
        assertColor(0f, 0.5f * 2f, 2f, first);
        Assertions.assertTrue(first.getRadius() > 1f);

        PointLight second = loadLight(start + animation(pointer(3, light + "intensity"), pointer(4, light + "color"),
                pointer(3, light + "range")));
        assertColor(2f * 2f, 3f * 2f, 4f * 2f, second);
        Assertions.assertEquals(2f, second.getRadius(), 1e-5f);

        PointLight hidden = loadLight(start + animation(pointer(5, "/nodes/1/extensions/KHR_node_visibility/visible")));
        Assertions.assertFalse(hidden.isEnabled());
    }

    private PointLight loadLight(String content) {
        Spatial scene = load(content, KEYFRAMES, floats(TRIANGLE, KEYFRAME_VALUES));
        play(scene, 0.5f);
        List<Light> lights = new ArrayList<>();
        scene.depthFirstTraversal(spatial -> spatial.getLocalLightList().forEach(lights::add));
        Assertions.assertEquals(1, lights.size());
        return (PointLight) lights.get(0);
    }

    private static void assertColor(float red, float green, float blue, Light light) {
        float scale = LightsPunctualExtensionLoader.toCompatIntensity(1f);
        Assertions.assertEquals(red * scale, light.getColor().r, 1e-6f);
        Assertions.assertEquals(green * scale, light.getColor().g, 1e-6f);
        Assertions.assertEquals(blue * scale, light.getColor().b, 1e-6f);
    }

    /** 2 keyframe times, 2 numbers, 2 vectors, and 2 zeros */
    private static final float[] KEYFRAME_VALUES = {0, 1, 1, 3, 1, 2, 3, 3, 4, 5, 0, 0};

    private static final String KEYFRAMES = accessor(0, 3, "VEC3") + "," + accessor(36, 3, "VEC3") + ","
            + accessor(96, 2, "SCALAR") + "," + accessor(104, 2, "SCALAR") + "," + accessor(112, 2, "VEC3") + ","
            + accessor(136, 2, "SCALAR");

    private static String animation(String... channels) {
        return "\"extensionsUsed\":[\"KHR_animation_pointer\"],\"animations\":[{\"name\":\"move\",\"samplers\":["
                + "{},{},{},{\"input\":2,\"output\":3},{\"input\":2,\"output\":4},{\"input\":2,\"output\":5},"
                + "{\"input\":2,\"output\":8},{\"input\":2,\"output\":5,"
                + "\"interpolation\":\"STEP\"}],"
                + "\"channels\":[" + String.join(",", channels) + "]}]";
    }

    private static String pointer(int sampler, String pointer) {
        return "{\"sampler\":" + sampler + ",\"target\":{\"path\":\"pointer\",\"extensions\":"
                + "{\"KHR_animation_pointer\":{\"pointer\":\"" + pointer + "\"}}}}";
    }

    private static void play(Spatial scene, float time) {
        int[] composers = {0};
        scene.depthFirstTraversal(spatial -> {
            AnimComposer composer = spatial.getControl(AnimComposer.class);
            if (composer != null) {
                ((BlendableAction) composer.setCurrentAction("move")).setTransitionLength(0);
                composers[0]++;
            }
        });
        Assertions.assertEquals(1, composers[0]);
        scene.updateLogicalState(time);
        scene.updateLogicalState(0f);
        scene.updateGeometricState();
    }

    private Spatial loadMaterials(String material) {
        return load("\"nodes\":[{\"mesh\":0}],\"materials\":[" + material + "],"
                + "\"images\":[{\"uri\":\"" + IMAGE + "\"},{\"uri\":\"missing.png\"}],"
                + "\"textures\":[{\"source\":0},{\"source\":1}],\"meshes\":[{\"primitives\":[{\"material\":0,"
                + "\"attributes\":{\"POSITION\":0,\"NORMAL\":1,\"TEXCOORD_0\":2}}]}]",
                accessor(0, 3, "VEC3") + "," + accessor(36, 3, "VEC3") + "," + accessor(72, 3, "VEC2"),
                floats(TRIANGLE));
    }

    private static String accessor(int byteOffset, int count, String type) {
        return "{\"bufferView\":0,\"componentType\":5126,\"byteOffset\":" + byteOffset + ",\"count\":" + count
                + ",\"type\":\"" + type + "\"}";
    }

    private static byte[] floats(float[] start, float... rest) {
        ByteBuffer bytes = ByteBuffer.allocate((start.length + rest.length) * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float[] values : new float[][]{start, rest}) {
            for (float value : values) {
                bytes.putInt(Float.floatToRawIntBits(value));
            }
        }
        return bytes.array();
    }

    private Spatial load(String content, String accessors, byte[] data) {
        String json = "{\"asset\":{\"version\":\"2.0\"},\"scene\":0,\"scenes\":[{\"nodes\":[0]}]," + content
                + ",\"accessors\":[" + accessors + "],\"bufferViews\":[{\"buffer\":0,\"byteLength\":" + data.length
                + "}],\"buffers\":[{\"byteLength\":" + data.length + ",\"uri\":\"data:application/octet-stream;base64,"
                + Base64.getEncoder().encodeToString(data) + "\"}]}";
        return (Spatial) assetManager.loadAssetFromStream(new GltfModelKey("test.gltf"),
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }

    private static List<Geometry> getGeometries(Spatial scene) {
        List<Geometry> geometries = new ArrayList<>();
        scene.depthFirstTraversal(spatial -> {
            if (spatial instanceof Geometry && !(spatial instanceof InstancedGeometry)) {
                geometries.add((Geometry) spatial);
            }
        });
        return geometries;
    }
}
