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
package com.jme3.network.transport;

import java.net.InetSocketAddress;

/**
 * Sends and receives other packets through the socket of a server or client.
 * Techniques that make a server behind a router reachable need this, because
 * they have to use the same port as the game.
 */
public interface UdpSideChannel {

    /**
     * Receives packets that don't belong to the connections of the game.
     */
    interface Receiver {

        /**
         * Called by the thread of the network, so it must return soon.
         *
         * @param data the content of the packet, which can come from anybody
         * @param source the sender, which may be forged
         */
        void receive(byte[] data, InetSocketAddress source);
    }

    /**
     * Returns the port of the socket on this computer.
     *
     * @return the port, or 0 if the socket isn't open
     */
    int getPort();

    /**
     * Sends a packet. It may get lost.
     *
     * @param data the content. The first byte must not be between 16 and 47,
     * because these are packets of the game.
     * @param target the receiver
     */
    void send(byte[] data, InetSocketAddress target);

    /**
     * Sets who gets the received packets.
     *
     * @param receiver the receiver, or null to ignore them
     */
    void setReceiver(Receiver receiver);
}
