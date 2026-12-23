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

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;

/**
 * A small Nostr relay on this computer that can misbehave.
 */
final class TestRelay implements AutoCloseable {

    /** Every event that players have sent, in their order. */
    final List<Map<String, Object>> received = new CopyOnWriteArrayList<>();
    /** How long each message takes, in milliseconds. The next one of the same player waits so long. */
    volatile int delay;
    /** How long each message is on its way, in milliseconds. */
    volatile int latency;
    private final ScheduledExecutorService way = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "Test relay");
        thread.setDaemon(true);
        return thread;
    });
    /** Why events are refused, or null. */
    volatile String refusal;
    /** Why nobody may ask for events, or null. */
    volatile String silence;
    /** How many subscriptions each connection may have. */
    volatile int maxSubscriptions = 100;
    /** Sends each event several times. */
    volatile int copies = 1;
    /** Changes events, or forges them. */
    volatile UnaryOperator<Map<String, Object>> forger = event -> event;
    /** How wrong the clocks of the players are, seen from here. */
    volatile long clockOffset;
    /** Closes the connection as soon as such an event arrives. */
    volatile int deadlyKind = -1;

    private final ServerSocket server;
    private final List<Session> sessions = new CopyOnWriteArrayList<>();
    private final Map<String, Map<String, Object>> stored = new LinkedHashMap<>();

    TestRelay() throws IOException {
        this(0);
    }

    TestRelay(int port) throws IOException {
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new java.net.InetSocketAddress(InetAddress.getLoopbackAddress(), port));
        run(() -> {
            while (true) {
                Session session = new Session(server.accept());
                sessions.add(session);
                run(session::serve);
            }
        });
    }

    private interface Work {
        void run() throws Exception;
    }

    private static void run(Work work) {
        Thread thread = new Thread(() -> {
            try {
                work.run();
            } catch (Exception e) {
                // the connection has ended
            }
        }, "Test relay");
        thread.setDaemon(true);
        thread.start();
    }

    int getPort() {
        return server.getLocalPort();
    }

    String getAddress() {
        return "ws://127.0.0.1:" + getPort();
    }

    int countSessions() {
        return sessions.size();
    }

    /** Ends all connections, but takes new ones. */
    void disconnectAll() {
        for (Session session : sessions) {
            session.end();
        }
    }

    @Override
    public void close() throws IOException {
        server.close();
        disconnectAll();
    }

    private static boolean matches(Map<String, Object> filter, Map<String, Object> event) {
        if (Json.number(event.get("created_at")) < Json.number(filter.get("since"))
                || !Json.list(filter.get("kinds")).contains(event.get("kind"))) {
            return false;
        }
        for (Map.Entry<String, Object> entry : filter.entrySet()) {
            if (entry.getKey().startsWith("#")) {
                boolean found = false;
                for (Object tag : Json.list(event.get("tags"))) {
                    List<Object> parts = Json.list(tag);
                    found |= parts.get(0).equals(entry.getKey().substring(1))
                            && Json.list(entry.getValue()).contains(parts.get(1));
                }
                if (!found) {
                    return false;
                }
            }
        }
        return true;
    }

    private void take(Map<String, Object> event) {
        received.add(event);
        long kind = Json.number(event.get("kind"));
        if (kind == deadlyKind) {
            disconnectAll();
            return;
        }
        synchronized (stored) {
            if (kind >= 30000) {
                stored.put(event.get("pubkey") + " " + event.get("tags").toString().split("]")[0], event);
            }
        }
        for (Session session : sessions) {
            session.offer(event);
        }
    }

    private final class Session {

        private final Socket socket;
        private final Map<String, Map<String, Object>> filters = new ConcurrentHashMap<>();
        private OutputStream out;

        Session(Socket socket) {
            this.socket = socket;
        }

        void end() {
            sessions.remove(this);
            try {
                socket.close();
            } catch (IOException e) {
                // closed anyway
            }
        }

        void serve() throws Exception {
            try {
                DataInputStream in = new DataInputStream(socket.getInputStream());
                out = socket.getOutputStream();
                String key = null;
                StringBuilder header = new StringBuilder();
                while (header.indexOf("\r\n\r\n") < 0) {
                    header.append((char) in.readUnsignedByte());
                }
                for (String line : header.toString().split("\r\n")) {
                    if (line.startsWith("Sec-WebSocket-Key: ")) {
                        key = line.substring(19);
                    }
                }
                String accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest(
                        (key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
                SimpleDateFormat format = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US);
                format.setTimeZone(TimeZone.getTimeZone("GMT"));
                String date = format.format(new Date(System.currentTimeMillis() + clockOffset * 1000));
                Thread.sleep(delay);
                out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nDate: "
                        + date + "\r\nSec-WebSocket-Accept: " + accept + "\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
                while (true) {
                    int opcode = in.readUnsignedByte() & 15;
                    int size = in.readUnsignedByte() & 127;
                    size = size == 126 ? in.readUnsignedShort() : size == 127 ? (int) in.readLong() : size;
                    byte[] mask = new byte[4];
                    in.readFully(mask);
                    byte[] data = new byte[size];
                    in.readFully(data);
                    for (int i = 0; i < size; i++) {
                        data[i] ^= mask[i & 3];
                    }
                    if (opcode == 1) {
                        Thread.sleep(delay);
                        List<Object> message = Json.list(Json.parse(new String(data, StandardCharsets.UTF_8)));
                        if (latency == 0) {
                            handle(message);
                        } else {
                            way.schedule(() -> {
                                handle(message);
                                return null;
                            }, latency, TimeUnit.MILLISECONDS);
                        }
                    }
                }
            } finally {
                end();
            }
        }

        private void handle(List<Object> message) throws IOException {
            switch (Json.string(message.get(0))) {
                case "REQ":
                    if (silence != null) {
                        send(Arrays.asList("CLOSED", message.get(1), silence));
                        break;
                    }
                    if (filters.size() >= maxSubscriptions && !filters.containsKey(message.get(1))) {
                        send(Arrays.asList("CLOSED", message.get(1), "too many"));
                        break;
                    }
                    filters.put(Json.string(message.get(1)), Json.object(message.get(2)));
                    synchronized (stored) {
                        for (Map<String, Object> event : stored.values()) {
                            offer(event);
                        }
                    }
                    send(Arrays.asList("EOSE", message.get(1)));
                    break;
                case "CLOSE":
                    filters.remove(Json.string(message.get(1)));
                    send(Arrays.asList("CLOSED", message.get(1), "as you wish"));
                    break;
                case "EVENT":
                    Map<String, Object> event = Json.object(message.get(1));
                    send(Arrays.asList("OK", event.get("id"), refusal == null, refusal == null ? "" : refusal));
                    if (refusal == null) {
                        take(event);
                    }
                    break;
                default:
                    send(Arrays.asList("NOTICE", "unknown message"));
            }
        }

        void offer(Map<String, Object> event) {
            filters.forEach((id, filter) -> {
                if (matches(filter, event)) {
                    for (int i = 0; i < copies; i++) {
                        try {
                            send(Arrays.asList("EVENT", id, forger.apply(event)));
                        } catch (IOException e) {
                            end();
                        }
                    }
                }
            });
        }

        /** Sends in two parts, as a server may do. */
        private synchronized void send(List<Object> message) throws IOException {
            byte[] data = Json.write(message).getBytes(StandardCharsets.UTF_8);
            int half = data.length / 2;
            frame(1, Arrays.copyOf(data, half));
            frame(0x89, new byte[]{1});
            frame(0x80, Arrays.copyOfRange(data, half, data.length));
        }

        private void frame(int first, byte[] data) throws IOException {
            java.nio.ByteBuffer frame = java.nio.ByteBuffer.allocate(data.length + 4).put((byte) first);
            if (data.length < 126) {
                frame.put((byte) data.length);
            } else {
                frame.put((byte) 126).putShort((short) data.length);
            }
            frame.put(data);
            out.write(frame.array(), 0, frame.position());
        }
    }
}
