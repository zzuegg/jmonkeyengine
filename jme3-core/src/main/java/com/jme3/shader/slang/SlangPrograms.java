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
package com.jme3.shader.slang;

import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import com.jme3.renderer.Caps;
import com.jme3.shader.Shader.ShaderType;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Finds the compiled form of a Slang program: precompiled in the assets, on disk
 * from an earlier start, or by compiling it now.
 */
public final class SlangPrograms {

    private static final Logger logger = Logger.getLogger(SlangPrograms.class.getName());

    private SlangPrograms() {
    }

    /**
     * Loads a program through the asset manager. Unlike
     * {@link AssetManager#loadAsset(com.jme3.asset.AssetKey)}, this also finds
     * precompiled programs of an application that does not include their source
     * files.
     *
     * @param assetManager for reading files (not null)
     * @param key describes the program (not null)
     * @return a new instance (not null)
     * @throws SlangProgramMissingException if the program is not precompiled and
     *     cannot be compiled on this computer
     * @throws AssetNotFoundException if there is neither a source file nor a
     *     precompiled program
     * @throws com.jme3.asset.AssetLoadException if the program has errors
     */
    public static SlangProgram load(AssetManager assetManager, SlangKey key) {
        try {
            return assetManager.loadAsset(key);
        } catch (AssetNotFoundException ex) {
            if (SlangBundle.load(assetManager, key) == null) {
                throw ex;
            }
            SlangProgram program = findPrecompiled(assetManager, key);
            if (program == null) {
                throw new SlangProgramMissingException("The source files are missing, and this"
                        + " program is not precompiled for " + key.getTargetLanguage()
                        + ": " + SlangVariants.format(key));
            }
            return program;
        }
    }

    /**
     * Loads a program whose first source file exists. This is what the asset
     * manager uses, call {@link #load} instead. All source files are read
     * through the asset manager on the calling thread, even if the program is
     * not compiled again.
     *
     * @param assetManager for reading files (not null)
     * @param key describes the program (not null)
     * @return a new instance (not null)
     */
    public static SlangProgram loadFromSources(AssetManager assetManager, SlangKey key) {
        SlangCompiler compiler = SlangCompiler.getInstance();
        SlangVariants.record(key);

        SlangProgram program = findPrecompiled(assetManager, key);
        if (compiler == null) {
            if (program == null) {
                throw new SlangProgramMissingException("There is no Slang compiler for this platform,"
                        + " and this program is not precompiled for " + key.getTargetLanguage()
                        + ": " + SlangVariants.format(key));
            }
            List<String> changed = new ArrayList<>();
            program.getFiles().compare(assetManager, changed, new ArrayList<>());
            if (!changed.isEmpty()) {
                logger.log(Level.WARNING, "{0} has changed since {1} was precompiled.",
                        new Object[]{changed.get(0), key.getName()});
            }
            return program;
        }
        if (program != null && isPrecompiledUsable(program, assetManager, key, compiler)) {
            return program;
        }

        SlangProgram cached = SlangCache.load(key, compiler.getVersion());
        if (cached != null && isUnchanged(cached, assetManager)) {
            return cached;
        }
        try {
            SlangProgram compiled = compiler.compile(assetManager, key);
            SlangCache.store(key, compiled);
            return compiled;
        } catch (AssetNotFoundException | SlangProgramMissingException ex) {
            if (program != null) {
                return program; // better than nothing
            }
            throw ex;
        }
    }

    private static boolean isUnchanged(SlangProgram program, AssetManager assetManager) {
        List<String> changed = new ArrayList<>();
        program.getFiles().compare(assetManager, changed, changed);
        return changed.isEmpty();
    }

    /**
     * Tests whether to use a precompiled program although there is a compiler.
     */
    private static boolean isPrecompiledUsable(SlangProgram program, AssetManager assetManager,
            SlangKey key, SlangCompiler compiler) {
        List<String> changed = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        program.getFiles().compare(assetManager, changed, missing);
        if (missing.isEmpty()) {
            return changed.isEmpty() && program.getCompilerVersion().equals(compiler.getVersion());
        }
        // The application does not include all sources, so this cannot be compiled again. But
        // whoever edits a shader may have removed an import together with its file.
        for (String stagePath : key.getStages().values()) {
            if (changed.contains(SlangKey.getFile(stagePath))) {
                return false;
            }
        }
        return true;
    }

    private static SlangProgram findPrecompiled(AssetManager assetManager, SlangKey key) {
        SlangBundle bundle = SlangBundle.load(assetManager, key);
        if (bundle == null) {
            return null;
        }
        try {
            for (String language : SlangKey.getCompatibleLanguages(key.getTargetLanguage())) {
                SlangProgram program = bundle.get(
                        new SlangKey(key.getStages(), key.getDefines(), language));
                if (program != null) {
                    return program;
                }
            }
        } catch (IOException ex) {
            logger.log(Level.WARNING, "Cannot use " + SlangBundle.getName(key), ex);
        }
        return null;
    }

    /**
     * Tests whether programs can be compiled for a renderer. In contrast to
     * {@link Caps#Slang}, this starts the compiler to find out, which can take a
     * second the first time. It is for code that has no other shaders to use
     * when loading a program fails. {@link Caps#Slang} is removed if the
     * compiler cannot start.
     *
     * @param caps the capabilities of the renderer (not null, modified)
     * @return true if programs can be compiled
     */
    public static boolean canCompile(Collection<Caps> caps) {
        if (!caps.contains(Caps.Slang)) {
            return false;
        }
        SlangCompiler compiler = SlangCompiler.getInstance();
        if (compiler == null || !compiler.start()) {
            caps.remove(Caps.Slang);
            return false;
        }
        return true;
    }

    /**
     * Tests whether a renderer can run precompiled programs of a technique.
     * Programs for some definitions may still be missing.
     *
     * @param assetManager for reading files (not null)
     * @param stages the path of each stage (not null)
     * @param caps the capabilities of the renderer (not null)
     * @return true if there are such programs
     */
    public static boolean isPrecompiled(AssetManager assetManager, Map<ShaderType, String> stages,
            Collection<Caps> caps) {
        if (!SlangKey.hasTargetLanguage(caps)) {
            return false;
        }
        String language = SlangKey.chooseTargetLanguage(caps);
        SlangBundle bundle = SlangBundle.load(assetManager, new SlangKey(stages, "", language));
        List<String> languages = SlangKey.getCompatibleLanguages(language);
        return bundle != null && bundle.contains(stages, languages);
    }
}
