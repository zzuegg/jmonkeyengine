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
package com.jme3.anim;

import com.jme3.anim.interpolator.KeyframeInterpolation;
import com.jme3.asset.DesktopAssetManager;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Transform;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Verifies how animation tracks get the values between keyframes.
 */
public class KeyframeInterpolationTest {

    private static final float[] TIMES = {0f, 0.5f, 2f, 2.25f};
    private static final Vector3f[] VECTORS = {new Vector3f(0f, 1f, 2f), new Vector3f(4f, 3f, 1f),
        new Vector3f(-1f, 0f, 5f), new Vector3f(2f, 2f, 2f)};

    private static TransformTrack createTrack() {
        Quaternion[] rotations = new Quaternion[TIMES.length];
        for (int i = 0; i < rotations.length; i++) {
            rotations[i] = new Quaternion().fromAngles(0f, 0f, i * 0.5f);
        }
        return new TransformTrack(new Joint("joint"), TIMES, VECTORS, rotations, VECTORS);
    }

    private static Transform sample(TransformTrack track, double time) {
        Transform result = new Transform();
        track.getDataAtTime(time, result);
        return result;
    }

    private static void assertClose(Vector3f expected, Vector3f actual) {
        assertEquals(0f, expected.distance(actual), 1e-4f, () -> expected + " != " + actual);
    }

    @Test
    public void testLinearIsDefault() {
        TransformTrack track = createTrack();
        assertEquals(KeyframeInterpolation.Linear, track.getTranslationInterpolation());
        for (float time = 0f; time < 2.25f; time += 0.01f) {
            int i = 0;
            while (TIMES[i + 1] < time) {
                ++i;
            }
            float t = (time - TIMES[i]) / (TIMES[i + 1] - TIMES[i]);
            assertClose(FastMath.interpolateLinear(t, VECTORS[i], VECTORS[i + 1]),
                    sample(track, time).getTranslation());
        }
        assertClose(VECTORS[3], sample(track, 9.0).getTranslation());
    }

    @Test
    public void testStep() {
        TransformTrack track = createTrack();
        track.setTranslationInterpolation(KeyframeInterpolation.Step);
        track.setRotationInterpolation(KeyframeInterpolation.Step);

        assertClose(VECTORS[0], sample(track, 0.0).getTranslation());
        assertClose(VECTORS[0], sample(track, 0.499).getTranslation());
        assertClose(VECTORS[1], sample(track, 0.5).getTranslation());
        assertClose(VECTORS[1], sample(track, 1.999).getTranslation());
        assertClose(VECTORS[2], sample(track, 2.0).getTranslation());
        assertClose(VECTORS[3], sample(track, 2.25).getTranslation());
        assertClose(VECTORS[3], sample(track, 3.0).getTranslation());
        assertEquals(new Quaternion().fromAngles(0f, 0f, 0.5f), sample(track, 1.5).getRotation());
        // The scale still blends.
        assertClose(FastMath.interpolateLinear(0.5f, VECTORS[0], VECTORS[1]), sample(track, 0.25).getScale());
    }

    /**
     * A Hermite spline reproduces a cubic polynomial exactly.
     */
    @Test
    public void testCubicSpline() {
        Vector3f[] values = new Vector3f[TIMES.length];
        Vector3f[] tangents = new Vector3f[TIMES.length];
        float[] weights = new float[TIMES.length * 2];
        float[] weightTangents = new float[TIMES.length * 2];
        for (int i = 0; i < TIMES.length; i++) {
            float t = TIMES[i];
            values[i] = new Vector3f(cubic(t), 1f, 2f * t);
            tangents[i] = new Vector3f(cubicSlope(t), 0f, 2f);
            weights[i * 2] = cubic(t);
            weightTangents[i * 2] = cubicSlope(t);
            weights[i * 2 + 1] = t;
            weightTangents[i * 2 + 1] = 1f;
        }
        TransformTrack track = new TransformTrack(new Joint("joint"), TIMES, values, null, values);
        track.setTranslationSpline(tangents, tangents);
        track.setScaleSpline(tangents, tangents);
        MorphTrack morphTrack = new MorphTrack(null, TIMES, weights, 2);
        morphTrack.setSpline(weightTangents, weightTangents);

        float[] morph = new float[2];
        for (float time = 0f; time <= 2.25f; time += 0.05f) {
            Vector3f expected = new Vector3f(cubic(time), 1f, 2f * time);
            assertClose(expected, sample(track, time).getTranslation());
            assertClose(expected, sample(track, time).getScale());
            morphTrack.getDataAtTime(time, morph);
            assertArrayEquals(new float[]{cubic(time), time}, morph, 1e-4f);
        }
        assertClose(values[3], sample(track, 5.0).getTranslation());
    }

    private static float cubic(float t) {
        return t * t * t - 2f * t * t + 3f;
    }

    private static float cubicSlope(float t) {
        return 3f * t * t - 4f * t;
    }

    @Test
    public void testRotationSplineIsNormalized() {
        TransformTrack track = createTrack();
        Quaternion[] tangents = new Quaternion[TIMES.length];
        for (int i = 0; i < tangents.length; i++) {
            tangents[i] = new Quaternion(0.3f, 0f, 0.5f, 0f);
        }
        track.setRotationSpline(tangents, tangents);
        for (float time = 0f; time <= 2.5f; time += 0.1f) {
            assertEquals(1f, sample(track, time).getRotation().norm(), 1e-4f);
        }
        assertEquals(1f, FastMath.abs(new Quaternion().fromAngles(0f, 0f, 1f)
                .dot(sample(track, 2.0).getRotation())), 1e-4f);
    }

    /**
     * Opposite quaternions are the same rotation, but a spline between them
     * passes through 0.
     */
    @Test
    public void testRotationSplineThroughZero() {
        Quaternion[] rotations = {new Quaternion(0f, 0f, 0f, 1f), new Quaternion(0f, 0f, 0f, -1f)};
        Quaternion zero = new Quaternion(0f, 0f, 0f, 0f);
        TransformTrack track = new TransformTrack(new Joint("joint"), new float[]{0f, 1f}, null, rotations, null);
        track.setRotationSpline(new Quaternion[]{zero, zero}, new Quaternion[]{zero, zero});
        assertEquals(1f, sample(track, 0.5).getRotation().norm(), 1e-6f);
    }

    @Test
    public void testSaveAndLoad() {
        TransformTrack track = createTrack();
        track.setTranslationSpline(VECTORS, VECTORS);
        track.setScaleInterpolation(KeyframeInterpolation.Step);
        TransformTrack copy = BinaryExporter.saveAndLoad(new DesktopAssetManager(), track);
        assertEquals(KeyframeInterpolation.CubicSpline, copy.getTranslationInterpolation());
        assertEquals(KeyframeInterpolation.Linear, copy.getRotationInterpolation());
        assertEquals(KeyframeInterpolation.Step, copy.getScaleInterpolation());
        for (float time = 0f; time < 2.5f; time += 0.1f) {
            assertEquals(sample(track, time), sample(copy, time));
        }

        MorphTrack morphTrack = new MorphTrack(new Geometry("target"), TIMES, new float[]{0f, 1f, 0f, 1f}, 1);
        morphTrack.setSpline(new float[]{1f, 2f, 3f, 4f}, new float[]{4f, 3f, 2f, 1f});
        MorphTrack morphCopy = BinaryExporter.saveAndLoad(new DesktopAssetManager(), morphTrack);
        float[] expected = new float[1];
        float[] actual = new float[1];
        morphTrack.getDataAtTime(1.2, expected);
        morphCopy.getDataAtTime(1.2, actual);
        assertArrayEquals(expected, actual);
    }

    @Test
    public void testSplineNeedsMatchingTangents() {
        TransformTrack track = createTrack();
        assertThrows(IllegalArgumentException.class,
                () -> track.setTranslationInterpolation(KeyframeInterpolation.CubicSpline));
        assertThrows(IllegalArgumentException.class,
                () -> track.setTranslationSpline(new Vector3f[1], new Vector3f[1]));

        track.setTranslationSpline(VECTORS, VECTORS);
        track.setKeyframesTranslation(VECTORS);
        assertEquals(KeyframeInterpolation.Linear, track.getTranslationInterpolation());
    }
}
