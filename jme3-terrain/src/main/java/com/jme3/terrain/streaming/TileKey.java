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
package com.jme3.terrain.streaming;

/**
 * Identifies a tile, a patch or a block of edits by its level and position. Mutable, so that
 * a single key can be reused for lookups. Never modify a key that is in use by a map.
 */
final class TileKey {

    int level;
    int x;
    int z;

    TileKey() {
    }

    TileKey(TileKey source) {
        set(source.level, source.x, source.z);
    }

    TileKey set(int level, int x, int z) {
        this.level = level;
        this.x = x;
        this.z = z;
        return this;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof TileKey)) {
            return false;
        }
        TileKey key = (TileKey) other;
        return level == key.level && x == key.x && z == key.z;
    }

    @Override
    public int hashCode() {
        int hash = (x * 0x9E3779B1 ^ z) * 0x85EBCA77 ^ level;
        return hash ^ (hash >>> 15);
    }

    @Override
    public String toString() {
        return level + "/" + x + "_" + z;
    }
}
