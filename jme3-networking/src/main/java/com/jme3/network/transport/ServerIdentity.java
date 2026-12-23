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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The long-lived key pair of a server. A client that knows the public key can
 * be sure that it talks to this server, and not to somebody in between.
 *
 * <p>Create it once with {@link #generate()}, keep the file from
 * {@link #save(Path)} secret, and ship the result of {@link #getPublicKey()}
 * with the game.
 */
public final class ServerIdentity {

    private static final Logger logger = Logger.getLogger(ServerIdentity.class.getName());

    private final PrivateKey privateKey;
    private final byte[] publicKey;

    private ServerIdentity(PrivateKey privateKey, byte[] publicKey) {
        this.privateKey = privateKey;
        this.publicKey = publicKey;
    }

    /**
     * Creates a new random identity.
     *
     * @return a new instance
     */
    public static ServerIdentity generate() {
        KeyPair pair = Crypto.generateKeyPair();
        return new ServerIdentity(pair.getPrivate(), Crypto.encodePoint((ECPublicKey) pair.getPublic()));
    }

    /**
     * Reads an identity that was written by {@link #save(Path)}.
     *
     * @param file the file to read
     * @return a new instance
     * @throws IOException if the file can't be read or isn't an identity
     */
    public static ServerIdentity load(Path file) throws IOException {
        byte[] data = Files.readAllBytes(file);
        if (data.length <= Crypto.POINT_SIZE) {
            throw new IOException("Not a server identity: " + file);
        }
        try {
            byte[] point = Arrays.copyOf(data, Crypto.POINT_SIZE);
            PrivateKey key = KeyFactory.getInstance("EC").generatePrivate(
                    new PKCS8EncodedKeySpec(Arrays.copyOfRange(data, Crypto.POINT_SIZE, data.length)));
            ServerIdentity result = new ServerIdentity(key, point);
            byte[] test = {1, 2, 3};
            if (!verify(point, test, result.sign(test))) {
                throw new IOException("The keys of the server identity don't match: " + file);
            }
            return result;
        } catch (GeneralSecurityException e) {
            throw new IOException("Not a server identity: " + file, e);
        }
    }

    /**
     * Writes this identity, including its secret key, to a file. Only the owner
     * of the file may read it, where the file system supports that.
     *
     * @param file the file to write
     * @throws IOException if the file can't be written
     */
    public void save(Path file) throws IOException {
        byte[] secret = privateKey.getEncoded();
        byte[] data = Arrays.copyOf(publicKey, publicKey.length + secret.length);
        System.arraycopy(secret, 0, data, publicKey.length, secret.length);
        Set<PosixFilePermission> onlyOwner = PosixFilePermissions.fromString("rw-------");
        try {
            // Nobody else may open it, not even before the key is written
            if (Files.exists(file)) {
                Files.setPosixFilePermissions(file, onlyOwner);
            } else {
                Files.createFile(file, PosixFilePermissions.asFileAttribute(onlyOwner));
            }
        } catch (UnsupportedOperationException e) {
            logger.log(Level.FINE, "This file system can''t restrict the access to {0}", file);
        }
        Files.write(file, data);
    }

    /**
     * Returns the public key, for
     * {@link TransportSettings#setExpectedServerKey(byte[])}.
     *
     * @return a new array
     */
    public byte[] getPublicKey() {
        return publicKey.clone();
    }

    byte[] sign(byte[] data) throws GeneralSecurityException {
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initSign(privateKey);
        signature.update(data);
        return signature.sign();
    }

    static boolean verify(byte[] publicKey, byte[] data, byte[] sign) throws GeneralSecurityException {
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initVerify(Crypto.decodePoint(publicKey));
        signature.update(data);
        return signature.verify(sign);
    }
}
