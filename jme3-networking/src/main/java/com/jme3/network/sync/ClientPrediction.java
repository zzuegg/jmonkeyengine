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
 * Lets a client move its own object at once, without waiting for the server.
 * Created with {@link SyncClientService#predict}.
 *
 * <p>The client simulates its object ahead of the server, just far enough that
 * its input arrives there in time. When the server's result for a step arrives
 * and differs from the predicted one, the object is set to the server's state,
 * and the steps since then are repeated with the remembered input. The
 * correction isn't visible as a jump, because the difference fades away.
 */
public final class ClientPrediction {

    /** How long to go on without news from the server, in seconds. */
    private static final double LONGEST_SILENCE = 1;

    private static final int DELAYS = 64;

    private final SyncProtocol protocol;
    private final RemoteObject object;
    private final PredictedSimulation simulation;
    private final int rate;
    private final int history;

    // by tick % history
    private final SyncValues[] states;
    private final SyncValues[] inputs;
    private final int[][] sentInputs;
    private final double[] times;

    /** The first and last tick in the history. */
    private int firstTick;
    private int tick;
    private boolean started;
    /** The current time in ticks, usually between two of them. */
    private double now;
    private final Delays delays = new Delays(DELAYS);
    private int newReports;

    private int confirmedTick;
    private final SyncValues confirmed;
    private int confirmedInput = Integer.MIN_VALUE;

    private final SyncValues values;
    private final SyncValues shown;
    private final Smoothing smoothing;
    private double halfLife = 0.08;
    private double maxDistance = 3;
    private int corrections;
    private double lastDistance;

    ClientPrediction(SyncProtocol protocol, RemoteObject object, PredictedSimulation simulation) {
        this.protocol = protocol;
        this.object = object;
        this.simulation = simulation;
        this.rate = protocol.getTicksPerSecond();
        this.history = Math.max(ClientView.INPUTS, Integer.highestOneBit(rate) * 4);
        this.states = new SyncValues[history];
        this.inputs = new SyncValues[history];
        this.sentInputs = new int[history][];
        this.times = new double[history];
        for (int i = 0; i < history; i++) {
            states[i] = new SyncValues(object.schema);
            inputs[i] = new SyncValues(protocol.getInput());
        }
        this.confirmed = new SyncValues(object.schema);
        this.values = new SyncValues(object.schema);
        this.shown = new SyncValues(object.schema);
        this.smoothing = new Smoothing(object.schema);
        values.copy(object.getValues());
        confirmedTick = object.latestTick();
        object.getLatestValues(confirmed);
    }

    /**
     * Returns the predicted object.
     *
     * @return the object
     */
    public RemoteObject getObject() {
        return object;
    }

    /**
     * Returns the values to show now. They move smoothly, even if a frame is
     * between two steps, or if the prediction was just corrected.
     *
     * @return the live values, changed by {@link SyncClientService#update()}
     */
    public SyncValues getValues() {
        return values;
    }

    /**
     * Returns the number of the last simulated step.
     *
     * @return the number, or 0 if the prediction hasn't started yet
     */
    public int getTick() {
        return started ? tick : 0;
    }

    /**
     * Returns the moment that {@link #getValues()} shows. Use it for whatever
     * else moves with the time and touches the object, like a lift that it
     * stands on.
     *
     * @return the moment in ticks, usually between two steps, or 0 if the
     * prediction hasn't started yet
     */
    public double getViewTick() {
        if (!started) {
            return 0;
        }
        return tick > firstTick ? tick - 1 + (now - Math.floor(now)) : tick;
    }

    /**
     * Returns how often the prediction was wrong. If this grows all the time
     * without contact to other objects, the simulation doesn't do the same on
     * both sides, or its state is incomplete.
     *
     * @return the number of corrections
     */
    public int getCorrections() {
        return corrections;
    }

    /**
     * Returns how far the last correction moved the object.
     *
     * @return the largest change of a vector in the state
     */
    public double getLastCorrection() {
        return lastDistance;
    }

    /**
     * Sets how corrections are hidden.
     *
     * @param halfLife the time in seconds until half of a correction is
     * visible. The default is 0.08.
     * @param maxDistance larger corrections are visible at once. The default is
     * 3 units.
     */
    public void setSmoothing(double halfLife, double maxDistance) {
        if (!(halfLife > 0) || !(maxDistance >= 0)) {
            throw new IllegalArgumentException("Not usable: " + halfLife + ", " + maxDistance);
        }
        this.halfLife = halfLife;
        this.maxDistance = maxDistance;
    }

    // ---- called by the service

    /** Called when the server tells how late an input was. */
    void inputArrived(int inputTick, int margin) {
        if (started && inputTick > firstTick && inputTick <= tick) {
            // the step that the server was about to do when the input arrived,
            // relative to the time when the input was made
            delays.add(inputTick - margin - times[slot(inputTick)] * rate);
            newReports++;
        }
    }

    /**
     * Called when the server goes on after all its ticks were delayed, and again
     * when it turns out that they were less late.
     */
    void serverStoodStill(double ticks, boolean first) {
        if (first) {
            newReports = 0;
        }
        // those that were made since then are right
        delays.shift(-ticks, newReports);
    }

    void inputConfirmed(int inputTick) {
        confirmedInput = Math.max(confirmedInput, inputTick);
    }

    /** Called when the state of the object after a tick arrived. */
    void stateArrived(int serverTick) {
        confirmedTick = serverTick;
        object.getLatestValues(confirmed);
        if (!started) {
            return;
        }
        if (serverTick > tick || serverTick < firstTick) {
            // nothing to compare it with
            started = false;
            return;
        }
        SyncValues predicted = states[slot(serverTick)];
        if (predicted.matches(confirmed)) {
            return;
        }
        corrections++;
        shown.copy(values);
        simulation.load(confirmed);
        predicted.copy(confirmed);
        for (int t = serverTick + 1; t <= tick; t++) {
            step(t, true);
        }
        interpolate();
        lastDistance = smoothing.start(shown, values, maxDistance);
        smoothing.apply(values);
    }

    /**
     * Simulates up to the given time.
     *
     * @param time the local time in seconds
     * @param seconds the time since the last call
     * @param serverTick a guess of the server's current tick
     * @param silence the time in seconds since the last news from the server
     */
    void update(double time, double seconds, double serverTick, double silence) {
        double target = delays.isEmpty()
                // the first inputs tell how long they really take
                ? serverTick + rate * 0.1
                : time * rate + delays.get() + 1;
        // Without news, the server may stand still. The further this goes on, the
        // longer the player's input takes to have an effect afterwards.
        double longest = Math.max(LONGEST_SILENCE, 4.0 * protocol.getTicksPerUpdate() / rate);
        boolean waits = silence > longest;
        if (waits) {
            target -= (silence - longest) * rate;
        }
        double before = started ? now : target;
        if (!started) {
            start(target);
        } else {
            double error = target - now;
            if (Math.abs(error) > 2 * rate) {
                start(target);
            } else {
                now += seconds * rate * (1 + Math.max(-0.5, Math.min(1, 2 * error / rate)));
            }
        }
        if (waits) {
            now = Math.max(before, Math.min(now, target));
        }
        // the server doesn't take more
        now = Math.min(now, confirmedTick + history - 2);
        if (Math.floor(now) - tick > rate / 2.0) {
            // the game stood still for a while
            start(now);
        }
        while (tick < Math.floor(now)) {
            tick++;
            int slot = slot(tick);
            simulation.readInput(inputs[slot]);
            int[] sent = new int[protocol.getInput().quantizedSlots()];
            inputs[slot].quantize(sent);
            inputs[slot].dequantize(sent);
            sentInputs[slot] = sent;
            times[slot] = time;
            step(tick, false);
        }
        firstTick = Math.max(firstTick, tick - history + 1);
        interpolate();
        smoothing.fade(seconds, halfLife);
        smoothing.apply(values);
    }

    private void start(double target) {
        now = Math.max(target, confirmedTick);
        // don't simulate a long time at once
        now = Math.min(now, confirmedTick + rate);
        started = true;
        tick = confirmedTick;
        firstTick = tick;
        simulation.load(confirmed);
        states[slot(tick)].copy(confirmed);
        smoothing.stop();
    }

    private void step(int t, boolean replay) {
        int slot = slot(t);
        simulation.step(inputs[slot], t, replay);
        // what the simulation doesn't know stays as the server set it
        states[slot].copy(states[slot(t - 1)]);
        simulation.save(states[slot]);
    }

    private void interpolate() {
        if (tick > firstTick) {
            values.interpolate(states[slot(tick - 1)], states[slot(tick)], now - Math.floor(now));
        } else {
            values.copy(states[slot(tick)]);
        }
    }

    private int slot(int t) {
        return Math.floorMod(t, history);
    }

    /** Writes all inputs the server may not have yet. Returns false if none. */
    boolean write(BitWriter out) {
        if (!started || tick == firstTick) {
            return false;
        }
        int from = Math.max(Math.max(firstTick, confirmedInput) + 1, tick - 126);
        if (from > tick) {
            return false;
        }
        out.bit(true);
        out.bits(from, 32);
        out.bits(tick - from + 1, 7);
        int[] base = protocol.getInput().quantizedDefaults();
        for (int t = from; t <= tick; t++) {
            int[] input = sentInputs[slot(t)];
            boolean changed = !java.util.Arrays.equals(base, input);
            out.bit(changed);
            if (changed) {
                protocol.getInput().write(out, base, input, true);
                base = input;
            }
        }
        return true;
    }
}
