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
package com.jme3.shader.slang.lwjgl;

import com.jme3.asset.AssetLoadException;
import com.jme3.asset.AssetManager;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.shader.slang.SlangBundle;
import com.jme3.shader.slang.SlangCompiler;
import com.jme3.shader.slang.SlangKey;
import com.jme3.shader.slang.SlangProgram;
import com.jme3.shader.slang.SlangVariants;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Compiles Slang shaders while a game is built. The result belongs in the assets
 * of the game, for platforms without the compiler.
 *
 * <p>Options, each of which can be given several times except the output:
 * <ul>
 * <li>--variants=file: the programs to compile, see {@link SlangVariants}</li>
 * <li>--assets=folder: where the shaders are. Those in the classpath are found
 * without this.</li>
 * <li>--target=language: "SpirV" for Vulkan, "GLSL330" for OpenGL and "GLSL300"
 * for OpenGL ES, which are the default, or a later GLSL version</li>
 * <li>--output=folder: where to write the precompiled shaders</li>
 * </ul>
 */
public final class SlangPrecompiler {

    private static final List<String> DEFAULT_TARGETS = Arrays.asList("SpirV", "GLSL330", "GLSL300");

    private final AssetManager assetManager;
    private final SlangCompiler compiler;
    private final Map<String, SlangBundle> bundles = new TreeMap<>();

    /**
     * Instantiates a precompiler.
     *
     * @param assetManager for reading the shaders (not null)
     */
    public SlangPrecompiler(AssetManager assetManager) {
        this.assetManager = assetManager;
        compiler = new LwjglSlangCompiler();
        if (!compiler.isSupported()) {
            throw new IllegalStateException("The Slang compiler cannot run on this computer. Is the"
                    + " jme3-slang jar with the native libraries in the classpath?");
        }
    }

    /**
     * Runs the precompiler from the command line.
     *
     * @param args the options (not null)
     * @throws IOException if a file cannot be read or written
     */
    public static void main(String[] args) throws IOException {
        AssetManager assetManager = new DesktopAssetManager(true);
        List<File> variants = new ArrayList<>();
        List<String> targets = new ArrayList<>();
        File output = null;
        for (String arg : args) {
            String[] option = arg.split("=", 2);
            String value = option.length == 2 ? option[1] : "";
            switch (option[0]) {
                case "--variants":
                    variants.add(new File(value));
                    break;
                case "--assets":
                    assetManager.registerLocator(value, FileLocator.class);
                    break;
                case "--target":
                    targets.add(value);
                    break;
                case "--output":
                    output = new File(value);
                    break;
                default:
                    throw new IllegalArgumentException("Unknown option: " + arg);
            }
        }
        if (variants.isEmpty() || output == null) {
            throw new IllegalArgumentException("The options --variants and --output are required.");
        }

        SlangPrecompiler precompiler = new SlangPrecompiler(assetManager);
        for (File file : variants) {
            for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
                precompiler.compile(line, targets.isEmpty() ? DEFAULT_TARGETS : targets);
            }
        }
        precompiler.write(output);
    }

    /**
     * Compiles one program for several targets. Programs that need a feature
     * which one of the targets lacks are left out for that target.
     *
     * @param variant a line in the format of {@link SlangVariants} (not null)
     * @param targets the target languages (not null)
     * @throws AssetLoadException if the program does not compile for any target
     */
    public void compile(String variant, List<String> targets) {
        AssetLoadException failure = null;
        boolean isCompiled = false;
        for (String target : targets) {
            for (SlangKey key : SlangVariants.parse(variant, target)) {
                try {
                    SlangProgram program = compiler.compile(assetManager, key);
                    bundles.computeIfAbsent(SlangBundle.getName(key), name -> new SlangBundle())
                            .put(key, program);
                    isCompiled = true;
                } catch (AssetLoadException ex) {
                    System.err.println("Not available for " + target + ": " + variant + "\n"
                            + ex.getMessage());
                    failure = ex;
                }
            }
        }
        if (failure != null && !isCompiled) {
            throw failure;
        }
    }

    /**
     * Writes the compiled programs to a folder of assets.
     *
     * @param folder the root of the assets (not null)
     * @throws IOException if writing fails
     */
    public void write(File folder) throws IOException {
        for (Map.Entry<String, SlangBundle> entry : bundles.entrySet()) {
            File file = new File(folder, entry.getKey());
            Files.createDirectories(file.getParentFile().toPath());
            try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(file.toPath()))) {
                entry.getValue().write(out);
            }
        }
    }
}
