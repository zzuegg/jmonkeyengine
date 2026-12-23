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

import java.util.ArrayList;
import java.util.List;

/**
 * What the server and its clients have to agree on to keep objects in sync:
 * how time is counted, the kinds of objects, and the input of a player. Create
 * it in code that both sides use.
 */
public final class SyncProtocol {

    private final int ticksPerSecond;
    private final int ticksPerUpdate;
    final List<SyncSchema> schemas = new ArrayList<>();
    private SyncSchema input;
    private boolean locked;

    /**
     * Creates a protocol without objects.
     *
     * @param ticksPerSecond how many steps per second the game simulates on
     * the server. All times are counted in these steps.
     * @param ticksPerUpdate after how many steps the server sends an update.
     * 20 to 30 updates per second suit most games, 60 the fastest ones.
     */
    public SyncProtocol(int ticksPerSecond, int ticksPerUpdate) {
        if (ticksPerSecond < 1 || ticksPerSecond > 1000 || ticksPerUpdate < 1
                || ticksPerUpdate > ticksPerSecond) {
            throw new IllegalArgumentException("Not usable: " + ticksPerSecond + " ticks per second, "
                    + ticksPerUpdate + " ticks per update");
        }
        this.ticksPerSecond = ticksPerSecond;
        this.ticksPerUpdate = ticksPerUpdate;
    }

    /**
     * Adds a kind of object. The order must be the same on both sides.
     *
     * @param schema its fields. They can't be changed anymore afterwards.
     * @return this protocol
     */
    public SyncProtocol add(SyncSchema schema) {
        requireOpen();
        if (schemas.contains(schema)) {
            throw new IllegalArgumentException("Already added: " + schema);
        }
        schema.lock();
        schemas.add(schema);
        return this;
    }

    /**
     * Sets what a player does in one step, such as the direction of the stick
     * and the pressed buttons. Only needed if clients send their input this
     * way, for example to use {@link ClientPrediction}.
     *
     * @param schema the fields. They can't be changed anymore afterwards.
     * @return this protocol
     */
    public SyncProtocol setInput(SyncSchema schema) {
        requireOpen();
        schema.lock();
        input = schema;
        return this;
    }

    /**
     * Returns the fields of a player's input.
     *
     * @return the schema, or null if there is none
     */
    public SyncSchema getInput() {
        return input;
    }

    /**
     * Returns how many steps per second the game simulates on the server.
     *
     * @return the number of steps
     */
    public int getTicksPerSecond() {
        return ticksPerSecond;
    }

    /**
     * Returns after how many steps the server sends an update.
     *
     * @return the number of steps
     */
    public int getTicksPerUpdate() {
        return ticksPerUpdate;
    }

    private void requireOpen() {
        if (locked) {
            throw new IllegalStateException("The protocol is already in use and can't change");
        }
    }

    void lock() {
        locked = true;
    }

    /** A number that differs if the two sides don't agree. */
    long fingerprint() {
        StringBuilder text = new StringBuilder();
        text.append(ticksPerSecond).append(' ').append(ticksPerUpdate);
        for (SyncSchema schema : schemas) {
            text.append("\n\n").append(schema.describe());
        }
        if (input != null) {
            text.append("\n\ninput ").append(input.describe());
        }
        long hash = 0xcbf29ce484222325L;
        for (int i = 0; i < text.length(); i++) {
            hash = (hash ^ text.charAt(i)) * 0x100000001b3L;
        }
        return hash;
    }
}
