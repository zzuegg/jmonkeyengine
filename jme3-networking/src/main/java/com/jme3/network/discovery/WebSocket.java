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

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.Locale;
import java.util.TimeZone;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * A small client for WebSocket (RFC 6455), because Android doesn't have the one
 * of Java. One thread may read while another one writes.
 */
final class WebSocket implements Closeable {

    private static final int MAX_MESSAGE = 1 << 18;
    private static final int MAX_HEADER = 1 << 14;
    private static final int TEXT = 1;
    private static final int BINARY = 2;
    private static final int CLOSE = 8;
    private static final int PING = 9;
    private static final int PONG = 10;

    private final SecureRandom random = new SecureRandom();
    private final Socket socket;
    private final DataInputStream in;
    private final OutputStream out;
    private long serverTime = -1;

    /**
     * Connects and waits until that is done.
     *
     * @param timeout how long the server may be silent, in milliseconds
     */
    WebSocket(URI uri, int timeout) throws IOException {
        boolean secure = "wss".equalsIgnoreCase(uri.getScheme());
        int port = uri.getPort() >= 0 ? uri.getPort() : secure ? 443 : 80;
        Socket plain = new Socket();
        Socket used = plain;
        try {
            plain.connect(new InetSocketAddress(uri.getHost(), port), timeout);
            plain.setSoTimeout(timeout);
            plain.setTcpNoDelay(true);
            if (secure) {
                SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                        .createSocket(plain, uri.getHost(), port, true);
                used = ssl;
                SSLParameters parameters = ssl.getSSLParameters();
                // without this, any valid certificate would do
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                ssl.setSSLParameters(parameters);
                ssl.startHandshake();
            }
            this.socket = used;
            this.in = new DataInputStream(new BufferedInputStream(used.getInputStream()));
            this.out = used.getOutputStream();
            openWebSocket(uri, port);
        } catch (IOException | RuntimeException e) {
            used.close();
            plain.close();
            throw e;
        }
    }

    private void openWebSocket(URI uri, int port) throws IOException {
        byte[] nonce = new byte[16];
        random.nextBytes(nonce);
        String key = Base64.getEncoder().encodeToString(nonce);
        String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        if (uri.getRawQuery() != null) {
            path += "?" + uri.getRawQuery();
        }
        String host = uri.getPort() < 0 ? uri.getHost() : uri.getHost() + ":" + port;
        out.write(("GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\nUpgrade: websocket\r\n"
                + "Connection: Upgrade\r\nSec-WebSocket-Key: " + key
                + "\r\nSec-WebSocket-Version: 13\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.flush();

        int[] left = {MAX_HEADER};
        String status = readLine(left);
        if (!status.startsWith("HTTP/1.1 101")) {
            throw new IOException("The server answered: " + status);
        }
        String accept = null;
        for (String line = readLine(left); !line.isEmpty(); line = readLine(left)) {
            int colon = line.indexOf(':');
            String name = colon < 0 ? line : line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).trim();
            if (name.equals("sec-websocket-accept")) {
                accept = value;
            } else if (name.equals("date")) {
                serverTime = parseDate(value);
            }
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-1").digest(
                    (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII));
            if (!Base64.getEncoder().encodeToString(hash).equals(accept)) {
                throw new IOException("Not a WebSocket server");
            }
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    private static long parseDate(String value) {
        SimpleDateFormat format = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("GMT"));
        try {
            return format.parse(value).getTime();
        } catch (java.text.ParseException e) {
            return -1;
        }
    }

    private String readLine(int[] left) throws IOException {
        StringBuilder line = new StringBuilder();
        while (true) {
            int c = in.read();
            if (c < 0) {
                throw new EOFException("The server closed the connection");
            }
            if (--left[0] < 0) {
                throw new IOException("The answer of the server is too long");
            }
            if (c == '\n') {
                return line.toString();
            }
            if (c != '\r') {
                line.append((char) c);
            }
        }
    }

    /** Returns the clock of the server when connecting, in milliseconds since 1970, or -1. */
    long getServerTime() {
        return serverTime;
    }

    /**
     * Waits for the next text.
     *
     * @return the text, or null if the server closed the connection
     */
    String read() throws IOException {
        ByteBuffer message = null;
        boolean waiting = false;
        while (true) {
            int first;
            try {
                first = in.read();
                waiting = false;
            } catch (SocketTimeoutException e) {
                // Nothing for a while. A server that is still there answers this.
                if (waiting) {
                    throw e;
                }
                waiting = true;
                send(PING, new byte[0]);
                continue;
            }
            if (first < 0) {
                return null;
            }
            int second = in.readUnsignedByte();
            long size = second & 127;
            if (size == 126) {
                size = in.readUnsignedShort();
            } else if (size == 127) {
                size = in.readLong();
            }
            int opcode = first & 15;
            if ((first & 0x70) != 0 || (second & 128) != 0 || size < 0 || size > MAX_MESSAGE
                    || opcode >= CLOSE && size > 125) {
                throw new IOException("Not a valid WebSocket frame");
            }
            byte[] data = new byte[(int) size];
            in.readFully(data);
            switch (opcode) {
                case CLOSE:
                    return null;
                case PING:
                    send(PONG, data);
                    break;
                case PONG:
                    break;
                case 0:
                case TEXT:
                case BINARY:
                    if (opcode == 0 == (message == null)) {
                        throw new IOException("A WebSocket message has a wrong order");
                    }
                    int before = message == null ? 0 : message.position();
                    if (before + data.length > MAX_MESSAGE) {
                        throw new IOException("A WebSocket message is too long");
                    }
                    ByteBuffer longer = ByteBuffer.allocate(before + data.length);
                    if (message != null) {
                        message.flip();
                        longer.put(message);
                    }
                    message = longer.put(data);
                    if ((first & 128) != 0) {
                        return new String(message.array(), StandardCharsets.UTF_8);
                    }
                    break;
                default:
                    throw new IOException("Unknown WebSocket frame");
            }
        }
    }

    void write(String text) throws IOException {
        send(TEXT, text.getBytes(StandardCharsets.UTF_8));
    }

    private void send(int opcode, byte[] data) throws IOException {
        ByteBuffer frame = ByteBuffer.allocate(data.length + 14);
        frame.put((byte) (128 | opcode));
        if (data.length < 126) {
            frame.put((byte) (128 | data.length));
        } else if (data.length < 65536) {
            frame.put((byte) (128 | 126)).putShort((short) data.length);
        } else {
            frame.put((byte) (128 | 127)).putLong(data.length);
        }
        byte[] mask = new byte[4];
        random.nextBytes(mask);
        frame.put(mask);
        for (int i = 0; i < data.length; i++) {
            frame.put((byte) (data[i] ^ mask[i & 3]));
        }
        synchronized (out) {
            out.write(frame.array(), 0, frame.position());
            out.flush();
        }
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
