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
package com.jme3.effect.gpu;

/**
 * Decides which slots new particles use, without knowing about single
 * particles. Slots are given out in a circle, and are free again after the
 * longest possible lifetime of the particles that were emitted together.
 */
final class EmissionRing {

    private static final int MAX_BATCHES = 256;

    private final int capacity;
    private final double[] expiry = new double[MAX_BATCHES];
    // expiry of the first particles of the batch
    private final double[] opened = new double[MAX_BATCHES];
    private final int[] sizes = new int[MAX_BATCHES];
    private int firstBatch;
    private int numBatches;
    private int first;
    private int count;

    EmissionRing(int capacity) {
        this.capacity = capacity;
    }

    /**
     * Frees the slots of all particles that must be dead.
     */
    void expire(double now) {
        while (numBatches > 0 && expiry[firstBatch] <= now) {
            first = (first + sizes[firstBatch]) % capacity;
            count -= sizes[firstBatch];
            firstBatch = (firstBatch + 1) % MAX_BATCHES;
            numBatches--;
        }
    }

    /**
     * Reserves slots after the ones that are in use.
     *
     * @param wanted the number of slots
     * @param now the current time
     * @param maxLife the longest possible lifetime
     * @return the number of slots that were free, at most the wanted number
     */
    int emit(int wanted, double now, double maxLife) {
        int amount = Math.min(wanted, capacity - count);
        if (amount <= 0) {
            return 0;
        }
        double end = now + maxLife;
        int last = (firstBatch + numBatches - 1) % MAX_BATCHES;
        // Emissions that expire at almost the same time share a batch. Batches
        // stay in order of expiry, so that slots are freed in a circle.
        if (numBatches == MAX_BATCHES
                || (numBatches > 0 && end - opened[last] < maxLife * 2 / MAX_BATCHES)) {
            expiry[last] = Math.max(expiry[last], end);
            sizes[last] += amount;
        } else {
            double previous = numBatches > 0 ? expiry[last] : end;
            int next = (firstBatch + numBatches) % MAX_BATCHES;
            expiry[next] = Math.max(previous, end);
            opened[next] = end;
            sizes[next] = amount;
            numBatches++;
        }
        count += amount;
        return amount;
    }

    void clear() {
        first = (first + count) % capacity;
        count = 0;
        numBatches = 0;
    }

    /**
     * Returns the first slot in use.
     */
    int getFirst() {
        return first;
    }

    /**
     * Returns the number of slots in use, which is at least the number of
     * living particles.
     */
    int getCount() {
        return count;
    }

    int getCapacity() {
        return capacity;
    }
}
