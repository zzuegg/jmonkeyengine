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
package com.jme3.network.sync;

/**
 * An object of the server on a client. Its values are smoothed, and a little
 * in the past, so that there usually is a later state to move to.
 */
public final class RemoteObject {

    /** One more than the updates between a packet and its base. */
    private static final int STATES = ClientView.MAX_BASE_UPDATES + 1;
    private static final int SAMPLES = 64;
    private static final double SMOOTHING_HALF_LIFE = 0.08;
    /** After longer frames, everything jumps anyway. In seconds. */
    private static final double LONG_FRAME = 0.1;

    private final int id;
    final SyncSchema schema;
    boolean owned;
    private Object game;

    // what was received by packet, as the base of later packets
    private final int[][] states = new int[STATES][];
    private final int[] sequences = new int[STATES];
    private int received;

    // what was received by time, oldest first
    private final SyncValues[] samples = new SyncValues[SAMPLES];
    private final int[] sampleTicks = new int[SAMPLES];
    private int firstSample;
    private int sampleCount;

    private final SyncValues values;
    private final SyncValues expected;
    private final Smoothing smoothing;
    /** The last sample if there was nothing after it to move to, or -1. */
    private int waitingAfter = -1;

    final int addedTick;
    int removedTick;
    boolean removed;
    boolean announced;

    RemoteObject(int id, SyncSchema schema, int addedTick) {
        this.id = id;
        this.schema = schema;
        this.addedTick = addedTick;
        this.values = new SyncValues(schema);
        this.expected = new SyncValues(schema);
        this.smoothing = new Smoothing(schema);
    }

    /**
     * Returns the number that identifies the object, which is the same on the
     * server.
     *
     * @return the id
     */
    public int getId() {
        return id;
    }

    /**
     * Returns the fields of the object.
     *
     * @return the schema
     */
    public SyncSchema getSchema() {
        return schema;
    }

    /**
     * Returns whether this client controls the object.
     *
     * @return true if it is its owner
     */
    public boolean isOwned() {
        return owned;
    }

    /**
     * Returns whether the server removed the object.
     *
     * @return true if it gets no more updates
     */
    public boolean isRemoved() {
        return removed;
    }

    /**
     * Returns the values to show now.
     *
     * @return the live values, changed by {@link SyncClientService#update()}
     */
    public SyncValues getValues() {
        return values;
    }

    /**
     * Copies the newest values that were received, without any smoothing.
     *
     * @param store the values to change, or null for new ones
     * @return the values
     */
    public SyncValues getLatestValues(SyncValues store) {
        if (store == null) {
            store = new SyncValues(schema);
        }
        store.copy(sample(sampleCount - 1));
        return store;
    }

    /**
     * Returns the object of the game that was set for this one.
     *
     * @return the object, or null
     */
    public Object getGameObject() {
        return game;
    }

    /**
     * Remembers an object of the game, such as the spatial that shows this one.
     *
     * @param game any object, or null
     */
    public void setGameObject(Object game) {
        this.game = game;
    }

    int latestTick() {
        return sampleTick(sampleCount - 1);
    }

    private SyncValues sample(int index) {
        return samples[(firstSample + index) % SAMPLES];
    }

    private int sampleTick(int index) {
        return sampleTicks[(firstSample + index) % SAMPLES];
    }

    /** Returns the newest state in packets up to the given one, or null. */
    int[] base(int sequence) {
        for (int i = received - 1; i >= 0 && i >= received - states.length; i--) {
            if (sequences[i % states.length] <= sequence) {
                return states[i % states.length];
            }
        }
        return null;
    }

    /**
     * Takes a state from a packet.
     *
     * @param rested the state it had until restTick, or null
     */
    void receive(int sequence, int tick, int[] state, int[] rested, int restTick) {
        states[received % states.length] = state;
        sequences[received % states.length] = sequence;
        received++;
        if (rested != null) {
            addSample(restTick, rested);
        }
        addSample(tick, state);
    }

    private void addSample(int tick, int[] state) {
        if (sampleCount > 0 && tick <= sampleTick(sampleCount - 1)) {
            return;
        }
        if (sampleCount == SAMPLES) {
            dropSample();
        }
        int slot = (firstSample + sampleCount++) % SAMPLES;
        if (samples[slot] == null) {
            samples[slot] = new SyncValues(schema);
        }
        samples[slot].dequantize(state);
        sampleTicks[slot] = tick;
    }

    private void dropSample() {
        firstSample = (firstSample + 1) % SAMPLES;
        sampleCount--;
    }

    /**
     * Changes the values to those of the given time.
     *
     * @param tick the time to show
     * @param seconds the time since the last call
     * @param maxExtrapolation how many ticks to continue a movement
     */
    void show(double tick, double seconds, double maxExtrapolation) {
        int cut = values.cut;
        int last = sampleTick(sampleCount - 1);
        boolean surprised = waitingAfter >= 0 && waitingAfter != last && seconds < LONG_FRAME;
        if (surprised) {
            // the movement was continued or stopped by guess, and would be here
            if (waitingAfter == sampleTick(0)) {
                expected.copy(sample(0));
            } else {
                sampleAt(tick, maxExtrapolation, expected);
            }
            smoothing.fade(seconds, SMOOTHING_HALF_LIFE);
            smoothing.apply(expected);
        }
        // two are needed to continue the movement
        while (sampleCount > 2 && sampleTick(1) <= tick) {
            dropSample();
        }
        sampleAt(tick, maxExtrapolation, values);
        if (surprised) {
            smoothing.start(expected, values, Double.POSITIVE_INFINITY);
        } else if (values.cut != cut) {
            smoothing.stop();
        } else {
            smoothing.fade(seconds, SMOOTHING_HALF_LIFE);
        }
        smoothing.apply(values);
        waitingAfter = tick > last && announced ? last : -1;
    }

    /** Reads the oldest two samples at the given time. */
    private void sampleAt(double tick, double maxExtrapolation, SyncValues store) {
        if (sampleCount == 1) {
            store.copy(sample(0));
        } else {
            int from = sampleTick(0);
            int to = sampleTick(1);
            double time = Math.min(tick, to + maxExtrapolation);
            store.interpolate(sample(0), sample(1), (time - from) / (to - from));
        }
    }

    @Override
    public String toString() {
        return "RemoteObject[" + schema + ' ' + id + ']';
    }
}
