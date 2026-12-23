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

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.BooleanSupplier;

/**
 * Connects servers and clients without sockets, and with a clock that runs as
 * fast as the computer can. With the same seed, the network always behaves the
 * same.
 */
final class VirtualNetwork {

    static final long MS = 1_000_000L;

    /** Sees every packet, and can change or drop it. */
    interface Observer {
        /** Returns false to drop the packet. */
        boolean onPacket(byte[] data, InetSocketAddress from, InetSocketAddress to);
    }

    private final NetworkConditions conditions;
    private final long seed;
    private final Map<InetSocketAddress, Node> nodes = new HashMap<>();
    private final PriorityQueue<Packet> packets
            = new PriorityQueue<>(Comparator.<Packet>comparingLong(p -> p.time).thenComparingLong(p -> p.order));
    private long order;
    private int hurry;
    long now = 1;
    long packetCount;
    long byteCount;
    Observer observer = (data, from, to) -> true;

    VirtualNetwork(NetworkConditions conditions, long seed) {
        this.conditions = conditions;
        this.seed = seed;
    }

    static InetSocketAddress address(int host, int port) {
        try {
            return new InetSocketAddress(InetAddress.getByAddress(
                    new byte[]{10, 0, (byte) (host >> 8), (byte) host}), port);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    Node add(InetSocketAddress address, TransportLoop.Handler handler) {
        Node node = new Node(address, handler);
        nodes.put(address, node);
        return node;
    }

    void remove(InetSocketAddress address) {
        nodes.remove(address);
    }

    /** Sends a packet from an address, which may be forged. */
    void inject(byte[] data, InetSocketAddress from, InetSocketAddress to) {
        packets.add(new Packet(now + 1, order++, data.clone(), from, to));
    }

    /** Runs until something is true, and returns false if it takes longer than a time in milliseconds. */
    boolean runUntil(BooleanSupplier condition, long milliseconds) {
        long end = now + milliseconds * MS;
        while (!condition.getAsBoolean()) {
            if (now >= end) {
                return false;
            }
            step(end);
        }
        return true;
    }

    void run(long milliseconds) {
        runUntil(() -> false, milliseconds);
    }

    private void step(long end) {
        long next = end;
        for (Node node : new ArrayList<>(nodes.values())) {
            long time = node.handler.poll(node, now);
            next = Math.min(next, Math.max(time, now + 1));
        }
        if (!packets.isEmpty()) {
            next = Math.min(next, Math.max(packets.peek().time, now));
        }
        // A real thread would use a whole processor core for this
        hurry = next <= now + 1 ? hurry + 1 : 0;
        if (hurry > 1000) {
            throw new IllegalStateException("Something is always due immediately");
        }
        now = next;
        while (!packets.isEmpty() && packets.peek().time <= now) {
            Packet packet = packets.poll();
            Node target = nodes.get(packet.to);
            if (target != null) {
                target.handler.receive(packet.data, packet.data.length, packet.from, target, now);
            }
        }
    }

    final class Node implements TransportConnection.Link {

        private InetSocketAddress address;
        private final TransportLoop.Handler handler;
        private final Map<SocketAddress, NetworkConditions.Simulator> simulators = new HashMap<>();

        Node(InetSocketAddress address, TransportLoop.Handler handler) {
            this.address = address;
            this.handler = handler;
        }

        /** Gives this node another address, like a router that forgot about it. */
        void move(InetSocketAddress newAddress) {
            nodes.remove(address);
            address = newAddress;
            nodes.put(newAddress, this);
        }

        @Override
        public void send(byte[] packet, int size, SocketAddress target) {
            packetCount++;
            byteCount += size;
            byte[] data = Arrays.copyOf(packet, size);
            if (!observer.onPacket(data, address, (InetSocketAddress) target)) {
                return;
            }
            InetSocketAddress from = address;
            simulators.computeIfAbsent(target, t
                    -> new NetworkConditions.Simulator(conditions, seed * 31 + address.hashCode() * 7 + t.hashCode()))
                    .transmit(size, now, time -> packets.add(
                    new Packet(time, order++, data.clone(), from, (InetSocketAddress) target)));
        }
    }

    private static final class Packet {

        private final long time;
        private final long order;
        private final byte[] data;
        private final InetSocketAddress from;
        private final InetSocketAddress to;

        Packet(long time, long order, byte[] data, InetSocketAddress from, InetSocketAddress to) {
            this.time = time;
            this.order = order;
            this.data = data;
            this.from = from;
            this.to = to;
        }
    }

    /** A server that records what it hears. */
    static final class TestServer implements ServerCore.Listener {

        final InetSocketAddress address;
        final List<TransportConnection> connections = new ArrayList<>();
        final List<String> reasons = new ArrayList<>();
        final Map<Integer, List<byte[]>> messages = new HashMap<>();
        final ServerCore core;
        final Node node;
        boolean checksPaused;
        private final VirtualNetwork network;
        private final TransportSettings settings;
        private final List<Runnable> tasks = new ArrayList<>();

        TestServer(VirtualNetwork network, TransportSettings settings) {
            this(network, settings, 1);
        }

        TestServer(VirtualNetwork network, TransportSettings settings, int host) {
            this.address = address(host, 5000);
            this.network = network;
            this.settings = settings;
            this.core = new ServerCore(settings, this);
            this.node = network.add(address, new TransportLoop.Handler() {
                @Override
                public void receive(byte[] data, int size, InetSocketAddress source, TransportConnection.Link link,
                        long now) {
                    core.receive(data, size, source, link, now);
                }

                @Override
                public long poll(TransportConnection.Link link, long now) {
                    if (!checksPaused) {
                        tasks.forEach(Runnable::run);
                        tasks.clear();
                    }
                    return core.poll(link, now);
                }

                @Override
                public boolean isFinished(long now) {
                    return core.isFinished(now);
                }

                @Override
                public void fail(String reason) {
                    core.fail(reason);
                }
            });
        }

        List<byte[]> get(int channel) {
            return messages.computeIfAbsent(channel, c -> new ArrayList<>());
        }

        void send(int channel, DeliveryMode mode, byte[] data) {
            for (TransportConnection connection : connections) {
                connection.send(channel, mode, data, 0, data.length, network.now);
            }
        }

        @Override
        public void clientConnected(TransportConnection connection) {
            connections.add(connection);
        }

        @Override
        public void clientDisconnected(TransportConnection connection, String reason) {
            connections.remove(connection);
            reasons.add(reason);
        }

        @Override
        public void messageReceived(TransportConnection connection, int channel, byte[] message) {
            get(channel).add(message);
        }

        @Override
        public void verify(TransportConnection connection, InetAddress client, byte[] credentials) {
            tasks.add(() -> {
                String refusal = null;
                try {
                    if (settings.getClientVerifier() != null) {
                        refusal = settings.getClientVerifier().verify(client, credentials);
                    }
                } catch (Exception e) {
                    refusal = "failed";
                }
                core.verified(connection, refusal, network.now);
            });
        }
    }

    /** A client that records what it hears. */
    static final class TestClient implements ClientCore.Listener {

        final ClientCore core;
        final Node node;
        TransportConnection connection;
        String reason;
        final Map<Integer, List<byte[]>> messages = new HashMap<>();
        private final VirtualNetwork network;

        TestClient(VirtualNetwork network, TransportSettings settings, InetSocketAddress address,
                InetSocketAddress... servers) {
            this.network = network;
            this.core = new ClientCore(settings, this);
            core.connect(java.util.Arrays.asList(servers));
            this.node = network.add(address, core);
        }

        List<byte[]> get(int channel) {
            return messages.computeIfAbsent(channel, c -> new ArrayList<>());
        }

        boolean send(int channel, DeliveryMode mode, byte[] data) {
            return connection.send(channel, mode, data, 0, data.length, network.now);
        }

        @Override
        public void connected(TransportConnection newConnection) {
            connection = newConnection;
        }

        @Override
        public void disconnected(String newReason) {
            reason = newReason;
        }

        @Override
        public void messageReceived(int channel, byte[] message) {
            get(channel).add(message);
        }
    }
}
