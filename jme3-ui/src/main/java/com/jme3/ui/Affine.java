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
package com.jme3.ui;

/**
 * A transform in a plane: x' = a x + b y + x, y' = c x + d y + y.
 */
final class Affine {

    static final Affine IDENTITY = new Affine(1, 0, 0, 1, 0, 0);

    final float a;
    final float b;
    final float c;
    final float d;
    final float x;
    final float y;

    Affine(float a, float b, float c, float d, float x, float y) {
        this.a = a;
        this.b = b;
        this.c = c;
        this.d = d;
        this.x = x;
        this.y = y;
    }

    Affine multiply(Affine o) {
        return new Affine(a * o.a + b * o.c, a * o.b + b * o.d, c * o.a + d * o.c, c * o.b + d * o.d,
                a * o.x + b * o.y + x, c * o.x + d * o.y + y);
    }

    /** Tells whether everything lands on a line or a point, as with a scale of 0. */
    boolean isFlat() {
        return Math.abs(a * d - b * c) < 1e-12f;
    }

    Affine invert() {
        float det = a * d - b * c;
        float s = Math.abs(det) < 1e-12f ? 0 : 1 / det;
        float ia = d * s;
        float ib = -b * s;
        float ic = -c * s;
        float id = a * s;
        return new Affine(ia, ib, ic, id, -(ia * x + ib * y), -(ic * x + id * y));
    }

    void apply(float px, float py, float[] out) {
        out[0] = a * px + b * py + x;
        out[1] = c * px + d * py + y;
    }

    /** Tells whether a box of the other transform is an upright box in this one. */
    boolean isAlignedWith(Affine o) {
        Affine m = invert().multiply(o);
        float size = Math.abs(m.a) + Math.abs(m.b) + Math.abs(m.c) + Math.abs(m.d);
        return Math.abs(m.b) + Math.abs(m.c) < 1e-4f * size || Math.abs(m.a) + Math.abs(m.d) < 1e-4f * size;
    }
}
