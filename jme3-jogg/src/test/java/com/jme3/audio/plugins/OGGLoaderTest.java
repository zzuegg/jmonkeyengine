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
package com.jme3.audio.plugins;

import com.jme3.asset.AssetInfo;
import com.jme3.audio.AudioBuffer;
import com.jme3.audio.AudioKey;
import com.jme3.audio.AudioStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link OGGLoader} with a stereo sound of 3 seconds, which changes its
 * pitch all the time.
 */
public class OGGLoaderTest {

    private static final int RATE = 22050;
    private static final int FRAME_SIZE = 4;

    private byte[] file;
    private byte[] samples;

    @BeforeEach
    public void setUp() throws IOException {
        try (InputStream in = OGGLoaderTest.class.getResourceAsStream("sweep.ogg")) {
            file = in.readAllBytes();
        }
        samples = loadBuffer(file);
        assertEquals(3 * RATE * FRAME_SIZE, samples.length);
    }

    @Test
    public void streamsHaveTheSameSamplesAsBuffers() throws IOException {
        AudioStream cached = loadStream(file, true);
        assertEquals(3f, cached.getDuration(), 0.001f);
        assertArrayEquals(samples, readAll(cached));
        byte[] uncached = readAll(loadStream(file, false));
        assertArrayEquals(samples, Arrays.copyOf(uncached, samples.length));
    }

    @Test
    public void filesThatWereCutOffPlayUntilThere() throws IOException {
        byte[] cutOff = Arrays.copyOf(file, 7000);

        byte[] buffer = loadBuffer(cutOff);

        assertTrue(buffer.length > samples.length / 3 && buffer.length < samples.length, "size " + buffer.length);
        assertArrayEquals(Arrays.copyOf(samples, buffer.length), buffer);
        AudioStream cached = loadStream(cutOff, true);
        assertEquals((float) buffer.length / FRAME_SIZE / RATE, cached.getDuration(), 0.001f);
        assertArrayEquals(buffer, readAll(cached));
        cached.setTime(0);
        assertArrayEquals(buffer, readAll(cached));
        assertArrayEquals(buffer, readAll(loadStream(cutOff, false)));
    }

    @Test
    public void streamsContinueAtAnyTime() throws IOException {
        AudioStream stream = loadStream(file, true);
        for (int frame : new int[]{30000, 0, 1, 3199, 3200, 3201, 6784, 20000, 62000, 64128, 66149}) {
            stream.setTime((float) frame / RATE);

            assertArrayEquals(Arrays.copyOfRange(samples, frame * FRAME_SIZE, samples.length), readAll(stream),
                    "from sample " + frame);
        }

        stream.setTime(4f);
        assertEquals(0, readAll(stream).length);
        stream.setTime(0f);
        assertArrayEquals(samples, readAll(stream));
    }

    @Test
    public void filesCanBeCutOutOfLongerOnes() throws IOException {
        // Moves the positions of all pages with sound, as if 10 seconds were missing before them.
        byte[] cutOut = file.clone();
        ByteBuffer data = ByteBuffer.wrap(cutOut).order(ByteOrder.LITTLE_ENDIAN);
        for (int page = 0; page < cutOut.length;) {
            if (data.getLong(page + 6) > 0) {
                data.putLong(page + 6, data.getLong(page + 6) + 10 * RATE);
            }
            int numSegments = cutOut[page + 26] & 0xff;
            int size = 27 + numSegments;
            for (int i = 0; i < numSegments; i++) {
                size += cutOut[page + 27 + i] & 0xff;
            }
            page += size;
        }

        AudioStream stream = loadStream(cutOut, true);
        assertEquals(3f, stream.getDuration(), 0.001f);
        assertArrayEquals(samples, readAll(stream));
        stream.setTime(1.5f);
        assertArrayEquals(Arrays.copyOfRange(samples, 3 * RATE / 2 * FRAME_SIZE, samples.length), readAll(stream));
    }

    private static byte[] loadBuffer(byte[] file) throws IOException {
        AudioBuffer buffer = (AudioBuffer) new OGGLoader().load(info(file, new AudioKey("sweep.ogg")));
        byte[] data = new byte[buffer.getData().remaining()];
        buffer.getData().duplicate().get(data);
        return data;
    }

    private static AudioStream loadStream(byte[] file, boolean cache) throws IOException {
        return (AudioStream) new OGGLoader().load(info(file, new AudioKey("sweep.ogg", true, cache)));
    }

    private static AssetInfo info(byte[] file, AudioKey key) {
        return new AssetInfo(null, key) {
            @Override
            public InputStream openStream() {
                return new ByteArrayInputStream(file);
            }
        };
    }

    private static byte[] readAll(AudioStream stream) {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] buffer = new byte[1000];
        int size;
        while ((size = stream.readSamples(buffer)) > 0) {
            result.write(buffer, 0, size);
        }
        return result.toByteArray();
    }
}
