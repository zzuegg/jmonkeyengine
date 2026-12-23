/*
 * Copyright (c) 2009-2024 jMonkeyEngine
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

import com.jme3.math.Matrix3f;
import com.jme3.plugins.json.JsonArray;
import com.jme3.plugins.json.JsonElement;
import com.jme3.plugins.json.JsonObject;
import com.jme3.texture.Texture2D;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Extension loader for KHR_texture_transform. It lets textures be scaled, rotated and moved. If all textures of a
 * material have the same transform, the texture coordinates of the mesh are changed. Otherwise the material gets
 * the transforms, if its definition has the parameter UseTextureTransforms.
 *
 * See spec at https://github.com/KhronosGroup/glTF/tree/main/extensions/2.0/Khronos/KHR_texture_transform
 *
 * @author manuelrmo - Created on 11/20/2022
 */
public class TextureTransformExtensionLoader implements ExtensionLoader {

    static final String EXTENSION_NAME = "KHR_texture_transform";

    private final static Logger logger = Logger.getLogger(TextureTransformExtensionLoader.class.getName());

    @Override
    public Object handleExtension(GltfLoader loader, String parentName, JsonElement parent, JsonElement extension,
            Object input) {
        TextureTransform transform = loader.getTextureTransform();
        if (!(input instanceof Texture2D) || transform == null) {
            logger.log(Level.WARNING, "KHR_texture_transform extension added on an unsupported element, the loaded scene result will be unexpected.");
            return input;
        }
        JsonObject json = extension.getAsJsonObject();
        float[] values = readValues(json);
        transform.setMatrix(createMatrix(values[0], values[1], values[2], values[3], values[4]));
        if (json.has("texCoord")) {
            // It overrides the value of the parent.
            transform.setTexCoord(json.get("texCoord").getAsInt());
        }
        return input;
    }

    /**
     * Reads the offset, rotation and scale.
     *
     * @param json the extension, or null for the default
     * @return 5 numbers
     */
    static float[] readValues(JsonObject json) {
        if (json == null) {
            return new float[]{0f, 0f, 0f, 1f, 1f};
        }
        JsonArray offset = json.getAsJsonArray("offset");
        JsonArray scale = json.getAsJsonArray("scale");
        return new float[]{
            offset == null ? 0f : offset.get(0).getAsFloat(), offset == null ? 0f : offset.get(1).getAsFloat(),
            json.has("rotation") ? json.get("rotation").getAsFloat() : 0f,
            scale == null ? 1f : scale.get(0).getAsFloat(), scale == null ? 1f : scale.get(1).getAsFloat()};
    }

    private static Matrix3f createMatrix(float offsetX, float offsetY, float rotation, float scaleX, float scaleY) {
        float sin = (float) Math.sin(rotation);
        float cos = (float) Math.cos(rotation);
        return new Matrix3f(cos * scaleX, sin * scaleY, offsetX,
                // Not -0, which would be another matrix
                0f - sin * scaleX, cos * scaleY, offsetY,
                0f, 0f, 1f);
    }
}
