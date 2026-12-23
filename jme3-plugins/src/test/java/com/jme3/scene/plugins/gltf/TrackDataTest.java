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
package com.jme3.scene.plugins.gltf;

import com.jme3.anim.Joint;
import com.jme3.anim.TransformTrack;
import com.jme3.anim.interpolator.KeyframeInterpolation;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Verifies how the keyframes of separate glTF channels are combined.
 */
public class TrackDataTest {

    /**
     * A rotation or scale channel that starts after the translation channel
     * must hold its first value until its first keyframe.
     */
    @Test
    public void testLateStartingChannels() {
        Quaternion rotation = new Quaternion().fromAngles(0f, FastMath.HALF_PI, 0f);
        Vector3f scale = new Vector3f(2f, 2f, 2f);

        TrackData data = new TrackData();
        data.translations = new Vector3f[]{new Vector3f(1f, 0f, 0f), new Vector3f(3f, 0f, 0f)};
        data.timeArrays.add(new TrackData.TimeData(new float[]{0f, 2f}, TrackData.Type.Translation));
        data.rotations = new Quaternion[]{rotation, rotation};
        data.timeArrays.add(new TrackData.TimeData(new float[]{1f, 2f}, TrackData.Type.Rotation));
        data.scales = new Vector3f[]{scale, scale};
        data.timeArrays.add(new TrackData.TimeData(new float[]{1f, 2f}, TrackData.Type.Scale));
        data.update();

        Assertions.assertArrayEquals(new float[]{0f, 1f, 2f}, data.times);
        Assertions.assertEquals(new Vector3f(1f, 0f, 0f), data.translations[0]);
        Assertions.assertEquals(new Vector3f(2f, 0f, 0f), data.translations[1]);
        Assertions.assertEquals(rotation, data.rotations[0]);
        Assertions.assertEquals(scale, data.scales[0]);
    }

    /**
     * Merging the times of a step and a spline channel must not change the
     * curve of either.
     */
    @Test
    public void testMergeKeepsCurves() {
        float[] splineTimes = {0f, 1f, 3f};
        Vector3f[] values = {new Vector3f(0f, 1f, 2f), new Vector3f(3f, -1f, 2f), new Vector3f(1f, 1f, 1f)};
        Vector3f[] in = {new Vector3f(9f, 9f, 9f), new Vector3f(1f, 0f, -2f), new Vector3f(0f, 3f, 0f)};
        Vector3f[] out = {new Vector3f(2f, 1f, 0f), new Vector3f(0f, -4f, 1f), new Vector3f(9f, 9f, 9f)};
        TransformTrack reference = new TransformTrack(new Joint("reference"), splineTimes, values, null, null);
        reference.setTranslationSpline(in, out);

        float[] stepTimes = {0.5f, 1.7f, 2f, 4f};
        Vector3f[] scales = {new Vector3f(1f, 1f, 1f), new Vector3f(2f, 2f, 2f), new Vector3f(3f, 3f, 3f),
            new Vector3f(4f, 4f, 4f)};

        TrackData data = new TrackData();
        data.translations = values;
        data.translationInTangents = in;
        data.translationOutTangents = out;
        data.timeArrays.add(new TrackData.TimeData(splineTimes, TrackData.Type.Translation,
                KeyframeInterpolation.CubicSpline));
        data.scales = scales;
        data.timeArrays.add(new TrackData.TimeData(stepTimes, TrackData.Type.Scale, KeyframeInterpolation.Step));
        // Weights at yet other times, on the same node.
        data.weights = new float[]{0f, 10f, 2f, 20f};
        data.timeArrays.add(new TrackData.TimeData(new float[]{0f, 2f}, TrackData.Type.Morph));
        data.update();

        Assertions.assertArrayEquals(new float[]{0f, 0.5f, 1f, 1.7f, 2f, 3f, 4f}, data.times);
        TransformTrack merged = new TransformTrack(new Joint("merged"), data.times, data.translations, null,
                data.scales);
        merged.setTranslationSpline(data.translationInTangents, data.translationOutTangents);
        merged.setScaleInterpolation(KeyframeInterpolation.Step);
        Transform expected = new Transform();
        Transform actual = new Transform();
        for (float time = 0f; time < 4.5f; time += 0.03f) {
            reference.getDataAtTime(time, expected);
            merged.getDataAtTime(time, actual);
            Assertions.assertEquals(0f,
                    expected.getTranslation().distance(actual.getTranslation()), 1e-4f, "time " + time);
            float scale = time < 1.7f ? 1f : time < 2f ? 2f : time < 4f ? 3f : 4f;
            Assertions.assertEquals(scale, actual.getScale().x, "time " + time);
        }

        Assertions.assertEquals(data.times.length * 2, data.weights.length);
        Assertions.assertEquals(1f, data.weights[4], 1e-6f);
        Assertions.assertEquals(15f, data.weights[5], 1e-6f);
    }
}
