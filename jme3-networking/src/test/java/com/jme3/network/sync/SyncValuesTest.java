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
package com.jme3.network.sync;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class SyncValuesTest {

    private final SyncSchema schema = new SyncSchema("test");
    private final VectorField position = schema.vector("position", 0.01f);
    private final RotationField rotation = schema.rotation("rotation", 11);
    private final AngleField angle = schema.angle("angle", 12);
    private final NumberField number = schema.number("number", 0.5f);
    private final IntegerField integer = schema.integer("integer");
    private final FlagField flag = schema.flag("flag");
    private final Random random = new Random(3);

    private void randomize(SyncValues values) {
        position.set(values, new Vector3f(random.nextFloat() * 2000 - 1000,
                (float) random.nextGaussian(), random.nextFloat()));
        rotation.set(values, new Quaternion((float) random.nextGaussian(), (float) random.nextGaussian(),
                (float) random.nextGaussian(), (float) random.nextGaussian()));
        angle.set(values, random.nextFloat() * 100 - 50);
        number.set(values, random.nextFloat() * 10);
        integer.set(values, random.nextInt());
        flag.set(values, random.nextBoolean());
    }

    @Test
    public void testBits() {
        BitWriter out = new BitWriter();
        int[] values = new int[2000];
        int[] sizes = new int[values.length];
        for (int i = 0; i < values.length; i++) {
            sizes[i] = random.nextInt(35);
            values[i] = random.nextInt() >> random.nextInt(32);
            int mark = out.position();
            for (int j = random.nextInt(4); j > 0; j--) {
                out.bits(-1, random.nextInt(33));
            }
            out.rewind(mark);
            if (sizes[i] <= 32) {
                out.bits(values[i], sizes[i]);
            } else if (sizes[i] == 33) {
                out.var(values[i]);
            } else {
                out.signed(values[i]);
            }
        }
        byte[] data = out.toBytes();
        assertEquals((out.position() + 7) / 8, data.length);
        BitReader in = new BitReader(data);
        for (int i = 0; i < values.length; i++) {
            if (sizes[i] < 32) {
                assertEquals(values[i] & ((1 << sizes[i]) - 1), in.bits(sizes[i]));
            } else {
                assertEquals(values[i], sizes[i] == 32 ? in.bits(32)
                        : sizes[i] == 33 ? in.var() : in.signed());
            }
        }
        assertThrows(IllegalArgumentException.class, () -> in.bits(32));
    }

    @Test
    public void testDifferencesRestoreTheValues() {
        SyncValues values = new SyncValues(schema);
        int[] base = schema.quantizedDefaults();
        for (int i = 0; i < 2000; i++) {
            if (random.nextInt(4) != 0) {
                randomize(values);
            } else {
                values.cut();
            }
            int[] q = new int[schema.quantizedSlots()];
            values.quantize(q);
            BitWriter out = new BitWriter();
            schema.write(out, base, q, true);
            assertArrayEquals(q, schema.read(new BitReader(out.toBytes()), base, true));
            base = q;

            SyncValues result = new SyncValues(schema);
            result.dequantize(q);
            assertTrue(position.get(values, null).distance(position.get(result, null)) < 0.0088f);
            assertEquals(0, FastMath.sin((angle.get(values) - angle.get(result)) / 2), 0.0005f);
            assertEquals(number.get(values), number.get(result), 0.2501f);
            assertEquals(integer.get(values), integer.get(result));
            assertEquals(flag.get(values), flag.get(result));
            float dot = Math.abs(rotation.get(values, null).dot(rotation.get(result, null)));
            assertTrue(dot > 0.999999f, "rotation " + dot);
            assertTrue(result.matches(values));
        }
    }

    @Test
    public void testUnchangedValuesCostOneBitEach() {
        SyncValues values = new SyncValues(schema);
        randomize(values);
        int[] q = new int[schema.quantizedSlots()];
        values.quantize(q);
        BitWriter out = new BitWriter();
        schema.write(out, q, q, true);
        assertEquals(7, out.position());
    }

    @Test
    public void testInterpolation() {
        SyncValues a = new SyncValues(schema);
        SyncValues b = new SyncValues(schema);
        SyncValues c = new SyncValues(schema);
        position.set(b, new Vector3f(4, 0, 0));
        angle.set(a, 3);
        angle.set(b, -3);
        rotation.set(b, new Quaternion().fromAngles(0, 1, 0).mult(-1));
        integer.set(b, 5);
        c.interpolate(a, b, 0.25);
        assertEquals(1, position.get(c, null).x, 1e-6f);
        assertEquals(3 + (FastMath.TWO_PI - 6) / 4, angle.get(c), 1e-5f);
        assertEquals(0.25f, 2 * Math.acos(Math.abs(rotation.get(c, null).getW())), 1e-3f);
        assertEquals(0, integer.get(c));
        c.interpolate(a, b, 1);
        assertEquals(5, integer.get(c));

        b.cut();
        c.interpolate(a, b, 0.75);
        assertEquals(0, position.get(c, null).x);
        c.interpolate(a, b, 1);
        assertEquals(4, position.get(c, null).x);
    }

    @Test
    public void testSmoothingFadesFromTheOldValues() {
        for (int i = 0; i < 200; i++) {
            SyncValues old = new SyncValues(schema);
            SyncValues right = new SyncValues(schema);
            randomize(old);
            randomize(right);
            integer.set(old, 0);
            integer.set(right, 0);
            flag.set(old, false);
            flag.set(right, false);
            Smoothing smoothing = new Smoothing(schema);
            smoothing.start(old, right, Double.MAX_VALUE);
            SyncValues shown = new SyncValues(schema);
            shown.set(right);
            smoothing.apply(shown);
            assertTrue(shown.matches(old));
            float last = Float.MAX_VALUE;
            for (int j = 0; j < 200; j++) {
                smoothing.fade(0.02, 0.1);
                shown.set(right);
                smoothing.apply(shown);
                float distance = position.get(shown, null).distance(position.get(right, null));
                assertTrue(distance <= last);
                last = distance;
            }
            assertTrue(shown.matches(right));
        }
    }

    @Test
    public void testManipulatedRotationIsStillARotation() {
        int[] q = new int[schema.quantizedSlots()];
        for (int i = 0; i < 100; i++) {
            for (int j = 0; j < q.length; j++) {
                q[j] = random.nextInt();
            }
            SyncValues values = new SyncValues(schema);
            values.dequantize(q);
            assertEquals(1, rotation.get(values, null).norm(), 1e-5f);
        }
    }

    @Test
    public void testUnusableValuesAreRefused() {
        SyncValues values = new SyncValues(schema);
        assertThrows(IllegalArgumentException.class,
                () -> position.set(values, new Vector3f(Float.NaN, 0, 0)));
        assertThrows(IllegalArgumentException.class,
                () -> number.set(values, Float.POSITIVE_INFINITY));
        SyncValues other = new SyncValues(new SyncSchema("other"));
        assertThrows(IllegalArgumentException.class, () -> number.set(other, 1));
        new SyncProtocol(60, 2).add(schema);
        assertThrows(IllegalStateException.class, () -> schema.flag("late"));
    }
}
