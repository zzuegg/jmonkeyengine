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

import java.io.IOException;
import java.net.URI;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The connection to one relay. If it is lost, it is made again until it works.
 */
final class NostrRelay {

    interface Listener {

        /** The relay can be used now. Called after each connect. */
        void connected(NostrRelay relay);

        /** The connection has ended. */
        void disconnected(NostrRelay relay);

        /** Called for each event, which may be forged. */
        void eventReceived(String subscription, NostrEvent event);

        /** The relay took or refused an event. */
        void answered(NostrRelay relay, String eventId, boolean accepted, String message);

        /** The relay may take subscriptions now that it has refused before. */
        void retry(NostrRelay relay, Set<String> subscriptions);
    }

    private static final Logger logger = Logger.getLogger(NostrRelay.class.getName());
    private static final int TIMEOUT = 15_000;
    private static final int MAX_QUEUE = 256;
    private static final int LONGEST_PAUSE = 60_000;
    /** How long to wait after a refused subscription, in nanoseconds. */
    private static final long RETRY_PAUSE = 2_000_000_000L;
    /** After so many nanoseconds without a problem, earlier ones are forgotten. */
    private static final long STABLE_TIME = 30_000_000_000L;

    private final URI uri;
    private final Listener listener;
    private final int firstPause;
    private final Thread thread;
    private volatile Connection connection;
    private volatile boolean closed;
    /** How often it failed since it last worked. */
    private volatile int failures;
    private volatile String failure = "";
    /** Subscriptions of this connection. */
    private final Set<String> wanted = new HashSet<>();
    /** Those that the relay doesn't serve now, and why. */
    private final Map<String, String> refused = new HashMap<>();
    private long refusedAt;
    private volatile long serverTimeOffset = Long.MIN_VALUE;

    /** @param firstPause the time in milliseconds before the first new attempt */
    NostrRelay(URI uri, Listener listener, int firstPause) {
        this.uri = uri;
        this.listener = listener;
        this.firstPause = firstPause;
        this.thread = new Thread(this::run, "Nostr " + uri.getHost());
        thread.setDaemon(true);
    }

    void start() {
        thread.start();
    }

    private void run() {
        Random random = new Random();
        while (!closed) {
            Connection current = null;
            long start = System.nanoTime();
            try {
                WebSocket socket = new WebSocket(uri, TIMEOUT);
                if (socket.getServerTime() >= 0) {
                    serverTimeOffset = socket.getServerTime() - System.currentTimeMillis();
                }
                current = new Connection(socket);
                connection = current;
                if (closed) {
                    break;
                }
                synchronized (wanted) {
                    wanted.clear();
                    refused.clear();
                }
                listener.connected(this);
                for (String text = socket.read(); text != null; text = socket.read()) {
                    handle(text);
                }
                failure = uri + " closed the connection";
            } catch (IOException | RuntimeException e) {
                failure = uri + ": " + e.getMessage();
                logger.log(Level.FINE, "The relay {0} failed: {1}", new Object[]{uri, e});
            } finally {
                connection = null;
                if (current != null) {
                    current.close();
                    listener.disconnected(this);
                }
            }
            failures = System.nanoTime() - start > STABLE_TIME ? 1 : failures + 1;
            if (closed) {
                return;
            }
            try {
                // not all players at the same moment
                long pause = Math.min(LONGEST_PAUSE, (long) firstPause << Math.min(failures - 1, 16));
                Thread.sleep(pause / 2 + random.nextInt((int) pause / 2 + 1));
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void handle(String text) throws IOException {
        try {
            List<Object> message = Json.list(Json.parse(text));
            switch (Json.string(message.get(0))) {
                case "EOSE":
                    accepted(Json.string(message.get(1)));
                    break;
                case "EVENT":
                    accepted(Json.string(message.get(1)));
                    listener.eventReceived(Json.string(message.get(1)),
                            NostrEvent.parse(Json.object(message.get(2))));
                    break;
                case "OK":
                    listener.answered(this, Json.string(message.get(1)), Boolean.TRUE.equals(message.get(2)),
                            message.size() > 3 ? String.valueOf(message.get(3)) : "");
                    break;
                case "CLOSED":
                    refused(Json.string(message.get(1)), message.size() > 2 ? String.valueOf(message.get(2)) : "");
                    break;
                case "NOTICE":
                    logger.log(Level.FINE, "{0} says {1}", new Object[]{uri, text});
                    break;
                default:
                    break;
            }
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            logger.log(Level.FINE, "Ignored a message from {0}: {1}", new Object[]{uri, e});
        }
    }

    private void refused(String subscription, String reason) throws IOException {
        synchronized (wanted) {
            // some also send this if they were asked to stop
            if (wanted.contains(subscription)) {
                failure = uri + " refused to send events: " + reason;
                refused.put(subscription, reason);
                refusedAt = System.nanoTime();
                if (refused.keySet().containsAll(wanted)) {
                    // Such a relay is of no use now. Trying again later is the same as for a lost connection.
                    throw new IOException("It refused to send events: " + reason);
                }
            }
        }
    }

    private void accepted(String subscription) {
        synchronized (wanted) {
            refused.remove(subscription);
        }
    }

    /** Asks again for what the relay has refused, but not too often. */
    void retryRefused() {
        Set<String> again;
        synchronized (wanted) {
            if (refused.isEmpty() || System.nanoTime() - refusedAt < RETRY_PAUSE) {
                return;
            }
            refusedAt = System.nanoTime();
            again = new HashSet<>(refused.keySet());
        }
        listener.retry(this, again);
    }

    /** Returns why the relay doesn't send events for a subscription now, or null. */
    String getRefusal(String subscription) {
        synchronized (wanted) {
            return refused.get(subscription);
        }
    }

    boolean isConnected() {
        return connection != null;
    }

    boolean hasFailed() {
        return failures > 0 && connection == null;
    }

    /** Returns why it failed last, or an empty text. */
    String getFailure() {
        return failure;
    }

    /** Returns how much later the clock of the relay is, in milliseconds, or null. */
    Long getServerTimeOffset() {
        long offset = serverTimeOffset;
        return offset == Long.MIN_VALUE ? null : offset;
    }

    void subscribe(String subscription, Map<String, Object> filter) {
        synchronized (wanted) {
            wanted.add(subscription);
            send(java.util.Arrays.asList("REQ", subscription, filter));
        }
    }

    /** Asks again, unless the subscription has ended meanwhile. */
    void subscribeAgain(String subscription, Map<String, Object> filter) {
        synchronized (wanted) {
            if (wanted.contains(subscription)) {
                send(java.util.Arrays.asList("REQ", subscription, filter));
            }
        }
    }

    void unsubscribe(String subscription) {
        synchronized (wanted) {
            wanted.remove(subscription);
            refused.remove(subscription);
            send(java.util.Arrays.asList("CLOSE", subscription));
            // It may have had too many
            refusedAt = System.nanoTime() - RETRY_PAUSE;
        }
        retryRefused();
    }

    void publish(NostrEvent event) {
        send(java.util.Arrays.asList("EVENT", event.toMap()));
    }

    /** Sends something soon, or never if there is no connection. */
    private void send(List<Object> message) {
        Connection current = connection;
        if (current != null) {
            current.queue.offer(Json.write(message));
        }
    }

    void close() {
        closed = true;
        thread.interrupt();
        Connection current = connection;
        if (current != null) {
            // what was sent last, for example that the game is over, should still arrive
            if (!current.queue.offer(Connection.END)) {
                current.close();
            }
        }
    }

    @Override
    public String toString() {
        return uri.toString();
    }

    /** Writes from its own thread, so that a slow relay stops nobody. */
    private static final class Connection implements Runnable {

        private static final String END = "";

        private final WebSocket socket;
        private final BlockingQueue<String> queue = new LinkedBlockingQueue<>(MAX_QUEUE);
        private final Thread writer = new Thread(this, "Nostr writer");

        Connection(WebSocket socket) {
            this.socket = socket;
            writer.setDaemon(true);
            writer.start();
        }

        @Override
        public void run() {
            try {
                for (String text = queue.take(); !text.equals(END); text = queue.take()) {
                    socket.write(text);
                }
            } catch (IOException e) {
                logger.log(Level.FINE, "Could not send to a relay: {0}", e.toString());
            } catch (InterruptedException e) {
                // closed
            }
            closeSocket();
        }

        private void closeSocket() {
            try {
                socket.close();
            } catch (IOException e) {
                logger.log(Level.FINE, "Could not close a connection", e);
            }
        }

        void close() {
            writer.interrupt();
            closeSocket();
        }
    }
}
