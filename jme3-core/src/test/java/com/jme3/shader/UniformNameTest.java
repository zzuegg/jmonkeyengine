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

import com.jme3.material.MatParam;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests looking up uniforms by {@link UniformName}.
 */
public class UniformNameTest {

    @Test
    public void testSharedInstances() {
        MatParam param = new MatParam(VarType.Float, "NameTest", 1f);
        assertSame(UniformName.of("m_NameTest"), UniformName.of(param.getPrefixedName()));
        assertNotEquals(UniformName.of("m_NameTest").getIndex(),
                UniformName.of("m_NameTest2").getIndex());
    }

    @Test
    public void testBothLookupsAgree() {
        Shader shader = new Shader();
        UniformName a = UniformName.of("m_LookupA");
        UniformName b = UniformName.of("m_LookupB");
        Uniform uniform = shader.getUniform("m_LookupA");
        assertSame(uniform, shader.getUniform(a));
        assertSame(uniform, shader.getUniform(a));
        assertSame(shader.getUniform(b), shader.getUniform("m_LookupB"));
        assertEquals(2, shader.getUniformMap().size());
    }

    @Test
    public void testRemovedUniform() {
        Shader shader = new Shader();
        UniformName name = UniformName.of("m_LookupA");
        Uniform old = shader.getUniform(name);
        shader.removeUniform("m_LookupA");
        Uniform current = shader.getUniform(name);
        assertNotSame(old, current);
        assertSame(current, shader.getUniformMap().get("m_LookupA"));
    }
}
