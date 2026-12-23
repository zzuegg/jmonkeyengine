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
package com.jme3.ui.font.msdf;

/**
 * Finds the real roots of small polynomials.
 */
final class Polynomials {

    private Polynomials() {
    }

    /** Solves a*x^2 + b*x + c = 0 and returns the number of roots. */
    static int solveQuadratic(double a, double b, double c, double[] roots) {
        if (Math.abs(a) <= 1e-12 * Math.abs(b)) {
            if (b == 0) {
                return 0;
            }
            roots[0] = -c / b;
            return 1;
        }
        double discriminant = b * b - 4 * a * c;
        if (discriminant < 0) {
            return 0;
        }
        // Adding values of the same sign keeps both roots exact.
        double q = -0.5 * (b + Math.copySign(Math.sqrt(discriminant), b));
        roots[0] = q / a;
        if (q == 0 || discriminant == 0) {
            return 1;
        }
        roots[1] = c / q;
        return 2;
    }

    /** Solves a*x^3 + b*x^2 + c*x + d = 0 and returns the number of roots. */
    static int solveCubic(double a, double b, double c, double d, double[] roots) {
        if (Math.abs(a) <= 1e-9 * Math.abs(b) || a == 0) {
            return solveQuadratic(b, c, d, roots);
        }
        double bn = b / a;
        double cn = c / a;
        double dn = d / a;
        double q = (bn * bn - 3 * cn) / 9;
        double r = (bn * (2 * bn * bn - 9 * cn) + 27 * dn) / 54;
        double shift = bn / 3;
        int count;
        if (r * r < q * q * q) {
            double angle = Math.acos(Math.max(-1, Math.min(1, r / Math.sqrt(q * q * q))));
            double size = -2 * Math.sqrt(q);
            roots[0] = size * Math.cos(angle / 3) - shift;
            roots[1] = size * Math.cos((angle + 2 * Math.PI) / 3) - shift;
            roots[2] = size * Math.cos((angle - 2 * Math.PI) / 3) - shift;
            count = 3;
        } else {
            double u = Math.cbrt(Math.abs(r) + Math.sqrt(r * r - q * q * q));
            u = r < 0 ? u : -u;
            double v = u == 0 ? 0 : q / u;
            roots[0] = u + v - shift;
            count = 1;
            if (Math.abs(u - v) <= 1e-12 * Math.abs(u + v)) {
                roots[1] = -0.5 * (u + v) - shift;
                count = 2;
            }
        }
        for (int i = 0; i < count; i++) {
            double x = roots[i];
            double slope = cn + x * (2 * bn + 3 * x);
            if (slope != 0) {
                double step = (dn + x * (cn + x * (bn + x))) / slope;
                if (Math.abs(step) < 1e-3) {
                    roots[i] = x - step;
                }
            }
        }
        return count;
    }
}
