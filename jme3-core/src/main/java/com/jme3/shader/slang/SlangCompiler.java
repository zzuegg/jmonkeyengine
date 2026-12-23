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
import java.util.Iterator;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Compiles Slang shaders. The engine finds an implementation with
 * {@link ServiceLoader}; the jme3-slang library contains one for desktop
 * platforms.
 */
public interface SlangCompiler {

    /**
     * Compiles a program. All source files, including the imported modules,
     * are read through the asset manager on the calling thread.
     *
     * @param assetManager for reading source files (not null)
     * @param key describes the program (not null)
     * @return a new instance (not null)
     * @throws SlangProgramMissingException if the compiler cannot be started
     * @throws com.jme3.asset.AssetLoadException if the program has errors
     */
    SlangProgram compile(AssetManager assetManager, SlangKey key);

    /**
     * Returns the version of the compiler. Programs that were compiled by
     * another version are compiled again.
     *
     * @return the version (not null)
     */
    String getVersion();

    /**
     * Tests whether there is a compiler for this platform. This does not start
     * it, because that takes a while and is not needed for programs that are
     * already compiled. This is called often.
     *
     * @return true if there is one, false if there is none or if it could not
     *     be started
     */
    boolean isSupported();

    /**
     * Starts the compiler if it is not running yet. There is no need to call
     * this before {@link #compile}.
     *
     * @return true if it is running, false if it cannot be started
     */
    boolean start();

    /**
     * Returns the compiler of this application.
     *
     * @return the shared instance, or null if there is no usable compiler
     */
    static SlangCompiler getInstance() {
        SlangCompiler compiler = Holder.INSTANCE;
        return compiler != null && compiler.isSupported() ? compiler : null;
    }

    /**
     * Finds the compiler when it is first needed.
     */
    final class Holder {

        private static final SlangCompiler INSTANCE = find();

        private Holder() {
        }

        private static SlangCompiler find() {
            Iterator<SlangCompiler> it = ServiceLoader.load(SlangCompiler.class,
                    SlangCompiler.class.getClassLoader()).iterator();
            try {
                while (it.hasNext()) {
                    SlangCompiler compiler = it.next();
                    if (compiler.isSupported()) {
                        return compiler;
                    }
                }
            } catch (ServiceConfigurationError | LinkageError ex) {
                Logger.getLogger(SlangCompiler.class.getName())
                        .log(Level.WARNING, "The Slang compiler cannot be used.", ex);
            }
            return null;
        }
    }
}
