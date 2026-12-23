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
package com.jme3.asset;

import com.jme3.asset.BackgroundAssetLoader.SharedKey;
import java.util.HashMap;
import java.util.Map;

/**
 * Makes sure that threads which need the same asset at the same time don't all
 * load it. The first one loads it, and the others wait and then find it in the
 * cache.
 */
final class LoadsInProgress {

    private final Map<SharedKey, Thread> owners = new HashMap<>();
    private final Map<Thread, SharedKey> waiting = new HashMap<>();

    /**
     * Waits until no other thread loads the given asset.
     *
     * @return the argument for {@link #end}, or null if the asset should be
     * loaded without being registered, because waiting would never end
     */
    synchronized SharedKey begin(AssetKey<?> assetKey) {
        SharedKey key = new SharedKey(assetKey);
        Thread current = Thread.currentThread();
        boolean interrupted = false;
        try {
            for (Thread owner; (owner = owners.get(key)) != null;) {
                if (waitsFor(owner, current)) {
                    return null;
                }
                waiting.put(current, key);
                try {
                    wait();
                } catch (InterruptedException ex) {
                    interrupted = true;
                } finally {
                    waiting.remove(current);
                }
            }
            owners.put(key, current);
            return key;
        } finally {
            if (interrupted) {
                current.interrupt();
            }
        }
    }

    /**
     * Tests whether a thread is, or directly or indirectly waits for, another
     * thread. This happens when assets depend on each other.
     */
    private boolean waitsFor(Thread thread, Thread other) {
        while (thread != null) {
            if (thread == other) {
                return true;
            }
            SharedKey key = waiting.get(thread);
            thread = key == null ? null : owners.get(key);
        }
        return false;
    }

    synchronized void end(SharedKey key) {
        owners.remove(key);
        notifyAll();
    }
}
