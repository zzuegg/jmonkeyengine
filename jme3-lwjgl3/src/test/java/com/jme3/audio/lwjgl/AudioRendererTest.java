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
package com.jme3.audio.lwjgl;

import com.jme3.audio.AudioBuffer;
import com.jme3.audio.AudioContext;
import com.jme3.audio.AudioData;
import com.jme3.audio.AudioKey;
import com.jme3.audio.AudioNode;
import com.jme3.audio.AudioSource;
import com.jme3.audio.Environment;
import com.jme3.audio.Listener;
import com.jme3.audio.openal.ALAudioRenderer;
import com.jme3.audio.openal.EFX;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/**
 * Tests {@link ALAudioRenderer} by checking the sound that it produces.
 */
public class AudioRendererTest {

    private static final int RATE = 48000;
    private static final float TOLERANCE = 0.02f;

    private final LoopbackALC alc = new LoopbackALC();
    private final EFX efx = spy(new LwjglEFX());
    private ALAudioRenderer renderer;
    /** How much quieter the speakers are than the samples of a sound. */
    private float gain = 1f;

    @BeforeEach
    public void setUp() {
        renderer = new ALAudioRenderer(new LwjglAL(), alc, efx);
        renderer.initialize();
        renderer.setListener(new Listener());
        AudioContext.setAudioRenderer(renderer);

        AudioNode reference = node(buffer(level(0.5f, 0.1f)));
        reference.play();
        gain = loudest(alc.render(0.05f)) / 0.5f;
        assertTrue(gain > 0f);
        reference.stop();
        alc.render(0.05f);
    }

    @AfterEach
    public void tearDown() {
        renderer.cleanup();
        AudioContext.setAudioRenderer(null);
    }

    @Test
    public void bufferPlaysOnceAtItsVolume() {
        AudioNode node = node(buffer(level(0.5f, 0.2f)));
        node.play();

        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);
        alc.render(0.2f);
        renderer.update(0.1f);

        assertEquals(0f, loudest(alc.render(0.1f)), TOLERANCE);
        assertEquals(AudioSource.Status.Stopped, node.getStatus());
    }

    @Test
    public void onlyTheFilledPartOfABufferIsPlayed() {
        // The rest of the buffer holds data that isn't part of the sound.
        ByteBuffer data = BufferUtils.createByteBuffer(2 * RATE);
        for (int i = 0; i < RATE; i++) {
            data.putShort((short) 16000);
        }
        data.flip();
        data.limit(2 * RATE / 10);
        AudioBuffer buffer = new AudioBuffer();
        buffer.setupFormat(1, 16, RATE);
        buffer.updateData(data);
        node(buffer).play();

        alc.render(0.2f);

        assertEquals(0f, loudest(alc.render(0.1f)), TOLERANCE);
    }

    @Test
    public void bufferCanEndWithinASample() {
        byte[] samples = level(0.5f, 0.2f);
        node(buffer(Arrays.copyOf(samples, samples.length - 1))).play();

        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);
    }

    @Test
    public void failedPlaybackDoesNotUseUpTheChannels() {
        AudioBuffer unsupported = new AudioBuffer();
        unsupported.setupFormat(5, 16, RATE);
        unsupported.updateData(BufferUtils.createByteBuffer(10));
        for (int i = 0; i < 100; i++) {
            AudioNode broken = node(unsupported);
            assertThrows(UnsupportedOperationException.class, broken::play);
            assertEquals(-1, broken.getChannel());
            renderer.update(0.01f);
        }

        node(buffer(level(0.5f, 0.2f))).play();

        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);
    }

    @Test
    public void reverbDecayLimitIsApplied() {
        Environment environment = new Environment();
        environment.setDecayHfLimit(false);
        renderer.setEnvironment(environment);

        verify(efx).alEffecti(anyInt(), eq(EFX.AL_REVERB_DECAY_HFLIMIT), eq(0));
    }

    private static AudioNode node(AudioData data) {
        AudioNode node = new AudioNode(data, new AudioKey("test"));
        node.setPositional(false);
        return node;
    }

    private static AudioBuffer buffer(byte[] samples) {
        AudioBuffer buffer = new AudioBuffer();
        buffer.setupFormat(1, 16, RATE);
        ByteBuffer data = BufferUtils.createByteBuffer(samples.length);
        data.put(samples).flip();
        buffer.updateData(data);
        return buffer;
    }

    /** Samples of a constant level, as the renderer changes nothing but the volume. */
    private static byte[] level(float level, float seconds) {
        byte[] samples = new byte[Math.round(seconds * RATE) * 2];
        short value = (short) (level * Short.MAX_VALUE);
        for (int i = 0; i < samples.length; i += 2) {
            samples[i] = (byte) value;
            samples[i + 1] = (byte) (value >> 8);
        }
        return samples;
    }

    private float loudest(float[] samples) {
        float max = 0;
        for (float sample : samples) {
            max = Math.max(max, Math.abs(sample));
        }
        return max / gain;
    }
}
