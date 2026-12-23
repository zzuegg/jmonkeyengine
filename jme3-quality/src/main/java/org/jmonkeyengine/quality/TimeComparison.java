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

import java.util.Arrays;
import java.util.Random;

/**
 * Tells whether two sets of runs differ in speed by more than chance.
 *
 * <p>Each run is a process of its own. Frames of one run resemble each other much more than frames of
 * different runs do, so a run counts as a single measurement, its median.
 */
final class TimeComparison {

    private static final int RESAMPLES = 10_000;

    private final double before;
    private final double after;
    private final double low;
    private final double high;

    TimeComparison(double[] beforeRuns, double[] afterRuns) {
        before = median(beforeRuns);
        after = median(afterRuns);
        Random random = new Random(1);
        double[] ratios = new double[RESAMPLES];
        for (int i = 0; i < RESAMPLES; i++) {
            ratios[i] = median(resample(afterRuns, random)) / median(resample(beforeRuns, random));
        }
        Arrays.sort(ratios);
        low = ratios[(int) (RESAMPLES * 0.025)];
        high = ratios[(int) (RESAMPLES * 0.975)];
    }

    private static double[] resample(double[] values, Random random) {
        double[] result = new double[values.length];
        for (int i = 0; i < result.length; i++) {
            result[i] = values[random.nextInt(values.length)];
        }
        return result;
    }

    static double median(double[] values) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        int middle = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[middle] : (sorted[middle - 1] + sorted[middle]) / 2;
    }

    double getBefore() {
        return before;
    }

    double getAfter() {
        return after;
    }

    /** The time after the change as a multiple of the time before it. */
    double getRatio() {
        return after / before;
    }

    /** The lower end of the range that holds the ratio with 95% confidence. */
    double getLow() {
        return low;
    }

    double getHigh() {
        return high;
    }

    String getVerdict() {
        if (high < 1) {
            return "faster";
        }
        return low > 1 ? "slower" : "no clear difference";
    }
}
