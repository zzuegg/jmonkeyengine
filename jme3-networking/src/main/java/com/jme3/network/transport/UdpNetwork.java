/*
 * Copyright (c) 2026 jMonkeyEngine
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
import com.jme3.network.HostedConnection;
import com.jme3.network.Server;
import com.jme3.network.base.DefaultClient;
import com.jme3.network.base.DefaultServer;
import com.jme3.network.kernel.Endpoint;
import java.io.IOException;
import java.net.InetSocketAddress;

/**
 * Creates servers and clients that exchange everything through a single,
 * encrypted UDP connection. They work like those of
 * {@link com.jme3.network.Network}, with the same messages, listeners and
 * services, but have some advantages:
 *
 * <ul>
 * <li>Everything is encrypted, and forged or repeated packets are ignored.
 * Clients can check the identity of the server, and servers can check the
 * credentials of clients.
 * <li>A lost packet only delays the messages that need it, and is replaced
 * sooner than with TCP.
 * <li>Unreliable messages can be larger than a packet.
 * <li>Both sides notice within seconds when the other one is gone. A connection
 * survives when the address of the client changes.
 * <li>Additional channels need no additional ports, and each has its own
 * {@link DeliveryMode}.
 * <li>{@link TransportStats} tells how good the connection is, and
 * {@link NetworkConditions} simulates a bad one.
 * </ul>
 *
 * <p>Both sides must use this class. A client can't connect to a server of
 * {@code Network}, or the other way round.
 */
public final class UdpNetwork {

    private UdpNetwork() {
    }

    /**
     * Creates a server. It begins to accept clients after
     * {@link Server#start()}.
     *
     * @param gameName the name of the game, which must be the same for clients
     * @param version the version of the game, which must be the same for clients
     * @param port the UDP port
     * @param settings the settings, which can be reused
     * @return a new instance
     */
    public static Server createServer(String gameName, int version, int port, TransportSettings settings) {
        return createServer(gameName, version, new InetSocketAddress(port), settings);
    }

    /**
     * Creates a server that uses only one address of this computer.
     *
     * @param gameName the name of the game, which must be the same for clients
     * @param version the version of the game, which must be the same for clients
     * @param address the address and port to use
     * @param settings the settings, which can be reused
     * @return a new instance
     */
    public static Server createServer(String gameName, int version, InetSocketAddress address,
            TransportSettings settings) {
        TransportSettings copy = settings.copy();
        if (copy.getIdentity() == null) {
            // whoever gets its key in a safe way can still recognize the server
            copy.setIdentity(ServerIdentity.generate());
        }
        UdpServer server = new UdpServer(gameName, version, new UdpServerTransport(address, copy));
        for (DeliveryMode mode : copy.getExtraChannels()) {
            // The number takes the place of the port, and tells the clients about the mode
            server.addChannel(mode.ordinal());
        }
        return server;
    }

    /**
     * Connects to a server, and waits until that is done. Call
     * {@link Client#start()} on the result.
     *
     * @param gameName the name of the game, which must be the same on the server
     * @param version the version of the game, which must be the same on the
     *     server
     * @param host the name or address of the server
     * @param port the UDP port of the server
     * @param settings the settings, which can be reused
     * @return a new instance
     * @throws IOException if the server can't be reached or refuses the client
     */
    public static Client connectToServer(String gameName, int version, String host, int port,
            TransportSettings settings) throws IOException {
        InetSocketAddress address = new InetSocketAddress(host, port);
        if (address.isUnresolved()) {
            throw new java.net.UnknownHostException(host);
        }
        UdpClientTransport transport = new UdpClientTransport(settings.copy());
        transport.connect(java.util.Collections.singletonList(address), null);
        return createClient(gameName, version, transport);
    }

    static Client createClient(String gameName, int version, UdpClientTransport transport) {
        return new UdpClient(gameName, version, transport);
    }

    /**
     * Returns the public key by which clients can recognize a server, see
     * {@link TransportSettings#setExpectedServerKey(byte[])}. A server without
     * an identity in its settings gets a new key each time it is created.
     *
     * @param server a server of this class
     * @return a copy of the public key
     */
    public static byte[] getPublicKey(Server server) {
        return transport(server).getPublicKey();
    }

    /**
     * Returns access to the socket of a server for other packets.
     *
     * @param server a server of this class
     * @return the side channel. It works while the server is running.
     */
    public static UdpSideChannel getSideChannel(Server server) {
        return transport(server).getSideChannel();
    }

    /**
     * Refuses new clients for a while, but only if there is none, not even one
     * that is still connecting. So a player who hosts and is alone can look for
     * another game, without somebody joining in the same moment.
     *
     * @param server a server of this class
     * @return true if the server is paused, false if there are clients or it
     * isn't running
     */
    public static boolean pause(Server server) {
        return transport(server).pause();
    }

    /**
     * Accepts clients again after {@link #pause}.
     *
     * @param server a server of this class
     */
    public static void resume(Server server) {
        transport(server).resume();
    }

    /**
     * Returns whether a server refuses all clients because of {@link #pause}.
     *
     * @param server a server of this class
     * @return true if it is paused
     */
    public static boolean isPaused(Server server) {
        return transport(server).isPaused();
    }

    /**
     * Returns whether there is a connection to the server, also if the client
     * wasn't started yet.
     *
     * @param client a client of this class
     * @return false if one side has closed the connection, or it was lost
     */
    public static boolean isConnected(Client client) {
        if (!(client instanceof UdpClient)) {
            throw new IllegalArgumentException("Not a client of UdpNetwork: " + client);
        }
        return ((UdpClient) client).transport.isConnected();
    }

    /**
     * Closes the connection of a client, even if the client was never started.
     *
     * @param client a client of this class
     */
    public static void abandon(Client client) {
        if (client.isStarted()) {
            client.close();
        } else if (client instanceof UdpClient) {
            ((UdpClient) client).transport.close();
        }
    }

    private static UdpServerTransport transport(Server server) {
        if (!(server instanceof UdpServer)) {
            throw new IllegalArgumentException("Not a server of UdpNetwork: " + server);
        }
        return ((UdpServer) server).transport;
    }

    /**
     * Returns the quality of the connection of a client.
     *
     * @param client a client from this class
     * @return a new instance
     */
    public static TransportStats getStats(Client client) {
        if (!(client instanceof UdpClient)) {
            throw new IllegalArgumentException("Not a client of UdpNetwork: " + client);
        }
        return ((UdpClient) client).transport.getStats();
    }

    /**
     * Returns the quality of the connection to a client.
     *
     * @param connection a connection of a server from this class
     * @return a new instance, or null if the client isn't connected anymore
     */
    public static TransportStats getStats(HostedConnection connection) {
        if (!(connection.getServer() instanceof UdpServer)) {
            throw new IllegalArgumentException("Not a connection of UdpNetwork: " + connection);
        }
        return ((UdpServer) connection.getServer()).getStats(connection);
    }

    private static final class UdpServer extends DefaultServer {

        private final UdpServerTransport transport;

        UdpServer(String gameName, int version, UdpServerTransport transport) {
            super(gameName, version, transport.addChannel(DeliveryMode.RELIABLE_ORDERED),
                    transport.addChannel(DeliveryMode.UNRELIABLE),
                    (channel, mode) -> transport.addChannel(DeliveryMode.values()[mode]));
            this.transport = transport;
        }

        private TransportStats getStats(HostedConnection connection) {
            Endpoint endpoint = transport.find(e -> getConnection(e) == connection);
            return endpoint == null ? null : transport.getStats(endpoint);
        }
    }

    private static final class UdpClient extends DefaultClient {

        private final UdpClientTransport transport;

        UdpClient(String gameName, int version, UdpClientTransport transport) {
            super(gameName, version, transport.getChannel(0, DeliveryMode.RELIABLE_ORDERED),
                    transport.getChannel(1, DeliveryMode.UNRELIABLE),
                    (channel, mode) -> transport.getChannel(channel + 2, DeliveryMode.values()[mode]));
            this.transport = transport;
        }
    }
}
