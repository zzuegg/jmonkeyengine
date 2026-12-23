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
import com.jme3.material.RenderState;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.plugins.json.JsonElement;
import com.jme3.plugins.json.JsonObject;
import com.jme3.renderer.framegraph.technique.OpaqueScene;
import com.jme3.shader.VarType;
import com.jme3.texture.image.ColorSpace;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import static com.jme3.scene.plugins.gltf.GltfMaterialData.MATERIAL_EXTENSION_PARAM_PREFIX;

/**
 * Loads the glTF extensions that add properties to the metallic-roughness material: clearcoat, transmission,
 * index of refraction, volume, specular, sheen, anisotropy, iridescence, dispersion, diffuse transmission and
 * retroreflection.
 *
 * <p>All values are stored in the {@link GltfMaterialData}, with the default from the specification if the file
 * doesn't set them. {@link PBRLightingMaterialFactory} passes them on to the material parameters that the
 * material definition declares, and ignores the others. Textures are only loaded if they are used.
 * Materials with transmission are drawn in the transparent bucket.
 */
public class PBRMaterialExtensionLoader implements ExtensionLoader {

    private static final Logger logger = Logger.getLogger(PBRMaterialExtensionLoader.class.getName());

    static final String TRANSMISSION = "Transmission";

    private static final Map<String, List<Property>> EXTENSIONS = new LinkedHashMap<>();

    static {
        EXTENSIONS.put("KHR_materials_clearcoat", Arrays.asList(
                number("clearcoatFactor", "Clearcoat", 0f),
                texture("clearcoatTexture", "ClearcoatMap"),
                number("clearcoatRoughnessFactor", "ClearcoatRoughness", 0f),
                texture("clearcoatRoughnessTexture", "ClearcoatRoughnessMap"),
                new Property(Kind.NormalTexture, "clearcoatNormalTexture", "ClearcoatNormalMap", null),
                new Property(Kind.NormalScale, "clearcoatNormalTexture", "ClearcoatNormalScale", 1f)));
        EXTENSIONS.put("KHR_materials_transmission", Arrays.asList(
                number("transmissionFactor", TRANSMISSION, 0f),
                texture("transmissionTexture", "TransmissionMap")));
        EXTENSIONS.put("KHR_materials_ior", Arrays.asList(
                number("ior", "Ior", 1.5f)));
        EXTENSIONS.put("KHR_materials_volume", Arrays.asList(
                number("thicknessFactor", "Thickness", 0f),
                texture("thicknessTexture", "ThicknessMap"),
                // The default is infinite. The parameter is not set then.
                number("attenuationDistance", "AttenuationDistance", null),
                color("attenuationColor", "AttenuationColor", ColorRGBA.White)));
        EXTENSIONS.put("KHR_materials_specular", Arrays.asList(
                number("specularFactor", "SpecularFactor", 1f),
                texture("specularTexture", "SpecularFactorMap"),
                color("specularColorFactor", "SpecularColor", ColorRGBA.White),
                colorTexture("specularColorTexture", "SpecularColorMap")));
        EXTENSIONS.put("KHR_materials_sheen", Arrays.asList(
                color("sheenColorFactor", "SheenColor", ColorRGBA.Black),
                colorTexture("sheenColorTexture", "SheenColorMap"),
                number("sheenRoughnessFactor", "SheenRoughness", 0f),
                texture("sheenRoughnessTexture", "SheenRoughnessMap")));
        EXTENSIONS.put("KHR_materials_anisotropy", Arrays.asList(
                new Property(Kind.TangentNumber, "anisotropyStrength", "AnisotropyStrength", 0f),
                number("anisotropyRotation", "AnisotropyRotation", 0f),
                texture("anisotropyTexture", "AnisotropyMap")));
        EXTENSIONS.put("KHR_materials_iridescence", Arrays.asList(
                number("iridescenceFactor", "Iridescence", 0f),
                texture("iridescenceTexture", "IridescenceMap"),
                number("iridescenceIor", "IridescenceIor", 1.3f),
                number("iridescenceThicknessMinimum", "IridescenceThicknessMin", 100f),
                number("iridescenceThicknessMaximum", "IridescenceThicknessMax", 400f),
                texture("iridescenceThicknessTexture", "IridescenceThicknessMap")));
        EXTENSIONS.put("KHR_materials_dispersion", Arrays.asList(
                number("dispersion", "Dispersion", 0f)));
        EXTENSIONS.put("KHR_materials_diffuse_transmission", Arrays.asList(
                number("diffuseTransmissionFactor", "DiffuseTransmission", 0f),
                texture("diffuseTransmissionTexture", "DiffuseTransmissionMap"),
                color("diffuseTransmissionColorFactor", "DiffuseTransmissionColor", ColorRGBA.White),
                colorTexture("diffuseTransmissionColorTexture", "DiffuseTransmissionColorMap")));
        EXTENSIONS.put("KHR_materials_retroreflection", Arrays.asList(
                number("retroreflectionFactor", "Retroreflection", 0f),
                texture("retroreflectionTexture", "RetroreflectionMap")));
    }

    private enum Kind {
        Number(VarType.Float), Color(VarType.Vector4), Texture(VarType.Texture2D), ColorTexture(VarType.Texture2D),
        /**
         * A number that has no effect without tangents.
         */
        TangentNumber(VarType.Float),
        NormalTexture(VarType.Texture2D),
        /**
         * The scale of the normal texture with the same name.
         */
        NormalScale(VarType.Float);

        private final VarType type;

        Kind(VarType type) {
            this.type = type;
        }
    }

    private static final class Property {

        private final Kind kind;
        private final String gltfName;
        private final String materialParam;
        private final Object defaultValue;

        Property(Kind kind, String gltfName, String materialParam, Object defaultValue) {
            this.kind = kind;
            this.gltfName = gltfName;
            this.materialParam = materialParam;
            this.defaultValue = defaultValue;
        }

        String getDataName(String extensionName) {
            String name = MATERIAL_EXTENSION_PARAM_PREFIX + extensionName + "." + gltfName;
            return kind == Kind.NormalScale ? name + "Info.scale" : name;
        }
    }

    private static Property number(String gltfName, String materialParam, Float defaultValue) {
        return new Property(Kind.Number, gltfName, materialParam, defaultValue);
    }

    private static Property color(String gltfName, String materialParam, ColorRGBA defaultValue) {
        return new Property(Kind.Color, gltfName, materialParam, defaultValue);
    }

    private static Property texture(String gltfName, String materialParam) {
        return new Property(Kind.Texture, gltfName, materialParam, null);
    }

    private static Property colorTexture(String gltfName, String materialParam) {
        return new Property(Kind.ColorTexture, gltfName, materialParam, null);
    }

    private String extensionName;

    /**
     * Creates a loader for the extension that it is registered for.
     */
    public PBRMaterialExtensionLoader() {
    }

    /**
     * @return the names of all extensions that this class can load
     */
    static Set<String> getExtensionNames() {
        return Collections.unmodifiableSet(EXTENSIONS.keySet());
    }

    void setExtensionName(String extensionName) {
        this.extensionName = extensionName;
    }

    @Override
    public Object handleExtension(GltfLoader loader, String parentName, JsonElement parent, JsonElement extension,
            Object input) throws IOException {
        List<Property> properties = EXTENSIONS.get(extensionName);
        if (properties == null || !(input instanceof GltfMaterialData)) {
            // The deprecated material adapters don't support these extensions.
            logger.log(Level.WARNING, "{0} is ignored", extensionName);
            return input;
        }
        GltfMaterialData data = (GltfMaterialData) input;
        data.addGltfExtension(extensionName);
        JsonObject json = extension.getAsJsonObject();
        for (Property property : properties) {
            data.setGltfParam(property.getDataName(extensionName), readValue(loader, json, property, data));
        }
        return data;
    }

    private Object readValue(GltfLoader loader, JsonObject json, Property property, GltfMaterialData data)
            throws IOException {
        String name = property.gltfName;
        Object value;
        switch (property.kind) {
            case Number:
                value = GltfUtils.getAsFloat(json, name);
                break;
            case TangentNumber:
                Float number = GltfUtils.getAsFloat(json, name);
                return number == null ? property.defaultValue : (GltfMaterialData.LazyValue) () -> {
                    loader.requireTangents();
                    return number;
                };
            case Color:
                ColorRGBA color = GltfUtils.getAsColor(json, name);
                // Materials may modify their colors, so the default is copied.
                return color != null ? color : ((ColorRGBA) property.defaultValue).clone();
            case NormalScale:
                JsonObject info = json.getAsJsonObject(name);
                if (info == null) {
                    return null;
                }
                value = GltfUtils.getAsFloat(info, "scale");
                break;
            default:
                JsonObject texture = json.getAsJsonObject(name);
                boolean isNormalMap = property.kind == Kind.NormalTexture;
                ColorSpace colorSpace = property.kind == Kind.ColorTexture ? ColorSpace.sRGB : ColorSpace.Linear;
                String dataName = property.getDataName(extensionName);
                return texture == null ? null : (GltfMaterialData.LazyValue) () -> {
                    if (isNormalMap) {
                        loader.requireTangents();
                    }
                    return loader.readTexture(texture, colorSpace, data, dataName);
                };
        }
        return value != null ? value : property.defaultValue;
    }

    /**
     * Finds the material parameter of a number or color.
     *
     * @param path the path of the property in the extension, such as "clearcoatNormalTexture/scale"
     * @return the name of the parameter, or null if the property is unknown
     */
    static String getMaterialParam(String extensionName, String path) {
        for (Property property : EXTENSIONS.getOrDefault(extensionName, Collections.emptyList())) {
            boolean isNumber = property.kind.type == VarType.Float || property.kind.type == VarType.Vector4;
            String name = property.kind == Kind.NormalScale ? property.gltfName + "/scale" : property.gltfName;
            if (isNumber && name.equals(path)) {
                return property.materialParam;
            }
        }
        return null;
    }

    /**
     * Finds the material parameter of a texture.
     *
     * @param name the name of the texture in the extension, such as "clearcoatNormalTexture"
     * @return the name of the parameter, or null if the texture is unknown
     */
    static String getTextureParam(String extensionName, String name) {
        for (Property property : EXTENSIONS.getOrDefault(extensionName, Collections.emptyList())) {
            if (property.kind.type == VarType.Texture2D && property.gltfName.equals(name)) {
                return property.materialParam;
            }
        }
        return null;
    }

    /**
     * Sets the material parameters for the extensions of a glTF material. Skips parameters that the material
     * definition doesn't declare.
     */
    static void applyTo(Material material, GltfMaterialData data) {
        for (Map.Entry<String, List<Property>> extension : EXTENSIONS.entrySet()) {
            if (!data.hasGltfExtension(extension.getKey())) {
                continue;
            }
            for (Property property : extension.getValue()) {
                MatParam declared = material.getMaterialDef().getMaterialParam(property.materialParam);
                if (declared == null || declared.getVarType() != property.kind.type) {
                    continue;
                }
                Object value = data.getGltfParam(property.getDataName(extension.getKey()));
                if (value != null) {
                    TextureTransform.use(data, property.getDataName(extension.getKey()), property.materialParam);
                    material.setParam(property.materialParam, value);
                }
            }
        }
        MatParam transmission = material.getParam(TRANSMISSION);
        if (transmission != null && transmission.getVarType() == VarType.Float) {
            if ((Float) transmission.getValue() > 0f) {
                setUpGlass(material);
            } else {
                // The shaders expect the blend mode of glass if the parameter is set.
                material.clearParam(TRANSMISSION);
            }
        }
    }

    /**
     * Lets a material with transmission show what is behind it: a frame graph gives it a picture of that, and
     * without a frame graph it is blended. Its geometries belong in the transparent bucket.
     */
    static void setUpGlass(Material material) {
        RenderState state = material.getAdditionalRenderState();
        if (state.getBlendMode() == BlendMode.Off && material.getParam("AlphaDiscardThreshold") == null) {
            // Opaque materials ignore alpha, but glass is blended.
            if (material.getMaterialDef().getMaterialParam("IgnoreAlpha") != null) {
                material.setBoolean("IgnoreAlpha", true);
            } else if (material.getParamValue("BaseColor") instanceof ColorRGBA) {
                ColorRGBA color = material.<ColorRGBA>getParamValue("BaseColor").clone();
                color.a = 1f;
                material.setColor("BaseColor", color);
            }
        }
        if (material.getParam(TRANSMISSION) == null) {
            material.setFloat(TRANSMISSION, 0f);
        }
        if (material.getMaterialDef().getMaterialParam(OpaqueScene.USE_PARAM) != null) {
            material.setBoolean(OpaqueScene.USE_PARAM, true);
        }
        state.setBlendMode(BlendMode.PremultAlpha);
    }
}
