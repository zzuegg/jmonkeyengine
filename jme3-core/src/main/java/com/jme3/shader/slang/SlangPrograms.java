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

import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.asset.AssetNotFoundException;
import com.jme3.renderer.Caps;
import com.jme3.shader.Shader.ShaderType;
import java.io.IOException;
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
            String change = program.getFiles().findChange(assetManager, true);
            if (change != null) {
                logger.log(Level.WARNING, "{0} has changed since {1} was precompiled.",
                        new Object[]{change, key.getName()});
            }
            return program;
        }
        if (isUsable(program, assetManager, compiler)
                || program != null && !hasSources(assetManager, key)) {
            return program;
        }

        SlangProgram cached = SlangCache.load(key, compiler.getVersion());
        if (isUsable(cached, assetManager, compiler)) {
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

    private static boolean isUsable(SlangProgram program, AssetManager assetManager,
            SlangCompiler compiler) {
        return program != null && program.getCompilerVersion().equals(compiler.getVersion())
                && program.getFiles().findChange(assetManager, false) == null;
    }

    /**
     * Tests whether the file of each stage is there. An application may only
     * include precompiled programs.
     */
    private static boolean hasSources(AssetManager assetManager, SlangKey key) {
        for (String stagePath : key.getStages().values()) {
            try {
                assetManager.loadAsset(new AssetKey<String>(SlangKey.getFile(stagePath)));
            } catch (AssetNotFoundException ex) {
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
