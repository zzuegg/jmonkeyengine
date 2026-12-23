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

/**
 * The settings of a connection made by {@link UdpNetwork}. The defaults fit most
 * games. Changes after creating the client or the server have no effect.
 */
public class TransportSettings implements Cloneable {

    /** The most channels that can be added to the two that always exist. */
    public static final int MAX_EXTRA_CHANNELS = 16;

    static final int MAX_CREDENTIALS = 16384;

    private int timeout = 10_000;
    private int maxPacketSize = 1200;
    private int maxMessageSize = 1 << 20;
    private int maxQueuedBytes = 1 << 26;
    private int maxConnections = 1000;
    private int maxConnectionsPerAddress = 32;
    private NetworkConditions simulatedConditions;
    private ServerIdentity identity;
    private ClientVerifier clientVerifier;
    private byte[] expectedServerKey;
    private byte[] credentials = new byte[0];
    private DeliveryMode[] extraChannels = {};

    /**
     * Creates the default settings.
     */
    public TransportSettings() {
    }

    TransportSettings copy() {
        try {
            return (TransportSettings) clone();
        } catch (CloneNotSupportedException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) {
            throw new IllegalArgumentException(message);
        }
    }

    /**
     * Returns how long the other side may stay silent.
     *
     * @return the time in milliseconds
     */
    public int getTimeout() {
        return timeout;
    }

    /**
     * Changes how long the other side may stay silent before the connection
     * counts as lost. This is also the longest time for connecting. Default is
     * 10 seconds.
     *
     * @param milliseconds the time in milliseconds, at least 3000
     */
    public void setTimeout(int milliseconds) {
        check(milliseconds >= 3000, "The timeout must be at least 3 seconds");
        this.timeout = milliseconds;
    }

    /**
     * Returns the size of the largest packet.
     *
     * @return the size in bytes
     */
    public int getMaxPacketSize() {
        return maxPacketSize;
    }

    /**
     * Changes the size of the largest packet, without the headers of UDP and IP.
     * The default of 1200 bytes passes through practically every network.
     *
     * @param bytes the size in bytes, from 500 to 1400
     */
    public void setMaxPacketSize(int bytes) {
        check(bytes >= 500 && bytes <= 1400, "The packet size must be from 500 to 1400");
        this.maxPacketSize = bytes;
    }

    int getMaxMessageSize() {
        return maxMessageSize;
    }

    /**
     * Returns how much data may wait to be sent.
     *
     * @return the size in bytes
     */
    public int getMaxQueuedBytes() {
        return maxQueuedBytes;
    }

    /**
     * Changes how much reliable data may wait for a slow connection. The
     * connection is closed when there is more. Default is 64 MB.
     *
     * @param bytes the size in bytes, greater than 0
     */
    public void setMaxQueuedBytes(int bytes) {
        check(bytes > 0, "The size must be greater than 0");
        this.maxQueuedBytes = bytes;
    }

    /**
     * Returns the most clients that a server accepts.
     *
     * @return the number of clients
     */
    public int getMaxConnections() {
        return maxConnections;
    }

    /**
     * Changes the most clients that a server accepts. Default is 1000.
     *
     * @param count the number of clients, greater than 0
     */
    public void setMaxConnections(int count) {
        check(count > 0, "The number of connections must be greater than 0");
        this.maxConnections = count;
    }

    /**
     * Returns the most clients that a server accepts from the same address.
     *
     * @return the number of clients
     */
    public int getMaxConnectionsPerAddress() {
        return maxConnectionsPerAddress;
    }

    /**
     * Changes the most clients that a server accepts from the same address.
     * Players in one household or school share an address. Default is 32.
     *
     * @param count the number of clients, greater than 0
     */
    public void setMaxConnectionsPerAddress(int count) {
        check(count > 0, "The number of connections must be greater than 0");
        this.maxConnectionsPerAddress = count;
    }

    /**
     * Returns the simulated network conditions.
     *
     * @return the conditions, or null
     */
    public NetworkConditions getSimulatedConditions() {
        return simulatedConditions;
    }

    /**
     * Simulates a bad network, for testing. It is enough to set this for one
     * side of a connection, because it applies to what that side sends and to
     * what it receives.
     *
     * @param conditions the conditions, or null for none (default)
     */
    public void setSimulatedConditions(NetworkConditions conditions) {
        this.simulatedConditions = conditions;
    }

    /**
     * Returns the identity of the server.
     *
     * @return the identity, or null
     */
    public ServerIdentity getIdentity() {
        return identity;
    }

    /**
     * Gives a server an identity that clients can check. Without one, the
     * connection is still encrypted, but a client can't notice if somebody in
     * between pretends to be the server.
     *
     * @param identity the identity, or null for none (default)
     */
    public void setIdentity(ServerIdentity identity) {
        this.identity = identity;
    }

    /**
     * Returns the public key that the server must have.
     *
     * @return a new array, or null
     */
    public byte[] getExpectedServerKey() {
        return expectedServerKey == null ? null : expectedServerKey.clone();
    }

    /**
     * Makes a client connect only to the server with this key.
     *
     * @param publicKey the result of {@link ServerIdentity#getPublicKey()}, or
     *     null to accept any server (default)
     */
    public void setExpectedServerKey(byte[] publicKey) {
        check(publicKey == null || publicKey.length == Crypto.POINT_SIZE, "Not a public key of a server");
        this.expectedServerKey = publicKey == null ? null : publicKey.clone();
    }

    /**
     * Returns the credentials that a client shows to the server.
     *
     * @return a new array
     */
    public byte[] getCredentials() {
        return credentials.clone();
    }

    /**
     * Changes the data that a client shows to the {@link ClientVerifier} of the
     * server. It is encrypted, but use {@link #setExpectedServerKey(byte[])} as
     * well to be sure that it doesn't end up with a stranger.
     *
     * @param credentials at most 16384 bytes, for example a password or token
     */
    public void setCredentials(byte[] credentials) {
        check(credentials.length <= MAX_CREDENTIALS, "The credentials are too long");
        this.credentials = credentials.clone();
    }

    /**
     * Returns the verifier of new clients.
     *
     * @return the verifier, or null
     */
    public ClientVerifier getClientVerifier() {
        return clientVerifier;
    }

    /**
     * Makes a server check the credentials of each client.
     *
     * @param verifier the verifier, or null to accept everybody (default)
     */
    public void setClientVerifier(ClientVerifier verifier) {
        this.clientVerifier = verifier;
    }

    /**
     * Returns the additional channels of a server.
     *
     * @return a new array
     */
    public DeliveryMode[] getExtraChannels() {
        return extraChannels.clone();
    }

    /**
     * Adds channels to a server. The first one has the number 0 in methods such
     * as {@link com.jme3.network.Client#send(int, com.jme3.network.Message)}.
     * All of them use the same port and the same connection. Clients learn
     * about the channels when they connect.
     *
     * @param modes the delivery mode of each channel, at most
     *     {@link #MAX_EXTRA_CHANNELS}
     */
    public void setExtraChannels(DeliveryMode... modes) {
        check(modes.length <= MAX_EXTRA_CHANNELS, "Too many channels");
        for (DeliveryMode mode : modes) {
            check(mode != null, "The delivery mode must not be null");
        }
        this.extraChannels = modes.clone();
    }
}
