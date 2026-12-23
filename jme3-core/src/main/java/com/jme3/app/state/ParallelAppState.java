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
package com.jme3.app.state;

/**
 * An app state whose {@link AppState#update(float)} can run on any thread, at
 * the same time as other parallel states.
 *
 * <p>Parallel states that are attached one after the other form a group. Each
 * state declares what it uses in {@link #declareAccess}. Within a group, states
 * that could get in each other's way are updated in the order in which they were
 * attached, all others at the same time. Ordinary states are never updated at
 * the same time as anything else: when an ordinary state is updated, all
 * states attached before it are done, and none attached after it has started.
 *
 * <p>All methods other than {@code update()} are called on the application's
 * main thread, as for any other state. If the {@link AppStateManager} has no
 * executor, {@code update()} is called there as well.
 *
 * @see AppStateManager#setParallelExecutor(com.jme3.parallel.ParallelExecutor)
 * @see MultiThreadingAppState
 */
public interface ParallelAppState extends AppState {

    /**
     * Declares everything {@link #update(float)} uses that may also be used by
     * another parallel state. Called on the main thread before the first update,
     * and again whenever states have been attached or detached.
     *
     * @param access receives the declarations (not null)
     */
    void declareAccess(AppStateAccess access);

    /**
     * Called on the main thread after all states of the group have been updated,
     * in the order in which they were attached. This is the place for changes to
     * things that can only be used on the main thread. Only called if
     * {@link #update(float)} was called before.
     *
     * @param tpf time per frame (in seconds)
     */
    default void applyUpdate(float tpf) {
    }
}
