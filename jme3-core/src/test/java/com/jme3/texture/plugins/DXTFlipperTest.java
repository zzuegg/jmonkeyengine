/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.texture.plugins;

import com.jme3.texture.Image;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link DXTFlipper}.
 */
public class DXTFlipperTest {

    private static final int SIZE = 256;

    private static ByteBuffer flip(ByteBuffer image) {
        return DXTFlipper.flipDXT(image.duplicate(), SIZE, SIZE, Image.Format.DXT5);
    }

    /**
     * Textures can be loaded by several threads at the same time.
     */
    @Test
    public void testFlipOnSeveralThreads() throws Exception {
        int numImages = 4;
        List<ByteBuffer> images = new ArrayList<>();
        List<ByteBuffer> expected = new ArrayList<>();
        Random random = new Random(1);
        for (int i = 0; i < numImages; i++) {
            byte[] data = new byte[SIZE * SIZE];
            random.nextBytes(data);
            ByteBuffer image = BufferUtils.createByteBuffer(data);
            images.add(image);
            expected.add(flip(image));
        }

        ExecutorService executor = Executors.newFixedThreadPool(numImages);
        try {
            List<Future<ByteBuffer>> results = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                ByteBuffer image = images.get(i % numImages);
                results.add(executor.submit(() -> flip(image)));
            }
            for (int i = 0; i < results.size(); i++) {
                Assertions.assertEquals(expected.get(i % numImages), results.get(i).get());
            }
        } finally {
            executor.shutdown();
        }
    }
}
