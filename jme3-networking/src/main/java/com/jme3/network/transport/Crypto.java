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

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.InvalidKeyException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECFieldFp;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The cryptography of the transport: ECDH and ECDSA with the curve P-256, HKDF
 * with SHA-256, and AES-GCM. All of them come with Java and Android, and use
 * the hardware support of common processors.
 */
final class Crypto {

    /** The size of an encoded public key in bytes. */
    static final int POINT_SIZE = 65;
    /** The size that encryption adds to a packet in bytes. */
    static final int TAG_SIZE = 16;

    static final SecureRandom RANDOM = new SecureRandom();

    private static final String CURVE = "secp256r1";
    private static final ECParameterSpec PARAMETERS;

    static {
        try {
            AlgorithmParameters parameters = AlgorithmParameters.getInstance("EC");
            parameters.init(new ECGenParameterSpec(CURVE));
            PARAMETERS = parameters.getParameterSpec(ECParameterSpec.class);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("This Java runtime doesn't support the curve P-256", e);
        }
    }

    private Crypto() {
    }

    static byte[] randomBytes(int count) {
        byte[] result = new byte[count];
        RANDOM.nextBytes(result);
        return result;
    }

    static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec(CURVE), RANDOM);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] encodePoint(ECPublicKey key) {
        byte[] result = new byte[POINT_SIZE];
        result[0] = 4;
        encodeNumber(key.getW().getAffineX(), result, 1);
        encodeNumber(key.getW().getAffineY(), result, 33);
        return result;
    }

    private static void encodeNumber(BigInteger number, byte[] target, int offset) {
        byte[] bytes = number.toByteArray();
        int count = Math.min(32, bytes.length);
        System.arraycopy(bytes, bytes.length - count, target, offset + 32 - count, count);
    }

    static ECPublicKey decodePoint(byte[] data) throws GeneralSecurityException {
        if (data.length != POINT_SIZE || data[0] != 4) {
            throw new InvalidKeyException("Invalid public key");
        }
        BigInteger x = new BigInteger(1, Arrays.copyOfRange(data, 1, 33));
        BigInteger y = new BigInteger(1, Arrays.copyOfRange(data, 33, 65));

        // A point beside the curve would leak bits of the secret key
        BigInteger p = ((ECFieldFp) PARAMETERS.getCurve().getField()).getP();
        BigInteger right = x.multiply(x).add(PARAMETERS.getCurve().getA()).multiply(x)
                .add(PARAMETERS.getCurve().getB()).mod(p);
        if (x.compareTo(p) >= 0 || y.compareTo(p) >= 0 || !y.multiply(y).mod(p).equals(right)) {
            throw new InvalidKeyException("Invalid public key");
        }
        return (ECPublicKey) KeyFactory.getInstance("EC").generatePublic(
                new ECPublicKeySpec(new ECPoint(x, y), PARAMETERS));
    }

    static byte[] agree(PrivateKey own, byte[] other) throws GeneralSecurityException {
        KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(own);
        agreement.doPhase(decodePoint(other), true);
        return agreement.generateSecret();
    }

    static byte[] sha256(byte[]... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (byte[] part : parts) {
                digest.update(part);
            }
            return digest.digest();
        } catch (GeneralSecurityException e) {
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

    /**
     * The keys of a connection, derived from the shared secret and from
     * everything that both sides have sent in the open.
     */
    static final class Keys {

        final byte[] confirmation;
        private final byte[] secrets;

        Keys(byte[] sharedSecret, byte[] transcript) {
            byte[] extracted = hmac(transcript, sharedSecret);
            byte[] label = {'j', 'M', 'E', ' ', 't', 'r', 'a', 'n', 's', 'p', 'o', 'r', 't'};
            byte[] first = hmac(extracted, label, new byte[]{1});
            byte[] second = hmac(extracted, first, label, new byte[]{2});
            byte[] third = hmac(extracted, second, label, new byte[]{3});
            this.secrets = new byte[64];
            System.arraycopy(first, 0, secrets, 0, 32);
            System.arraycopy(second, 0, secrets, 32, 32);
            this.confirmation = hmac(third, transcript);
        }

        PacketCipher clientToServer() {
            return new PacketCipher(secrets, 0);
        }

        PacketCipher serverToClient() {
            return new PacketCipher(secrets, 32);
        }
    }

    /**
     * Encrypts or decrypts the packets of one direction. The number of a packet
     * takes part in the encryption, so it must never repeat.
     */
    static final class PacketCipher {

        private final Cipher cipher;
        private final SecretKeySpec key;
        private final byte[] mask;
        private final byte[] nonce = new byte[12];

        private PacketCipher(byte[] secrets, int offset) {
            this.key = new SecretKeySpec(secrets, offset, 16, "AES");
            this.mask = Arrays.copyOfRange(secrets, offset + 16, offset + 28);
            try {
                this.cipher = Cipher.getInstance("AES/GCM/NoPadding");
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException(e);
            }
        }

        private void init(int mode, long number, byte[] packet, int headerSize) throws GeneralSecurityException {
            ByteBuffer.wrap(nonce).putInt(0).putLong(number);
            for (int i = 0; i < nonce.length; i++) {
                nonce[i] ^= mask[i];
            }
            cipher.init(mode, key, new GCMParameterSpec(TAG_SIZE * 8, nonce));
            cipher.updateAAD(packet, 0, headerSize);
        }

        /**
         * Encrypts a packet in place.
         *
         * @return the new size of the packet
         */
        int seal(long number, byte[] packet, int headerSize, int size) {
            try {
                init(Cipher.ENCRYPT_MODE, number, packet, headerSize);
                return headerSize + cipher.doFinal(packet, headerSize, size - headerSize, packet, headerSize);
            } catch (GeneralSecurityException e) {
                throw new IllegalStateException(e);
            }
        }

        /**
         * Decrypts a packet in place.
         *
         * @return the new size of the packet, or -1 if it isn't genuine
         */
        int open(long number, byte[] packet, int headerSize, int size) {
            try {
                init(Cipher.DECRYPT_MODE, number, packet, headerSize);
                return headerSize + cipher.doFinal(packet, headerSize, size - headerSize, packet, headerSize);
            } catch (GeneralSecurityException e) {
                return -1;
            }
        }
    }
}
