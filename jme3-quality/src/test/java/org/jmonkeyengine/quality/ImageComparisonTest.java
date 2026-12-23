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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ImageComparisonTest {

    private static final int SIZE = 64;

    private static byte[] filled(int r, int g, int b) {
        byte[] image = new byte[SIZE * SIZE * 3];
        for (int i = 0; i < image.length; i += 3) {
            image[i] = (byte) r;
            image[i + 1] = (byte) g;
            image[i + 2] = (byte) b;
        }
        return image;
    }

    private static byte[] square(int left) {
        byte[] image = filled(30, 60, 90);
        for (int y = 20; y < 40; y++) {
            Arrays.fill(image, (y * SIZE + left) * 3, (y * SIZE + left + 20) * 3, (byte) 220);
        }
        return image;
    }

    private static ImageComparison compare(byte[] a, byte[] b) {
        return ImageComparison.of(a, b, SIZE, SIZE);
    }

    @Test
    void sameImageHasNoError() {
        ImageComparison comparison = compare(square(10), square(10));
        assertEquals(0, comparison.getDifferentPixels());
        assertEquals(0, comparison.getFlipMean(), 1e-6);
    }

    @Test
    void blackAgainstWhiteIsNearTheMaximum() {
        assertTrue(compare(filled(0, 0, 0), filled(255, 255, 255)).getFlipMean() > 0.9f);
    }

    @Test
    void smallColorChangeIsHardlyVisible() {
        float flip = compare(filled(100, 100, 100), filled(102, 102, 102)).getFlipMean();
        assertTrue(flip > 0 && flip < 0.05f, "FLIP " + flip);
    }

    @Test
    void edgeMovedByOnePixelIsExplained() {
        ImageComparison comparison = compare(square(10), square(11));
        assertTrue(comparison.getDifferentPixels() > 0);
        assertEquals(0, comparison.getUnexplainedPixels());
    }

    @Test
    void movedObjectIsNotExplained() {
        assertTrue(compare(square(10), square(16)).getUnexplainedPixels() > 0.02f);
    }

    @Test
    void timesDifferOnlyWhenRunsDo() {
        double[] before = {10, 10.4, 9.8, 10.1, 10.2, 9.9};
        double[] same = {10.1, 9.9, 10.3, 9.8, 10.2, 10};
        double[] faster = {8, 8.2, 7.9, 8.1, 8.3, 8};
        assertEquals("no clear difference", new TimeComparison(before, same).getVerdict());
        assertEquals("faster", new TimeComparison(before, faster).getVerdict());
        assertEquals("slower", new TimeComparison(faster, before).getVerdict());
    }
}
