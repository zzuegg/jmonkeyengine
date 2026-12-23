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
package com.jme3.shader.slang.lwjgl;

import com.jme3.asset.AssetEventListener;
import com.jme3.asset.AssetKey;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.ClasspathLocator;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.material.Material;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.shader.Shader.ShaderType;
import com.jme3.system.NullRenderer;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Changes Slang files while materials use them, with the native compiler.
 */
@Timeout(60)
public class SlangHotReloadTest {

    private static final String VERTEX = "[shader(\"vertex\")]\n"
            + "float4 vertexMain(float3 inPosition) : SV_Position {\n"
            + "    return float4(inPosition, 1);\n}\n";
    private static final String FRAGMENT = "[shader(\"fragment\")]\n"
            + "float4 fragmentMain() : SV_Target {\n    return float4(0.125, 0, 0, 1);\n}\n";
    private static final String TWO_FRAGMENTS = "import Shaders.Foam;\n" + FRAGMENT
            + "[shader(\"fragment\")]\n"
            + "float4 foamFragment() : SV_Target {\n    return tint(0.25);\n}\n";
    private static final String MODULE = "module Foam;\n"
            + "public float4 tint(float value) {\n    return float4(value, 0.375, 0, 1);\n}\n";

    @TempDir
    Path folder;

    private DesktopAssetManager assetManager;
    private final List<Shader> usedShaders = new ArrayList<>();
    private final List<String> reloaded = new ArrayList<>();
    private RenderManager renderManager;
    private long time = 1_700_000_000_000L;

    @BeforeEach
    public void setUp() throws IOException {
        assetManager = new DesktopAssetManager(true);
        assetManager.registerLocator(folder.toString(), FileLocator.class);
        assetManager.setHotReload(true);
        assetManager.addAssetEventListener(new AssetEventListener() {
            @Override
            public void assetLoaded(AssetKey key) {
            }

            @Override
            public void assetRequested(AssetKey key) {
            }

            @Override
            public void assetDependencyNotFound(AssetKey parentKey, AssetKey dependentAssetKey) {
            }

            @Override
            public void assetReloaded(AssetKey key) {
                reloaded.add(key.getName());
            }
        });
        renderManager = new RenderManager(new NullRenderer() {
            @Override
            public EnumSet<Caps> getCaps() {
                return EnumSet.of(Caps.Slang, Caps.GLSL330, Caps.UniformBufferObject);
            }

            @Override
            public void setShader(Shader shader) {
                usedShaders.add(shader);
            }
        });
        Files.createDirectories(folder.resolve("Shaders"));
        write("Shaders/Plain.slang", VERTEX + FRAGMENT);
        write("Shaders/Water.slang", TWO_FRAGMENTS);
        write("Shaders/Foam.slang", MODULE);
        write("plain.j3md", definition("Shaders/Plain.slang"));
        write("water.j3md", definition("Shaders/Water.slang#foamFragment"));
    }

    @AfterEach
    public void tearDown() {
        assetManager.setHotReload(false);
    }

    private static String definition(String fragment) {
        return "MaterialDef Test {\n Technique {\n VertexShader Slang : Shaders/Plain.slang\n"
                + " FragmentShader Slang : " + fragment + "\n }\n}\n";
    }

    /**
     * Some file systems only store full seconds, so each version gets a time of its own.
     */
    private void write(String name, String content) throws IOException {
        Path file = folder.resolve(name);
        Files.write(file, content.getBytes(StandardCharsets.UTF_8));
        time += 5000L;
        assertTrue(file.toFile().setLastModified(time));
    }

    private void waitForReload(String name) throws InterruptedException {
        while (!reloaded.contains(name)) {
            assetManager.updateAsyncLoading(renderManager);
            Thread.sleep(10L);
        }
        reloaded.clear();
    }

    private Geometry createGeometry(String definition) {
        Geometry geometry = new Geometry("box", new Box(1f, 1f, 1f));
        geometry.setMaterial(new Material(assetManager, definition));
        geometry.updateGeometricState();
        return geometry;
    }

    private Shader render(Geometry geometry) {
        usedShaders.clear();
        geometry.getMaterial().preload(renderManager, geometry);
        return usedShaders.get(0);
    }

    private String renderFragment(Geometry geometry) {
        for (ShaderSource source : render(geometry).getSources()) {
            if (source.getType() == ShaderType.Fragment) {
                return source.getSource();
            }
        }
        throw new AssertionError("no fragment shader");
    }

    private static void assertContains(String expected, String text) {
        assertTrue(text.contains(expected), text);
    }

    @Test
    public void testFile() throws Exception {
        Geometry geometry = createGeometry("plain.j3md");
        assertContains("0.125", renderFragment(geometry));

        write("Shaders/Plain.slang", VERTEX + FRAGMENT.replace("0.125", "0.625"));
        waitForReload("Shaders/Plain.slang");
        assertContains("0.625", renderFragment(geometry));
    }

    @Test
    public void testNamedFunction() throws Exception {
        Geometry geometry = createGeometry("water.j3md");
        assertContains("0.25", renderFragment(geometry));

        write("Shaders/Water.slang", TWO_FRAGMENTS.replace("0.25", "0.625"));
        waitForReload("Shaders/Water.slang");
        assertContains("0.625", renderFragment(geometry));
    }

    @Test
    public void testImportedModule() throws Exception {
        Geometry water = createGeometry("water.j3md");
        Geometry plain = createGeometry("plain.j3md");
        assertContains("0.375", renderFragment(water));
        Shader plainShader = render(plain);

        write("Shaders/Foam.slang", MODULE.replace("0.375", "0.625"));
        waitForReload("Shaders/Foam.slang");
        assertContains("0.625", renderFragment(water));
        assertFalse(renderFragment(water).contains("0.375"));
        assertSame(plainShader, render(plain), "it does not import the module");
    }

    @Test
    public void testErrorInImportedModule() throws Exception {
        Geometry geometry = createGeometry("water.j3md");
        Shader shader = render(geometry);

        write("Shaders/Foam.slang", MODULE.replace("0.375", "undefinedName"));
        for (int i = 0; i < 120; i++) {
            assetManager.updateAsyncLoading(renderManager);
            Thread.sleep(10L);
        }
        assertTrue(reloaded.isEmpty(), reloaded.toString());
        assertSame(shader, render(geometry));

        write("Shaders/Foam.slang", MODULE.replace("0.375", "0.625"));
        waitForReload("Shaders/Foam.slang");
        assertContains("0.625", renderFragment(geometry));
    }

    /**
     * The engine's own modules, as a developer would edit them in a project.
     */
    @Test
    public void testModuleOfEngine() throws Exception {
        String module = "Common/ShaderLib/World.slang";
        String text = assetManager.loadAsset(new AssetKey<String>(module));
        assetManager.clearCache();
        assetManager.unregisterLocator("/", ClasspathLocator.class);
        assetManager.registerLocator("/", ClasspathLocator.class);
        Files.createDirectories(folder.resolve("Common/ShaderLib"));
        write(module, text);
        Geometry geometry = createGeometry("Common/MatDefs/Misc/Unshaded.j3md");
        Shader shader = render(geometry);
        assertTrue(shader.getSources().iterator().next().getName().endsWith(".slang"));

        write(module, text + "\n// changed\n");
        waitForReload(module);
        assertNotSame(shader, render(geometry), "the shader is compiled again");
    }
}
