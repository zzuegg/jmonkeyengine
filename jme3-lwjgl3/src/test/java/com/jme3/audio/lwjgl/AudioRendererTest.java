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
import com.jme3.audio.AudioGroup;
import com.jme3.audio.AudioKey;
import com.jme3.audio.AudioNode;
import com.jme3.audio.AudioSource;
import com.jme3.audio.AudioStream;
import com.jme3.audio.Environment;
import com.jme3.audio.HeadphoneMode;
import com.jme3.audio.Listener;
import com.jme3.audio.LowPassFilter;
import com.jme3.audio.SeekableStream;
import com.jme3.audio.openal.ALAudioRenderer;
import com.jme3.audio.openal.EFX;
import com.jme3.util.BufferUtils;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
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
    public void playbackTimeOfLoopingStreamFollowsTheSound() throws Exception {
        // 1.7 seconds, which is no multiple of the size of the stream buffers.
        AudioNode node = node(stream(level(0.5f, 1.7f), true));
        node.setLooping(true);
        node.play();

        float time = 0;
        for (int i = 0; i < 40; i++) {
            alc.render(0.1f);
            time += 0.1f;
            waitForDecoder();
            // Both ends of the sound are the same moment.
            float difference = Math.abs(time % 1.7f - node.getPlaybackTime());
            assertEquals(0f, Math.min(difference, 1.7f - difference), 0.01f, "after " + time + " seconds");
        }
    }

    @Test
    public void playbackTimeFollowsAChangeOfTheTimeOffset() throws Exception {
        AudioNode node = node(stream(level(0.5f, 6f), true));
        node.play();
        renderInSteps(1f);

        node.setTimeOffset(0);
        assertEquals(0f, node.getPlaybackTime(), 0.03f);
        renderInSteps(2.5f);

        assertEquals(2.5f, node.getPlaybackTime(), 0.03f);
    }

    @Test
    public void playingSoundsJumpToTheirTimeOffset() throws Exception {
        for (AudioData data : new AudioData[]{buffer(steps()), stream(steps(), true)}) {
            AudioNode node = node(data);
            node.play();
            alc.render(0.1f);
            assertEquals(0.1f, loudest(alc.render(0.1f)), TOLERANCE);

            node.setTimeOffset(5.1f);
            assertEquals(5.1f, node.getPlaybackTime(), 0.01f);
            alc.render(0.05f);
            assertEquals(0.6f, loudest(alc.render(0.1f)), TOLERANCE);

            node.pause();
            alc.render(0.05f);
            node.setTimeOffset(2.1f);
            assertEquals(AudioSource.Status.Paused, node.getStatus());
            assertEquals(0f, loudest(alc.render(0.2f)), TOLERANCE);
            assertEquals(2.1f, node.getPlaybackTime(), 0.03f);
            node.play();
            alc.render(0.05f);
            assertEquals(0.3f, loudest(alc.render(0.1f)), TOLERANCE);

            // There is nothing at this time, so it starts over.
            node.setTimeOffset(100f);
            alc.render(0.05f);
            assertEquals(0.1f, loudest(alc.render(0.1f)), TOLERANCE);
            node.stop();
            alc.render(0.05f);
        }
    }

    @Test
    public void slowStreamsDoNotDelayTheGame() throws Exception {
        AudioStream slow = new AudioStream();
        slow.setupFormat(1, 16, RATE);
        slow.updateData(new SeekableSamples(level(0.5f, 6f)) {
            private int numReads;

            @Override
            public int read(byte[] target, int offset, int length) {
                try {
                    Thread.sleep(numReads++ == 0 ? 0 : 300);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                return super.read(target, offset, length);
            }
        }, 6f);
        node(slow).play();

        long longest = 0;
        for (int i = 0; i < 100; i++) {
            long start = System.nanoTime();
            renderer.update(0.01f);
            longest = Math.max(longest, System.nanoTime() - start);
            Thread.sleep(5);
        }

        assertTrue(longest < 100_000_000L, "longest update took " + longest + " ns");
        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);
    }

    @Test
    public void streamContinuesAfterItRanDry() throws Exception {
        AudioNode node = node(stream(steps(), true));
        node.play();
        waitForDecoder();
        // More than the 5 buffers hold, which is 1.84 seconds.
        alc.render(2.5f);
        renderer.update(0.01f);
        assertEquals(AudioSource.Status.Playing, node.getStatus());

        waitForDecoder();
        assertEquals(1.84f, node.getPlaybackTime(), 0.03f);
        alc.render(0.25f);
        assertEquals(0.3f, loudest(alc.render(0.1f)), TOLERANCE);
    }

    @Test
    public void streamIsHeardToItsEnd() throws Exception {
        AudioNode node = node(stream(steps(), true));
        node.setTimeOffset(4.5f);
        node.play();
        float heard = 0;
        for (int i = 0; i < 100 && node.getStatus() == AudioSource.Status.Playing; i++) {
            if (loudest(alc.render(0.05f)) > 0.01f) {
                heard += 0.05f;
            }
            Thread.sleep(20);
            renderer.update(0.05f);
        }

        assertEquals(AudioSource.Status.Stopped, node.getStatus());
        assertEquals(1.5f, heard, 0.11f);
    }

    @Test
    public void timeOffsetOfAStreamIsAppliedOnce() {
        AudioNode node = node(stream(level(0.5f, 3f), true));
        node.setTimeOffset(0.5f);
        node.play();

        alc.render(0.1f);

        assertEquals(0.6f, node.getPlaybackTime(), 0.03f);
    }

    @Test
    public void loopingStreamHasNoGaps() throws Exception {
        AudioNode node = node(stream(level(0.5f, 0.33f), true));
        node.setLooping(true);
        node.play();
        alc.render(0.1f);

        for (int i = 0; i < 20; i++) {
            float quietest = Float.MAX_VALUE;
            for (float sample : alc.render(0.1f)) {
                quietest = Math.min(quietest, sample);
            }
            assertEquals(0.5f, quietest / gain, TOLERANCE);
            waitForDecoder();
        }
    }

    @Test
    public void streamThatCannotBeRewoundStopsInsteadOfLooping() throws Exception {
        AudioNode node = node(stream(level(0.5f, 0.3f), false));
        node.setLooping(true);
        node.play();
        for (int i = 0; i < 5; i++) {
            alc.render(0.1f);
            waitForDecoder();
            renderer.update(0.1f);
        }

        // The decoder has to survive for the other sounds.
        assertEquals(AudioSource.Status.Stopped, node.getStatus());
        node(buffer(level(0.5f, 0.2f))).play();
        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);
    }

    @Test
    public void streamThatCannotBeRewoundPlaysOnlyOnce() throws Exception {
        AudioNode node = node(stream(level(0.5f, 2f), false));
        node.play();
        alc.render(0.1f);
        node.stop();

        assertThrows(IllegalStateException.class, node::play);

        assertEquals(-1, node.getChannel());
        waitForDecoder();
        renderer.update(0.1f);
        assertEquals(AudioSource.Status.Stopped, node.getStatus());
    }

    @Test
    public void unusedStreamsDoNotKeepTheirBuffers() throws Exception {
        for (int i = 0; i < 20; i++) {
            AudioNode node = node(stream(level(0.5f, 0.1f), true));
            node.play();
            node.stop();
        }

        // The 5 buffers of a stream are given to the next one if they are free.
        int highest = 0;
        for (int i = 0; i < 40 && (highest == 0 || highest > 50); i++) {
            System.gc();
            waitForDecoder();
            AudioStream next = stream(level(0.5f, 0.1f), true);
            AudioNode node = node(next);
            node.play();
            node.stop();
            highest = Arrays.stream(next.getIds()).max().getAsInt();
        }

        assertTrue(highest <= 50, "highest buffer is " + highest);
    }

    @Test
    public void importantSoundsAreHeardWhenAllChannelsAreBusy() {
        AudioNode[] crowd = new AudioNode[64];
        for (int i = 0; i < crowd.length; i++) {
            crowd[i] = node(buffer(level(0f, 1f)));
            crowd[i].setLooping(true);
            crowd[i].play();
        }
        alc.render(0.1f);
        AudioNode quiet = node(buffer(steps()));
        quiet.setPriority(-1);
        quiet.play();
        assertEquals(AudioSource.Status.Playing, quiet.getStatus());
        assertEquals(0f, loudest(alc.render(0.1f)), TOLERANCE);

        AudioNode important = node(buffer(level(0.5f, 1f)));
        important.setPriority(1);
        important.play();
        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);
        for (AudioNode node : crowd) {
            assertEquals(AudioSource.Status.Playing, node.getStatus());
        }

        // The quiet one goes on without being heard.
        renderer.update(3.2f);
        assertEquals(3.2f, quiet.getPlaybackTime(), 0.01f);
        important.stop();
        crowd[10].stop();
        renderer.update(0f);
        alc.render(0.05f);
        assertEquals(0.4f, loudest(alc.render(0.1f)), TOLERANCE);
        assertEquals(3.35f, quiet.getPlaybackTime(), 0.03f);
    }

    @Test
    public void soundsGetChannelsWhenTheyBecomeLouder() {
        for (int i = 0; i < 70; i++) {
            AudioNode node = node(buffer(level(0.01f, 1f)));
            node.setVolume(0.1f);
            node.setLooping(true);
            node.play();
        }
        AudioNode voice = node(buffer(level(0.5f, 9f)));
        voice.setVolume(0f);
        voice.play();
        renderer.update(0.01f);
        assertEquals(-1, voice.getChannel());

        voice.setVolume(1f);
        renderer.update(0.01f);
        alc.render(0.05f);
        assertEquals(0.56f, loudest(alc.render(0.1f)), TOLERANCE);
    }

    @Test
    public void instancesWaitForAChannelUntilTheyAreOver() {
        AudioNode[] crowd = new AudioNode[64];
        for (int i = 0; i < crowd.length; i++) {
            crowd[i] = node(buffer(level(0f, 1f)));
            crowd[i].setLooping(true);
            crowd[i].setPriority(1);
            crowd[i].play();
        }
        AudioNode shot = node(buffer(level(0.5f, 1f)));
        shot.playInstance();
        renderer.update(0.5f);
        crowd[0].stop();
        renderer.update(0f);
        alc.render(0.05f);
        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);
        alc.render(0.5f);
        assertEquals(0f, loudest(alc.render(0.1f)), TOLERANCE);

        renderer.update(0f);
        crowd[0].play();
        shot.playInstance();
        renderer.update(1.1f);
        crowd[0].stop();
        renderer.update(0f);
        assertEquals(0f, loudest(alc.render(0.1f)), TOLERANCE);
    }

    @Test
    public void pausedSoundsGiveTheirChannelToOthers() {
        AudioNode paused = node(buffer(steps()));
        paused.setTimeOffset(2.1f);
        paused.setPriority(5);
        paused.play();
        alc.render(0.1f);
        paused.pause();
        AudioNode[] crowd = new AudioNode[64];
        for (int i = 0; i < crowd.length; i++) {
            crowd[i] = node(buffer(level(0f, 1f)));
            crowd[i].setLooping(true);
            crowd[i].play();
        }
        assertEquals(-1, paused.getChannel());
        assertEquals(AudioSource.Status.Paused, paused.getStatus());
        renderer.update(1f);
        assertEquals(2.2f, paused.getPlaybackTime(), 0.03f);

        paused.play();
        alc.render(0.05f);
        assertEquals(0.3f, loudest(alc.render(0.1f)), TOLERANCE);
        paused.stop();
        assertEquals(AudioSource.Status.Stopped, paused.getStatus());
    }

    @Test
    public void groupsControlTheirSounds() throws Exception {
        AudioGroup effects = AudioGroup.get("Test effects");
        AudioGroup all = AudioGroup.get("Test all");
        effects.setParent(all);
        assertThrows(IllegalArgumentException.class, () -> all.setParent(effects));
        AudioNode node = node(buffer(level(0.8f, 9f)));
        node.setGroup(effects);
        effects.setVolume(0.5f);
        node.play();
        node(buffer(level(0.1f, 9f))).play();
        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);

        all.setVolume(0.5f);
        assertEquals(0.3f, loudestAfterUpdate(), TOLERANCE);
        effects.setMuted(true);
        assertEquals(0.1f, loudestAfterUpdate(), TOLERANCE);
        effects.setMuted(false);
        assertEquals(0.3f, loudestAfterUpdate(), TOLERANCE);

        all.fadeVolume(1f, 0.2f);
        assertTrue(all.getVolume() < 0.9f);
        Thread.sleep(210);
        assertEquals(0.5f, loudestAfterUpdate(), TOLERANCE);
        effects.setVolume(1f);
        effects.setParent(null);
    }

    @Test
    public void groupsHoldTheirSounds() throws Exception {
        AudioGroup game = AudioGroup.get("Test game");
        AudioNode playing = node(stream(steps(), true));
        AudioNode paused = node(buffer(steps()));
        AudioNode late = node(buffer(steps()));
        for (AudioNode node : new AudioNode[]{playing, paused, late}) {
            node.setGroup(game);
        }
        playing.play();
        paused.play();
        paused.pause();
        alc.render(0.1f);

        game.setPaused(true);
        renderer.update(0.01f);
        late.play();
        late.playInstance();
        paused.play();
        paused.pause();
        alc.render(0.05f);
        assertEquals(0f, loudest(alc.render(1f)), 0.001f);
        renderer.update(1f);
        assertEquals(AudioSource.Status.Playing, playing.getStatus());
        assertEquals(AudioSource.Status.Playing, late.getStatus());
        assertEquals(0.1f, playing.getPlaybackTime(), 0.03f);
        assertEquals(0f, late.getPlaybackTime(), 0.03f);

        game.setPaused(false);
        assertEquals(0.3f, loudestAfterUpdate(), TOLERANCE);
        assertEquals(AudioSource.Status.Paused, paused.getStatus());
    }

    @Test
    public void blockedSoundsAreQuieterAndMuffled() {
        AudioNode node = node(buffer(tone(100f, 0.5f, 9f)));
        node.setPositional(true);
        node.setLooping(true);
        node.play();
        float low = loudestAfterUpdate();
        node.setOcclusion(1f);
        assertEquals(0.3f, loudestAfterUpdate() / low, 0.05f);

        AudioNode high = node(buffer(tone(12000f, 0.5f, 9f)));
        high.setPositional(true);
        node.stop();
        high.play();
        float before = loudestAfterUpdate();
        high.setOcclusion(1f);
        assertTrue(loudestAfterUpdate() < 0.1f * before);

        // The filter of the sound still counts.
        node.setDryFilter(new LowPassFilter(0.5f, 1f));
        high.stop();
        node.play();
        assertEquals(0.15f, loudestAfterUpdate() / low, 0.03f);
        node.setOcclusion(0f);
        assertEquals(0.5f, loudestAfterUpdate() / low, 0.05f);
    }

    @Test
    public void groupsCanBeMuffled() {
        AudioGroup underWater = AudioGroup.get("Test under water");
        AudioNode high = node(buffer(tone(12000f, 0.5f, 9f)));
        high.setGroup(underWater);
        high.play();
        float before = loudestAfterUpdate();
        underWater.setHighFreqVolume(0.05f);

        assertTrue(loudestAfterUpdate() < 0.2f * before);
    }

    @Test
    public void soundsWhoseStatusWasChangedElsewhereEnd() {
        AudioNode node = node(buffer(level(0.5f, 9f)));
        node.play();
        node.setStatus(AudioSource.Status.Stopped);

        assertEquals(0f, loudestAfterUpdate(), TOLERANCE);
        assertEquals(-1, node.getChannel());
    }

    @Test
    public void soundsReachBothEarsAtDifferentTimesWithHeadphones() {
        AudioNode sound = node(buffer(tone(400f, 0.5f, 9f)));
        sound.setPositional(true);
        sound.setLocalTranslation(5f, 0f, 0f);
        sound.updateGeometricState();
        sound.play();
        assertEquals(0, findDelayBetweenEars(), 2);

        renderer.setHeadphoneMode(HeadphoneMode.On);
        assertTrue(renderer.isRenderingForHeadphones());
        // The head is about 0.2 m wide, for which sound needs 0.6 ms.
        assertEquals(30, Math.abs(findDelayBetweenEars()), 15);

        renderer.setHeadphoneMode(HeadphoneMode.Off);
        assertFalse(renderer.isRenderingForHeadphones());
        assertEquals(0, findDelayBetweenEars(), 2);
    }

    /** The number of samples by which both sides have to be moved to be most similar. */
    private int findDelayBetweenEars() {
        alc.render(0.1f);
        float[] samples = alc.render(0.1f);
        int best = 0;
        float bestSimilarity = 0f;
        for (int delay = -50; delay <= 50; delay++) {
            float similarity = 0f;
            for (int i = 100; i < 4000; i++) {
                similarity += samples[2 * i] * samples[2 * (i + delay) + 1];
            }
            if (similarity > bestSimilarity) {
                bestSimilarity = similarity;
                best = delay;
            }
        }
        return best;
    }

    @Test
    public void headphonesDoNotChangeStereoMusic() {
        AudioBuffer stereo = new AudioBuffer();
        stereo.setupFormat(2, 16, RATE);
        byte[] left = level(0.5f, 3f);
        ByteBuffer data = BufferUtils.createByteBuffer(left.length * 2);
        for (int i = 0; i < left.length; i += 2) {
            data.put(left[i]).put(left[i + 1]).putShort((short) 0);
        }
        data.flip();
        stereo.updateData(data);
        node(stereo).play();
        renderer.setHeadphoneMode(HeadphoneMode.On);
        alc.render(0.2f);

        float[] samples = alc.render(0.1f);
        assertEquals(0.5f, samples[1000], TOLERANCE);
        assertEquals(0f, samples[1001], TOLERANCE);
    }

    @Test
    public void instancesKeepTheirParameters() {
        AudioGroup group = AudioGroup.get("Test instances");
        AudioNode node = node(buffer(level(0.8f, 9f)));
        node.setGroup(group);
        node.playInstance();
        node.setVolume(0.1f);
        assertEquals(0.8f, loudestAfterUpdate(), TOLERANCE);

        group.setVolume(0.5f);
        assertEquals(0.4f, loudestAfterUpdate(), TOLERANCE);
        group.setVolume(1f);
    }

    @Test
    public void soundsWithoutAChannelWaitWhileEverythingIsPaused() {
        for (int i = 0; i < 64; i++) {
            node(buffer(level(0.01f, 9f))).play();
        }
        AudioNode waiting = node(buffer(level(0.01f, 1f)));
        waiting.setPriority(-1);
        waiting.play();
        renderer.pauseAll();
        renderer.update(5f);

        assertEquals(AudioSource.Status.Playing, waiting.getStatus());
        assertEquals(0f, waiting.getPlaybackTime());
        renderer.resumeAll();
        renderer.update(5f);
        assertEquals(AudioSource.Status.Stopped, waiting.getStatus());
    }

    @Test
    public void emptyStreamsEndAtOnce() {
        AudioNode node = node(stream(new byte[0], true));
        node.play();
        renderer.update(0.01f);

        assertEquals(AudioSource.Status.Stopped, node.getStatus());
        assertEquals(-1, node.getChannel());
    }

    @Test
    public void soundsCanStartOverRightAfterTheirEnd() {
        AudioNode node = node(buffer(level(0.5f, 0.2f)));
        node.play();
        alc.render(0.3f);

        node.setTimeOffset(0f);

        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);
        assertEquals(AudioSource.Status.Playing, node.getStatus());
    }

    @Test
    public void filtersCanChangeWhileSoundsPlay() {
        LowPassFilter filter = new LowPassFilter(1f, 1f);
        for (int i = 0; i < 2; i++) {
            AudioNode node = node(buffer(level(0.25f, 2f)));
            node.setDryFilter(filter);
            node.play();
        }
        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);

        filter.setVolume(0.2f);
        renderer.update(0.01f);

        alc.render(0.05f);
        assertEquals(0.1f, loudest(alc.render(0.1f)), TOLERANCE);

        // Another sound with the filter starts before the next update.
        filter.setVolume(0.8f);
        AudioNode silent = node(buffer(level(0f, 2f)));
        silent.setDryFilter(filter);
        silent.play();
        assertEquals(0.4f, loudestAfterUpdate(), TOLERANCE);
    }

    @Test
    public void reverbDecayLimitIsApplied() {
        Environment environment = new Environment();
        environment.setDecayHfLimit(false);
        renderer.setEnvironment(environment);

        verify(efx).alEffecti(anyInt(), eq(EFX.AL_REVERB_DECAY_HFLIMIT), eq(0));
    }

    @Test
    public void soundsContinueAfterTheDeviceWasReplaced() throws Exception {
        AudioNode looping = node(buffer(level(0.25f, 1f)));
        looping.setLooping(true);
        looping.play();
        AudioNode streaming = node(stream(level(0.25f, 3f), true));
        streaming.play();
        AudioNode paused = node(buffer(level(0.25f, 1f)));
        paused.play();
        paused.pause();
        renderer.setEnvironment(new Environment());
        waitForDecoder();
        alc.render(0.5f);
        waitForDecoder();
        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);
        clearInvocations(efx);

        replaceDevice();

        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);
        assertEquals(AudioSource.Status.Playing, looping.getStatus());
        assertEquals(AudioSource.Status.Paused, paused.getStatus());
        assertEquals(0.7f, looping.getPlaybackTime(), 0.05f);
        assertEquals(0.7f, streaming.getPlaybackTime(), 0.05f);
        verify(efx).alEffectf(anyInt(), eq(EFX.AL_REVERB_DENSITY), eq(1f));

        looping.stop();
        streaming.stop();
        paused.play();
        alc.render(0.05f); // The stopped sounds fade out.
        assertEquals(0.25f, loudest(alc.render(0.1f)), TOLERANCE);
    }

    @Test
    public void soundsWaitForADeviceToReturn() throws Exception {
        AudioNode kept = node(buffer(level(0.25f, 1f)));
        kept.setLooping(true);
        kept.play();
        AudioNode stopped = node(buffer(level(0.25f, 1f)));
        stopped.setLooping(true);
        stopped.play();
        alc.render(0.1f);
        waitForDecoder();

        alc.available = false;
        alc.connected = false;
        waitForDecoder();
        Listener listener = new Listener();
        listener.setVolume(0.5f);
        renderer.setListener(listener);
        renderer.update(0.1f);
        stopped.stop();
        assertEquals(AudioSource.Status.Playing, kept.getStatus());
        assertEquals(AudioSource.Status.Stopped, stopped.getStatus());

        int before = alc.numCreated;
        alc.available = true;
        waitForNewDevice(before);
        assertEquals(0.125f, loudest(alc.render(0.1f)), TOLERANCE);
    }

    @Test
    public void soundsCanStartAfterTheDeviceWasReplaced() throws Exception {
        AudioNode node = node(buffer(level(0.5f, 0.2f)));
        node.play();
        alc.render(0.3f);
        renderer.update(0.3f);

        replaceDevice();
        node.play();

        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);
    }

    @Test
    public void soundsStartedWithoutADeviceAreHeardLater() throws Exception {
        AudioNode restarted = node(buffer(level(0.5f, 1f)));
        restarted.setLooping(true);
        restarted.play();
        alc.available = false;
        alc.connected = false;
        waitForDecoder();

        restarted.setTimeOffset(0.5f);
        assertEquals(AudioSource.Status.Playing, restarted.getStatus());

        int before = alc.numCreated;
        alc.available = true;
        waitForNewDevice(before);
        assertEquals(0.5f, loudest(alc.render(0.1f)), TOLERANCE);
        assertEquals(0.6f, restarted.getPlaybackTime(), 0.05f);
    }

    @Test
    public void soundsThatWouldBeOverAreNotHeardLater() throws Exception {
        AudioNode started = node(buffer(level(0.5f, 1f)));
        started.play();
        alc.available = false;
        alc.connected = false;
        waitForDecoder();
        AudioNode added = node(stream(level(0.5f, 1f), true));
        added.play();
        assertEquals(AudioSource.Status.Playing, added.getStatus());

        renderer.update(1.1f);
        assertEquals(AudioSource.Status.Stopped, started.getStatus());
        assertEquals(AudioSource.Status.Stopped, added.getStatus());

        int before = alc.numCreated;
        alc.available = true;
        waitForNewDevice(before);
        assertEquals(0f, loudest(alc.render(0.1f)), TOLERANCE);
    }

    @Test
    public void streamsContinueWhereTheyWereMovedTo() throws Exception {
        AudioNode late = node(stream(level(0.5f, 9f), true));
        late.setTimeOffset(4f);
        late.play();
        AudioNode moved = node(stream(level(0.25f, 9f), true));
        moved.play();
        waitForDecoder();
        alc.render(0.5f);
        waitForDecoder();
        assertEquals(4.5f, late.getPlaybackTime(), 0.05f);

        moved.setTimeOffset(6f);
        replaceDevice();
        alc.render(0.1f);

        assertEquals(4.6f, late.getPlaybackTime(), 0.05f);
        assertTrue(moved.getPlaybackTime() >= 6f, "time is " + moved.getPlaybackTime());
    }

    @Test
    public void newDeviceStaysPaused() throws Exception {
        renderer.pauseAll();
        replaceDevice();
        assertTrue(alc.paused);

        renderer.resumeAll();
        assertFalse(alc.paused);
    }

    @Test
    public void openingADeviceDoesNotBlockTheGame() throws Exception {
        AudioNode node = node(buffer(level(0.5f, 1f)));
        node.setLooping(true);
        node.play();
        alc.openTime = 1000;
        alc.connected = false;
        waitForDecoder();

        long start = System.nanoTime();
        renderer.update(0.01f);
        node.setVolume(0.5f);
        assertTrue(System.nanoTime() - start < 500_000_000L);

        // It also doesn't keep the decoder thread from ending.
        assertTimeoutPreemptively(Duration.ofSeconds(5), renderer::cleanup);
    }

    private void renderInSteps(float seconds) throws InterruptedException {
        for (float time = 0; time < seconds; time += 0.25f) {
            alc.render(0.25f);
            waitForDecoder();
        }
    }

    private void replaceDevice() throws InterruptedException {
        int before = alc.numCreated;
        alc.connected = false;
        waitForNewDevice(before);
    }

    private void waitForNewDevice(int before) throws InterruptedException {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (alc.numCreated == before && System.nanoTime() < deadline) {
            Thread.sleep(5);
        }
        waitForDecoder();
        assertTrue(alc.numCreated > before);
        renderer.update(0.01f);
    }

    /** Lets the decoder thread, which runs every 50 ms, do its work at least once. */
    private static void waitForDecoder() throws InterruptedException {
        Thread.sleep(110);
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

    private static AudioStream stream(byte[] samples, boolean seekable) {
        AudioStream stream = new AudioStream();
        stream.setupFormat(1, 16, RATE);
        InputStream in = seekable ? new SeekableSamples(samples) : new ByteArrayInputStream(samples);
        stream.updateData(in, samples.length / (2f * RATE));
        return stream;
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

    /** A sound of 6 seconds that is louder by 0.1 with each second. */
    private static byte[] steps() {
        ByteBuffer samples = ByteBuffer.allocate(6 * 2 * RATE);
        for (int i = 1; i <= 6; i++) {
            samples.put(level(i / 10f, 1f));
        }
        return samples.array();
    }

    private static byte[] tone(float frequency, float level, float seconds) {
        ByteBuffer samples = ByteBuffer.allocate(Math.round(seconds * RATE) * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; samples.hasRemaining(); i++) {
            samples.putShort((short) (level * Short.MAX_VALUE * Math.sin(2 * Math.PI * frequency * i / RATE)));
        }
        return samples.array();
    }

    /** The volume once OpenAL has faded to what was changed. */
    private float loudestAfterUpdate() {
        renderer.update(0.01f);
        alc.render(0.05f);
        return loudest(alc.render(0.1f));
    }

    private float loudest(float[] samples) {
        float max = 0;
        for (float sample : samples) {
            max = Math.max(max, Math.abs(sample));
        }
        return max / gain;
    }

    private static class SeekableSamples extends ByteArrayInputStream implements SeekableStream {

        SeekableSamples(byte[] samples) {
            super(samples);
        }

        @Override
        public void setTime(float time) {
            pos = Math.min(count, Math.round(time * RATE) * 2);
        }
    }
}
