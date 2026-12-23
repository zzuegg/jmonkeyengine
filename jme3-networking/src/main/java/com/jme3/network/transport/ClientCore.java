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

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.security.interfaces.ECPublicKey;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Connects to a server, and passes packets to the connection. Not thread-safe,
 * except for the connection.
 */
final class ClientCore implements TransportLoop.Handler, TransportConnection.Listener {

    /** Hears about the state of the connection. */
    interface Listener {

        void connected(TransportConnection connection);

        /** The connection was closed, or could not be made. */
        void disconnected(String reason);

        void messageReceived(int channel, byte[] message);
    }

    private static final long FIRST_INTERVAL = 200 * TransportConnection.MILLISECOND;
    private static final long LONGEST_INTERVAL = 1000 * TransportConnection.MILLISECOND;

    static final String NO_ANSWER = "The server doesn't answer";
    private static final int UNANSWERED = 5;

    private final TransportSettings settings;
    private final Listener listener;
    private final byte[] random = Crypto.randomBytes(Handshake.RANDOM_SIZE);
    private final KeyPair keyPair = Crypto.generateKeyPair();
    private final byte[] publicKey = Crypto.encodePoint((ECPublicKey) keyPair.getPublic());

    /** Messages that have overtaken the confirmation of the server. */
    private final List<Early> early = new ArrayList<>();

    /** The possible addresses of the server, or null before connecting. */
    private List<InetSocketAddress> addresses;
    /** The address that answered, or null. */
    private InetSocketAddress server;
    private byte[] cookie;
    private long started = -1;
    private long helloSent;
    /** Why one of several addresses refused, for the case that no other one answers. */
    private String refusal;
    private int helloCount;
    private int nextRetry;
    private int retryCount;
    private long nextHello;
    private long interval = FIRST_INTERVAL;
    private TransportConnection connection;
    private long nextPoll;
    private boolean connected;
    private boolean ended;

    ClientCore(TransportSettings settings, Listener listener) {
        this.settings = settings;
        this.listener = listener;
    }

    /** Starts to connect. */
    void connect(List<InetSocketAddress> addresses) {
        this.addresses = new ArrayList<>(addresses);
        if (addresses.size() == 1) {
            server = addresses.get(0);
        }
    }

    @Override
    public void receive(byte[] data, int size, InetSocketAddress source, TransportConnection.Link link, long now) {
        // Answers prove that the server got our secret random number, so any address is fine
        // if there is a choice. A router may have changed it.
        if (addresses == null || server != null && !source.equals(server)) {
            return;
        }
        if (connection != null) {
            if (data[0] == TransportConnection.PACKET_DATA && size > TransportConnection.HEADER_SIZE
                    && ByteBuffer.wrap(data).getInt(1) == connection.getId()) {
                connection.receive(data, size, source, link, now);
                nextPoll = now;
            }
        } else if (!ended && Handshake.belongsTo(data, size, random)) {
            switch (data[0]) {
                case Handshake.PACKET_RETRY:
                    if (size == 1 + Handshake.RANDOM_SIZE + Handshake.COOKIE_SIZE && helloCount >= nextRetry) {
                        server = source;
                        cookie = Arrays.copyOfRange(data, 1 + Handshake.RANDOM_SIZE, size);
                        // The next answers belong to repeated packets. If they don't stop, the
                        // server has forgotten about this cookie.
                        nextRetry = 4;
                        retryCount++;
                        interval = FIRST_INTERVAL;
                        nextHello = now;
                        helloCount = 0;
                    }
                    break;
                case Handshake.PACKET_ACCEPT:
                    accept(ByteBuffer.wrap(data, 1 + Handshake.RANDOM_SIZE, size - 1 - Handshake.RANDOM_SIZE),
                            source, now);
                    break;
                case Handshake.PACKET_REFUSE:
                    int start = 1 + Handshake.RANDOM_SIZE;
                    refusal = new String(data, start, size - start, StandardCharsets.UTF_8);
                    reject(source, refusal);
                    break;
                default:
                    break;
            }
        }
    }

    private void accept(ByteBuffer buffer, InetSocketAddress source, long now) {
        if (buffer.remaining() < 4 + Crypto.POINT_SIZE + 32 + 2) {
            return;
        }
        int id = buffer.getInt();
        byte[] serverKey = new byte[Crypto.POINT_SIZE];
        buffer.get(serverKey);
        byte[] confirmation = new byte[32];
        buffer.get(confirmation);
        byte[] identity = new byte[buffer.get() & 0xff];
        byte[] signature = new byte[buffer.get() & 0xff];
        if (buffer.remaining() != identity.length + signature.length) {
            return;
        }
        buffer.get(identity).get(signature);

        Crypto.Keys keys;
        try {
            byte[] transcript = Handshake.transcript(random, publicKey, id, serverKey, identity);
            keys = new Crypto.Keys(Crypto.agree(keyPair.getPrivate(), serverKey), transcript);
            if (!MessageDigest.isEqual(confirmation, keys.confirmation)) {
                return;
            }
            byte[] expected = settings.getExpectedServerKey();
            if (expected != null && (!Arrays.equals(expected, identity)
                    || !ServerIdentity.verify(identity, Handshake.signedData(transcript), signature))) {
                reject(source, "The server has a wrong identity");
                return;
            }
        } catch (GeneralSecurityException e) {
            // Not from the real server, which may still answer
            return;
        }

        server = source;
        // After several attempts, nobody knows which one was answered
        connection = new TransportConnection(id, keys.clientToServer(), keys.serverToClient(), server, settings,
                this, now, helloCount == 1 && retryCount == 1 ? now - helloSent : 0);
        byte[] credentials = settings.getCredentials();
        connection.send(TransportConnection.CONTROL_CHANNEL, DeliveryMode.RELIABLE_ORDERED, credentials, 0,
                credentials.length, now);
        nextPoll = now;
    }

    /** Gives up, or goes on with the other addresses: there may be another server at one of them. */
    private void reject(InetSocketAddress source, String reason) {
        addresses.remove(source);
        if (addresses.isEmpty()) {
            end(reason);
        } else {
            forgetAnswer();
        }
    }

    private void forgetAnswer() {
        server = addresses.size() == 1 ? addresses.get(0) : null;
        cookie = null;
        helloCount = 0;
        nextRetry = 0;
    }

    private void end(String reason) {
        if (!ended) {
            ended = true;
            listener.disconnected(reason);
        }
    }

    @Override
    public long poll(TransportConnection.Link link, long now) {
        if (addresses == null) {
            return TransportConnection.NEVER;
        }
        if (started < 0) {
            started = now;
            nextHello = now;
        }
        if (!ended && !connected && now - started >= settings.getTimeout() * TransportConnection.MILLISECOND) {
            if (connection == null) {
                end(refusal != null ? refusal : NO_ANSWER);
            } else {
                connection.close("Connecting took too long", false, now);
                nextPoll = now;
            }
        }
        if (connection != null) {
            if (connection.takeChanged() || nextPoll <= now) {
                nextPoll = connection.poll(link, now);
            }
            return connected || ended ? nextPoll
                    : Math.min(nextPoll, started + settings.getTimeout() * TransportConnection.MILLISECOND);
        }
        if (ended) {
            return TransportConnection.NEVER;
        }
        if (now - nextHello >= 0) {
            byte[] hello = Handshake.hello(random, publicKey, cookie, settings.getMaxPacketSize());
            if (addresses.size() > 1 && cookie != null && helloCount >= UNANSWERED) {
                // It worked in one direction only, or the path is gone
                forgetAnswer();
                hello = Handshake.hello(random, publicKey, null, settings.getMaxPacketSize());
            }
            if (server != null) {
                link.send(hello, hello.length, server);
            } else {
                for (InetSocketAddress address : addresses) {
                    link.send(hello, hello.length, address);
                }
            }
            helloSent = now;
            helloCount++;
            nextHello = now + interval;
            // While routers get prepared for this connection, each packet can be the first to pass
            interval = addresses.size() > 1 ? FIRST_INTERVAL : Math.min(interval * 2, LONGEST_INTERVAL);
        }
        return Math.min(nextHello, started + settings.getTimeout() * TransportConnection.MILLISECOND);
    }

    @Override
    public void fail(String reason) {
        end(reason);
    }

    /** Closes the connection, or stops connecting. */
    void close(String reason, long now) {
        if (connection != null) {
            connection.close(reason, true, now);
            nextPoll = now;
        } else {
            end(reason);
        }
    }

    @Override
    public boolean isFinished(long now) {
        return connection == null ? ended : connection.isClosedAndSent();
    }

    @Override
    public void messageReceived(TransportConnection source, int channel, byte[] message) {
        if (channel != TransportConnection.CONTROL_CHANNEL) {
            if (connected) {
                listener.messageReceived(channel, message);
            } else {
                early.add(new Early(channel, message));
            }
        } else if (!connected) {
            connected = true;
            listener.connected(source);
            for (Early e : early) {
                listener.messageReceived(e.channel, e.message);
            }
            early.clear();
        }
    }

    @Override
    public void connectionClosed(TransportConnection source, String reason) {
        end(reason);
    }

    private static final class Early {

        private final int channel;
        private final byte[] message;

        Early(int channel, byte[] message) {
            this.channel = channel;
            this.message = message;
        }
    }
}
