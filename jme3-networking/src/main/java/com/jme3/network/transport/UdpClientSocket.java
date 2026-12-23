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

import com.jme3.network.Client;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collection;

/**
 * An open socket that can become a client later. Between the two, other
 * packets can prepare the way to the server. Games that know the address of
 * the server use {@link UdpNetwork#connectToServer} instead.
 */
public final class UdpClientSocket implements AutoCloseable {

    private final UdpClientTransport transport;

    /**
     * Opens a socket.
     *
     * @param settings the settings of the later connection, which are copied
     * @throws IOException if the system doesn't provide a socket
     */
    public UdpClientSocket(TransportSettings settings) throws IOException {
        this.transport = new UdpClientTransport(settings.copy());
    }

    /**
     * Returns access to the socket for other packets.
     *
     * @return the side channel
     */
    public UdpSideChannel getSideChannel() {
        return transport.getSideChannel();
    }

    /**
     * Connects to a server that can have several addresses. All are tried at
     * the same time, and the first one that answers is used. This socket then
     * belongs to the client. It can be called only once.
     *
     * @param gameName the name of the game, which must be the same as on the
     * server
     * @param version the version of the game, which must be the same as on the
     * server
     * @param addresses the possible addresses
     * @param serverKey the public key the server must have, or null to use the
     * one of the settings. Needed if there can be another server at one of the
     * addresses.
     * @return the client, which still has to be started
     * @throws java.net.SocketTimeoutException if no address answers
     * @throws IOException if the server refuses the client
     */
    public Client connect(String gameName, int version, Collection<InetSocketAddress> addresses,
            byte[] serverKey) throws IOException {
        transport.connect(new ArrayList<>(addresses), serverKey);
        return UdpNetwork.createClient(gameName, version, transport);
    }

    /**
     * Closes the socket, or the connection if there is one already.
     */
    @Override
    public void close() {
        transport.close();
    }
}
