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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The encryption of Nostr messages, version 2 of NIP-44.
 */
final class Nip44 {

    private static final int MAX_SIZE = 0xffff;
    private static final SecureRandom RANDOM = new SecureRandom();

    private Nip44() {
    }

    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] hmac(byte[] key, byte[]... parts) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            for (byte[] part : parts) {
                mac.update(part);
            }
            return mac.doFinal();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Returns the key for messages between two owners of keys. */
    static byte[] conversationKey(byte[] secretKey, byte[] publicKey) {
        return hmac("nip44-v2".getBytes(StandardCharsets.UTF_8), Secp256k1.agree(secretKey, publicKey));
    }

    static String encrypt(byte[] conversationKey, String text) {
        byte[] nonce = new byte[32];
        RANDOM.nextBytes(nonce);
        return encrypt(conversationKey, text, nonce);
    }

    static String encrypt(byte[] conversationKey, String text, byte[] nonce) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length == 0 || bytes.length > MAX_SIZE) {
            throw new IllegalArgumentException("Can't encrypt " + bytes.length + " bytes");
        }
        ByteBuffer padded = ByteBuffer.allocate(2 + paddedSize(bytes.length));
        padded.putShort((short) bytes.length).put(bytes);
        byte[] keys = messageKeys(conversationKey, nonce);
        byte[] data = padded.array();
        chaCha20(keys, data);
        byte[] mac = hmac(Arrays.copyOfRange(keys, 44, 76), nonce, data);
        return Base64.getEncoder().encodeToString(ByteBuffer.allocate(1 + 32 + data.length + 32)
                .put((byte) 2).put(nonce).put(data).put(mac).array());
    }

    /**
     * @throws IllegalArgumentException if the text wasn't encrypted with this
     * key
     */
    static String decrypt(byte[] conversationKey, String payload) {
        if (payload.length() < 132 || payload.length() > 4 * (MAX_SIZE + 100) / 3) {
            throw new IllegalArgumentException("Not an encrypted message");
        }
        byte[] all = Base64.getDecoder().decode(payload);
        if (all.length < 99 || all[0] != 2) {
            throw new IllegalArgumentException("Not an encrypted message of a known version");
        }
        byte[] nonce = Arrays.copyOfRange(all, 1, 33);
        byte[] data = Arrays.copyOfRange(all, 33, all.length - 32);
        byte[] keys = messageKeys(conversationKey, nonce);
        byte[] mac = hmac(Arrays.copyOfRange(keys, 44, 76), nonce, data);
        if (!MessageDigest.isEqual(mac, Arrays.copyOfRange(all, all.length - 32, all.length))) {
            throw new IllegalArgumentException("The message has another key or was changed");
        }
        chaCha20(keys, data);
        int size = (data[0] & 0xff) << 8 | data[1] & 0xff;
        if (size == 0 || data.length != 2 + paddedSize(size)) {
            throw new IllegalArgumentException("The message has a wrong size");
        }
        return new String(data, 2, size, StandardCharsets.UTF_8);
    }

    static int paddedSize(int size) {
        if (size <= 32) {
            return 32;
        }
        int power = Integer.highestOneBit(size - 1) << 1;
        int chunk = power <= 256 ? 32 : power / 8;
        return chunk * ((size - 1) / chunk + 1);
    }

    /** Returns 32 bytes for the cipher, 12 for its nonce, and 32 for the MAC. */
    private static byte[] messageKeys(byte[] conversationKey, byte[] nonce) {
        byte[] result = new byte[96];
        byte[] block = new byte[0];
        for (int i = 0; i < 3; i++) {
            block = hmac(conversationKey, block, nonce, new byte[]{(byte) (i + 1)});
            System.arraycopy(block, 0, result, 32 * i, 32);
        }
        return Arrays.copyOf(result, 76);
    }

    /** Encrypts or decrypts. Written out, because Android has no such cipher class. */
    private static void chaCha20(byte[] keys, byte[] data) {
        ByteBuffer key = ByteBuffer.wrap(keys).order(ByteOrder.LITTLE_ENDIAN);
        int[] start = new int[16];
        start[0] = 0x61707865;
        start[1] = 0x3320646e;
        start[2] = 0x79622d32;
        start[3] = 0x6b206574;
        for (int i = 0; i < 8; i++) {
            start[4 + i] = key.getInt();
        }
        for (int i = 0; i < 3; i++) {
            start[13 + i] = key.getInt();
        }
        for (int offset = 0; offset < data.length; offset += 64) {
            int[] x = start.clone();
            for (int i = 0; i < 10; i++) {
                quarter(x, 0, 4, 8, 12);
                quarter(x, 1, 5, 9, 13);
                quarter(x, 2, 6, 10, 14);
                quarter(x, 3, 7, 11, 15);
                quarter(x, 0, 5, 10, 15);
                quarter(x, 1, 6, 11, 12);
                quarter(x, 2, 7, 8, 13);
                quarter(x, 3, 4, 9, 14);
            }
            for (int i = 0; i < 64 && offset + i < data.length; i++) {
                int word = x[i / 4] + start[i / 4];
                data[offset + i] ^= (byte) (word >>> (8 * (i % 4)));
            }
            start[12]++;
        }
    }

    private static void quarter(int[] x, int a, int b, int c, int d) {
        x[a] += x[b];
        x[d] = Integer.rotateLeft(x[d] ^ x[a], 16);
        x[c] += x[d];
        x[b] = Integer.rotateLeft(x[b] ^ x[c], 12);
        x[a] += x[b];
        x[d] = Integer.rotateLeft(x[d] ^ x[a], 8);
        x[c] += x[d];
        x[b] = Integer.rotateLeft(x[b] ^ x[c], 7);
    }
}
