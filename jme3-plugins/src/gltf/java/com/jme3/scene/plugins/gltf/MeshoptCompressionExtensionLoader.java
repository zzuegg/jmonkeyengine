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

import static com.jme3.scene.plugins.gltf.GltfUtils.getAsInt;
import static com.jme3.scene.plugins.gltf.GltfUtils.getAsInteger;
import static com.jme3.scene.plugins.gltf.GltfUtils.getAsString;

import com.jme3.asset.AssetLoadException;
import com.jme3.plugins.json.JsonElement;
import com.jme3.plugins.json.JsonObject;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Extension loader for EXT_meshopt_compression and KHR_meshopt_compression.
 *
 * <p>The extension replaces the data of a buffer view. The {@link GltfLoader} calls
 * {@link #readBufferView(GltfLoader, JsonObject)} instead of reading the buffer that the view refers to,
 * because that buffer may be a placeholder without any data.
 */
public class MeshoptCompressionExtensionLoader implements ExtensionLoader {

    @Override
    public Object handleExtension(GltfLoader loader, String parentName, JsonElement parent, JsonElement extension,
            Object input) throws IOException {
        // Buffer views are decoded by readBufferView. On a buffer, the extension only marks it as a fallback.
        return input;
    }

    /**
     * Reads and decodes the data of a compressed buffer view.
     *
     * @param loader the loader to read the compressed buffer with
     * @param extension the extension object of the buffer view
     * @return the uncompressed content of the buffer view
     * @throws IOException if the compressed buffer can't be read
     */
    ByteBuffer readBufferView(GltfLoader loader, JsonObject extension) throws IOException {
        String name = "meshopt extension";
        int bufferIndex = getAsInt(extension, name, "buffer");
        int byteOffset = getAsInteger(extension, "byteOffset", 0);
        int byteLength = getAsInt(extension, name, "byteLength");
        int byteStride = getAsInt(extension, name, "byteStride");
        int count = getAsInt(extension, name, "count");
        String mode = getAsString(extension, "mode");
        String filter = getAsString(extension, "filter");
        if (mode == null) {
            throw new AssetLoadException("No mode defined for the meshopt extension");
        }

        ByteBuffer compressed = GltfUtils.slice(loader.readData(bufferIndex), byteOffset, byteLength);
        return MeshoptDecoder.decode(compressed, count, byteStride, mode, filter == null ? "NONE" : filter);
    }
}
