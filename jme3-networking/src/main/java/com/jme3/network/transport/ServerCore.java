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

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.interfaces.ECPublicKey;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Accepts clients, and passes packets to their connections. Not thread-safe,
 * except for the connections.
 */
final class ServerCore implements TransportLoop.Handler, TransportConnection.Listener {

    /** Hears about clients that have been accepted. */
    interface Listener {

        void clientConnected(TransportConnection connection);

        void clientDisconnected(TransportConnection connection, String reason);

        void messageReceived(TransportConnection connection, int channel, byte[] message);

        /**
         * Asks for the check of a client. The answer goes to
         * {@link ServerCore#verified}.
         */
        void verify(TransportConnection connection, InetAddress address, byte[] credentials);
    }

    private static final Logger logger = Logger.getLogger(ServerCore.class.getName());

    /** What a client hears while the server is paused. */
    static final String BUSY = "The server is busy";
    private static final int PAUSED = -1;

    private final TransportSettings settings;
    private final Listener listener;
    private final byte[] cookieSecret = Crypto.randomBytes(32);
    private final Map<Integer, Client> clients = new HashMap<>();
    private final Map<ByteBuffer, Client> clientsByRandom = new HashMap<>();
    private final Map<InetAddress, Integer> addresses = new HashMap<>();
    /** How many places are taken, or PAUSED. Other threads may use it. */
    private final AtomicInteger places = new AtomicInteger();
    private long time;
    private boolean closed;

    ServerCore(TransportSettings settings, Listener listener) {
        this.settings = settings;
        this.listener = listener;
    }

    @Override
    public void receive(byte[] data, int size, InetSocketAddress source, TransportConnection.Link link, long now) {
        time = now;
        if (data[0] == TransportConnection.PACKET_DATA && size > TransportConnection.HEADER_SIZE) {
            Client client = clients.get(ByteBuffer.wrap(data).getInt(1));
            if (client != null) {
                client.connection.receive(data, size, source, link, now);
                // The next call of poll must not skip it
                client.nextPoll = now;
            }
        } else if (!closed && Handshake.isHello(data, size)) {
            try {
                receiveHello(data, source, link, now);
            } catch (GeneralSecurityException e) {
                logger.log(Level.FINE, "Ignored an invalid key from {0}", source);
            }
        }
    }

    private void receiveHello(byte[] data, InetSocketAddress source, TransportConnection.Link link, long now)
            throws GeneralSecurityException {
        byte[] random = Handshake.getRandom(data);
        if (!Handshake.checkCookie(cookieSecret, data, source, now)) {
            send(link, source, Handshake.retry(random,
                    Handshake.createCookie(cookieSecret, data, source, now)));
            return;
        }
        Client client = clientsByRandom.get(ByteBuffer.wrap(random));
        if (client != null) {
            // The answer got lost
            send(link, source, client.accept);
            return;
        }
        int fromAddress = addresses.getOrDefault(source.getAddress(), 0);
        if (clients.size() >= settings.getMaxConnections()
                || fromAddress >= settings.getMaxConnectionsPerAddress()) {
            send(link, source, Handshake.refuse(random, "The server is full"));
            return;
        }

        if (places.getAndUpdate(count -> count == PAUSED ? PAUSED : count + 1) == PAUSED) {
            send(link, source, Handshake.refuse(random, BUSY));
            return;
        }

        try {
            accept(data, random, fromAddress, source, link, now);
        } finally {
            // An invalid key takes no place
            places.set(clients.size());
        }
    }

    private void accept(byte[] data, byte[] random, int fromAddress, InetSocketAddress source,
            TransportConnection.Link link, long now) throws GeneralSecurityException {
        int id;
        do {
            id = Crypto.RANDOM.nextInt();
        } while (clients.containsKey(id));
        byte[] clientKey = Handshake.getClientKey(data);
        KeyPair pair = Crypto.generateKeyPair();
        byte[] serverKey = Crypto.encodePoint((ECPublicKey) pair.getPublic());
        ServerIdentity identity = settings.getIdentity();
        byte[] identityKey = identity == null ? new byte[0] : identity.getPublicKey();
        byte[] transcript = Handshake.transcript(random, clientKey, id, serverKey, identityKey);
        Crypto.Keys keys = new Crypto.Keys(Crypto.agree(pair.getPrivate(), clientKey), transcript);
        byte[] signature = identity == null ? new byte[0] : identity.sign(Handshake.signedData(transcript));

        Client client = new Client(ByteBuffer.wrap(random), source.getAddress(),
                Handshake.accept(random, id, serverKey, identityKey, signature, keys.confirmation), now);
        client.connection = new TransportConnection(id, keys.serverToClient(), keys.clientToServer(), source,
                settings, this, now, 0);
        clients.put(id, client);
        clientsByRandom.put(client.random, client);
        addresses.put(client.address, fromAddress + 1);
        send(link, source, client.accept);
    }

    private static void send(TransportConnection.Link link, InetSocketAddress target, byte[] data) {
        link.send(data, data.length, target);
    }

    @Override
    public long poll(TransportConnection.Link link, long now) {
        time = now;
        long next = TransportConnection.NEVER;
        for (Iterator<Client> i = clients.values().iterator(); i.hasNext();) {
            Client client = i.next();
            if (!client.accepted && client.connection.isOpen()
                    && now - client.created >= settings.getTimeout() * TransportConnection.MILLISECOND) {
                client.connection.close("Connecting took too long", false, now);
                client.nextPoll = now;
            }
            if (client.connection.takeChanged() || client.nextPoll <= now) {
                client.nextPoll = client.connection.poll(link, now);
            }
            // A check takes up a place until it is done, so that nobody can pile them up
            if (client.connection.isFinished(now) && !client.verifying) {
                i.remove();
                clientsByRandom.remove(client.random);
                places.decrementAndGet();
                int left = addresses.get(client.address) - 1;
                if (left == 0) {
                    addresses.remove(client.address);
                } else {
                    addresses.put(client.address, left);
                }
            } else {
                next = Math.min(next, client.nextPoll);
            }
        }
        return next;
    }

    /** Closes all connections, and accepts no new ones. */
    void close(String reason, long now) {
        closed = true;
        for (Client client : clients.values()) {
            client.connection.close(reason, true, now);
        }
    }

    @Override
    public boolean isFinished(long now) {
        for (Client client : clients.values()) {
            if (!client.connection.isClosedAndSent()) {
                return false;
            }
        }
        return closed;
    }

    @Override
    public void fail(String reason) {
        closed = true;
        for (Client client : clients.values()) {
            connectionClosed(client.connection, reason);
        }
    }

    /**
     * Receives the result of a check.
     *
     * @param refusal null to accept the client
     */
    void verified(TransportConnection connection, String refusal, long now) {
        time = now;
        Client client = clients.get(connection.getId());
        if (client == null || client.connection != connection) {
            return;
        }
        client.verifying = false;
        client.nextPoll = now;
        if (!connection.isOpen()) {
            return;
        }
        if (closed) {
            refusal = "The server is closing";
        }
        if (refusal != null) {
            connection.close(refusal, false, now);
            return;
        }
        client.accepted = true;
        connection.send(TransportConnection.CONTROL_CHANNEL, DeliveryMode.RELIABLE_ORDERED,
                new byte[]{0}, 0, 1, now);
        listener.clientConnected(connection);
    }

    /**
     * Refuses new clients from now on, but only if there is none, not even one
     * that is still connecting. Can be called by any thread.
     *
     * @return true if it is paused
     */
    boolean pause() {
        return places.compareAndSet(0, PAUSED) || places.get() == PAUSED;
    }

    /** Accepts clients again. Can be called by any thread. */
    void resume() {
        places.compareAndSet(PAUSED, 0);
    }

    boolean isPaused() {
        return places.get() == PAUSED;
    }

    /** Returns the number of clients, including those that are still connecting. */
    int getClientCount() {
        return clients.size();
    }

    @Override
    public void messageReceived(TransportConnection connection, int channel, byte[] message) {
        Client client = clients.get(connection.getId());
        if (client.accepted && channel != TransportConnection.CONTROL_CHANNEL) {
            listener.messageReceived(connection, channel, message);
        } else if (!client.shown && channel == TransportConnection.CONTROL_CHANNEL
                && message.length <= TransportSettings.MAX_CREDENTIALS) {
            client.shown = true;
            client.verifying = true;
            listener.verify(connection, client.address, message);
        } else {
            throw new IllegalArgumentException("Unexpected message");
        }
    }

    @Override
    public void connectionClosed(TransportConnection connection, String reason) {
        Client client = clients.get(connection.getId());
        if (client != null && client.accepted) {
            client.accepted = false;
            listener.clientDisconnected(connection, reason);
        }
    }

    private static final class Client {

        private final ByteBuffer random;
        private final InetAddress address;
        private final byte[] accept;
        private final long created;
        private TransportConnection connection;
        /** The client has shown its credentials. */
        private boolean shown;
        private boolean verifying;
        private boolean accepted;
        private long nextPoll;

        Client(ByteBuffer random, InetAddress address, byte[] accept, long now) {
            this.random = random;
            this.address = address;
            this.accept = accept;
            this.created = now;
            this.nextPoll = now;
        }
    }
}
