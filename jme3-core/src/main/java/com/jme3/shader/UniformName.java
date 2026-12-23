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
package com.jme3.shader;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The name of a shader variable, with a small number that belongs to it. Code
 * that looks up the same names for each object it draws can use the number as an
 * index, which is much faster than searching for the text.
 */
public final class UniformName {

    private static final Map<String, UniformName> NAMES = new ConcurrentHashMap<>();
    private static int count;

    private final String name;
    private final int index;

    private UniformName(String name) {
        this.name = name;
        synchronized (UniformName.class) {
            index = count;
            count++;
        }
    }

    /**
     * Returns the instance for a name. Keep it, instead of calling this method
     * often.
     *
     * @param name the name in the shader, such as "m_Color" (not null)
     * @return the shared instance (not null)
     */
    public static UniformName of(String name) {
        return NAMES.computeIfAbsent(name, UniformName::new);
    }

    /**
     * Returns the text.
     *
     * @return the name in the shader (not null)
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the number of this name. It differs from one start of the
     * application to the next.
     *
     * @return the number (&ge;0)
     */
    public int getIndex() {
        return index;
    }

    @Override
    public String toString() {
        return name;
    }
}
