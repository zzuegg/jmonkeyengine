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

import com.jme3.shader.Shader.ShaderType;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The list of programs to precompile, one on each line of a text file. Each
 * combination of definitions that a material uses is a program of its own.
 *
 * <p>To make a list, play the game with the system property
 * {@value #RECORD_PROPERTY} set to the path of the file. Programs that are not in
 * the file yet are added to it.
 */
public final class SlangVariants {

    /**
     * The system property that names the file to add programs to.
     */
    public static final String RECORD_PROPERTY = "jme3.slang.record";

    /**
     * Depends on the display and not on the material, so it is not in the list.
     */
    private static final String SRGB = "#define SRGB 1\n";
    private static final String SEPARATOR = "\t";

    private static final Logger logger = Logger.getLogger(SlangVariants.class.getName());

    private SlangVariants() {
    }

    /**
     * Adds a program to the file that the system property names, if any.
     */
    static synchronized void record(SlangKey key) {
        String path = System.getProperty(RECORD_PROPERTY);
        if (path == null || path.isEmpty()) {
            return;
        }
        try {
            File file = new File(path);
            TreeSet<String> lines = new TreeSet<>();
            if (file.isFile()) {
                lines.addAll(Files.readAllLines(file.toPath(), StandardCharsets.UTF_8));
            }
            if (lines.add(format(key))) {
                Files.write(file.toPath(), lines, StandardCharsets.UTF_8);
            }
        } catch (IOException ex) {
            logger.log(Level.WARNING, "Cannot record shaders in " + path, ex);
        }
    }

    /**
     * Describes a program, for any target language, in one line.
     *
     * @param key describes the program (not null)
     * @return the line, without a line break
     */
    public static String format(SlangKey key) {
        StringBuilder line = new StringBuilder();
        for (Map.Entry<ShaderType, String> stage : key.getStages().entrySet()) {
            line.append(line.length() == 0 ? "" : " ")
                    .append(stage.getKey()).append(':').append(stage.getValue());
        }
        for (String define : key.getDefines().replace(SRGB, "").split("\n")) {
            if (!define.isEmpty()) {
                line.append(SEPARATOR).append(define.replaceFirst("^#define ", ""));
            }
        }
        return line.toString();
    }

    /**
     * Reads one line.
     *
     * @param line the text (not null)
     * @param targetLanguage "SpirV" or a GLSL version such as "GLSL330"
     * @return the programs to compile for it, or an empty list if the line is
     *     empty or a comment, which starts with "#"
     */
    public static List<SlangKey> parse(String line, String targetLanguage) {
        List<SlangKey> result = new ArrayList<>();
        if (line.trim().isEmpty() || line.startsWith("#")) {
            return result;
        }
        String[] parts = line.split(SEPARATOR);
        EnumMap<ShaderType, String> stages = new EnumMap<>(ShaderType.class);
        for (String stage : parts[0].trim().split(" (?=[A-Za-z]+:)")) {
            int colon = stage.indexOf(':');
            if (colon < 0) {
                throw new IllegalArgumentException("Expected \"stage:path\" at the start of: " + line);
            }
            stages.put(ShaderType.valueOf(stage.substring(0, colon)), stage.substring(colon + 1));
        }
        StringBuilder defines = new StringBuilder();
        for (int i = 1; i < parts.length; i++) {
            defines.append("#define ").append(parts[i]).append('\n');
        }
        result.add(new SlangKey(stages, defines.toString(), targetLanguage));
        result.add(new SlangKey(stages, defines + SRGB, targetLanguage));
        return result;
    }
}
