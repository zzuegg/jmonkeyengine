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
package com.jme3.terrain.vegetation;

/**
 * Random numbers that depend only on a position, so that every plant is the same whenever and in
 * whatever order it is created.
 */
final class PlacementRandom {

    private long state;

    /**
     * Starts the sequence of a grid point.
     */
    void setPosition(long seed, long x, long z) {
        state = mix(mix(seed ^ x * 0x9E3779B97F4A7C15L) ^ z * 0xC2B2AE3D27D4EB4FL);
    }

    /**
     * Returns the next number of the sequence, from 0 (inclusive) to 1 (exclusive).
     */
    float next() {
        state += 0x9E3779B97F4A7C15L;
        return (mix(state) >>> 40) / (float) (1 << 24);
    }

    // the finalizer of SplitMix64
    static long mix(long value) {
        long result = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        result = (result ^ (result >>> 27)) * 0x94D049BB133111EBL;
        return result ^ (result >>> 31);
    }

    /**
     * Returns smooth noise between 0 and 1.
     */
    static float noise(long seed, double x, double z) {
        long x0 = (long) Math.floor(x);
        long z0 = (long) Math.floor(z);
        float fx = (float) (x - x0);
        float fz = (float) (z - z0);
        fx = fx * fx * (3f - 2f * fx);
        fz = fz * fz * (3f - 2f * fz);
        float near = lattice(seed, x0, z0) * (1f - fx) + lattice(seed, x0 + 1, z0) * fx;
        float far = lattice(seed, x0, z0 + 1) * (1f - fx) + lattice(seed, x0 + 1, z0 + 1) * fx;
        return near * (1f - fz) + far * fz;
    }

    private static float lattice(long seed, long x, long z) {
        long hash = mix(mix(seed ^ x * 0x9E3779B97F4A7C15L) ^ z * 0xC2B2AE3D27D4EB4FL);
        return (hash >>> 40) / (float) (1 << 24);
    }
}
