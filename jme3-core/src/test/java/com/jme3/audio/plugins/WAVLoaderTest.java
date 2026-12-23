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
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.audio.AudioBuffer;
import com.jme3.audio.AudioData;
import com.jme3.audio.AudioKey;
import com.jme3.audio.AudioStream;
import com.jme3.system.JmeSystem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Tests {@link WAVLoader} with files made in memory.
 */
public class WAVLoaderTest {

    private static final int RATE = 1000;

    private int openStreams;

    @Test
    public void durationKeepsItsFraction() throws IOException {
        byte[] file = riff(format(1, 16), chunk("data", samples(1750)));

        assertEquals(1.75f, load(file, true).getDuration(), 1e-4f);
        assertEquals(1.75f, load(file, false).getDuration(), 1e-4f);
    }

    @Test
    public void streamEndsWithTheSoundData() throws IOException {
        byte[] sound = samples(100);
        byte[] file = riff(format(1, 16), chunk("data", sound), chunk("LIST", new byte[500]));
        AudioStream stream = (AudioStream) load(file, true);

        assertArrayEquals(sound, readAll(stream));
        // The same after starting over.
        stream.setTime(0);
        assertArrayEquals(sound, readAll(stream));
    }

    @Test
    public void streamWithoutKnownSizeIsReadToItsEnd() throws IOException {
        byte[] sound = samples(100);
        byte[] file = riff(format(1, 16), chunk("data", sound));
        int sizePosition = file.length - sound.length - 4;
        Arrays.fill(file, sizePosition, sizePosition + 4, (byte) 0);

        assertArrayEquals(sound, readAll((AudioStream) load(file, true)));
    }

    @Test
    public void chunksOfOddSizeArePadded() throws IOException {
        byte[] sound = samples(100);
        byte[] file = riff(chunk("LIST", new byte[7]), format(1, 16), chunk("data", sound));

        AudioStream stream = (AudioStream) load(file, true);
        assertArrayEquals(sound, readAll(stream));
        stream.setTime(0);
        assertArrayEquals(sound, readAll(stream));

        ByteBuffer data = ((AudioBuffer) load(file, false)).getData();
        byte[] loaded = new byte[data.remaining()];
        data.get(loaded);
        assertArrayEquals(sound, loaded);
    }

    @Test
    public void paddingCanBeMissing() throws IOException {
        byte[] sound = samples(100);
        byte[] list = chunk("LIST", new byte[7]);
        byte[] file = riff(Arrays.copyOf(list, list.length - 1), format(1, 16), chunk("data", sound));

        AudioStream stream = (AudioStream) load(file, true);
        assertArrayEquals(sound, readAll(stream));
        stream.setTime(0);
        assertArrayEquals(sound, readAll(stream));
    }

    @Test
    public void fileWithoutSoundDataIsRejected() {
        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> assertNull(load(riff(format(1, 16), chunk("LIST", new byte[10])), true)));
    }

    @Test
    public void rewindingClosesThePreviousFile() throws IOException {
        AudioStream stream = (AudioStream) load(riff(format(1, 16), chunk("data", samples(100))), true);
        for (int i = 0; i < 10; i++) {
            stream.setTime(0);
        }
        assertEquals(1, openStreams);

        stream.close();
        assertEquals(0, openStreams);
    }

    @Test
    public void streamsContinueAtAnyTime() throws IOException {
        byte[] sound = samples(400); // 200 samples for each channel
        byte[] file = riff(format(2, 16), chunk("data", sound), chunk("LIST", new byte[500]));
        AudioStream stream = (AudioStream) load(file, true);
        for (int sample : new int[]{50, 0, 1, 120, 119, 199, 200, 0}) {
            stream.setTime((float) sample / RATE);
            assertArrayEquals(Arrays.copyOfRange(sound, sample * 4, sound.length), readAll(stream),
                    "from sample " + sample);
        }
        stream.setTime(1000f);
        assertEquals(0, readAll(stream).length);
        assertEquals(1, openStreams);
    }

    @Test
    public void otherFormatsAreConverted() throws IOException {
        double[] values = {0, 0.5, -0.5, 0.25, 1.5, -1, 0.1, -0.7};
        for (int bits : new int[]{24, 32, -32, -64}) { // negative for floating point numbers
            for (boolean extensible : new boolean[]{false, true}) {
                String name = bits + " bits" + (extensible ? ", extensible" : "");
                byte[] file = riff(format(extensible, 2, bits), chunk("data", samples(values, bits)));

                AudioStream stream = (AudioStream) load(file, true);
                assertEquals(16, stream.getBitsPerSample());
                assertEquals(4f / RATE, stream.getDuration(), 1e-6f, name);
                assertSamples(values, readAll(stream), name);
                stream.setTime(2f / RATE);
                assertSamples(Arrays.copyOfRange(values, 4, 8), readAll(stream), name);

                AudioBuffer buffer = (AudioBuffer) load(file, false);
                byte[] loaded = new byte[buffer.getData().remaining()];
                buffer.getData().get(loaded);
                assertSamples(values, loaded, name);
            }
        }
    }

    @Test
    public void bufferWithoutKnownSizeIsReadToItsEnd() throws IOException {
        byte[] sound = samples(100);
        for (byte size : new byte[]{0, -1}) {
            byte[] file = riff(format(1, 16), chunk("data", sound));
            int sizePosition = file.length - sound.length - 4;
            Arrays.fill(file, sizePosition, sizePosition + 4, size);

            assertEquals(sound.length, ((AudioBuffer) load(file, false)).getData().remaining());
            assertArrayEquals(sound, readAll((AudioStream) load(file, true)));
        }
    }

    @Test
    public void emptySoundDoesNotContainTheNextChunk() throws IOException {
        byte[] file = riff(format(1, 16), chunk("data", new byte[0]), chunk("LIST", new byte[500]));

        assertEquals(0, ((AudioBuffer) load(file, false)).getData().remaining());
        assertEquals(0, readAll((AudioStream) load(file, true)).length);
    }

    @Test
    public void positionOfLongStreamsIsKnown() throws IOException {
        AudioStream stream = (AudioStream) load(riff(format(2, 16), chunk("data", samples(4))), true);
        stream.setTime(300_000f); // 1.2 GB

        assertEquals(1_200_000_000, stream.getUnqueuedBufferBytes());
    }

    @Test
    public void quietRecordingIsNotTakenForAChunk() throws IOException {
        for (byte value : new byte[]{0x7e, 'd'}) {
            byte[] sound = new byte[100];
            Arrays.fill(sound, value);
            byte[] file = riff(format(1, 8), chunk("data", sound));
            Arrays.fill(file, file.length - 104, file.length - 100, (byte) 0);

            assertArrayEquals(sound, readAll((AudioStream) load(file, true)));
        }
    }

    private static void assertSamples(double[] expected, byte[] actual, String message) {
        assertEquals(expected.length * 2, actual.length, message);
        ByteBuffer data = ByteBuffer.wrap(actual).order(ByteOrder.LITTLE_ENDIAN);
        for (double value : expected) {
            assertEquals(Math.min(32767, value * 32768), data.getShort(), 0.51, message);
        }
    }

    private static byte[] samples(double[] values, int bits) {
        ByteBuffer data = ByteBuffer.allocate(values.length * Math.abs(bits) / 8).order(ByteOrder.LITTLE_ENDIAN);
        for (double value : values) {
            switch (bits) {
                case 24:
                    int scaled = (int) Math.min(8388607, value * 8388608);
                    data.put((byte) scaled).putShort((short) (scaled >> 8));
                    break;
                case 32:
                    data.putInt((int) (value * 2147483648.0));
                    break;
                case -32:
                    data.putFloat((float) value);
                    break;
                default:
                    data.putDouble(value);
                    break;
            }
        }
        return data.array();
    }

    private static byte[] format(boolean extensible, int channels, int bits) {
        int size = Math.abs(bits);
        short encoding = (short) (bits < 0 ? 3 : 1);
        ByteBuffer data = ByteBuffer.allocate(extensible ? 40 : 16).order(ByteOrder.LITTLE_ENDIAN);
        int frameSize = channels * size / 8;
        data.putShort(extensible ? (short) 0xfffe : encoding).putShort((short) channels).putInt(RATE)
                .putInt(RATE * frameSize).putShort((short) frameSize).putShort((short) size);
        if (extensible) {
            data.putShort((short) 22).putShort((short) size).putInt(3).putShort(encoding);
        }
        return chunk("fmt ", data.array());
    }

    private AudioData load(byte[] file, boolean stream) throws IOException {
        AssetManager assetManager = JmeSystem.newAssetManager();
        AssetKey<?> key = new AudioKey("test.wav", stream);
        return (AudioData) new WAVLoader().load(new AssetInfo(assetManager, key) {
            @Override
            public InputStream openStream() {
                openStreams++;
                return new ByteArrayInputStream(file) {
                    private boolean closed;

                    @Override
                    public void close() {
                        if (!closed) {
                            closed = true;
                            openStreams--;
                        }
                    }
                };
            }
        });
    }

    private static byte[] readAll(AudioStream stream) {
        byte[] buffer = new byte[10000];
        int size = 0;
        int read;
        while ((read = stream.readSamples(buffer, size, buffer.length - size)) > 0) {
            size += read;
        }
        return Arrays.copyOf(buffer, size);
    }

    private static byte[] samples(int count) {
        byte[] samples = new byte[count * 2];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (byte) (i * 7 + 1);
        }
        return samples;
    }

    private static byte[] format(int channels, int bits) {
        return format(false, channels, bits);
    }

    private static byte[] chunk(String id, byte[] data) {
        ByteBuffer chunk = ByteBuffer.allocate(8 + data.length + data.length % 2).order(ByteOrder.LITTLE_ENDIAN);
        chunk.put(id.getBytes(StandardCharsets.US_ASCII)).putInt(data.length).put(data);
        return chunk.array();
    }

    private static byte[] riff(byte[]... chunks) throws IOException {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        content.write("WAVE".getBytes(StandardCharsets.US_ASCII));
        for (byte[] chunk : chunks) {
            content.write(chunk);
        }
        return chunk("RIFF", content.toByteArray());
    }
}
