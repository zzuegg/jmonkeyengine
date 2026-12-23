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
package jme3tools.shader;

import com.jme3.math.FastMath;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.stream.IntStream;

/**
 * Creates the table that shaders need for the reflections of area lights, which is
 * Common/Textures/AreaLight.dds. Run it again if the reflection model in PBR.glsllib changes.
 * <p>
 * For each roughness and direction of view, a matrix turns a clamped cosine into something close
 * to the reflection model, so that light from a polygon can be calculated exactly. See "Real-Time
 * Polygonal-Light Shading with Linearly Transformed Cosines" by Heitz, Dupuy, Hill and Neubelt.
 * <p>
 * Columns are the roughness, from 0 to 1, rows are sqrt(1 - cosine of the angle to the normal).
 * The first half of the rows has the inverse matrix, divided by its middle: the numbers of
 * the first row (x, z), and the last row (x, z). The other numbers are 0. The second half has the
 * share of reflected light, without and with the additional part at low angles, as a factor of
 * the reflectance at the front and what is added to it.
 */
public final class AreaLightTable {

    /** The number of columns, and half of the number of rows. */
    static final int SIZE = 64;
    /** As in PBR.glsllib. */
    private static final double MIN_ALPHA = 0.0064;
    private static final int SAMPLES = 32;
    private static final double LAST_ANGLE = 1.57;

    /** The reflection of light from one direction of view, with a normal of (0, 0, 1). */
    static final class Lobe {
        private final double alpha;
        private final double viewX;
        private final double viewZ;
        /** The share of light that a surface with a reflectance of 1 reflects. */
        double share;
        /** The part of it that surfaces with a reflectance of 0 reflect too. */
        double fresnelShare;
        private double averageX;
        private double averageZ;

        Lobe(double roughness, double viewCosine) {
            alpha = Math.max(roughness * roughness, MIN_ALPHA);
            viewZ = viewCosine;
            viewX = Math.sqrt(Math.max(0, 1 - viewCosine * viewCosine));
        }

        /** Like PBR_ComputeDirectLight, without color. */
        double evaluate(double x, double y, double z) {
            if (z <= 0) {
                return 0;
            }
            double hx = x + viewX;
            double hz = z + viewZ;
            double length = Math.sqrt(hx * hx + y * y + hz * hz);
            double cosine = hz / length;
            double k = alpha * 0.5;
            double masking = (viewZ + Math.sqrt((viewZ - viewZ * k) * viewZ + k))
                    * (z + Math.sqrt((z - z * k) * z + k));
            return distribution(cosine) / Math.max(masking, 0.01) * z;
        }

        private double distribution(double cosine) {
            double sum = cosine * cosine * (alpha * alpha - 1) + 1;
            return alpha * alpha / (Math.PI * sum * sum);
        }

        /** The probability of {@link #sample}. */
        double getDensity(double x, double y, double z) {
            double hx = x + viewX;
            double hz = z + viewZ;
            double length = Math.sqrt(hx * hx + y * y + hz * hz);
            double viewDotHalf = (viewX * hx + viewZ * hz) / length;
            return distribution(hz / length) * hz / length / (4 * viewDotHalf);
        }

        void sample(double u, double v, double[] store) {
            double cosine = Math.sqrt((1 - u) / (1 + (alpha * alpha - 1) * u));
            double sine = Math.sqrt(Math.max(0, 1 - cosine * cosine));
            double hx = sine * Math.cos(2 * Math.PI * v);
            double hy = sine * Math.sin(2 * Math.PI * v);
            double dot = viewX * hx + viewZ * cosine;
            store[0] = 2 * dot * hx - viewX;
            store[1] = 2 * dot * hy;
            store[2] = 2 * dot * cosine - viewZ;
        }

        /** Finds how much light is reflected, and to where. */
        void integrate(int samples) {
            double[] d = new double[3];
            share = 0;
            fresnelShare = 0;
            averageX = 0;
            averageZ = 0;
            for (int i = 0; i < samples * samples; i++) {
                sample((i / samples + 0.5) / samples, (i % samples + 0.5) / samples, d);
                double value = evaluate(d[0], d[1], d[2]);
                if (value <= 0) {
                    continue;
                }
                value /= getDensity(d[0], d[1], d[2]) * samples * samples;
                double hx = d[0] + viewX;
                double hz = d[2] + viewZ;
                double viewDotHalf = (viewX * hx + viewZ * hz) / Math.sqrt(hx * hx + d[1] * d[1] + hz * hz);
                share += value;
                fresnelShare += value * Math.pow(2, (-5.55473 * viewDotHalf - 6.98316) * viewDotHalf);
                averageX += value * d[0];
                averageZ += value * d[2];
            }
            double length = Math.sqrt(averageX * averageX + averageZ * averageZ);
            averageX /= length;
            averageZ /= length;
        }
    }

    /** A cosine around the normal, changed by a matrix. */
    static final class Fit {
        /** The scale in x and y, and the shear. */
        final double[] shape;
        private final double axisX;
        private final double axisZ;
        /** The inverse matrix. */
        final double i00;
        final double i02;
        final double i11;
        final double i20;
        final double i22;
        private final double determinant;

        Fit(double[] shape, double axisX, double axisZ) {
            this.shape = shape;
            this.axisX = axisX;
            this.axisZ = axisZ;
            double sx = Math.max(shape[0], 1e-7);
            double sy = Math.max(shape[1], 1e-7);
            // The matrix is the frame of the axis times (sx, 0, shear; 0, sy, 0; 0, 0, 1).
            double m00 = axisZ * sx;
            double m02 = axisZ * shape[2] + axisX;
            double m20 = -axisX * sx;
            double m22 = -axisX * shape[2] + axisZ;
            double det = m00 * m22 - m02 * m20;
            i00 = m22 / det;
            i02 = -m02 / det;
            i20 = -m20 / det;
            i22 = m00 / det;
            i11 = 1 / sy;
            determinant = i11 / Math.abs(det);
        }

        /** Returns the density in a direction. */
        double evaluate(double x, double y, double z) {
            double ox = i00 * x + i02 * z;
            double oy = i11 * y;
            double oz = i20 * x + i22 * z;
            if (oz <= 0) {
                return 0;
            }
            double lengthSquared = ox * ox + oy * oy + oz * oz;
            return oz * determinant / (Math.PI * lengthSquared * lengthSquared);
        }

        void sample(double u, double v, double[] store) {
            double radius = Math.sqrt(u);
            double cosine = Math.sqrt(1 - u);
            double x = radius * Math.cos(2 * Math.PI * v) * Math.max(shape[0], 1e-7) + shape[2] * cosine;
            double y = radius * Math.sin(2 * Math.PI * v) * Math.max(shape[1], 1e-7);
            double length = Math.sqrt(x * x + y * y + cosine * cosine);
            store[0] = (axisZ * x + axisX * cosine) / length;
            store[1] = y / length;
            store[2] = (-axisX * x + axisZ * cosine) / length;
        }

        double getError(Lobe lobe) {
            double[] d = new double[3];
            double error = 0;
            for (int i = 0; i < SAMPLES * SAMPLES; i++) {
                double u = (i / SAMPLES + 0.5) / SAMPLES;
                double v = (i % SAMPLES + 0.5) / SAMPLES;
                sample(u, v, d);
                error += getError(lobe, d);
                lobe.sample(u, v, d);
                error += getError(lobe, d);
            }
            return error / (SAMPLES * SAMPLES);
        }

        private double getError(Lobe lobe, double[] d) {
            double own = evaluate(d[0], d[1], d[2]);
            double difference = Math.abs(lobe.evaluate(d[0], d[1], d[2]) - own * lobe.share);
            double density = own + lobe.getDensity(d[0], d[1], d[2]);
            return density > 0 ? difference * difference * difference / density : 0;
        }
    }

    private AreaLightTable() {
    }

    /** Finds the matrix for a lobe, starting from that of a similar one. */
    private static Fit fit(Lobe lobe, double[] start, boolean fromFront) {
        double axisX = fromFront ? 0 : lobe.averageX;
        double axisZ = fromFront ? 1 : lobe.averageZ;
        // The method of Nelder and Mead
        int n = fromFront ? 1 : 3;
        double[][] points = new double[n + 1][];
        double[] errors = new double[n + 1];
        for (int i = 0; i <= n; i++) {
            points[i] = start.clone();
            if (i > 0) {
                points[i][i - 1] += i == 3 ? 0.05 : Math.max(0.05 * start[i - 1], 1e-4);
            }
            errors[i] = getError(lobe, points[i], axisX, axisZ, fromFront);
        }
        for (int step = 0; step < 100; step++) {
            for (int i = 1; i <= n; i++) {
                for (int k = i; k > 0 && errors[k] < errors[k - 1]; k--) {
                    double[] p = points[k];
                    points[k] = points[k - 1];
                    points[k - 1] = p;
                    double e = errors[k];
                    errors[k] = errors[k - 1];
                    errors[k - 1] = e;
                }
            }
            if (errors[n] - errors[0] <= 1e-6 * errors[0]) {
                break;
            }
            double[] center = new double[3];
            for (int i = 0; i < n; i++) {
                for (int k = 0; k < 3; k++) {
                    center[k] += points[i][k] / n;
                }
            }
            double[] reflected = mix(center, points[n], -1);
            double error = getError(lobe, reflected, axisX, axisZ, fromFront);
            if (error < errors[0]) {
                double[] expanded = mix(center, points[n], -2);
                double expandedError = getError(lobe, expanded, axisX, axisZ, fromFront);
                boolean better = expandedError < error;
                points[n] = better ? expanded : reflected;
                errors[n] = better ? expandedError : error;
            } else if (error < errors[n - 1]) {
                points[n] = reflected;
                errors[n] = error;
            } else {
                double[] contracted = mix(center, error < errors[n] ? reflected : points[n], 0.5);
                double contractedError = getError(lobe, contracted, axisX, axisZ, fromFront);
                if (contractedError < Math.min(error, errors[n])) {
                    points[n] = contracted;
                    errors[n] = contractedError;
                } else {
                    for (int i = 1; i <= n; i++) {
                        points[i] = mix(points[0], points[i], 0.5);
                        errors[i] = getError(lobe, points[i], axisX, axisZ, fromFront);
                    }
                }
            }
        }
        int best = 0;
        for (int i = 1; i <= n; i++) {
            best = errors[i] < errors[best] ? i : best;
        }
        return create(points[best], axisX, axisZ, fromFront);
    }

    private static double[] mix(double[] a, double[] b, double amount) {
        double[] result = new double[a.length];
        for (int i = 0; i < a.length; i++) {
            result[i] = a[i] + (b[i] - a[i]) * amount;
        }
        return result;
    }

    private static Fit create(double[] shape, double axisX, double axisZ, boolean fromFront) {
        // From the front, the reflection is round.
        double[] s = {Math.max(shape[0], 1e-7), Math.max(fromFront ? shape[0] : shape[1], 1e-7),
            fromFront ? 0 : shape[2]};
        return new Fit(s, axisX, axisZ);
    }

    private static double getError(Lobe lobe, double[] shape, double axisX, double axisZ, boolean fromFront) {
        return create(shape, axisX, axisZ, fromFront).getError(lobe);
    }

    /**
     * Calculates the table.
     *
     * @return four numbers for each column of each row
     */
    static float[] create() {
        float[] table = new float[SIZE * SIZE * 2 * 4];
        double[][] front = new double[SIZE][];
        double[] start = {1, 1, 0};
        for (int x = SIZE - 1; x >= 0; x--) {
            start = fitCell(table, x, 0, start);
            front[x] = start;
        }
        IntStream.range(0, SIZE).parallel().forEach(x -> {
            double[] shape = front[x];
            for (int y = 1; y < SIZE; y++) {
                shape = fitCell(table, x, y, shape);
            }
        });
        return table;
    }

    private static double[] fitCell(float[] table, int x, int y, double[] start) {
        double s = (double) y / (SIZE - 1);
        Lobe lobe = new Lobe((double) x / (SIZE - 1), Math.max(1 - s * s, Math.cos(LAST_ANGLE)));
        lobe.integrate(128);
        Fit fit = fit(lobe, start, y == 0);
        int i = (x + SIZE * y) * 4;
        table[i] = (float) (fit.i00 / fit.i11);
        table[i + 1] = (float) (fit.i02 / fit.i11);
        table[i + 2] = (float) (fit.i20 / fit.i11);
        table[i + 3] = (float) (fit.i22 / fit.i11);
        i += SIZE * SIZE * 4;
        table[i] = (float) (lobe.share - lobe.fresnelShare);
        table[i + 1] = (float) lobe.fresnelShare;
        return fit.shape;
    }

    private static void write(float[] table, OutputStream out) throws IOException {
        ByteBuffer data = ByteBuffer.allocate(128 + table.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        // A DDS file with half floats, see DDSLoader.
        data.putInt(0x20534444).putInt(124).putInt(0x100f).putInt(SIZE * 2).putInt(SIZE).putInt(SIZE * 8);
        data.position(76);
        data.putInt(32).putInt(4).putInt(113);
        data.position(108);
        data.putInt(0x1000);
        data.position(128);
        for (float value : table) {
            data.putShort(FastMath.convertFloatToHalf(value));
        }
        new DataOutputStream(out).write(data.array());
    }

    /**
     * Writes the file.
     *
     * @param args the path of the file
     * @throws IOException if it can't be written
     */
    public static void main(String[] args) throws IOException {
        try (OutputStream out = Files.newOutputStream(Paths.get(args[0]))) {
            write(create(), out);
        }
    }
}
