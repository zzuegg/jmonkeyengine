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
package com.jme3.water.ocean;

import java.util.Random;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class InverseFft2DTest {

    @Test
    public void matchesDirectSum() {
        int size = 16;
        Random random = new Random(3);
        float[] re = new float[size * size];
        float[] im = new float[size * size];
        for (int i = 0; i < re.length; i++) {
            re[i] = random.nextFloat() - 0.5f;
            im[i] = random.nextFloat() - 0.5f;
        }
        float[] outRe = re.clone();
        float[] outIm = im.clone();
        new InverseFft2D(size).transform(outRe, outIm);

        for (int row = 0; row < size; row++) {
            for (int column = 0; column < size; column++) {
                double sumRe = 0.0;
                double sumIm = 0.0;
                for (int m = 0; m < size; m++) {
                    for (int n = 0; n < size; n++) {
                        double angle = 2.0 * Math.PI * (n * column + m * row) / size;
                        int i = m * size + n;
                        sumRe += re[i] * Math.cos(angle) - im[i] * Math.sin(angle);
                        sumIm += re[i] * Math.sin(angle) + im[i] * Math.cos(angle);
                    }
                }
                Assertions.assertEquals(sumRe, outRe[row * size + column], 1e-4);
                Assertions.assertEquals(sumIm, outIm[row * size + column], 1e-4);
            }
        }
    }

    @Test
    public void rejectsOtherSizes() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new InverseFft2D(24));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new InverseFft2D(1));
    }
}
