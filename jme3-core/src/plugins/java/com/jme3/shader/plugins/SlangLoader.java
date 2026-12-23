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
package com.jme3.shader.plugins;

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetLoader;
import com.jme3.shader.slang.SlangBundle;
import com.jme3.shader.slang.SlangKey;
import com.jme3.shader.slang.SlangPrograms;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import jme3tools.shader.Preprocessor;

/**
 * Loads Slang shaders. A {@link SlangKey} gives a compiled
 * {@link com.jme3.shader.slang.SlangProgram}. Any other key gives the text of a
 * .slang file, with <code>#for</code> loops written out as in GLSL shaders, or
 * the {@link SlangBundle} in a .slangc file.
 */
public class SlangLoader implements AssetLoader {

    @Override
    public Object load(AssetInfo assetInfo) throws IOException {
        if (assetInfo.getKey() instanceof SlangKey) {
            return SlangPrograms.loadFromSources(assetInfo.getManager(), (SlangKey) assetInfo.getKey());
        }
        if (assetInfo.getKey().getExtension().equals(SlangBundle.EXTENSION)) {
            try (InputStream in = new BufferedInputStream(assetInfo.openStream())) {
                return SlangBundle.read(in);
            }
        }

        try (InputStream in = assetInfo.openStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int length = in.read(buffer); length != -1; length = in.read(buffer)) {
                out.write(buffer, 0, length);
            }
            String code = new String(out.toByteArray(), StandardCharsets.UTF_8);
            return code.contains("#endfor") ? Preprocessor.forMacro(code) : code;
        }
    }
}
