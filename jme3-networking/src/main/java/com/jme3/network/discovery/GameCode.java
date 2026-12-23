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
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * The code of a private game. Relays only see a number made from it, which they
 * can't turn back: trying all codes takes more than a year of work.
 */
final class GameCode {

    /** Without characters that look alike. */
    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 8;
    private static final int ITERATIONS = 200_000;

    final String text;
    /** Where the game is found. */
    final String room;
    /** Encrypts the description, and proves that a player knows the code. */
    final byte[] key;

    private GameCode(String letters, String topic) {
        text = letters.substring(0, LENGTH / 2) + '-' + letters.substring(LENGTH / 2);
        try {
            // slow on purpose
            byte[] bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(
                    new PBEKeySpec(letters.toCharArray(), topic.getBytes(StandardCharsets.UTF_8), ITERATIONS, 384))
                    .getEncoded();
            room = "jme-room-" + NostrEvent.toHex(Arrays.copyOf(bytes, 16));
            key = Arrays.copyOfRange(bytes, 16, 48);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static GameCode create(String topic) {
        SecureRandom random = new SecureRandom();
        StringBuilder letters = new StringBuilder();
        for (int i = 0; i < LENGTH; i++) {
            letters.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        }
        return new GameCode(letters.toString(), topic);
    }

    /** Reads what a player typed. Returns null if it can't be a code. */
    static GameCode parse(String typed, String topic) {
        String letters = typed.toUpperCase(Locale.ROOT).replaceAll("[\\s\\-]", "");
        if (letters.length() != LENGTH || !letters.chars().allMatch(c -> LETTERS.indexOf(c) >= 0)) {
            return null;
        }
        return new GameCode(letters, topic);
    }

    /** What a player shows to the host. Useless for another player or host. */
    String proof(String host, String player) {
        return NostrEvent.toHex(Nip44.hmac(key, ByteBuffer.allocate(64)
                .put(NostrEvent.fromHex(host)).put(NostrEvent.fromHex(player)).array()));
    }
}
