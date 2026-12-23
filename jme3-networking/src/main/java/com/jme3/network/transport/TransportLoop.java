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
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.channels.DatagramChannel;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.util.Arrays;
import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The thread that moves packets between a socket and a server or client.
 */
final class TransportLoop extends Thread implements TransportConnection.Link {

    /** The part that knows what the packets mean. Only the loop calls it. */
    interface Handler {

        void receive(byte[] data, int size, InetSocketAddress source, TransportConnection.Link link, long now);

        /** Does what is due, and returns the time of the next call. */
        long poll(TransportConnection.Link link, long now);

        /** Returns true when the loop can end after {@link TransportLoop#shutDown()}. */
        boolean isFinished(long now);

        /** Tells that no more packets can be exchanged. */
        void fail(String reason);
    }

    private static final Logger logger = Logger.getLogger(TransportLoop.class.getName());
    private static final int BUFFER_SIZE = 1 << 21;
    private static final int MAX_BATCH = 256;
    private static final long MAX_WAIT = 1000 * TransportConnection.MILLISECOND;

    private final long startTime = System.nanoTime();
    private final Handler handler;
    private final DatagramChannel channel;
    private final Selector selector;
    private final Queue<Runnable> tasks = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean awake = new AtomicBoolean();
    private volatile boolean shutDown;
    private volatile UdpSideChannel.Receiver otherReceiver;

    private final NetworkConditions.Simulator outgoing;
    private final NetworkConditions.Simulator incoming;
    private final PriorityQueue<Delayed> delayed = new PriorityQueue<>(Comparator.comparingLong(d -> d.time));

    TransportLoop(String name, Handler handler, InetSocketAddress bindAddress, NetworkConditions conditions)
            throws IOException {
        super(name);
        setDaemon(true);
        this.handler = handler;
        this.outgoing = conditions == null ? null
                : new NetworkConditions.Simulator(conditions, Crypto.RANDOM.nextLong());
        this.incoming = conditions == null ? null
                : new NetworkConditions.Simulator(conditions, Crypto.RANDOM.nextLong());
        this.channel = DatagramChannel.open();
        try {
            channel.configureBlocking(false);
            channel.setOption(StandardSocketOptions.SO_RCVBUF, BUFFER_SIZE);
            channel.setOption(StandardSocketOptions.SO_SNDBUF, BUFFER_SIZE);
            channel.bind(bindAddress);
            this.selector = Selector.open();
            channel.register(selector, SelectionKey.OP_READ);
        } catch (IOException | RuntimeException e) {
            channel.close();
            throw e;
        }
    }

    int getPort() {
        return channel.socket().getLocalPort();
    }

    /** Returns the time of this loop, which is always positive. */
    long now() {
        return System.nanoTime() - startTime + 1;
    }

    /** Runs a task on this thread. */
    void execute(Runnable task) {
        tasks.add(task);
        wakeUp();
    }

    /** Sets who gets packets that don't belong to the transport. */
    void setOtherReceiver(UdpSideChannel.Receiver receiver) {
        otherReceiver = receiver;
    }

    /** Sends a packet that doesn't belong to the transport. */
    void sendOther(byte[] data, InetSocketAddress target) {
        int kind = data.length == 0 ? 0x10 : data[0] & 0xf0;
        if (kind == 0x10 || kind == 0x20 || target.isUnresolved()) {
            throw new IllegalArgumentException("This packet can't be sent to " + target);
        }
        byte[] copy = data.clone();
        execute(() -> send(copy, copy.length, target));
    }

    /** Makes the loop look for new work. */
    void wakeUp() {
        if (awake.compareAndSet(false, true)) {
            selector.wakeup();
        }
    }

    /** Ends the thread as soon as the handler agrees. */
    void shutDown() {
        shutDown = true;
        wakeUp();
    }

    /** Closes the socket of a loop that was never started. */
    void discard() throws IOException {
        channel.close();
        selector.close();
    }

    @Override
    public void run() {
        ByteBuffer buffer = ByteBuffer.allocateDirect(65536);
        try {
            while (true) {
                awake.set(false);
                for (Runnable task = tasks.poll(); task != null; task = tasks.poll()) {
                    task.run();
                }
                receive(buffer);
                sendDelayed();
                long next = handler.poll(this, now());
                if (shutDown && delayed.isEmpty() && handler.isFinished(now())) {
                    return;
                }
                if (!delayed.isEmpty()) {
                    next = Math.min(next, delayed.peek().time);
                }
                long wait = next - now();
                if (wait <= 0) {
                    selector.selectNow();
                } else {
                    selector.select((Math.min(wait, MAX_WAIT) + 999_999) / 1_000_000);
                }
                selector.selectedKeys().clear();
            }
        } catch (IOException | RuntimeException e) {
            logger.log(Level.SEVERE, "The network thread failed", e);
            handler.fail("Network error: " + e.getMessage());
        } finally {
            try {
                discard();
            } catch (IOException e) {
                logger.log(Level.FINE, "Could not close the socket", e);
            }
        }
    }

    private void receive(ByteBuffer buffer) {
        for (int i = 0; i < MAX_BATCH; i++) {
            buffer.clear();
            SocketAddress source;
            try {
                source = channel.receive(buffer);
            } catch (IOException e) {
                // For example, because an earlier packet could not be delivered
                logger.log(Level.FINE, "Could not receive a packet", e);
                continue;
            }
            if (source == null) {
                return;
            }
            buffer.flip();
            byte[] data = new byte[buffer.remaining()];
            buffer.get(data);
            if (incoming == null) {
                dispatch(data, (InetSocketAddress) source);
            } else {
                incoming.transmit(data.length, now(), time
                        -> delayed.add(new Delayed(time, data, (InetSocketAddress) source, true)));
            }
        }
    }

    private void dispatch(byte[] data, InetSocketAddress source) {
        if (data.length > 0) {
            try {
                int kind = data[0] & 0xf0;
                if (kind != 0x10 && kind != 0x20) {
                    UdpSideChannel.Receiver receiver = otherReceiver;
                    if (receiver != null) {
                        receiver.receive(data, source);
                    }
                    return;
                }
                handler.receive(data, data.length, source, this, now());
            } catch (RuntimeException e) {
                // One bad packet must not end the connections of the others
                logger.log(Level.WARNING, "Could not handle a packet from " + source, e);
            }
        }
    }

    private void sendDelayed() {
        while (!delayed.isEmpty() && delayed.peek().time - now() <= 0) {
            Delayed packet = delayed.poll();
            if (packet.received) {
                // Decryption changes the data, and there may be a second copy
                dispatch(packet.data.clone(), packet.address);
            } else {
                transmit(packet.data, packet.data.length, packet.address);
            }
        }
    }

    @Override
    public void send(byte[] packet, int size, SocketAddress target) {
        if (outgoing == null) {
            transmit(packet, size, target);
        } else {
            byte[] copy = Arrays.copyOf(packet, size);
            outgoing.transmit(size, now(), time
                    -> delayed.add(new Delayed(time, copy, (InetSocketAddress) target, false)));
        }
    }

    private void transmit(byte[] packet, int size, SocketAddress target) {
        try {
            // A packet that doesn't fit into the buffer of the system counts as lost
            channel.send(ByteBuffer.wrap(packet, 0, size), target);
        } catch (IOException | RuntimeException e) {
            logger.log(Level.FINE, "Could not send a packet", e);
        }
    }

    private static final class Delayed {

        private final long time;
        private final byte[] data;
        private final InetSocketAddress address;
        private final boolean received;

        Delayed(long time, byte[] data, InetSocketAddress address, boolean received) {
            this.time = time;
            this.data = data;
            this.address = address;
            this.received = received;
        }
    }
}
