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

import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderSource;
import com.jme3.shader.UniformBinding;
import com.jme3.shader.UniformBlockLayout;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The result of compiling a Slang program: one source per stage, in the
 * language that the renderer reads, and the layout of its uniform blocks.
 */
public class SlangProgram {

    private final List<ShaderSource> sources;
    private final List<UniformBlockLayout> uniformBlocks;
    private final SlangSources files;
    private final String compilerVersion;

    /**
     * Instantiates a program.
     *
     * @param sources the compiled stages (not null)
     * @param uniformBlocks the blocks that hold plain material and world
     *     parameters (not null)
     * @param files the files that the program was compiled from (not null)
     * @param compilerVersion the version of the compiler (not null)
     */
    public SlangProgram(List<ShaderSource> sources, List<UniformBlockLayout> uniformBlocks,
            SlangSources files, String compilerVersion) {
        this.sources = new ArrayList<>(sources);
        this.uniformBlocks = new ArrayList<>(uniformBlocks);
        this.files = files;
        this.compilerVersion = compilerVersion;
    }

    /**
     * Returns the files that this program was compiled from.
     */
    SlangSources getFiles() {
        return files;
    }

    /**
     * Returns the version of the compiler that made this program.
     */
    String getCompilerVersion() {
        return compilerVersion;
    }

    /**
     * Returns the compiled stages.
     *
     * @return an unmodifiable list (not null)
     */
    public List<ShaderSource> getSources() {
        return Collections.unmodifiableList(sources);
    }

    /**
     * Returns the layout of the blocks that hold plain parameters. Buffers
     * that the application provides are not included.
     *
     * @return an unmodifiable list (not null)
     */
    public List<UniformBlockLayout> getUniformBlocks() {
        return Collections.unmodifiableList(uniformBlocks);
    }

    /**
     * Creates a shader that runs this program. World parameters that the
     * program declares are bound without being listed in the technique.
     *
     * @return a new instance (not null)
     */
    public Shader createShader() {
        Shader shader = new Shader();
        for (ShaderSource source : sources) {
            ShaderSource copy = new ShaderSource(source.getType());
            copy.setName(source.getName());
            if (source.getByteCode() != null) {
                copy.setByteCode(source.getByteCode());
                copy.setEntryPoint(source.getEntryPoint());
            } else {
                copy.setSource(source.getSource());
                copy.setDefines("");
                copy.setLanguage(source.getLanguage());
            }
            shader.addSource(copy, source.getGroup());
        }
        shader.setUniformBlocks(uniformBlocks);
        for (UniformBlockLayout block : uniformBlocks) {
            for (UniformBlockLayout.Member member : block.getMembers()) {
                UniformBinding binding = findBinding(member.getName());
                if (binding != null) {
                    shader.addUniformBinding(binding);
                }
            }
        }
        return shader;
    }

    private static UniformBinding findBinding(String uniformName) {
        if (uniformName.startsWith("g_")) {
            String name = uniformName.substring(2);
            for (UniformBinding binding : UniformBinding.values()) {
                if (binding.name().equals(name)) {
                    return binding;
                }
            }
        }
        return null;
    }
}
