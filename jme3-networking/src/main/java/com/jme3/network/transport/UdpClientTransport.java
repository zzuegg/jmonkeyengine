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

import com.jme3.network.kernel.Connector;
import com.jme3.network.kernel.ConnectorException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * The client side of the transport. It offers each channel as a
 * {@link Connector}, so that {@link com.jme3.network.base.DefaultClient} can
 * use it.
 */
final class UdpClientTransport implements ClientCore.Listener {

    private static final byte[] END = new byte[0];
    private static final long CLOSE_TIMEOUT = 500;

    private volatile List<InetSocketAddress> servers;
    private final TransportSettings settings;
    private final ClientCore core;
    private final TransportLoop loop;
    private final Map<Integer, ChannelConnector> channels = new ConcurrentHashMap<>();
    private final CountDownLatch finished = new CountDownLatch(1);
    private volatile TransportConnection connection;
    private volatile String closeReason;
    private volatile boolean closedHere;

    private final UdpSideChannel sideChannel = new UdpSideChannel() {
        @Override
        public int getPort() {
            return loop.getPort();
        }

        @Override
        public void send(byte[] data, InetSocketAddress target) {
            loop.sendOther(data, target);
        }

        @Override
        public void setReceiver(Receiver receiver) {
            loop.setOtherReceiver(receiver);
        }
    };

    /**
     * Opens the socket.
     */
    UdpClientTransport(TransportSettings settings) throws IOException {
        this.settings = settings;
        this.core = new ClientCore(settings, this);
        this.loop = new TransportLoop("Network client", core, new InetSocketAddress(0),
                settings.getSimulatedConditions());
        loop.start();
    }

    boolean isConnected() {
        return connection != null && closeReason == null && !closedHere;
    }

    UdpSideChannel getSideChannel() {
        return sideChannel;
    }

    /**
     * Connects to a server, and waits until that is done.
     *
     * @param addresses one or more addresses of the server
     * @param serverKey the expected key, or null for the one of the settings
     */
    void connect(List<InetSocketAddress> addresses, byte[] serverKey) throws IOException {
        if (servers != null) {
            throw new IllegalStateException("The socket is already used");
        }
        servers = addresses;
        if (serverKey != null) {
            settings.setExpectedServerKey(serverKey);
        }
        if (addresses.isEmpty()) {
            loop.shutDown();
            throw new IOException("The server has no address");
        }
        for (InetSocketAddress server : addresses) {
            if (server.isUnresolved()) {
                close();
                throw new java.net.UnknownHostException(server.getHostString());
            }
        }
        loop.execute(() -> core.connect(addresses));
        try {
            finished.await();
        } catch (InterruptedException e) {
            close();
            Thread.currentThread().interrupt();
            throw new java.io.InterruptedIOException("Interrupted while connecting");
        }
        if (connection == null) {
            loop.shutDown();
            String message = "Could not connect to " + getServerName() + ": " + closeReason;
            throw ClientCore.NO_ANSWER.equals(closeReason) ? new SocketTimeoutException(message)
                    : new IOException(message);
        }
    }

    private String getServerName() {
        TransportConnection current = connection;
        return String.valueOf(current != null ? current.getAddress()
                : servers.size() == 1 ? servers.get(0) : servers);
    }

    Connector getChannel(int channel, DeliveryMode mode) {
        ChannelConnector connector = getChannel(channel);
        connector.mode = mode;
        return connector;
    }

    private ChannelConnector getChannel(int channel) {
        return channels.computeIfAbsent(channel, ChannelConnector::new);
    }

    TransportStats getStats() {
        return connection.getStats();
    }

    @Override
    public void connected(TransportConnection newConnection) {
        connection = newConnection;
        finished.countDown();
    }

    @Override
    public void disconnected(String reason) {
        closeReason = reason;
        finished.countDown();
        // Only the main channel reports this, after everything that has arrived before
        getChannel(0).received.add(END);
        loop.shutDown();
    }

    @Override
    public void messageReceived(int channel, byte[] message) {
        // The client may not know this channel yet, so keep the message for it
        if (channel < 2 + TransportSettings.MAX_EXTRA_CHANNELS && message.length > 0) {
            getChannel(channel).received.add(message);
        }
    }

    void close() {
        if (closedHere) {
            return;
        }
        closedHere = true;
        loop.execute(() -> core.close("The client closed the connection", loop.now()));
        loop.shutDown();
        try {
            // The program may end right after this, and the server should know before
            loop.join(CLOSE_TIMEOUT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * One channel of the connection.
     */
    private final class ChannelConnector implements Connector {

        private final int channel;
        private final BlockingQueue<byte[]> received = new LinkedBlockingQueue<>();
        private volatile DeliveryMode mode;
        private volatile boolean closed;
        private volatile boolean registered;

        ChannelConnector(int channel) {
            this.channel = channel;
        }

        @Override
        public boolean isConnected() {
            return !closed;
        }

        @Override
        public void close() {
            closed = true;
            received.add(END);
            UdpClientTransport.this.close();
        }

        @Override
        public boolean available() {
            return !received.isEmpty();
        }

        @Override
        public ByteBuffer read() {
            byte[] message = END;
            if (!closed) {
                try {
                    message = received.take();
                    if (message == END) {
                        waitForOthers();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            if (message != END) {
                return ByteBuffer.wrap(message);
            }
            if (closed || closedHere) {
                return null;
            }
            throw new ConnectorException("Connection to " + getServerName() + " closed: " + closeReason);
        }

        /** Gives the other channels time to handle what they have received. */
        private void waitForOthers() throws InterruptedException {
            for (int i = 0; i < 100 && !closed; i++) {
                boolean empty = true;
                for (ChannelConnector other : channels.values()) {
                    empty &= other.received.isEmpty();
                }
                if (empty) {
                    return;
                }
                Thread.sleep(10);
            }
        }

        @Override
        public void write(ByteBuffer data) {
            if (closed) {
                throw new ConnectorException("Connection is closed: " + getServerName());
            }
            byte[] message = UdpServerTransport.toArray(data, true);
            // The first message tells the server which client the channel belongs to
            connection.send(channel, registered ? mode : DeliveryMode.RELIABLE_ORDERED, message, 0,
                    message.length, loop.now());
            registered = true;
            loop.wakeUp();
        }

        @Override
        public String toString() {
            return "UdpClientTransport[" + getServerName() + ", channel " + channel + "]";
        }
    }
}
