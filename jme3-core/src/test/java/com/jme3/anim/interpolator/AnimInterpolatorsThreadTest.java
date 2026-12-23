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
package com.jme3.anim.interpolator;

import com.jme3.animation.CompactQuaternionArray;
import com.jme3.animation.CompactVector3Array;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies that the predefined interpolators can be used by several threads at
 * the same time, each with its own FrameInterpolator.
 */
public class AnimInterpolatorsThreadTest {

    private static final int FRAMES = 20;

    @Test
    public void testDefaultInterpolators() throws InterruptedException {
        testInterpolators(AnimInterpolators.LinearVec3f, AnimInterpolators.NLerp);
    }

    @Test
    public void testOtherInterpolators() throws InterruptedException {
        testInterpolators(AnimInterpolators.CatmullRom, AnimInterpolators.SLerp);
        testInterpolators(AnimInterpolators.CatmullRom, AnimInterpolators.SQuad);
    }

    private static void testInterpolators(AnimInterpolator<Vector3f> vectors,
            AnimInterpolator<Quaternion> quaternions) throws InterruptedException {
        float[] times = new float[FRAMES];
        Vector3f[] translations = new Vector3f[FRAMES];
        Quaternion[] rotations = new Quaternion[FRAMES];
        for (int i = 0; i < FRAMES; i++) {
            times[i] = i;
            translations[i] = new Vector3f(i, i * i, -i);
            rotations[i] = new Quaternion().fromAngles(i * 0.2f, i * 0.1f, 0f);
        }
        CompactVector3Array compactTranslations = new CompactVector3Array();
        compactTranslations.add(translations);
        compactTranslations.serialize();
        CompactQuaternionArray compactRotations = new CompactQuaternionArray();
        compactRotations.add(rotations);
        compactRotations.serialize();

        Transform[] expected = new Transform[FRAMES - 1];
        FrameInterpolator reference = newInterpolator(vectors, quaternions);
        for (int i = 0; i < expected.length; i++) {
            expected[i] = reference.interpolate(0.4f, i, compactTranslations, compactRotations, null, times).clone();
        }

        AtomicInteger errors = new AtomicInteger();
        Thread[] threads = new Thread[4];
        for (int t = 0; t < threads.length; t++) {
            int offset = t * 5;
            threads[t] = new Thread(() -> {
                FrameInterpolator interpolator = newInterpolator(vectors, quaternions);
                for (int i = 0; i < 200_000; i++) {
                    int frame = (i + offset) % expected.length;
                    Transform actual = interpolator.interpolate(0.4f, frame, compactTranslations,
                            compactRotations, null, times);
                    if (!expected[frame].equals(actual)) {
                        errors.incrementAndGet();
                    }
                }
            });
            threads[t].start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        Assertions.assertEquals(0, errors.get());
    }

    private static FrameInterpolator newInterpolator(AnimInterpolator<Vector3f> vectors,
            AnimInterpolator<Quaternion> quaternions) {
        FrameInterpolator interpolator = new FrameInterpolator();
        interpolator.setTranslationInterpolator(vectors);
        interpolator.setRotationInterpolator(quaternions);
        return interpolator;
    }
}
