/*
 * Copyright (c) 2026 jMonkeyEngine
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
import com.jme3.asset.AssetManager;
import com.jme3.asset.ModelKey;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.light.Light;
import com.jme3.scene.Spatial;
import com.jme3.system.JmeSystem;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The asset manager uses one GltfLoader for many files. Checks that nothing of
 * one file or its key affects the next.
 */
public class GltfLoaderReuseTest {

    @TempDir
    Path folder;

    private AssetManager assetManager;

    @BeforeEach
    public void init() {
        assetManager = JmeSystem.newAssetManager(
                GltfLoaderReuseTest.class.getResource("/com/jme3/asset/Desktop.cfg"));
        assetManager.registerLocator(folder.toString(), FileLocator.class);
    }

    /** Writes a scene with one node for each of the named point lights. */
    private void writeLights(String file, String... names) throws IOException {
        StringBuilder lights = new StringBuilder();
        StringBuilder nodes = new StringBuilder();
        StringBuilder indices = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            String separator = i == 0 ? "" : ",";
            lights.append(separator).append("{\"type\":\"point\",\"name\":\"").append(names[i]).append("\"}");
            nodes.append(separator).append("{\"extensions\":{\"KHR_lights_punctual\":{\"light\":").append(i)
                    .append("}}}");
            indices.append(separator).append(i);
        }
        Files.writeString(folder.resolve(file), "{\"asset\":{\"version\":\"2.0\"},"
                + "\"extensionsUsed\":[\"KHR_lights_punctual\"],"
                + "\"extensions\":{\"KHR_lights_punctual\":{\"lights\":[" + lights + "]}},"
                + "\"scene\":0,\"scenes\":[{\"nodes\":[" + indices + "]}],\"nodes\":[" + nodes + "]}");
    }

    private List<String> loadLights(String file) {
        List<String> names = new ArrayList<>();
        assetManager.loadModel(file).depthFirstTraversal((Spatial spatial) -> {
            for (Light light : spatial.getLocalLightList()) {
                names.add(light.getName());
            }
        });
        return names;
    }

    @Test
    public void eachFileGetsItsOwnLights() throws IOException {
        writeLights("first.gltf", "red");
        writeLights("second.gltf", "blue");
        Assertions.assertEquals(List.of("red"), loadLights("first.gltf"));
        Assertions.assertEquals(List.of("blue"), loadLights("second.gltf"));
    }

    @Test
    public void lightsKeepTheOrderOfTheirNodes() throws IOException {
        String[] names = new String[20];
        for (int i = 0; i < names.length; i++) {
            names[i] = "light" + i;
        }
        writeLights("many.gltf", names);
        Assertions.assertEquals(List.of(names), loadLights("many.gltf"));
    }

    @Test
    public void lenientKeyDoesNotAffectTheNextFile() {
        String file = "gltf/TriangleUnsupportedExtensionRequired.gltf";
        GltfModelKey lenient = new GltfModelKey(file);
        lenient.setStrict(false);
        assetManager.loadModel(lenient);
        assetManager.clearCache();
        Assertions.assertThrows(AssetLoadException.class, () -> assetManager.loadModel(new ModelKey(file)));
    }
}
