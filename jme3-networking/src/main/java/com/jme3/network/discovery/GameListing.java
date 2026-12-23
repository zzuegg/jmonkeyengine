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
package com.jme3.network.discovery;

import java.net.InetSocketAddress;
import java.util.List;

/**
 * An open game that was found by a {@link GameDirectory}.
 */
public final class GameListing {

    private final String id;
    private final GameInfo info;
    /** Where answers came from in the local network. One may be somebody who only repeats them. */
    final List<InetSocketAddress> addresses;
    final byte[] serverKey;
    /** Only set if the host uses {@link QuickMatch}. */
    final QuickMatch.Mark mark;
    /** When the host has sent it, in seconds. */
    final long time;

    GameListing(String id, GameInfo info, List<InetSocketAddress> addresses, byte[] serverKey,
            QuickMatch.Mark mark, long time) {
        this.id = id;
        this.info = info;
        this.addresses = addresses;
        this.serverKey = serverKey;
        this.mark = mark;
        this.time = time;
    }

    /**
     * Returns what identifies the game while it is open. It stays the same
     * when its description changes.
     *
     * @return the id
     */
    public String getId() {
        return id;
    }

    /**
     * Returns the description of the game.
     *
     * @return the description, which the host has written
     */
    public GameInfo getInfo() {
        return info;
    }

    /**
     * Returns whether the game is in the same local network.
     *
     * @return true if it is nearby, false if it was found on the internet
     */
    public boolean isLocal() {
        return !addresses.isEmpty();
    }

    @Override
    public String toString() {
        return info + (isLocal() ? " nearby" : "");
    }
}
