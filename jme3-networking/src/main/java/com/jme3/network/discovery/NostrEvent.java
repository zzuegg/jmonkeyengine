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

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A signed message of Nostr, as described in NIP-01.
 */
final class NostrEvent {

    final String id;
    final String publicKey;
    /** Seconds since 1970. */
    final long time;
    final int kind;
    final List<List<String>> tags;
    final String content;
    private final String signature;

    private NostrEvent(String id, String publicKey, long time, int kind, List<List<String>> tags,
            String content, String signature) {
        this.id = id;
        this.publicKey = publicKey;
        this.time = time;
        this.kind = kind;
        this.tags = tags;
        this.content = content;
        this.signature = signature;
    }

    static NostrEvent create(NostrKey key, long time, int kind, List<List<String>> tags, String content) {
        byte[] hash = hash(key.publicKeyHex, time, kind, tags, content);
        return new NostrEvent(toHex(hash), key.publicKeyHex, time, kind, tags, content,
                toHex(key.sign(hash)));
    }

    /**
     * Reads an event. Only {@link #isValid()} tells whether it is genuine.
     *
     * @throws IllegalArgumentException if it isn't an event
     */
    static NostrEvent parse(Map<String, Object> map) {
        List<List<String>> tags = new java.util.ArrayList<>();
        for (Object tag : Json.list(map.get("tags"))) {
            List<String> values = new java.util.ArrayList<>();
            for (Object value : Json.list(tag)) {
                values.add(Json.string(value));
            }
            tags.add(values);
        }
        long kind = Json.number(map.get("kind"));
        if (kind < 0 || kind > 65535) {
            throw new IllegalArgumentException("Not a kind of event: " + kind);
        }
        return new NostrEvent(Json.string(map.get("id")), Json.string(map.get("pubkey")),
                Json.number(map.get("created_at")), (int) kind, tags,
                Json.string(map.get("content")), Json.string(map.get("sig")));
    }

    private static byte[] hash(String publicKey, long time, int kind, List<List<String>> tags, String content) {
        String text = Json.write(Arrays.asList(0, publicKey, time, kind, tags, content));
        return Nip44.sha256().digest(text.getBytes(StandardCharsets.UTF_8));
    }

    /** Returns whether the number belongs to the content, which says nothing about who wrote it. */
    boolean hasRightId() {
        return toHex(hash(publicKey, time, kind, tags, content)).equals(id);
    }

    /** Checks the hash and the signature. This takes some milliseconds. */
    boolean isValid() {
        try {
            byte[] hash = hash(publicKey, time, kind, tags, content);
            return toHex(hash).equals(id)
                    && Secp256k1.verify(fromHex(publicKey), hash, fromHex(signature));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Returns the first value of a tag, or null. */
    String getTag(String name) {
        for (List<String> tag : tags) {
            if (tag.size() > 1 && tag.get(0).equals(name)) {
                return tag.get(1);
            }
        }
        return null;
    }

    Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id);
        map.put("pubkey", publicKey);
        map.put("created_at", time);
        map.put("kind", kind);
        map.put("tags", tags);
        map.put("content", content);
        map.put("sig", signature);
        return map;
    }

    static String toHex(byte[] data) {
        StringBuilder result = new StringBuilder(data.length * 2);
        for (byte b : data) {
            result.append(Character.forDigit(b >> 4 & 15, 16)).append(Character.forDigit(b & 15, 16));
        }
        return result.toString();
    }

    static byte[] fromHex(String text) {
        byte[] result = new byte[text.length() / 2];
        for (int i = 0; i < result.length; i++) {
            int high = Character.digit(text.charAt(2 * i), 16);
            int low = Character.digit(text.charAt(2 * i + 1), 16);
            if (high < 0 || low < 0) {
                throw new IllegalArgumentException("Not a hexadecimal number");
            }
            result[i] = (byte) (high << 4 | low);
        }
        return result;
    }
}
