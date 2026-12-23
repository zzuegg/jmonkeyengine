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
import com.jme3.asset.cache.AssetCache;
import com.jme3.renderer.Caps;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.shader.Shader.ShaderType;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Requests a compiled Slang program from the asset manager.
 *
 * <p>A stage is named by the path of its .slang file. The file must define one
 * entry point for that stage, or the path must name the function, as in
 * "Shaders/Water.slang#foamFragment". Ray tracing shaders can have several
 * stages of the same type, whose paths are separated by commas. Their order gives
 * them the numbers that rays use to find them, see {@link ShaderSource#setGroup(int)}.
 * A "-" leaves out a number.
 */
public class SlangKey extends AssetKey<SlangProgram> {

    private final EnumMap<ShaderType, String> stages;
    private final String defines;
    private final String targetLanguage;

    /**
     * Instantiates a key.
     *
     * @param stages the path of each stage (not null, not empty)
     * @param defines the preprocessor definitions, one "#define" on each line
     *     (not null)
     * @param targetLanguage the language to produce: "SpirV" or a GLSL version
     *     such as "GLSL330"
     */
    public SlangKey(Map<ShaderType, String> stages, String defines, String targetLanguage) {
        super(getFile(getFirstPath(stages)));
        this.stages = new EnumMap<>(stages);
        this.defines = defines;
        this.targetLanguage = targetLanguage;
    }

    private static String getFirstPath(Map<ShaderType, String> stages) {
        for (String paths : stages.values()) {
            for (String path : splitPaths(paths)) {
                if (path != null) {
                    return path;
                }
            }
        }
        throw new IllegalArgumentException("There are no shaders");
    }

    /**
     * Splits the paths of all stages of one type.
     *
     * @param stagePaths the paths, separated by commas (not null)
     * @return the path for each number, null for those that are left out (not null)
     */
    public static String[] splitPaths(String stagePaths) {
        String[] paths = stagePaths.split(",");
        for (int i = 0; i < paths.length; i++) {
            paths[i] = paths[i].trim();
            if (paths[i].equals("-")) {
                paths[i] = null;
            }
        }
        return paths;
    }

    /**
     * Returns the file part of a stage path.
     *
     * @param stagePath a path that may name an entry point (not null)
     * @return the asset name (not null)
     */
    public static String getFile(String stagePath) {
        int index = stagePath.indexOf('#');
        return index < 0 ? stagePath : stagePath.substring(0, index);
    }

    /**
     * Returns the entry point that a stage path names.
     *
     * @param stagePath a path that may name an entry point (not null)
     * @return the function name, or null if none is named
     */
    public static String getEntryPoint(String stagePath) {
        int index = stagePath.indexOf('#');
        return index < 0 ? null : stagePath.substring(index + 1);
    }

    /**
     * Chooses the language that a renderer should receive.
     *
     * @param caps the capabilities of the renderer (not null)
     * @return "SpirV" or a GLSL version
     * @throws UnsupportedOperationException if Slang programs cannot run there
     */
    public static String chooseTargetLanguage(Collection<Caps> caps) {
        if (caps.contains(Caps.SpirV)) {
            return ShaderSource.SPIRV_LANGUAGE;
        }
        Caps[] versions;
        if (caps.contains(Caps.OpenGLES30)) {
            versions = new Caps[]{Caps.GLSL320, Caps.GLSL310, Caps.GLSL300};
        } else {
            versions = new Caps[]{Caps.GLSL450, Caps.GLSL440, Caps.GLSL430, Caps.GLSL420,
                Caps.GLSL410, Caps.GLSL400, Caps.GLSL330};
        }
        for (Caps version : versions) {
            if (caps.contains(version)) {
                return version.name();
            }
        }
        throw new UnsupportedOperationException(
                "Slang shaders need SPIR-V, GLSL 3.30 or GLSL ES 3.00.");
    }

    /**
     * Tests whether Slang programs can run on a renderer.
     *
     * @param caps the capabilities of the renderer (not null)
     * @return true if there is a compiler and a language for that renderer
     */
    public static boolean isSupported(Collection<Caps> caps) {
        boolean hasTarget = caps.contains(Caps.SpirV)
                || caps.contains(Caps.UniformBufferObject)
                && (caps.contains(Caps.GLSL330) || caps.contains(Caps.GLSL300));
        return hasTarget && SlangCompiler.getInstance() != null;
    }

    /**
     * Returns the path of each stage.
     *
     * @return an unmodifiable map (not null)
     */
    public Map<ShaderType, String> getStages() {
        return Collections.unmodifiableMap(stages);
    }

    /**
     * Returns the preprocessor definitions.
     *
     * @return the text, one "#define" on each line (not null)
     */
    public String getDefines() {
        return defines;
    }

    /**
     * Returns the language to produce.
     *
     * @return "SpirV" or a GLSL version such as "GLSL330"
     */
    public String getTargetLanguage() {
        return targetLanguage;
    }

    /**
     * Disables caching, because each technique keeps its own programs.
     */
    @Override
    public Class<? extends AssetCache> getCacheType() {
        return null;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof SlangKey)) {
            return false;
        }
        SlangKey key = (SlangKey) other;
        return stages.equals(key.stages) && defines.equals(key.defines)
                && targetLanguage.equals(key.targetLanguage);
    }

    @Override
    public int hashCode() {
        return Objects.hash(stages, defines, targetLanguage);
    }
}
