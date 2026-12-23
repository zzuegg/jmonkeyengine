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

import com.jme3.network.Filter;
import com.jme3.network.kernel.AbstractKernel;
import com.jme3.network.kernel.Endpoint;
import com.jme3.network.kernel.EndpointEvent;
import com.jme3.network.kernel.Envelope;
import com.jme3.network.kernel.Kernel;
import com.jme3.network.kernel.KernelException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The server side of the transport. It offers each channel as a {@link Kernel},
 * so that {@link com.jme3.network.base.DefaultServer} can use it.
 */
final class UdpServerTransport implements ServerCore.Listener {

    private static final Logger logger = Logger.getLogger(UdpServerTransport.class.getName());
    private static final byte[] DRAIN = new byte[0];
    private static final byte[] REMOVE = new byte[0];
    private static final int VERIFIER_THREADS = 4;

    private final InetSocketAddress address;
    private final TransportSettings settings;
    private final List<ChannelKernel> kernels = new ArrayList<>();
    private final Map<TransportConnection, ChannelEndpoint[]> endpoints = new ConcurrentHashMap<>();
    private ServerCore core;
    private volatile TransportLoop loop;
    private ExecutorService verifier;
    private volatile UdpSideChannel.Receiver otherReceiver;
    private final UdpSideChannel sideChannel = new UdpSideChannel() {
        @Override
        public int getPort() {
            TransportLoop current = loop;
            return current == null ? 0 : current.getPort();
        }

        @Override
        public void send(byte[] data, InetSocketAddress target) {
            TransportLoop current = loop;
            if (current != null) {
                current.sendOther(data, target);
            }
        }

        @Override
        public void setReceiver(Receiver receiver) {
            synchronized (UdpServerTransport.this) {
                otherReceiver = receiver;
                if (loop != null) {
                    loop.setOtherReceiver(receiver);
                }
            }
        }
    };

    UdpServerTransport(InetSocketAddress address, TransportSettings settings) {
        this.address = address;
        this.settings = settings;
    }

    UdpSideChannel getSideChannel() {
        return sideChannel;
    }

    synchronized boolean pause() {
        return loop != null && core.pause();
    }

    synchronized void resume() {
        if (core != null) {
            core.resume();
        }
    }

    synchronized boolean isPaused() {
        return core != null && core.isPaused();
    }

    byte[] getPublicKey() {
        return settings.getIdentity().getPublicKey();
    }

    /** Adds a channel. All of them must exist before the server starts. */
    Kernel addChannel(DeliveryMode mode) {
        ChannelKernel kernel = new ChannelKernel(kernels.size(), mode);
        kernels.add(kernel);
        return kernel;
    }

    private synchronized void start() {
        if (loop != null) {
            return;
        }
        core = new ServerCore(settings, this);
        TransportLoop newLoop;
        try {
            newLoop = new TransportLoop("Network server", core, address, settings.getSimulatedConditions());
        } catch (IOException e) {
            throw new KernelException("Error hosting: " + address, e);
        }
        newLoop.setOtherReceiver(otherReceiver);
        loop = newLoop;
        newLoop.start();
    }

    private synchronized void stop() throws InterruptedException {
        TransportLoop oldLoop = loop;
        if (oldLoop == null) {
            return;
        }
        ServerCore oldCore = core;
        oldLoop.execute(() -> oldCore.close("The server was closed", oldLoop.now()));
        oldLoop.shutDown();
        // The socket must be free when this returns
        oldLoop.join();
        loop = null;
        if (verifier != null) {
            verifier.shutdownNow();
            verifier = null;
        }
    }

    /** Finds the reliable endpoint of a connection, or returns null. */
    Endpoint find(Predicate<Endpoint> condition) {
        for (ChannelEndpoint[] channels : endpoints.values()) {
            if (condition.test(channels[0])) {
                return channels[0];
            }
        }
        return null;
    }

    TransportStats getStats(Endpoint endpoint) {
        return ((ChannelEndpoint) endpoint).connection.getStats();
    }

    @Override
    public void verify(TransportConnection connection, InetAddress client, byte[] credentials) {
        TransportLoop currentLoop = loop;
        ServerCore currentCore = core;
        ClientVerifier check = settings.getClientVerifier();
        if (check == null) {
            // Not directly, because the connection is in the middle of its work
            currentLoop.execute(() -> currentCore.verified(connection, null, currentLoop.now()));
            return;
        }
        if (verifier == null) {
            verifier = Executors.newFixedThreadPool(VERIFIER_THREADS, task -> {
                Thread thread = new Thread(task, "Network client verifier");
                thread.setDaemon(true);
                return thread;
            });
        }
        verifier.execute(() -> {
            String refusal = null;
            try {
                // It may have waited for long
                refusal = !connection.isOpen() ? null : check.verify(client, credentials);
            } catch (Throwable e) {
                // The server needs an answer in any case
                logger.log(Level.WARNING, "Could not verify a client", e);
                refusal = "The server could not check the credentials";
            }
            String result = refusal;
            currentLoop.execute(() -> currentCore.verified(connection, result, currentLoop.now()));
        });
    }

    @Override
    public void clientConnected(TransportConnection connection) {
        ChannelEndpoint[] channels = new ChannelEndpoint[kernels.size()];
        for (int i = 0; i < channels.length; i++) {
            channels[i] = kernels.get(i).createEndpoint(connection);
        }
        endpoints.put(connection, channels);
    }

    @Override
    public void clientDisconnected(TransportConnection connection, String reason) {
        logger.log(Level.FINE, "Client disconnected: {0}", reason);
        ChannelEndpoint[] channels = endpoints.remove(connection);
        if (channels != null) {
            for (ChannelEndpoint endpoint : channels) {
                endpoint.connected = false;
            }
            // The first removal ends the whole connection for the server. So visit all channels
            // before, one after the other, to let them handle what has arrived until now.
            channels[channels.length - 1].pass(channels, DRAIN);
        }
    }

    @Override
    public void messageReceived(TransportConnection connection, int channel, byte[] message) {
        ChannelEndpoint[] channels = endpoints.get(connection);
        if (channel >= channels.length) {
            throw new IllegalArgumentException("Unknown channel: " + channel);
        }
        channels[channel].kernel.add(new Envelope(channels[channel], message, channel != 1));
    }

    /**
     * Goes through the queues behind the last messages of a connection.
     */
    private static final class Farewell extends Envelope {

        private final ChannelEndpoint[] channels;
        private final byte[] data;

        Farewell(ChannelEndpoint source, ChannelEndpoint[] channels, byte[] data) {
            super(source, data, false);
            this.channels = channels;
            this.data = data;
        }
    }

    /**
     * One channel of all connections.
     */
    private final class ChannelKernel extends AbstractKernel {

        private final int channel;
        private final DeliveryMode mode;

        ChannelKernel(int channel, DeliveryMode mode) {
            this.channel = channel;
            this.mode = mode;
        }

        @Override
        public void initialize() {
            UdpServerTransport.this.start();
        }

        @Override
        public void terminate() throws InterruptedException {
            UdpServerTransport.this.stop();
            wakeupReader();
        }

        private ChannelEndpoint createEndpoint(TransportConnection connection) {
            ChannelEndpoint endpoint = new ChannelEndpoint(this, nextEndpointId(), connection);
            addEvent(EndpointEvent.createAdd(this, endpoint));
            return endpoint;
        }

        @Override
        public Envelope read() throws InterruptedException {
            Envelope envelope = super.read();
            if (!(envelope instanceof Farewell)) {
                return envelope;
            }
            Farewell farewell = (Farewell) envelope;
            if (farewell.data == DRAIN && channel > 0) {
                farewell.channels[channel - 1].pass(farewell.channels, DRAIN);
            } else {
                addEvent(EndpointEvent.createRemove(this, envelope.getSource()));
                if (channel == 0) {
                    for (int i = 1; i < farewell.channels.length; i++) {
                        farewell.channels[i].pass(farewell.channels, REMOVE);
                    }
                }
            }
            return EVENTS_PENDING;
        }

        private void add(Envelope envelope) {
            addEnvelope(envelope);
        }

        @Override
        public void broadcast(Filter<? super Endpoint> filter, ByteBuffer data, boolean reliable, boolean copy) {
            byte[] message = toArray(data, copy);
            for (ChannelEndpoint[] channels : endpoints.values()) {
                if (filter == null || filter.apply(channels[channel])) {
                    channels[channel].queue(message);
                }
            }
            wakeUp();
        }

        @Override
        public String toString() {
            return "UdpServerTransport[" + address + ", channel " + channel + "]";
        }
    }

    private void wakeUp() {
        TransportLoop currentLoop = loop;
        if (currentLoop != null) {
            currentLoop.wakeUp();
        }
    }

    static byte[] toArray(ByteBuffer data, boolean copy) {
        if (!copy && data.arrayOffset() + data.position() == 0 && data.remaining() == data.array().length) {
            return data.array();
        }
        byte[] result = new byte[data.remaining()];
        data.duplicate().get(result);
        return result;
    }

    /**
     * One channel of one connection.
     */
    private final class ChannelEndpoint implements Endpoint {

        private final ChannelKernel kernel;
        private final long id;
        private final TransportConnection connection;
        private volatile boolean connected = true;
        private volatile boolean closed;

        ChannelEndpoint(ChannelKernel kernel, long id, TransportConnection connection) {
            this.kernel = kernel;
            this.id = id;
            this.connection = connection;
        }

        private void pass(ChannelEndpoint[] channels, byte[] data) {
            kernel.add(new Farewell(this, channels, data));
        }

        private void queue(byte[] message) {
            TransportLoop currentLoop = loop;
            if (currentLoop != null) {
                connection.send(kernel.channel, kernel.mode, message, 0, message.length, currentLoop.now());
            }
        }

        @Override
        public long getId() {
            return id;
        }

        @Override
        public String getAddress() {
            return String.valueOf(connection.getAddress());
        }

        @Override
        public Kernel getKernel() {
            return kernel;
        }

        @Override
        public boolean isConnected() {
            return connected;
        }

        @Override
        public void send(ByteBuffer data) {
            if (closed) {
                throw new KernelException("Endpoint is not connected: " + this);
            }
            queue(toArray(data, true));
            wakeUp();
        }

        @Override
        public void close() {
            close(false);
        }

        @Override
        public void close(boolean flushData) {
            connected = false;
            closed = true;
            TransportLoop currentLoop = loop;
            if (currentLoop != null) {
                currentLoop.execute(() -> connection.close("The server closed the connection", flushData,
                        currentLoop.now()));
            }
        }

        @Override
        public String toString() {
            return "Endpoint[" + id + ", " + connection.getAddress() + ", channel " + kernel.channel + "]";
        }
    }
}
