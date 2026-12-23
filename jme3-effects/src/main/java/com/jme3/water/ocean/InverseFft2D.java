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

/**
 * An in-place, unnormalized, inverse 2-D FFT for square power-of-two grids of
 * complex numbers. Instances keep scratch memory and are not thread-safe.
 */
final class InverseFft2D {

    private final int size;
    private final int[] reversed;
    private final float[] cos;
    private final float[] sin;
    private final float[] columnRe;
    private final float[] columnIm;

    /**
     * @param size the number of rows and columns (a power of two, at least 2)
     */
    InverseFft2D(int size) {
        if (size < 2 || Integer.bitCount(size) != 1) {
            throw new IllegalArgumentException("size must be a power of two, at least 2: " + size);
        }
        this.size = size;
        int bits = Integer.numberOfTrailingZeros(size);
        reversed = new int[size];
        for (int i = 0; i < size; i++) {
            reversed[i] = Integer.reverse(i) >>> (32 - bits);
        }
        cos = new float[size / 2];
        sin = new float[size / 2];
        for (int i = 0; i < size / 2; i++) {
            double angle = 2.0 * Math.PI * i / size;
            cos[i] = (float) Math.cos(angle);
            sin[i] = (float) Math.sin(angle);
        }
        columnRe = new float[size];
        columnIm = new float[size];
    }

    /**
     * Replaces the coefficients c[k] with sum(c[k] * exp(2 * pi * i * k * x / size)).
     *
     * @param re the real parts, row by row
     * @param im the imaginary parts, row by row
     */
    void transform(float[] re, float[] im) {
        for (int row = 0; row < size; row++) {
            transformLine(re, im, row * size);
        }
        for (int column = 0; column < size; column++) {
            for (int row = 0, i = column; row < size; row++, i += size) {
                columnRe[row] = re[i];
                columnIm[row] = im[i];
            }
            transformLine(columnRe, columnIm, 0);
            for (int row = 0, i = column; row < size; row++, i += size) {
                re[i] = columnRe[row];
                im[i] = columnIm[row];
            }
        }
    }

    private void transformLine(float[] re, float[] im, int offset) {
        for (int i = 0; i < size; i++) {
            int j = reversed[i];
            if (j > i) {
                float swap = re[offset + i];
                re[offset + i] = re[offset + j];
                re[offset + j] = swap;
                swap = im[offset + i];
                im[offset + i] = im[offset + j];
                im[offset + j] = swap;
            }
        }
        for (int half = 1, stride = size / 2; half < size; half *= 2, stride /= 2) {
            for (int start = offset; start < offset + size; start += 2 * half) {
                for (int k = 0; k < half; k++) {
                    int a = start + k;
                    int b = a + half;
                    float c = cos[k * stride];
                    float s = sin[k * stride];
                    float bRe = re[b] * c - im[b] * s;
                    float bIm = re[b] * s + im[b] * c;
                    re[b] = re[a] - bRe;
                    im[b] = im[a] - bIm;
                    re[a] += bRe;
                    im[a] += bIm;
                }
            }
        }
    }
}
