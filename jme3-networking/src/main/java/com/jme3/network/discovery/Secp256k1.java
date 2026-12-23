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

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

/**
 * The elliptic curve that Nostr uses, with the signatures of BIP-340. Java
 * doesn't include it anymore.
 *
 * <p>It is not hardened against somebody who measures the time on the same
 * computer. Use it only for keys that live as long as a game.
 */
final class Secp256k1 {

    private static final BigInteger P = new BigInteger(
            "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16);
    private static final BigInteger N = new BigInteger(
            "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16);
    private static final BigInteger SEVEN = BigInteger.valueOf(7);
    private static final BigInteger THREE = BigInteger.valueOf(3);
    private static final BigInteger ROOT_EXPONENT = P.add(BigInteger.ONE).shiftRight(2);
    private static final Point G = new Point(
            new BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16),
            new BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16),
            BigInteger.ONE);
    private static final SecureRandom RANDOM = new SecureRandom();

    private Secp256k1() {
    }

    /** A point with the coordinates x / z^2 and y / z^3. */
    private static final class Point {

        private static final Point INFINITY = new Point(BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO);

        private final BigInteger x;
        private final BigInteger y;
        private final BigInteger z;

        Point(BigInteger x, BigInteger y, BigInteger z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        boolean isInfinity() {
            return z.signum() == 0;
        }

        Point twice() {
            if (isInfinity()) {
                return this;
            }
            BigInteger yy = y.multiply(y).mod(P);
            BigInteger s = x.multiply(yy).shiftLeft(2).mod(P);
            BigInteger m = x.multiply(x).multiply(THREE).mod(P);
            BigInteger newX = m.multiply(m).subtract(s.shiftLeft(1)).mod(P);
            BigInteger newY = m.multiply(s.subtract(newX)).subtract(yy.multiply(yy).shiftLeft(3)).mod(P);
            return new Point(newX, newY, y.multiply(z).shiftLeft(1).mod(P));
        }

        Point add(Point o) {
            if (isInfinity()) {
                return o;
            }
            if (o.isInfinity()) {
                return this;
            }
            BigInteger zz = z.multiply(z).mod(P);
            BigInteger ozz = o.z.multiply(o.z).mod(P);
            BigInteger u1 = x.multiply(ozz).mod(P);
            BigInteger u2 = o.x.multiply(zz).mod(P);
            BigInteger s1 = y.multiply(ozz).mod(P).multiply(o.z).mod(P);
            BigInteger s2 = o.y.multiply(zz).mod(P).multiply(z).mod(P);
            if (u1.equals(u2)) {
                return s1.equals(s2) ? twice() : INFINITY;
            }
            BigInteger h = u2.subtract(u1).mod(P);
            BigInteger r = s2.subtract(s1).mod(P);
            BigInteger hh = h.multiply(h).mod(P);
            BigInteger hhh = hh.multiply(h).mod(P);
            BigInteger v = u1.multiply(hh).mod(P);
            BigInteger newX = r.multiply(r).subtract(hhh).subtract(v.shiftLeft(1)).mod(P);
            BigInteger newY = r.multiply(v.subtract(newX)).subtract(s1.multiply(hhh)).mod(P);
            return new Point(newX, newY, h.multiply(z).mod(P).multiply(o.z).mod(P));
        }

        Point multiply(BigInteger factor) {
            Point[] table = new Point[16];
            table[0] = INFINITY;
            for (int i = 1; i < 16; i++) {
                table[i] = table[i - 1].add(this);
            }
            Point result = INFINITY;
            for (int i = (factor.bitLength() + 3) / 4 - 1; i >= 0; i--) {
                result = result.twice().twice().twice().twice();
                int digit = factor.shiftRight(4 * i).intValue() & 15;
                result = result.add(table[digit]);
            }
            return result;
        }

        /** Returns the same point with z = 1. */
        Point normalize() {
            BigInteger inverse = z.modInverse(P);
            BigInteger square = inverse.multiply(inverse).mod(P);
            return new Point(x.multiply(square).mod(P), y.multiply(square).mod(P).multiply(inverse).mod(P),
                    BigInteger.ONE);
        }

        Point negate() {
            return new Point(x, P.subtract(y).mod(P), z);
        }
    }

    /** Multiplies the base point, without always doing the same for a secret. */
    private static Point publicPoint(BigInteger secret) {
        return G.multiply(secret.add(N.multiply(new BigInteger(64, RANDOM)))).normalize();
    }

    static byte[] generateSecretKey() {
        BigInteger key;
        do {
            key = new BigInteger(256, RANDOM);
        } while (key.signum() == 0 || key.compareTo(N) >= 0);
        return toBytes(key);
    }

    private static BigInteger secret(byte[] key) {
        BigInteger result = new BigInteger(1, key);
        if (key.length != 32 || result.signum() == 0 || result.compareTo(N) >= 0) {
            throw new IllegalArgumentException("Not a secret key");
        }
        return result;
    }

    /** Returns the 32 bytes that others know this key by. */
    static byte[] publicKey(byte[] secretKey) {
        return toBytes(publicPoint(secret(secretKey)).x);
    }

    /** Returns the point with this x and an even y, or null if there is none. */
    private static Point lift(byte[] publicKey) {
        BigInteger x = new BigInteger(1, publicKey);
        if (publicKey.length != 32 || x.compareTo(P) >= 0) {
            return null;
        }
        BigInteger yy = x.multiply(x).mod(P).multiply(x).add(SEVEN).mod(P);
        BigInteger y = yy.modPow(ROOT_EXPONENT, P);
        if (!y.multiply(y).mod(P).equals(yy)) {
            return null;
        }
        return new Point(x, y.testBit(0) ? P.subtract(y) : y, BigInteger.ONE);
    }

    static byte[] sign(byte[] secretKey, byte[] message) {
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        return sign(secretKey, message, random);
    }

    static byte[] sign(byte[] secretKey, byte[] message, byte[] random) {
        BigInteger d = secret(secretKey);
        Point point = publicPoint(d);
        if (point.y.testBit(0)) {
            d = N.subtract(d);
        }
        byte[] publicKey = toBytes(point.x);
        byte[] masked = toBytes(d);
        byte[] mask = taggedHash("BIP0340/aux", random);
        for (int i = 0; i < 32; i++) {
            masked[i] ^= mask[i];
        }
        BigInteger k = new BigInteger(1, taggedHash("BIP0340/nonce", masked, publicKey, message)).mod(N);
        if (k.signum() == 0) {
            throw new IllegalStateException("Can't sign this");
        }
        Point r = publicPoint(k);
        if (r.y.testBit(0)) {
            k = N.subtract(k);
        }
        byte[] rBytes = toBytes(r.x);
        BigInteger e = new BigInteger(1, taggedHash("BIP0340/challenge", rBytes, publicKey, message)).mod(N);
        byte[] signature = Arrays.copyOf(rBytes, 64);
        System.arraycopy(toBytes(k.add(e.multiply(d)).mod(N)), 0, signature, 32, 32);
        return signature;
    }

    static boolean verify(byte[] publicKey, byte[] message, byte[] signature) {
        Point point = lift(publicKey);
        if (point == null || signature.length != 64) {
            return false;
        }
        byte[] rBytes = Arrays.copyOf(signature, 32);
        BigInteger r = new BigInteger(1, rBytes);
        BigInteger s = new BigInteger(1, Arrays.copyOfRange(signature, 32, 64));
        if (r.compareTo(P) >= 0 || s.compareTo(N) >= 0) {
            return false;
        }
        BigInteger e = new BigInteger(1, taggedHash("BIP0340/challenge", rBytes, publicKey, message)).mod(N);
        Point result = G.multiply(s).add(point.negate().multiply(e));
        if (result.isInfinity()) {
            return false;
        }
        result = result.normalize();
        return !result.y.testBit(0) && result.x.equals(r);
    }

    /**
     * Returns the number that only the owners of the two keys can calculate.
     *
     * @throws IllegalArgumentException if the public key is none
     */
    static byte[] agree(byte[] secretKey, byte[] publicKey) {
        Point point = lift(publicKey);
        if (point == null) {
            throw new IllegalArgumentException("Not a public key");
        }
        BigInteger factor = secret(secretKey).add(N.multiply(new BigInteger(64, RANDOM)));
        return toBytes(point.multiply(factor).normalize().x);
    }

    private static byte[] taggedHash(String tag, byte[]... parts) {
        MessageDigest digest = Nip44.sha256();
        byte[] tagHash = digest.digest(tag.getBytes(StandardCharsets.UTF_8));
        digest.update(tagHash);
        digest.update(tagHash);
        for (byte[] part : parts) {
            digest.update(part);
        }
        return digest.digest();
    }

    private static byte[] toBytes(BigInteger value) {
        byte[] bytes = value.toByteArray();
        byte[] result = new byte[32];
        int count = Math.min(32, bytes.length);
        System.arraycopy(bytes, bytes.length - count, result, 32 - count, count);
        return result;
    }
}
