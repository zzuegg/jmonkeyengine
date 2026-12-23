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
package org.jmonkeyengine.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

/** Puts known artifacts into a moving picture and checks that each is found, and only that one. */
class TemporalMetricsTest {

    private static final int WIDTH = 128;
    private static final int HEIGHT = 96;
    private static final int FRAMES = 20;

    /** Bright discs on a smooth background, moving right by 3 pixels per frame. */
    private static float[] scene(float t) {
        float[] image = new float[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                float dx = Math.floorMod(Math.round(x - 3 * t), 48) - 24;
                float dy = y % 48 - 24;
                float disc = Math.max(0, Math.min(1, 12 - (float) Math.hypot(dx, dy)));
                image[y * WIDTH + x] = 60 + 0.3f * y + 110 * disc;
            }
        }
        return image;
    }

    private interface Artifact {
        float[] apply(int frame);
    }

    private static FrameSequence sequence(Artifact artifact) {
        FrameSequence sequence = new FrameSequence(WIDTH, HEIGHT);
        for (int t = 0; t < FRAMES; t++) {
            float[] gray = artifact.apply(t);
            byte[] rgb = new byte[gray.length * 3];
            for (int i = 0; i < rgb.length; i++) {
                rgb[i] = (byte) Math.max(0, Math.min(255, Math.round(gray[i / 3])));
            }
            sequence.add(rgb);
        }
        return sequence;
    }

    private static TemporalMetrics measure(Artifact artifact) {
        return TemporalMetrics.of(sequence(TemporalMetricsTest::scene), sequence(artifact));
    }

    @Test
    void cleanMotionHasNoArtifacts() {
        TemporalMetrics metrics = measure(TemporalMetricsTest::scene);
        assertEquals(0, metrics.getNoise());
        assertEquals(0, metrics.getFlicker());
        assertEquals(0, metrics.getWorstGhosting());
    }

    @Test
    void ghostIsMeasuredWithItsOpacity() {
        TemporalMetrics metrics = measure(t -> {
            float[] now = scene(t);
            float[] past = scene(t - 2);
            for (int i = 0; i < now.length; i++) {
                now[i] = 0.8f * now[i] + 0.2f * past[i];
            }
            return now;
        });
        assertEquals(0.2f, metrics.getGhosting(), 0.05f);
        assertTrue(metrics.getWorstGhosting() > 0.1f, metrics.toString());
    }

    @Test
    void blurIsNotGhosting() {
        TemporalMetrics metrics = measure(t -> {
            float[] now = scene(t);
            float[] past = scene(t - 1);
            float[] future = scene(t + 1);
            for (int i = 0; i < now.length; i++) {
                now[i] = 0.6f * now[i] + 0.2f * past[i] + 0.2f * future[i];
            }
            return now;
        });
        assertTrue(metrics.getGhosting() < 0.02f, metrics.toString());
    }

    @Test
    void constantNoiseIsNoiseButDoesNotFlicker() {
        TemporalMetrics metrics = measure(t -> {
            Random random = new Random(1);
            float[] now = scene(t);
            for (int i = 0; i < now.length; i++) {
                now[i] += (float) random.nextGaussian() * 5;
            }
            return now;
        });
        assertEquals(5, metrics.getNoise(), 1);
        assertTrue(metrics.getFlicker() < 0.5f, metrics.toString());
        assertTrue(metrics.getGhosting() < 0.02f, metrics.toString());
    }

    @Test
    void changingBrightnessFlickersWithoutNoise() {
        TemporalMetrics metrics = measure(t -> {
            float[] now = scene(t);
            for (int i = 0; i < now.length; i++) {
                now[i] += t % 2 == 0 ? 4 : 0;
            }
            return now;
        });
        assertEquals(4, metrics.getFlicker(), 0.3f);
        assertTrue(metrics.getNoise() < 0.5f, metrics.toString());
    }

    @Test
    void singleFireflyIsVisibleInTheWorstPixels() {
        TemporalMetrics metrics = measure(t -> {
            float[] now = scene(t);
            for (int i = 0; i < 16; i++) {
                now[40 * WIDTH + 40 + i * 2] += t % 5 == 0 ? 80 : 0;
            }
            return now;
        });
        assertTrue(metrics.getWorstFlicker() > 20, metrics.toString());
        assertTrue(metrics.getFlicker() < 3, metrics.toString());
    }
}
