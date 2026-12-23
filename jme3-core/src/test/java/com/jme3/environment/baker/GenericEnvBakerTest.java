/*
 * Copyright (c) 2009-2023 jMonkeyEngine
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

package com.jme3.environment.baker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.renderer.RenderManager;
import com.jme3.system.NullRenderer;
import com.jme3.texture.Image.Format;
import com.jme3.texture.TextureCubeMap;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

public class GenericEnvBakerTest {

    private static final class Baker extends GenericEnvBaker {
        Baker() {
            super(new RenderManager(new NullRenderer()), (AssetManager) null, Format.RGBA8, Format.Depth, 2);
        }

        void end(TextureCubeMap map, byte... face) {
            for (int i = 0; i < 6; i++) {
                ByteArrayOutputStream pulled = new ByteArrayOutputStream();
                pulled.write(face, 0, face.length);
                bos.add(pulled);
            }
            endPulling(map);
        }
    }

    /** Renderers upload the memory of the buffer again after the context was restarted. */
    @Test
    public void pulledDataCanBeUploadedAgain() {
        TextureCubeMap map = new TextureCubeMap(2, 2, Format.RGBA8);
        byte[] face = new byte[16];
        face[3] = 7;
        new Baker().end(map, face);
        for (int i = 0; i < 6; i++) {
            ByteBuffer data = map.getImage().getData(i);
            assertTrue(data.isDirect());
            assertEquals(16, data.remaining());
            assertEquals(7, data.get(3));
        }
    }
}
