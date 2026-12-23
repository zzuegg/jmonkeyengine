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
package com.jme3.network.base;

import com.jme3.network.AbstractMessage;
import com.jme3.network.Client;
import com.jme3.network.ClientStateListener;
import com.jme3.network.HostedConnection;
import com.jme3.network.Message;
import com.jme3.network.MessageListener;
import com.jme3.network.Network;
import com.jme3.network.NetworkClient;
import com.jme3.network.Server;
import com.jme3.network.base.protocol.SerializerMessageProtocol;
import com.jme3.network.kernel.Endpoint;
import com.jme3.network.kernel.tcp.SelectorKernel;
import com.jme3.network.kernel.udp.UdpKernel;
import com.jme3.network.serializing.Serializable;
import com.jme3.network.serializing.Serializer;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs a real server and real clients on this computer.
 */
@Timeout(30)
public class ClientServerTest {

    private Server server;
    private Client client;
    private int port;

    @BeforeEach
    public void setUp() throws IOException {
        Serializer.initialize();
        Serializer.registerClass(TextMessage.class);
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
    }

    @AfterEach
    public void tearDown() {
        if (client != null && client.isStarted()) {
            client.close();
        }
        if (server != null && server.isRunning()) {
            server.close();
        }
        Serializer.initialize();
    }

    private static void waitFor(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 1000 && !condition.getAsBoolean(); i++) {
            Thread.sleep(5);
        }
        assertTrue(condition.getAsBoolean());
    }

    private void start(int udpPort) throws IOException {
        server = Network.createServer("test", 1, port, udpPort);
        server.start();
    }

    private void connect(int udpPort) throws Exception {
        client = Network.connectToServer("test", 1, "localhost", port, udpPort);
        startClient();
    }

    private void startClient() throws InterruptedException {
        client.start();
        waitFor(client::isConnected);
        waitFor(server::hasConnections);
    }

    private static <S> BlockingQueue<String> collect(Consumer<MessageListener<S>> target) {
        BlockingQueue<String> texts = new LinkedBlockingQueue<>();
        target.accept((source, m) -> {
            if (m instanceof TextMessage) {
                texts.add(((TextMessage) m).text);
            }
        });
        return texts;
    }

    private static Message text(String text, boolean reliable) {
        TextMessage m = new TextMessage();
        m.text = text;
        m.setReliable(reliable);
        return m;
    }

    private void checkBothDirections() throws InterruptedException {
        BlockingQueue<String> atServer = collect(server::addMessageListener);
        BlockingQueue<String> atClient = collect(client::addMessageListener);
        HostedConnection connection = server.getConnections().iterator().next();
        for (boolean reliable : new boolean[]{true, false}) {
            client.send(text("up", reliable));
            assertEquals("up", atServer.poll(5, TimeUnit.SECONDS));
            connection.send(text("down", reliable));
            assertEquals("down", atClient.poll(5, TimeUnit.SECONDS));
            server.broadcast(text("all", reliable));
            assertEquals("all", atClient.poll(5, TimeUnit.SECONDS));
        }
        assertNotNull(connection.toString());
    }

    @Test
    public void testTcpAndUdp() throws Exception {
        start(port);
        connect(port);
        checkBothDirections();
    }

    @Test
    public void testTcpOnly() throws Exception {
        start(-1);
        connect(-1);
        checkBothDirections();
    }

    @Test
    public void testTcpOnlyWithNetworkClient() throws Exception {
        start(-1);
        NetworkClient networkClient = Network.createClient("test", 1);
        networkClient.connectToServer("localhost", port, -1);
        client = networkClient;
        startClient();
        checkBothDirections();
    }

    @Test
    public void testExtraChannelWithoutUdp() throws Exception {
        int extraPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            extraPort = socket.getLocalPort();
        }
        server = Network.createServer("test", 1, port, -1);
        int channel = server.addChannel(extraPort);
        server.start();
        connect(-1);
        BlockingQueue<String> atServer = collect(server::addMessageListener);
        BlockingQueue<String> atClient = collect(client::addMessageListener);
        client.send(channel, text("up", true));
        assertEquals("up", atServer.poll(5, TimeUnit.SECONDS));
        server.broadcast(channel, null, text("down", true));
        assertEquals("down", atClient.poll(5, TimeUnit.SECONDS));
        server.getConnections().iterator().next().send(text("fast", false));
        assertEquals("fast", atClient.poll(5, TimeUnit.SECONDS));
    }

    @Test
    public void testLostRegistration() throws Exception {
        start(port);
        try (LossyProxy proxy = new LossyProxy(port, 1)) {
            connect(proxy.getPort());
            checkBothDirections();
            assertEquals(1, server.getConnections().size());
        }
    }

    @Test
    public void testStrangersGetNoBroadcasts() throws Exception {
        UdpKernel fast = new UdpKernel(port);
        CountDownLatch cleanedUp = new CountDownLatch(1);
        server = new DefaultServer("test", 1, new SelectorKernel(port), fast) {
            @Override
            protected void connectionClosed(Endpoint p) {
                super.connectionClosed(p);
                cleanedUp.countDown();
            }
        };
        server.start();
        connect(port);
        BlockingQueue<String> atClient = collect(client::addMessageListener);
        try (DatagramSocket stranger = new DatagramSocket()) {
            // A complete frame that isn't a registration
            ByteBuffer frame = new SerializerMessageProtocol()
                    .toByteBuffer(text("hello", false), null);
            stranger.send(new DatagramPacket(frame.array(), frame.remaining(),
                    InetAddress.getLoopbackAddress(), port));
            assertTrue(cleanedUp.await(5, TimeUnit.SECONDS));
            server.broadcast(text("secret", false));
            assertEquals("secret", atClient.poll(5, TimeUnit.SECONDS));
            stranger.setSoTimeout(300);
            assertThrows(SocketTimeoutException.class,
                    () -> stranger.receive(new DatagramPacket(new byte[1000], 1000)));
        }
    }

    @Test
    public void testServerCloseDisconnectsClients() throws Exception {
        start(port);
        connect(port);
        CountDownLatch closed = new CountDownLatch(1);
        client.addClientStateListener(new ClientStateListener() {
            @Override
            public void clientConnected(Client c) {
            }

            @Override
            public void clientDisconnected(Client c, DisconnectInfo info) {
                closed.countDown();
            }
        });
        server.close();
        assertTrue(closed.await(5, TimeUnit.SECONDS));
    }

    @Test
    public void testBrokenMessageOnlyDropsItsSender() throws Exception {
        start(port);
        connect(port);
        try (Socket attacker = new Socket("localhost", port)) {
            ByteBuffer frame = ByteBuffer.allocate(20);
            frame.putShort((short) 9);
            Serializer.writeClass(frame, java.util.AbstractList.class);
            frame.putInt(Integer.MAX_VALUE).put((byte) 0).putShort((short) 0);
            attacker.getOutputStream().write(frame.array(), 0, 11);
            attacker.setSoTimeout(5000);
            assertEquals(-1, attacker.getInputStream().read());
        }
        checkBothDirections();
    }

    /** Passes datagrams on in both directions, but drops the first ones from the client. */
    private static class LossyProxy extends Thread implements AutoCloseable {

        private final DatagramSocket socket = new DatagramSocket(0, InetAddress.getLoopbackAddress());
        private final SocketAddress server;
        private SocketAddress client;
        private int toDrop;

        LossyProxy(int serverPort, int toDrop) throws IOException {
            this.server = new InetSocketAddress(InetAddress.getLoopbackAddress(), serverPort);
            this.toDrop = toDrop;
            setDaemon(true);
            start();
        }

        int getPort() {
            return socket.getLocalPort();
        }

        @Override
        public void run() {
            try {
                while (true) {
                    DatagramPacket packet = new DatagramPacket(new byte[65535], 65535);
                    socket.receive(packet);
                    if (packet.getSocketAddress().equals(server)) {
                        packet.setSocketAddress(client);
                    } else {
                        client = packet.getSocketAddress();
                        if (toDrop-- > 0) {
                            continue;
                        }
                        packet.setSocketAddress(server);
                    }
                    socket.send(packet);
                }
            } catch (IOException e) {
                // Closed
            }
        }

        @Override
        public void close() {
            socket.close();
        }
    }

    @Serializable
    public static class TextMessage extends AbstractMessage {
        private String text;
    }
}
