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
import java.security.MessageDigest;
import java.util.Arrays;

/**
 * The packets that are exchanged before a connection exists.
 *
 * <ol>
 * <li>The client sends HELLO with a random number and a fresh public key. It is
 * as large as a full packet, so that nobody can use a server to multiply an
 * attack on a forged address.
 * <li>The server answers with RETRY and a cookie, without remembering anything.
 * <li>The client repeats HELLO with the cookie, which proves its address.
 * <li>The server creates the connection and answers with ACCEPT, which contains
 * its own fresh public key, and a signature if it has an identity.
 * <li>All further packets are encrypted. In the first message, the client shows
 * its credentials. The server confirms or closes the connection.
 * </ol>
 */
final class Handshake {

    static final byte PACKET_HELLO = 0x10;
    static final byte PACKET_RETRY = 0x11;
    static final byte PACKET_ACCEPT = 0x12;
    static final byte PACKET_REFUSE = 0x13;

    static final int RANDOM_SIZE = 32;
    static final int COOKIE_SIZE = 24;

    private static final int MAGIC = 0x6a4d4501;
    private static final int KEY_OFFSET = 5 + RANDOM_SIZE;
    private static final int COOKIE_OFFSET = KEY_OFFSET + Crypto.POINT_SIZE;
    /** Servers ignore smaller packets. */
    static final int HELLO_SIZE = 500;

    private static final byte[] SIGNATURE_CONTEXT = {'j', 'M', 'E', ' ', 's', 'e', 'r', 'v', 'e', 'r', 0};
    private static final long COOKIE_LIFETIME = 30_000 * TransportConnection.MILLISECOND;

    private Handshake() {
    }

    static byte[] hello(byte[] random, byte[] publicKey, byte[] cookie, int packetSize) {
        ByteBuffer buffer = ByteBuffer.allocate(packetSize);
        buffer.put(PACKET_HELLO).putInt(MAGIC).put(random).put(publicKey);
        if (cookie != null) {
            buffer.put(cookie);
        }
        return buffer.array();
    }

    static boolean isHello(byte[] data, int size) {
        return size >= HELLO_SIZE && data[0] == PACKET_HELLO && ByteBuffer.wrap(data).getInt(1) == MAGIC;
    }

    static byte[] getRandom(byte[] hello) {
        return Arrays.copyOfRange(hello, 5, 5 + RANDOM_SIZE);
    }

    static byte[] getClientKey(byte[] hello) {
        return Arrays.copyOfRange(hello, KEY_OFFSET, KEY_OFFSET + Crypto.POINT_SIZE);
    }

    static byte[] getCookie(byte[] hello) {
        return Arrays.copyOfRange(hello, COOKIE_OFFSET, COOKIE_OFFSET + COOKIE_SIZE);
    }

    static byte[] createCookie(byte[] secret, byte[] hello, InetSocketAddress address, long now) {
        byte[] time = ByteBuffer.allocate(8).putLong(now).array();
        byte[] port = {(byte) (address.getPort() >> 8), (byte) address.getPort()};
        byte[] mac = Crypto.hmac(secret, time, address.getAddress().getAddress(), port, getRandom(hello),
                getClientKey(hello));
        byte[] cookie = Arrays.copyOf(time, COOKIE_SIZE);
        System.arraycopy(mac, 0, cookie, 8, COOKIE_SIZE - 8);
        return cookie;
    }

    static boolean checkCookie(byte[] secret, byte[] hello, InetSocketAddress address, long now) {
        byte[] cookie = getCookie(hello);
        long time = ByteBuffer.wrap(cookie).getLong();
        return time > 0 && time <= now && now - time < COOKIE_LIFETIME
                && MessageDigest.isEqual(cookie, createCookie(secret, hello, address, time));
    }

    static byte[] retry(byte[] random, byte[] cookie) {
        return ByteBuffer.allocate(1 + RANDOM_SIZE + COOKIE_SIZE)
                .put(PACKET_RETRY).put(random).put(cookie).array();
    }

    static byte[] refuse(byte[] random, String reason) {
        byte[] text = reason.getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(1 + RANDOM_SIZE + text.length)
                .put(PACKET_REFUSE).put(random).put(text).array();
    }

    /**
     * Everything that the keys and the signature depend on.
     */
    static byte[] transcript(byte[] random, byte[] clientKey, int id, byte[] serverKey, byte[] identity) {
        return Crypto.sha256(ByteBuffer.allocate(4).putInt(MAGIC).array(), random, clientKey,
                ByteBuffer.allocate(4).putInt(id).array(), serverKey, identity);
    }

    static byte[] signedData(byte[] transcript) {
        byte[] result = Arrays.copyOf(SIGNATURE_CONTEXT, SIGNATURE_CONTEXT.length + transcript.length);
        System.arraycopy(transcript, 0, result, SIGNATURE_CONTEXT.length, transcript.length);
        return result;
    }

    static byte[] accept(byte[] random, int id, byte[] serverKey, byte[] identity, byte[] signature,
            byte[] confirmation) {
        return ByteBuffer.allocate(1 + RANDOM_SIZE + 4 + serverKey.length + 32 + 2 + identity.length
                + signature.length)
                .put(PACKET_ACCEPT).put(random).putInt(id).put(serverKey).put(confirmation)
                .put((byte) identity.length).put((byte) signature.length).put(identity).put(signature).array();
    }

    static boolean belongsTo(byte[] data, int size, byte[] random) {
        return size >= 1 + RANDOM_SIZE
                && Arrays.equals(Arrays.copyOfRange(data, 1, 1 + RANDOM_SIZE), random);
    }
}
