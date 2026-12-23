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
package com.jme3.network.transport;

import java.util.Random;

/**
 * Describes a bad network, to try a game under realistic conditions on one
 * computer. Set it with
 * {@link TransportSettings#setSimulatedConditions(NetworkConditions)}. The
 * conditions apply separately to each direction, so a latency of 50 ms adds
 * 100 ms to the round trip.
 *
 * <p>Objects of this class can't be changed; the {@code with} methods return a
 * changed copy.
 */
public final class NetworkConditions {

    /** Passes everything on immediately. */
    public static final NetworkConditions PERFECT = new NetworkConditions(0, 0, 0, 0, 0);
    /** A good wired connection within a country. */
    public static final NetworkConditions BROADBAND = new NetworkConditions(15, 2, 0.001f, 0, 0);
    /** A busy wireless network. */
    public static final NetworkConditions WIFI = new NetworkConditions(25, 15, 0.02f, 0.001f, 0);
    /** A phone in motion. */
    public static final NetworkConditions MOBILE = new NetworkConditions(60, 30, 0.04f, 0.005f, 500_000);
    /** Players on different continents with a poor connection. */
    public static final NetworkConditions TERRIBLE = new NetworkConditions(120, 50, 0.1f, 0.01f, 100_000);

    private final float latency;
    private final float jitter;
    private final float loss;
    private final float duplicates;
    private final int bytesPerSecond;

    private NetworkConditions(float latency, float jitter, float loss, float duplicates, int bytesPerSecond) {
        if (!(latency >= 0) || !(jitter >= 0) || !(loss >= 0 && loss <= 1)
                || !(duplicates >= 0 && duplicates <= 1) || bytesPerSecond < 0) {
            throw new IllegalArgumentException("Invalid network conditions");
        }
        this.latency = latency;
        this.jitter = jitter;
        this.loss = loss;
        this.duplicates = duplicates;
        this.bytesPerSecond = bytesPerSecond;
    }

    /**
     * Changes the time that a packet needs in one direction.
     *
     * @param milliseconds the latency, at least 0
     * @return the changed copy
     */
    public NetworkConditions withLatency(float milliseconds) {
        return new NetworkConditions(milliseconds, jitter, loss, duplicates, bytesPerSecond);
    }

    /**
     * Changes the random time that is added to the latency of each packet.
     * Packets overtake each other when it is longer than the time between them.
     *
     * @param milliseconds the longest extra time, at least 0
     * @return the changed copy
     */
    public NetworkConditions withJitter(float milliseconds) {
        return new NetworkConditions(latency, milliseconds, loss, duplicates, bytesPerSecond);
    }

    /**
     * Changes the share of packets that never arrive.
     *
     * @param share from 0 to 1
     * @return the changed copy
     */
    public NetworkConditions withLoss(float share) {
        return new NetworkConditions(latency, jitter, share, duplicates, bytesPerSecond);
    }

    /**
     * Changes the share of packets that arrive twice.
     *
     * @param share from 0 to 1
     * @return the changed copy
     */
    public NetworkConditions withDuplicates(float share) {
        return new NetworkConditions(latency, jitter, loss, share, bytesPerSecond);
    }

    /**
     * Changes the amount of data that fits through the connection. Packets
     * queue up for at most 200 ms, and are dropped after that.
     *
     * @param bytes bytes per second, or 0 for no limit
     * @return the changed copy
     */
    public NetworkConditions withBandwidth(int bytes) {
        return new NetworkConditions(latency, jitter, loss, duplicates, bytes);
    }

    @Override
    public String toString() {
        return "NetworkConditions[latency=" + latency + " ms, jitter=" + jitter + " ms, loss=" + loss
                + ", duplicates=" + duplicates + ", bytesPerSecond=" + bytesPerSecond + "]";
    }

    /**
     * Applies the conditions to one direction of a connection.
     */
    static final class Simulator {

        private static final long LONGEST_QUEUE = 200_000_000L;

        private final NetworkConditions conditions;
        private final Random random;
        private long lineFreeAt = Long.MIN_VALUE;

        Simulator(NetworkConditions conditions, long seed) {
            this.conditions = conditions;
            this.random = new Random(seed);
        }

        /**
         * Decides about a packet.
         *
         * @param size the size of the packet in bytes
         * @param now the current time in nanoseconds
         * @param arrival receives the arrival time of each copy
         */
        void transmit(int size, long now, java.util.function.LongConsumer arrival) {
            long start = now;
            if (conditions.bytesPerSecond > 0) {
                start = Math.max(now, lineFreeAt);
                if (start - now > LONGEST_QUEUE) {
                    return;
                }
                start += size * 1_000_000_000L / conditions.bytesPerSecond;
                lineFreeAt = start;
            }
            if (random.nextFloat() < conditions.loss) {
                return;
            }
            arrival.accept(start + delay());
            if (random.nextFloat() < conditions.duplicates) {
                arrival.accept(start + delay());
            }
        }

        private long delay() {
            return (long) ((conditions.latency + conditions.jitter * random.nextFloat()) * 1_000_000L);
        }
    }
}
