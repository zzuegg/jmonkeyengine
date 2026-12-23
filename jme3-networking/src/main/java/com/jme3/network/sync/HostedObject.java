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

import com.jme3.network.HostedConnection;

/**
 * An object of the game that the server keeps in sync on the clients. Created
 * with {@link SyncHostedService#create(SyncSchema)}. The game writes the
 * current state into its values, as often as it wants.
 */
public final class HostedObject {

    /** How many different states are remembered. */
    static final int HISTORY = 64;

    private final SyncHostedService service;
    private final int id;
    final SyncSchema schema;
    final int schemaIndex;
    private final SyncValues values;
    private final Object game;
    private HostedConnection owner;
    private boolean removed;

    /**
     * States of the past. Version v is at v % HISTORY, and was current from
     * its first to its last tick.
     */
    private final int[][] states = new int[HISTORY][];
    private final int[] firstTicks = new int[HISTORY];
    private final int[] lastTicks = new int[HISTORY];
    private int version;
    private int[] scratch;

    // for reading the past
    private SyncValues before;
    private SyncValues after;

    HostedObject(SyncHostedService service, int id, SyncSchema schema, int schemaIndex, Object game) {
        this.service = service;
        this.id = id;
        this.schema = schema;
        this.schemaIndex = schemaIndex;
        this.game = game;
        this.values = new SyncValues(schema);
        this.scratch = new int[schema.quantizedSlots()];
    }

    /**
     * Returns the number that identifies the object. It is the same on the
     * clients, and not used again for another object.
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
     * Returns the current values. Change them with the fields of the schema.
     *
     * @return the live values, not a copy
     */
    public SyncValues getValues() {
        return values;
    }

    /**
     * Returns the object of the game that was given when this was created.
     *
     * @return the object of the game, or null
     */
    public Object getGameObject() {
        return game;
    }

    /**
     * Tells that the object was moved to another place at once. The clients
     * then don't let it glide there.
     */
    public void teleported() {
        values.cut();
    }

    /**
     * Returns the client that controls this object.
     *
     * @return the connection, or null if there is none
     */
    public HostedConnection getOwner() {
        return owner;
    }

    /**
     * Sets the client that controls this object. It also receives the fields
     * that are for the owner only, gets the object in every update, and can
     * predict it with a {@link ClientPrediction}.
     *
     * @param owner the connection, or null for none
     */
    public void setOwner(HostedConnection owner) {
        this.owner = owner;
    }

    /**
     * Removes the object from all clients.
     */
    public void remove() {
        if (!removed) {
            removed = true;
            service.removed(this);
        }
    }

    /**
     * Returns whether {@link #remove()} was called.
     *
     * @return true if the object is gone
     */
    public boolean isRemoved() {
        return removed;
    }

    /**
     * Returns where the object was at an earlier time, the way clients see it.
     * With {@link SyncHostedService#getViewTick}, the server can judge a shot
     * by what the player saw when shooting. Works about 64 updates back, and
     * returns the oldest known state before that.
     *
     * @param tick the time, may be between two ticks
     * @param store the values to change, or null for new ones
     * @return the values at that time
     */
    public SyncValues getValuesAt(double tick, SyncValues store) {
        if (store == null) {
            store = new SyncValues(schema);
        }
        if (version == 0) {
            store.set(values);
            return store;
        }
        int v = version;
        int oldest = Math.max(1, version - HISTORY + 1);
        while (v > oldest && firstTicks[v % HISTORY] > tick) {
            v--;
        }
        int last = lastTicks[v % HISTORY];
        if (v == version || tick <= last) {
            store.dequantize(states[v % HISTORY]);
            return store;
        }
        if (before == null) {
            before = new SyncValues(schema);
            after = new SyncValues(schema);
        }
        before.dequantize(states[v % HISTORY]);
        after.dequantize(states[(v + 1) % HISTORY]);
        store.interpolate(before, after, (tick - last) / (firstTicks[(v + 1) % HISTORY] - last));
        return store;
    }

    /**
     * Remembers the current values as those of the given tick.
     */
    void capture(int tick) {
        values.quantize(scratch);
        int slot = version % HISTORY;
        if (version > 0 && java.util.Arrays.equals(scratch, states[slot])) {
            lastTicks[slot] = tick;
            return;
        }
        version++;
        slot = version % HISTORY;
        int[] old = states[slot];
        states[slot] = scratch;
        firstTicks[slot] = tick;
        lastTicks[slot] = tick;
        scratch = old != null ? old : new int[schema.quantizedSlots()];
    }

    /** The number of the current state, starting with 1. */
    int version() {
        return version;
    }

    /** Returns a state of the past, or null if it isn't remembered anymore. */
    int[] state(int version) {
        return version > 0 && this.version - version < HISTORY ? states[version % HISTORY] : null;
    }

    int firstTick(int version) {
        return firstTicks[version % HISTORY];
    }

    int lastTick(int version) {
        return lastTicks[version % HISTORY];
    }

    @Override
    public String toString() {
        return "HostedObject[" + schema + ' ' + id + ']';
    }
}
