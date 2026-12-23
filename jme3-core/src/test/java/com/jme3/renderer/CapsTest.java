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
package com.jme3.renderer;

import com.jme3.shader.Shader;
import com.jme3.shader.Shader.ShaderType;
import java.util.EnumSet;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class CapsTest {

    private static Shader shader(String... languages) {
        Shader shader = new Shader();
        for (String language : languages) {
            shader.addSource(ShaderType.Vertex, language, "", "", language);
        }
        return shader;
    }

    @Test
    public void shaderNeedsOnlyItsOwnLanguageVersion() {
        EnumSet<Caps> caps = EnumSet.of(Caps.GLSL100, Caps.GLSL150, Caps.GLSL300);
        Assertions.assertTrue(Caps.supports(caps, shader("GLSL100")));
        Assertions.assertTrue(Caps.supports(caps, shader("GLSL150")));
        Assertions.assertTrue(Caps.supports(caps, shader("GLSL300")));
        Assertions.assertFalse(Caps.supports(caps, shader("GLSL330")));
    }

    @Test
    public void everySourceHasToBeSupported() {
        EnumSet<Caps> caps = EnumSet.of(Caps.GLSL150);
        Assertions.assertTrue(Caps.supports(caps, shader("GLSL150", "GLSL150")));
        Assertions.assertFalse(Caps.supports(caps, shader("GLSL150", "GLSL400")));
    }

    @Test
    public void unknownLanguageVersionIsNotSupported() {
        Assertions.assertFalse(Caps.supports(EnumSet.allOf(Caps.class), shader("GLSL999")));
    }
}
