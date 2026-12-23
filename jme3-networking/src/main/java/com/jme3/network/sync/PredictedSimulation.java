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
 * The part of a game that a {@link ClientPrediction} needs: it simulates the
 * player's own object the same way as the server does.
 *
 * <p>The state must contain everything that decides how the object goes on,
 * for example the velocity and running timers. What isn't part of it can't be
 * corrected. Fields that only this needs can be
 * {@link SyncField#ownerOnly() for the owner only}.
 */
public interface PredictedSimulation {

    /**
     * Reads what the player does right now, such as the pressed buttons.
     *
     * @param input receives the input
     */
    void readInput(SyncValues input);

    /**
     * Puts the object into a state.
     *
     * @param state the state to continue with
     */
    void load(SyncValues state);

    /**
     * Writes down the state of the object.
     *
     * @param state receives the state. Fields that aren't written keep what the
     * server sent last, which suits those that only the server changes.
     */
    void save(SyncValues state);

    /**
     * Moves the object on by one step of the simulation. The input was rounded
     * to the precision of its schema, as the server gets it like that as well.
     *
     * @param input what the player does
     * @param tick the number of the step
     * @param replay true if the step is only repeated after a correction. It
     * must have the same result, but must not play sounds or start effects.
     */
    void step(SyncValues input, int tick, boolean replay);
}
