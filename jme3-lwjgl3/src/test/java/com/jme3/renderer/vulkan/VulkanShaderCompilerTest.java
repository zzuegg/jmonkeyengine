/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer.vulkan;

import com.jme3.asset.AssetLoadException;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.material.MaterialDef;
import com.jme3.material.TechniqueDef;
import com.jme3.renderer.Caps;
import com.jme3.shader.DefineList;
import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.shader.VarType;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compiles the shaders of all material definitions that come with the engine.
 * This needs neither a graphics card nor a Vulkan driver.
 */
public class VulkanShaderCompilerTest {

    /** Defines that the engine always sets for the shaders that know them. */
    private static final Map<String, Integer> ENGINE_DEFINES = Map.of("SINGLE_PASS_LIGHTING", 1,
            "NB_LIGHTS", 3, "NB_PROBES", 1, "SHADOWMAP_SIZE", 1024, "FILTER_MODE", 1, "PCFEDGE", 1,
            "NORMAL_TYPE", 1, "BLUR_THRESHOLD", 1, "RADIX", 4, "LEVELS", 4);
    /** Defines that count something, and what they need. */
    private static final Map<String, Integer> COUNTS = Map.of("NUM_MORPH_TARGETS", 2, "NUM_TARGETS_BUFFERS", 1,
            "NUMBEROFBONES", 16, "NUM_BONES", 16);
    /** Defines that the terrain shaders only read together with others. */
    private static final Set<String> TERRAIN_DEFINES = Set.of("DIFFUSEMAP", "ALPHAMAP", "DIFFUSEMAP_0_SCALE",
            "DIFFUSEMAP_1_SCALE", "DIFFUSEMAP_2_SCALE", "DIFFUSEMAP_3_SCALE");
    private static final Pattern UNDECLARED = Pattern.compile("'(\\w+)' : undeclared identifier");

    @Test
    public void builtInShadersCompile() throws Exception {
        AssetManager assetManager = new DesktopAssetManager(
                DesktopAssetManager.class.getResource("/com/jme3/asset/Desktop.cfg"));
        Map<String, ShaderSource> sources = new LinkedHashMap<>();
        Set<String> defines = new HashSet<>();
        for (String name : materialDefinitions()) {
            MaterialDef def;
            try {
                def = (MaterialDef) assetManager.loadAsset(name);
            } catch (AssetLoadException exception) {
                if (exception.getMessage().contains("deprecated")) {
                    continue; // only there to name its replacement
                }
                throw exception;
            }
            for (String technique : def.getTechniqueDefsNames()) {
                addVariants(assetManager, name + " " + technique, def.getTechniqueDefs(technique), sources);
                for (TechniqueDef techniqueDef : def.getTechniqueDefs(technique)) {
                    defines.addAll(Arrays.asList(techniqueDef.getDefineNames()));
                }
            }
        }
        assertTrue(sources.size() > 500, "only " + sources.size() + " shaders found");

        Map<String, String> failures = new ConcurrentHashMap<>();
        ThreadLocal<VulkanShaderCompiler> compilers = ThreadLocal.withInitial(
                () -> new VulkanShaderCompiler(new VulkanCache(null)));
        sources.entrySet().parallelStream().forEach(entry -> {
            try {
                compilers.get().compile(entry.getValue(), true, false);
            } catch (RuntimeException exception) {
                Matcher missing = UNDECLARED.matcher(String.valueOf(exception.getMessage()));
                if (missing.find() && defines.contains(missing.group(1))) {
                    return; // the material must always set this option
                }
                failures.put(entry.getValue().getName(), String.valueOf(exception.getMessage()));
            }
        });
        String report = failures.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + "\n" + entry.getValue()).collect(Collectors.joining("\n"));
        assertEquals("", report);
    }

    /** Adds the shaders without any option, and with each option on its own. */
    private static void addVariants(AssetManager assetManager, String name, Collection<TechniqueDef> techniques,
            Map<String, ShaderSource> sources) {
        EnumSet<Caps> caps = EnumSet.range(Caps.OpenGL20, Caps.GLSL450);
        caps.addAll(EnumSet.of(Caps.GeometryShader, Caps.TesselationShader, Caps.TextureArray));
        for (TechniqueDef technique : techniques) {
            if (!caps.containsAll(technique.getRequiredCaps())) {
                continue;
            }
            String[] defineNames = technique.getDefineNames();
            VarType[] defineTypes = technique.getDefineTypes();
            for (int option = -1; option < defineNames.length; option++) {
                DefineList defines = technique.createDefineList();
                for (int i = 0; i < defineNames.length; i++) {
                    Integer value = ENGINE_DEFINES.get(defineNames[i]);
                    if (value == null && option >= 0 && defineNames[option].equals("NUM_MORPH_TARGETS")
                            && defineNames[i].equals("NUM_TARGETS_BUFFERS")) {
                        value = COUNTS.get(defineNames[i]);
                    }
                    if (option >= 0 && name.contains("Terrain") && TERRAIN_DEFINES.contains(defineNames[i])) {
                        value = 1;
                    }
                    if (value != null) {
                        set(defines, i, defineTypes[i], value);
                    }
                }
                if (option >= 0 && !ENGINE_DEFINES.containsKey(defineNames[option])) {
                    set(defines, option, defineTypes[option], COUNTS.getOrDefault(defineNames[option], 1));
                }
                Shader shader = technique.getShader(assetManager, caps, defines);
                String variant = option < 0 ? "" : " " + defineNames[option];
                for (ShaderSource source : shader.getSources()) {
                    if (source.getByteCode() == null) {
                        sources.putIfAbsent(source.getLanguage() + source.getType() + source.getDefines()
                                + source.getSource(), source);
                        source.setName(name + variant + ": " + source.getName());
                    }
                }
            }
            return; // the engine uses the first one that is supported
        }
    }

    private static void set(DefineList defines, int id, VarType type, int value) {
        if (type == VarType.Float) {
            defines.set(id, (float) value);
        } else {
            defines.set(id, value);
        }
    }

    private static Collection<String> materialDefinitions() throws IOException, URISyntaxException {
        TreeSet<String> result = new TreeSet<>();
        List<URL> roots = new ArrayList<>(Collections.list(
                VulkanShaderCompilerTest.class.getClassLoader().getResources("Common/MatDefs")));
        for (URL url : roots) {
            URI uri = url.toURI();
            if (uri.getScheme().equals("jar")) {
                try (FileSystem files = FileSystems.newFileSystem(uri, Collections.emptyMap())) {
                    addMaterialDefinitions(files.getPath("/Common"), result);
                }
            } else {
                addMaterialDefinitions(Paths.get(uri).getParent(), result);
            }
        }
        return result;
    }

    private static void addMaterialDefinitions(Path root, Collection<String> result) throws IOException {
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(file -> file.toString().endsWith(".j3md")).forEach(file -> result.add(
                    "Common/" + root.relativize(file).toString().replace('\\', '/')));
        }
    }
}
