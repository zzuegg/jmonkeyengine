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
package com.jme3.network.sync;

import com.jme3.network.HostedConnection;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;

/**
 * Runs a server and clients with a faked network and a faked clock, so that
 * minutes pass in milliseconds and always the same way.
 */
final class VirtualGame {

    static final class Link {
        /** Delay in seconds in one direction, and the random part of it. */
        double delay;
        double jitter;
        double loss;
        double duplicates;
        boolean cut;
        int maxPacket;
        long bytes;
        int packets;

        Link set(double delay, double jitter, double loss) {
            this.delay = delay;
            this.jitter = jitter;
            this.loss = loss;
            return this;
        }
    }

    final class Player {
        final HostedConnection connection = (HostedConnection) Proxy.newProxyInstance(
                VirtualGame.class.getClassLoader(), new Class<?>[]{HostedConnection.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        default:
                            return method.getName();
                    }
                });
        final SyncClientService sync = new SyncClientService(protocol);
        final Link down = new Link();
        final Link up = new Link();
        Runnable frame = () -> { };
        final double frameTime;
        /** The length of the next frame, for uneven frames. */
        DoubleSupplier frameTimes;
        double nextFrame;
        byte session;
        final List<RemoteObject> added = new ArrayList<>();
        final List<RemoteObject> removed = new ArrayList<>();

        Player(double framesPerSecond) {
            frameTime = 1 / framesPerSecond;
            frameTimes = () -> frameTime;
            nextFrame = time + random.nextDouble() * frameTime;
            sync.setSender(data -> transfer(up, data, () -> server.receive(connection, data)));
            sync.addListener(new SyncListener() {
                @Override
                public void objectAdded(RemoteObject object) {
                    added.add(object);
                }

                @Override
                public void objectRemoved(RemoteObject object) {
                    removed.add(object);
                }
            });
            start();
        }

        /** Starts from the beginning, while old packets are still on the way. */
        void start() {
            session++;
            sync.setup(new SyncSetupMessage(protocol.fingerprint(), session));
            server.addClient(connection, session,
                    data -> transfer(down, data, () -> sync.receive(data, time)));
        }

        void link(double delay, double jitter, double loss) {
            down.set(delay, jitter, loss);
            up.set(delay, jitter, loss);
        }
    }

    private static final class Event {
        final double time;
        final long order;
        final Runnable action;

        Event(double time, long order, Runnable action) {
            this.time = time;
            this.order = order;
            this.action = action;
        }
    }

    final Random random = new Random(7);
    final SyncProtocol protocol;
    final SyncHostedService server;
    final List<Player> players = new ArrayList<>();
    /** The clocks of the two sides have nothing in common. */
    double time = 5000;
    int tick = 700;
    /** Simulates one step of the server. */
    IntConsumer step = t -> { };
    /**
     * The length of the next frame of the server. Null if it does each step on
     * its own at exactly the right time.
     */
    DoubleSupplier serverFrames;
    /** What a server doesn't catch up with after a long frame, in seconds. */
    double maxCatchUp = 0.25;
    private double lastFrame;
    private double unsimulated;
    private double nextTick = time;
    private long order;
    private final PriorityQueue<Event> events = new PriorityQueue<>((a, b) ->
            a.time != b.time ? Double.compare(a.time, b.time) : Long.compare(a.order, b.order));

    VirtualGame(SyncProtocol protocol) {
        this.protocol = protocol;
        this.server = new SyncHostedService(protocol);
    }

    Player join(double framesPerSecond) {
        Player player = new Player(framesPerSecond);
        players.add(player);
        return player;
    }

    private void transfer(Link link, byte[] data, Runnable arrival) {
        link.bytes += data.length;
        link.packets++;
        link.maxPacket = Math.max(link.maxPacket, data.length);
        if (!link.cut && random.nextDouble() >= link.loss) {
            double delay = link.delay + link.jitter * random.nextDouble();
            events.add(new Event(time + delay, order++, arrival));
            if (random.nextDouble() < link.duplicates) {
                delay = link.delay + 3 * link.jitter * random.nextDouble();
                events.add(new Event(time + delay, order++, arrival));
            }
        }
    }

    void run(double seconds) {
        double end = time + seconds;
        while (true) {
            Player next = null;
            double when = nextTick;
            for (Player player : players) {
                if (player.nextFrame < when) {
                    when = player.nextFrame;
                    next = player;
                }
            }
            boolean event = !events.isEmpty() && events.peek().time <= when;
            if (event) {
                when = events.peek().time;
            }
            if (when > end) {
                time = end;
                return;
            }
            time = when;
            if (event) {
                events.poll().action.run();
            } else if (next != null) {
                next.nextFrame += next.frameTimes.getAsDouble();
                next.sync.update(time);
                next.frame.run();
            } else {
                double tickTime = 1.0 / protocol.getTicksPerSecond();
                if (serverFrames == null) {
                    lastFrame = tickTime;
                    unsimulated = 0;
                }
                double frame = serverFrames == null ? tickTime : serverFrames.getAsDouble();
                nextTick += frame;
                // like games do it: a frame simulates the time the last one took
                unsimulated += Math.min(lastFrame, maxCatchUp);
                lastFrame = frame;
                while (unsimulated > tickTime * 0.999) {
                    unsimulated -= tickTime;
                    tick++;
                    step.accept(tick);
                    server.update(tick);
                }
            }
        }
    }
}
