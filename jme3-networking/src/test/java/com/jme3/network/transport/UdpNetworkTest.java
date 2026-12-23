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

import com.jme3.network.AbstractMessage;
import com.jme3.network.Client;
import com.jme3.network.ClientStateListener;
import com.jme3.network.HostedConnection;
import com.jme3.network.MessageConnection;
import com.jme3.network.Server;
import com.jme3.network.serializing.Serializable;
import com.jme3.network.serializing.Serializer;
import com.jme3.network.service.rmi.RmiClientService;
import com.jme3.network.service.rmi.RmiHostedService;
import com.jme3.network.service.rpc.RpcClientService;
import com.jme3.network.service.rpc.RpcHostedService;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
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
public class UdpNetworkTest {

    private final TransportSettings settings = new TransportSettings();
    private final List<Client> clients = new ArrayList<>();
    private Server server;
    private int port;

    @BeforeEach
    public void setUp() throws IOException {
        Serializer.initialize();
        Serializer.registerClass(TextMessage.class);
        settings.setTimeout(3000);
        try (DatagramSocket socket = new DatagramSocket()) {
            port = socket.getLocalPort();
        }
    }

    @AfterEach
    public void tearDown() {
        for (Client client : clients) {
            if (client.isStarted()) {
                client.close();
            }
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

    private void start() {
        server = UdpNetwork.createServer("test", 1, new InetSocketAddress(InetAddress.getLoopbackAddress(), port),
                settings);
        server.start();
    }

    private Client connect() throws Exception {
        Client client = UdpNetwork.connectToServer("test", 1, "127.0.0.1", port, settings);
        clients.add(client);
        client.start();
        waitFor(client::isConnected);
        waitFor(() -> server.getConnections().size() == clients.size());
        return client;
    }

    @Test
    public void testOtherPacketsOnTheSamePort() throws Exception {
        start();
        List<String> heard = new java.util.concurrent.CopyOnWriteArrayList<>();
        UdpSideChannel serverSide = UdpNetwork.getSideChannel(server);
        assertEquals(port, serverSide.getPort());
        serverSide.setReceiver((data, source) -> {
            heard.add("server " + data[0]);
            serverSide.send(new byte[]{8}, source);
        });
        InetSocketAddress address = new InetSocketAddress("127.0.0.1", port);
        try (UdpClientSocket socket = new UdpClientSocket(settings)) {
            socket.getSideChannel().setReceiver((data, source) -> heard.add("client " + data[0]));
            socket.getSideChannel().send(new byte[]{7}, address);
            waitFor(() -> heard.size() == 2);
            assertEquals(java.util.Arrays.asList("server 7", "client 8"), heard);
            assertThrows(IllegalArgumentException.class,
                    () -> socket.getSideChannel().send(new byte[]{0x20, 1}, address));

            Client client = socket.connect("test", 1,
                    java.util.Arrays.asList(new InetSocketAddress("127.0.0.1", 9), address),
                    UdpNetwork.getPublicKey(server));
            clients.add(client);
            client.start();
            waitFor(client::isConnected);
        }
    }

    private static TextMessage text(String text, boolean reliable) {
        TextMessage m = new TextMessage();
        m.text = text;
        m.setReliable(reliable);
        return m;
    }

    private static BlockingQueue<String> collect(Server server) {
        BlockingQueue<String> texts = new LinkedBlockingQueue<>();
        server.addMessageListener((source, m) -> texts.add(((TextMessage) m).text), TextMessage.class);
        return texts;
    }

    private static BlockingQueue<String> collect(Client client) {
        BlockingQueue<String> texts = new LinkedBlockingQueue<>();
        client.addMessageListener((source, m) -> texts.add(((TextMessage) m).text), TextMessage.class);
        return texts;
    }

    @Test
    public void testBothDirections() throws Exception {
        settings.setExtraChannels(DeliveryMode.values());
        start();
        Client client = connect();
        BlockingQueue<String> atServer = collect(server);
        BlockingQueue<String> atClient = collect(client);
        HostedConnection connection = server.getConnections().iterator().next();
        String large = "x".repeat(20_000);
        for (String text : new String[]{"small", large}) {
            for (int channel = MessageConnection.CHANNEL_DEFAULT_RELIABLE; channel < 4; channel++) {
                String expected = channel + text;
                if (channel < 0) {
                    boolean reliable = channel == MessageConnection.CHANNEL_DEFAULT_RELIABLE;
                    client.send(text(expected, reliable));
                    connection.send(text(expected, reliable));
                    server.broadcast(text(expected, reliable));
                } else {
                    client.send(channel, text(expected, true));
                    connection.send(channel, text(expected, true));
                    server.broadcast(channel, null, text(expected, true));
                }
                assertEquals(expected, atServer.poll(5, TimeUnit.SECONDS));
                assertEquals(expected, atClient.poll(5, TimeUnit.SECONDS));
                assertEquals(expected, atClient.poll(5, TimeUnit.SECONDS));
            }
        }
        assertTrue(connection.getAddress().contains("127.0.0.1"), connection.getAddress());
        assertTrue(UdpNetwork.getStats(connection).getBytesSent() > 40_000);
        assertTrue(UdpNetwork.getStats(client).getRoundTripTime() > 0);
    }

    @Test
    public void testManyClientsOnBadNetwork() throws Exception {
        start();
        settings.setSimulatedConditions(NetworkConditions.WIFI);
        BlockingQueue<String> atServer = collect(server);
        List<BlockingQueue<String>> queues = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            queues.add(collect(connect()));
        }
        for (int i = 0; i < 50; i++) {
            server.broadcast(text("" + i, true));
            for (Client client : clients) {
                client.send(text("" + i, true));
            }
        }
        for (BlockingQueue<String> queue : queues) {
            for (int i = 0; i < 50; i++) {
                assertEquals("" + i, queue.poll(5, TimeUnit.SECONDS));
            }
        }
        for (int i = 0; i < 8 * 50; i++) {
            assertNotNull(atServer.poll(5, TimeUnit.SECONDS));
        }
    }

    @Test
    public void testRemoteCalls() throws Exception {
        server = UdpNetwork.createServer("test", 1, port, settings);
        server.getServices().addService(new RpcHostedService());
        server.getServices().addService(new RmiHostedService());
        server.getServices().getService(RmiHostedService.class).shareGlobal(a -> a + 1, Counter.class);
        server.start();
        Client client = UdpNetwork.connectToServer("test", 1, "127.0.0.1", port, settings);
        clients.add(client);
        client.getServices().addService(new RpcClientService());
        client.getServices().addService(new RmiClientService());
        client.start();
        waitFor(() -> client.isConnected()
                && client.getServices().getService(RmiClientService.class).getRemoteObject(Counter.class) != null);
        Counter counter = client.getServices().getService(RmiClientService.class).getRemoteObject(Counter.class);
        assertEquals(42, counter.next(41));
    }

    private static BlockingQueue<String> watch(Client client) {
        BlockingQueue<String> reasons = new LinkedBlockingQueue<>();
        client.addClientStateListener(new ClientStateListener() {
            @Override
            public void clientConnected(Client c) {
            }

            @Override
            public void clientDisconnected(Client c, DisconnectInfo info) {
                reasons.add(info == null ? "none" : info.reason + (info.error == null ? "" : info.error.getMessage()));
            }
        });
        return reasons;
    }

    @Test
    public void testKick() throws Exception {
        start();
        BlockingQueue<String> reasons = watch(connect());
        server.getConnections().iterator().next().close("No cheating");
        assertEquals("No cheating", reasons.poll(5, TimeUnit.SECONDS));
        waitFor(() -> !server.hasConnections());
    }

    @Test
    public void testNothingIsLostWhenClosing() throws Exception {
        start();
        Client client = connect();
        BlockingQueue<String> reasons = watch(client);
        BlockingQueue<String> atServer = new LinkedBlockingQueue<>();
        BlockingQueue<String> atClient = new LinkedBlockingQueue<>();
        // Slow listeners, so that messages pile up
        server.addMessageListener((source, m) -> {
            sleep();
            atServer.add(((TextMessage) m).text);
        }, TextMessage.class);
        client.addMessageListener((source, m) -> {
            sleep();
            atClient.add(((TextMessage) m).text);
        }, TextMessage.class);
        HostedConnection connection = server.getConnections().iterator().next();
        for (int i = 0; i < 20; i++) {
            connection.send(text("" + i, true));
        }
        connection.close("No cheating");
        assertEquals("No cheating", reasons.poll(5, TimeUnit.SECONDS));
        assertEquals(20, atClient.size());

        waitFor(() -> !server.hasConnections());
        clients.clear();
        client = connect();
        for (int i = 0; i < 20; i++) {
            client.send(text("" + i, true));
        }
        Thread.sleep(50);
        client.close();
        waitFor(() -> !server.hasConnections());
        assertEquals(20, atServer.size());
    }

    private static void sleep() {
        try {
            Thread.sleep(10);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    public void testServerCloses() throws Exception {
        start();
        BlockingQueue<String> reasons = watch(connect());
        server.close();
        String reason = reasons.poll(5, TimeUnit.SECONDS);
        assertTrue(reason.contains("The server was closed"), reason);

        // The port is free again
        clients.clear();
        Serializer.initialize();
        Serializer.registerClass(TextMessage.class);
        start();
        connect();
    }

    @Test
    public void testClientCloses() throws Exception {
        start();
        Client client = connect();
        client.close();
        waitFor(() -> !server.hasConnections());
        clients.clear();
        connect();
    }

    @Test
    public void testWrongVersion() throws Exception {
        start();
        Client client = UdpNetwork.connectToServer("test", 2, "127.0.0.1", port, settings);
        clients.add(client);
        BlockingQueue<String> reasons = watch(client);
        client.start();
        String reason = reasons.poll(5, TimeUnit.SECONDS);
        assertTrue(reason.contains("mismatch"), reason);
    }

    @Test
    public void testNoServer() {
        IOException e = assertThrows(IOException.class,
                () -> UdpNetwork.connectToServer("test", 1, "127.0.0.1", port, settings));
        assertTrue(e.getMessage().contains("doesn't answer"), e.getMessage());
    }

    @Test
    public void testNoProcessorTimeWhenIdle() throws Exception {
        start();
        connect();
        Thread.sleep(200);
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        List<Long> ids = new ArrayList<>();
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.getName().startsWith("Network ")) {
                ids.add(thread.getId());
            }
        }
        long before = ids.stream().mapToLong(threads::getThreadCpuTime).sum();
        Thread.sleep(1500);
        long used = ids.stream().mapToLong(threads::getThreadCpuTime).sum() - before;
        assertTrue(ids.size() >= 2);
        assertTrue(used < 150_000_000L, used / 1e6 + " ms");
    }

    /** Called over the network. */
    public interface Counter {
        int next(int value);
    }

    @Serializable
    public static class TextMessage extends AbstractMessage {
        private String text;
    }
}
