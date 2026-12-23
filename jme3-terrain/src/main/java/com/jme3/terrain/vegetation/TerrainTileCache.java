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

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/**
 * Keeps the tiles of a terrain that were used last. Several threads can share it.
 */
final class TerrainTileCache<T> {

    private static final int MAX_TILES = 64;

    interface Loader<T> {
        T load(int tileX, int tileZ) throws IOException;
    }

    private final Loader<T> loader;
    private final Map<Long, FutureTask<T>> tiles
            = new LinkedHashMap<Long, FutureTask<T>>(MAX_TILES, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, FutureTask<T>> eldest) {
            return size() > MAX_TILES;
        }
    };

    TerrainTileCache(Loader<T> loader) {
        this.loader = loader;
    }

    static long getKey(int tileX, int tileZ) {
        return ((long) tileX << 32) | (tileZ & 0xFFFFFFFFL);
    }

    T get(int tileX, int tileZ) throws IOException {
        long key = getKey(tileX, tileZ);
        FutureTask<T> task;
        synchronized (tiles) {
            task = tiles.get(key);
            if (task == null) {
                task = new FutureTask<>(() -> loader.load(tileX, tileZ));
                tiles.put(key, task);
            }
        }
        // Whoever comes first loads the tile, and the others wait for it.
        task.run();
        try {
            return task.get();
        } catch (ExecutionException exception) {
            synchronized (tiles) {
                tiles.remove(key, task);
            }
            throw new IOException("Could not load terrain tile (" + tileX + ", " + tileZ + ").",
                    exception.getCause());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for a terrain tile.", exception);
        }
    }
}
