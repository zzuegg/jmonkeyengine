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

import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ColorSpace;

import static com.jme3.scene.plugins.gltf.GltfMaterialData.*;
import static com.jme3.scene.plugins.gltf.PBREmissiveStrengthExtensionLoader.EMISSIVE_STRENGTH_PARAM;
import static com.jme3.scene.plugins.gltf.PBRSpecGlossExtensionLoader.*;

/**
 * This material factory creates jME3's standard "PBRLighting" materials.
 */
public class PBRLightingMaterialFactory implements GltfMaterialFactory {

	@Override
	public boolean accepts(AssetKey<?> assetKey, GltfMaterialData gltfMaterialData) {
		// Since PBRLighting is the default material, it accepts all material data,
		// making any subsequent material factories effectively unreachable.
		return true;
	}

	@Override
	public Material createMaterial(AssetManager assetManager, AssetKey<?> assetKey, GltfMaterialData gltfMaterialData) {
		Material material = new Material(assetManager, getMaterialDefPath());
		material.setName((String) gltfMaterialData.getGltfParam(MATERIAL_NAME_PARAM));

		setStandardParams(material, gltfMaterialData);

		if (gltfMaterialData.hasGltfExtension(PBRSpecGlossExtensionLoader.EXTENSION_NAME)) {
			setSpecularGlossinessParams(material, gltfMaterialData);

		} else {
			setMetallicRoughnessParams(material, gltfMaterialData);
			PBRMaterialExtensionLoader.applyTo(material, gltfMaterialData);
		}

		return material;
	}

	protected String getMaterialDefPath() {
		return "Common/MatDefs/Light/PBRLighting.j3md";
	}

	protected void setStandardParams(Material material, GltfMaterialData gltfMaterialData) {
		if (gltfMaterialData.containsGltfParam(NORMAL_TEXTURE_PARAM)) {
			setTexture(material, "NormalMap", gltfMaterialData, NORMAL_TEXTURE_PARAM);
			setParam(material, "NormalScale", gltfMaterialData.getGltfParam(NORMAL_SCALE_PARAM));
			material.setFloat("NormalType", 1f);
		}

		if (gltfMaterialData.containsGltfParam(OCCLUSION_TEXTURE_PARAM)) {
			// Gltf only supports AO maps (gray scales and only the r channel must be read)
			material.setBoolean("LightMapAsAOMap", true);
			setOcclusionMap(material, (Texture) gltfMaterialData.getGltfParam(OCCLUSION_TEXTURE_PARAM));
			TextureTransform.use(gltfMaterialData, OCCLUSION_TEXTURE_PARAM, "LightMap");
			setParam(material, "AoStrength", gltfMaterialData.getGltfParam(OCCLUSION_TEXTURE_STRENGTH_PARAM));

			// Check if the occlusion texture is actually the same instance as the metallic-roughness texture.
			boolean isAoPackedInMRMap = false;
			if (gltfMaterialData.containsGltfParam(METALLIC_ROUGHNESS_TEXTURE_PARAM)) {
				Texture occlusionTexture = (Texture) gltfMaterialData.getGltfParam(OCCLUSION_TEXTURE_PARAM);
				Texture metallicRoughnessTexture = (Texture) gltfMaterialData.getGltfParam(METALLIC_ROUGHNESS_TEXTURE_PARAM);
				isAoPackedInMRMap = occlusionTexture == metallicRoughnessTexture
						&& TextureTransform.isSame(gltfMaterialData, OCCLUSION_TEXTURE_PARAM, METALLIC_ROUGHNESS_TEXTURE_PARAM);
			}
			material.setBoolean("AoPackedInMRMap", isAoPackedInMRMap);
		}

		setTexture(material, "EmissiveMap", gltfMaterialData, EMISSIVE_TEXTURE_PARAM);
		setParam(material, "Emissive", gltfMaterialData.getGltfParam(EMISSIVE_COLOR_PARAM), ColorRGBA.Black);
		setParam(material, "EmissiveIntensity", gltfMaterialData.getGltfParam(EMISSIVE_STRENGTH_PARAM), 1f);

		if (gltfMaterialData.containsGltfParam(ALPHA_MODE_PARAM)) {
			String alphaMode = (String) gltfMaterialData.getGltfParam(ALPHA_MODE_PARAM);
			switch (alphaMode) {
				case "MASK":
					// "MASK" -> BlendMode.Off
					setParam(material, "AlphaDiscardThreshold", gltfMaterialData.getGltfParam(ALPHA_CUTOFF_PARAM), 0.5f);
					break;
				case "BLEND":
					material.getAdditionalRenderState().setBlendMode(RenderState.BlendMode.Alpha);
					break;
			}
		}

		if (gltfMaterialData.containsGltfParam(DOUBLE_SIDED_PARAM)) {
			boolean doubleSided = (boolean) gltfMaterialData.getGltfParam(DOUBLE_SIDED_PARAM);
			if (doubleSided) {
				material.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
				// Other material definitions may not have it.
				if (material.getMaterialDef().getMaterialParam("TwoSidedLighting") != null) {
					setParam(material, "TwoSidedLighting", true);
				}
			}
		}

		setParam(material, "UseVertexColor", gltfMaterialData.hasVertexColors());
	}

	private void setOcclusionMap(Material material, Texture texture) {
		// Occlusion is linear, but "LightMap" is declared for colors, so the material would log a warning for a
		// linear image. It doesn't change the image, so the color space can be restored afterwards.
		Image image = texture.getImage();
		ColorSpace colorSpace = image == null ? null : image.getColorSpace();
		if (colorSpace == ColorSpace.Linear) {
			image.setColorSpace(ColorSpace.sRGB);
		}
		setParam(material, "LightMap", texture);
		if (image != null) {
			image.setColorSpace(colorSpace);
		}
	}

	protected void setMetallicRoughnessParams(Material material, GltfMaterialData gltfMaterialData) {
		setParam(material, "BaseColor", gltfMaterialData.getGltfParam(BASE_COLOR_PARAM), ColorRGBA.White);
		setTexture(material, "BaseColorMap", gltfMaterialData, BASE_COLOR_TEXTURE_PARAM);
		setParam(material, "Metallic", gltfMaterialData.getGltfParam(METALLIC_FACTOR_PARAM), 1f);
		setParam(material, "Roughness", gltfMaterialData.getGltfParam(ROUGHNESS_FACTOR_PARAM), 1f);
		setTexture(material, "MetallicRoughnessMap", gltfMaterialData, METALLIC_ROUGHNESS_TEXTURE_PARAM);
	}

	protected void setSpecularGlossinessParams(Material material, GltfMaterialData gltfMaterialData) {
		material.setBoolean("UseSpecGloss", true);
		setParam(material, "BaseColor", gltfMaterialData.getGltfParam(DIFFUSE_COLOR_PARAM));
		setTexture(material, "BaseColorMap", gltfMaterialData, DIFFUSE_TEXTURE_PARAM);
		setParam(material, "Specular", gltfMaterialData.getGltfParam(SPECULAR_COLOR_PARAM));
		setParam(material, "Glossiness", gltfMaterialData.getGltfParam(GLOSSINESS_FACTOR_PARAM));
		setTexture(material, "SpecularGlossinessMap", gltfMaterialData, SPECULAR_GLOSSINESS_TEXTURE_PARAM);
	}

	private void setTexture(Material material, String paramName, GltfMaterialData gltfMaterialData, String gltfParamName) {
		TextureTransform.use(gltfMaterialData, gltfParamName, paramName);
		setParam(material, paramName, gltfMaterialData.getGltfParam(gltfParamName));
	}

	protected void setParam(Material material, String paramName, Object value) {
		if (value != null) {
			material.setParam(paramName, value);
		}
	}

	protected void setParam(Material material, String paramName, Object value, Object defaultValue) {
		setParam(material, paramName, value != null ? value : defaultValue);
	}

}
