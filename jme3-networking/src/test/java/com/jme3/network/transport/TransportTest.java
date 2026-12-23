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

import com.jme3.network.transport.VirtualNetwork.TestClient;
import com.jme3.network.transport.VirtualNetwork.TestServer;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the transport with a simulated network and clock.
 */
@Timeout(60)
public class TransportTest {

    private static final int SEEDS = 5;

    private final TransportSettings serverSettings = new TransportSettings();
    private final TransportSettings clientSettings = new TransportSettings();
    private VirtualNetwork network;
    private TestServer server;
    private TestClient client;

    static Stream<NetworkConditions> conditions() {
        return Stream.of(NetworkConditions.PERFECT, NetworkConditions.BROADBAND, NetworkConditions.WIFI,
                NetworkConditions.MOBILE, NetworkConditions.TERRIBLE,
                NetworkConditions.PERFECT.withLoss(0.3f).withLatency(20));
    }

    private void start(NetworkConditions conditions, long seed) {
        network = new VirtualNetwork(conditions, seed);
        server = new TestServer(network, serverSettings);
        client = newClient(2);
    }

    private TestClient newClient(int host) {
        return new TestClient(network, clientSettings, VirtualNetwork.address(host, 40000), server.address);
    }

    private void connect(NetworkConditions conditions, long seed) {
        start(conditions, seed);
        assertTrue(network.runUntil(() -> client.connection != null, 9000), "not connected: " + client.reason);
        assertEquals(1, server.connections.size());
    }

    private static byte[] message(Random random, int number, int maxSize) {
        byte[] result = new byte[4 + random.nextInt(maxSize)];
        random.nextBytes(result);
        ByteBuffer.wrap(result).putInt(number);
        return result;
    }

    private static int number(byte[] message) {
        return ByteBuffer.wrap(message).getInt();
    }

    @Test
    public void testServerWithSeveralAddresses() {
        for (int seed = 0; seed < 20; seed++) {
            serverSettings.setIdentity(ServerIdentity.generate());
            clientSettings.setExpectedServerKey(serverSettings.getIdentity().getPublicKey());
            network = new VirtualNetwork(NetworkConditions.WIFI, seed);
            server = new TestServer(network, serverSettings);
            // an address that means another computer here, with its own server
            TransportSettings otherSettings = new TransportSettings();
            otherSettings.setIdentity(ServerIdentity.generate());
            if (seed % 2 == 0) {
                otherSettings.setMaxConnections(1);
            }
            TestServer other = new TestServer(network, otherSettings, 7);
            TestClient first = seed % 2 == 0 ? new TestClient(network, new TransportSettings(),
                    VirtualNetwork.address(8, 1), other.address) : null;
            network.run(first == null ? 1 : 1000);
            client = new TestClient(network, clientSettings, VirtualNetwork.address(2, 40000), other.address,
                    VirtualNetwork.address(9, 9), server.address);
            assertTrue(network.runUntil(() -> client.connection != null, 5000), "seed " + seed + ": " + client.reason);
            assertEquals(1, server.connections.size());
            assertEquals(server.address, client.connection.getAddress());
        }
    }

    @Test
    public void testConnectingWhileTheWayOpensLate() {
        network = new VirtualNetwork(NetworkConditions.PERFECT.withLatency(30), 1);
        server = new TestServer(network, serverSettings);
        long[] open = {2000 * TransportConnection.MILLISECOND};
        network.observer = (data, from, to) -> network.now > open[0];
        client = new TestClient(network, clientSettings, VirtualNetwork.address(2, 40000),
                VirtualNetwork.address(9, 9), server.address);
        assertTrue(network.runUntil(() -> client.connection != null, 2600), "took too long");
    }

    @ParameterizedTest
    @MethodSource("conditions")
    public void testReliableChannels(NetworkConditions conditions) {
        for (int seed = 0; seed < SEEDS; seed++) {
            connect(conditions, seed);
            Random random = new Random(seed);
            List<byte[]> ordered = new ArrayList<>();
            List<byte[]> unordered = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                byte[] a = message(random, i, i % 50 == 0 ? 20000 : 200);
                byte[] b = message(random, i, i % 50 == 0 ? 20000 : 200);
                ordered.add(a);
                unordered.add(b);
                client.send(0, DeliveryMode.RELIABLE_ORDERED, a);
                client.send(3, DeliveryMode.RELIABLE_UNORDERED, b);
                server.send(5, DeliveryMode.RELIABLE_ORDERED, a);
                network.run(10);
            }
            assertTrue(network.runUntil(() -> server.get(0).size() >= 200 && server.get(3).size() >= 200
                    && client.get(5).size() >= 200, 60_000), conditions + ": " + server.get(0).size() + " "
                    + server.get(3).size() + " " + client.get(5).size());
            network.run(3000);
            check(ordered, server.get(0));
            check(ordered, client.get(5));
            server.get(3).sort((x, y) -> number(x) - number(y));
            check(unordered, server.get(3));
            assertEquals(0, client.connection.getStats().getQueuedBytes());
        }
    }

    private static void check(List<byte[]> expected, List<byte[]> actual) {
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            assertArrayEquals(expected.get(i), actual.get(i), "message " + i);
        }
    }

    @ParameterizedTest
    @MethodSource("conditions")
    public void testUnreliableChannels(NetworkConditions conditions) {
        for (int seed = 0; seed < SEEDS; seed++) {
            connect(conditions, seed);
            Random random = new Random(seed);
            List<byte[]> sent = new ArrayList<>();
            int count = 600;
            for (int i = 0; i < count; i++) {
                byte[] a = message(random, i, i % 20 == 0 ? 3000 : 100);
                sent.add(a);
                client.send(1, DeliveryMode.UNRELIABLE, a);
                client.send(2, DeliveryMode.UNRELIABLE_SEQUENCED, a);
                network.run(16);
            }
            network.run(1000);
            for (int channel = 1; channel <= 2; channel++) {
                int last = -1;
                for (byte[] received : server.get(channel)) {
                    int number = number(received);
                    assertArrayEquals(sent.get(number), received);
                    if (channel == 2) {
                        assertTrue(number > last, "wrong order");
                        last = number;
                    }
                }
                int size = server.get(channel).size();
                assertTrue(size <= count, "duplicates");
                assertTrue(size >= count * (conditions == NetworkConditions.PERFECT ? 1 : 0.4f),
                        conditions + ", channel " + channel + ": " + size);
            }
        }
    }

    @Test
    public void testSmallMessagesArriveWithoutDelay() {
        connect(NetworkConditions.PERFECT.withLatency(50), 1);
        for (int i = 0; i < 100; i++) {
            network.run(16);
            long sent = network.now;
            int before = server.get(0).size();
            client.send(0, DeliveryMode.RELIABLE_ORDERED, new byte[50]);
            assertTrue(network.runUntil(() -> server.get(0).size() > before, 1000));
            assertEquals(50, (network.now - sent) / 1e6, 0.1);
        }
        assertEquals(100, client.connection.getStats().getRoundTripTime(), 1);
    }

    @Test
    public void testLostEndOfUnorderedMessage() {
        connect(NetworkConditions.PERFECT.withLatency(50), 1);
        client.send(0, DeliveryMode.RELIABLE_ORDERED, new byte[1_000_000]);
        assertTrue(network.runUntil(() -> server.get(0).size() == 1, 10_000));
        network.run(1000);
        // Only the last part of the large message gets lost
        int[] count = new int[1];
        network.observer = (data, from, to) -> !to.equals(server.address) || ++count[0] != 53;
        client.send(3, DeliveryMode.RELIABLE_UNORDERED, new byte[1135 * 53]);
        for (int i = 0; i < 3000; i++) {
            client.send(3, DeliveryMode.RELIABLE_UNORDERED, new byte[30]);
        }
        network.runUntil(() -> server.get(3).size() == 3001, 10_000);
        assertNull(client.reason);
        assertEquals(3001, server.get(3).size());
    }

    @Test
    public void testSmallPackets() {
        clientSettings.setMaxPacketSize(500);
        connect(NetworkConditions.PERFECT, 1);
        client.send(1, DeliveryMode.UNRELIABLE, new byte[65_000]);
        client.send(3, DeliveryMode.RELIABLE_UNORDERED, new byte[1_000_000]);
        assertTrue(network.runUntil(() -> server.get(1).size() == 1 && server.get(3).size() == 1, 1000));
    }

    @Test
    public void testSlowNetworkIsNotMistakenForQueue() {
        connect(NetworkConditions.PERFECT.withLatency(130), 1);
        client.send(0, DeliveryMode.RELIABLE_ORDERED, new byte[1_000_000]);
        assertTrue(network.runUntil(() -> server.get(0).size() == 1, 3000));
        assertEquals(260, client.connection.getStats().getRoundTripTime(), 5);
    }

    @Test
    public void testSlowChecksKeepTheirPlace() {
        serverSettings.setMaxConnectionsPerAddress(2);
        start(NetworkConditions.PERFECT, 1);
        server.checksPaused = true;
        for (int i = 0; i < 10; i++) {
            TestClient other = new TestClient(network, clientSettings, VirtualNetwork.address(2, 100 + i),
                    server.address);
            network.run(100);
            other.core.close("Bye", network.now);
            network.run(5000);
        }
        assertEquals(2, server.core.getClientCount());
        server.checksPaused = false;
        network.run(1000);
        assertEquals(0, server.core.getClientCount());
    }

    @Test
    public void testSpeed() {
        // 10 MB through 5 MB/s, with 40 ms round trip time
        connect(NetworkConditions.PERFECT.withLatency(20).withBandwidth(5_000_000), 1);
        long start = network.now;
        for (int i = 0; i < 100; i++) {
            client.send(0, DeliveryMode.RELIABLE_ORDERED, new byte[100_000]);
        }
        assertTrue(network.runUntil(() -> server.get(0).size() == 100, 20_000));
        double seconds = (network.now - start) / 1e9;
        assertTrue(seconds < 3, seconds + " s");
        assertTrue(network.byteCount < 12_500_000, network.byteCount + " bytes");
    }

    @Test
    public void testBulkDataDoesNotBlockUnreliableMessages() {
        connect(NetworkConditions.PERFECT.withLatency(20).withBandwidth(1_000_000), 1);
        for (int i = 0; i < 20; i++) {
            client.send(0, DeliveryMode.RELIABLE_ORDERED, new byte[1_000_000]);
        }
        int late = 0;
        for (int i = 0; i < 200; i++) {
            int count = server.get(1).size();
            client.send(1, DeliveryMode.UNRELIABLE, new byte[50]);
            if (!network.runUntil(() -> server.get(1).size() > count, 100)) {
                late++;
            }
        }
        assertTrue(server.get(0).size() < 20, "The bulk data was gone too soon");
        assertTrue(late < 10, late + " of 200 messages took more than 80 ms longer");
    }

    @Test
    public void testRepeatedAndForgedPackets() {
        start(NetworkConditions.PERFECT.withLatency(5), 1);
        List<byte[]> recorded = new ArrayList<>();
        network.observer = (data, from, to) -> {
            if (to.equals(server.address)) {
                recorded.add(data);
            }
            return true;
        };
        network.runUntil(() -> client.connection != null, 5000);
        for (int i = 0; i < 20; i++) {
            client.send(0, DeliveryMode.RELIABLE_ORDERED, message(new Random(i), i, 100));
            client.send(1, DeliveryMode.UNRELIABLE, message(new Random(i), i, 100));
            network.run(16);
        }
        assertEquals(20, server.get(1).size());
        InetSocketAddress source = VirtualNetwork.address(2, 40000);
        Random random = new Random(3);
        for (byte[] packet : new ArrayList<>(recorded)) {
            network.inject(packet, source, server.address);
            network.inject(packet, VirtualNetwork.address(66, 1), server.address);
            byte[] forged = packet.clone();
            forged[random.nextInt(forged.length)] ^= 1 << random.nextInt(8);
            network.inject(forged, source, server.address);
            network.inject(Arrays.copyOf(packet, random.nextInt(packet.length)), source, server.address);
        }
        for (int i = 0; i < 1000; i++) {
            byte[] garbage = new byte[1 + random.nextInt(1200)];
            random.nextBytes(garbage);
            garbage[0] = (byte) (i % 2 == 0 ? 0x10 + random.nextInt(4) : 0x20);
            network.inject(garbage, source, server.address);
            network.inject(garbage, server.address, source);
        }
        network.run(2000);
        assertEquals(20, server.get(0).size());
        assertEquals(20, server.get(1).size());
        assertEquals(1, server.connections.size());
        assertNull(client.reason);
        client.send(0, DeliveryMode.RELIABLE_ORDERED, new byte[1]);
        assertTrue(network.runUntil(() -> server.get(0).size() == 21, 1000));
    }

    @Test
    public void testNothingReadableIsSent() {
        clientSettings.setCredentials("my secret password".getBytes(StandardCharsets.UTF_8));
        start(NetworkConditions.PERFECT, 1);
        StringBuilder traffic = new StringBuilder();
        network.observer = (data, from, to) -> {
            traffic.append(new String(data, StandardCharsets.ISO_8859_1));
            return true;
        };
        network.runUntil(() -> client.connection != null, 5000);
        client.send(0, DeliveryMode.RELIABLE_ORDERED, "secret message".getBytes(StandardCharsets.UTF_8));
        network.run(100);
        assertEquals(1, server.get(0).size());
        assertFalse(traffic.toString().contains("secret"));
    }

    @Test
    public void testNoAmplification() {
        start(NetworkConditions.PERFECT, 1);
        network.run(1);
        long[] sentTo = new long[2];
        network.observer = (data, from, to) -> {
            sentTo[0] += data.length;
            return true;
        };
        byte[] hello = Handshake.hello(new byte[32], Crypto.encodePoint(
                (java.security.interfaces.ECPublicKey) Crypto.generateKeyPair().getPublic()), null, 1200);
        for (int i = 0; i < 1000; i++) {
            network.inject(hello, VirtualNetwork.address(100 + i, 7), server.address);
        }
        int clients = server.core.getClientCount();
        network.run(1);
        assertEquals(clients, server.core.getClientCount());
        assertTrue(sentTo[0] < 1000 * 1200 / 10, sentTo[0] + " bytes");
    }

    @Test
    public void testAddressChange() {
        connect(NetworkConditions.BROADBAND, 1);
        client.send(0, DeliveryMode.RELIABLE_ORDERED, new byte[10]);
        network.run(100);
        client.node.move(VirtualNetwork.address(9, 1234));
        for (int i = 0; i < 100; i++) {
            client.send(0, DeliveryMode.RELIABLE_ORDERED, new byte[10]);
            server.send(0, DeliveryMode.RELIABLE_ORDERED, new byte[10]);
            network.run(20);
        }
        assertTrue(network.runUntil(() -> server.get(0).size() == 101 && client.get(0).size() == 100, 2000));
        assertEquals(VirtualNetwork.address(9, 1234), server.connections.get(0).getAddress());
    }

    @Test
    public void testClosing() {
        connect(NetworkConditions.WIFI, 1);
        for (int i = 0; i < 50; i++) {
            server.send(0, DeliveryMode.RELIABLE_ORDERED, new byte[5000]);
        }
        server.connections.get(0).close("Go away", true, network.now);
        assertTrue(network.runUntil(() -> client.reason != null, 5000));
        assertEquals("Go away", client.reason);
        assertEquals(50, client.get(0).size());
        assertTrue(network.runUntil(() -> server.core.getClientCount() == 0, 5000));

        connect(NetworkConditions.WIFI, 2);
        client.core.close("Bye", network.now);
        assertTrue(network.runUntil(() -> server.connections.isEmpty(), 5000));
        assertEquals(Arrays.asList("Bye"), server.reasons);
    }

    @Test
    public void testTimeout() {
        connect(NetworkConditions.BROADBAND, 1);
        // Silence is fine as long as the other side is there
        network.run(60_000);
        assertNull(client.reason);
        network.remove(VirtualNetwork.address(2, 40000));
        long start = network.now;
        assertTrue(network.runUntil(() -> server.connections.isEmpty(), 20_000));
        assertEquals(10_000, (network.now - start) / 1e6, 1500);
        network.run(5000);
        assertEquals(0, server.core.getClientCount());
    }

    @Test
    public void testShortBreak() {
        connect(NetworkConditions.BROADBAND, 1);
        boolean[] broken = new boolean[1];
        network.observer = (data, from, to) -> !broken[0];
        for (int i = 0; i < 300; i++) {
            broken[0] = i > 50 && i < 200;
            client.send(0, DeliveryMode.RELIABLE_ORDERED, message(new Random(i), i, 100));
            network.run(20);
        }
        assertTrue(network.runUntil(() -> server.get(0).size() == 300, 1000), "" + server.get(0).size());
        assertNull(client.reason);
    }

    @Test
    public void testServerRestartsWhileConnecting() {
        start(NetworkConditions.PERFECT.withLatency(10), 1);
        // The first server only gets to send its cookie
        network.observer = (data, from, to) -> data[0] != Handshake.PACKET_ACCEPT;
        network.run(100);
        server = new TestServer(network, serverSettings);
        network.observer = (data, from, to) -> true;
        assertTrue(network.runUntil(() -> client.connection != null, 9000));
    }

    @Test
    public void testNoServer() {
        start(NetworkConditions.BROADBAND, 1);
        network.remove(server.address);
        assertTrue(network.runUntil(() -> client.reason != null, 11_000));
        assertEquals("The server doesn't answer", client.reason);
    }

    @Test
    public void testCredentials() {
        serverSettings.setClientVerifier((address, credentials)
                -> new String(credentials, StandardCharsets.UTF_8).equals("password") ? null : "Wrong password");
        start(NetworkConditions.WIFI, 1);
        assertTrue(network.runUntil(() -> client.reason != null, 5000));
        assertEquals("Wrong password", client.reason);
        assertNull(client.connection);
        assertTrue(server.connections.isEmpty());

        clientSettings.setCredentials("password".getBytes(StandardCharsets.UTF_8));
        connect(NetworkConditions.WIFI, 2);
    }

    @Test
    public void testIdentity(@TempDir Path directory) throws Exception {
        ServerIdentity identity = ServerIdentity.generate();
        identity.save(directory.resolve("identity"));
        serverSettings.setIdentity(ServerIdentity.load(directory.resolve("identity")));
        connect(NetworkConditions.BROADBAND, 1);

        clientSettings.setExpectedServerKey(identity.getPublicKey());
        connect(NetworkConditions.BROADBAND, 2);

        clientSettings.setExpectedServerKey(ServerIdentity.generate().getPublicKey());
        start(NetworkConditions.BROADBAND, 3);
        assertTrue(network.runUntil(() -> client.reason != null, 5000));
        assertEquals("The server has a wrong identity", client.reason);

        serverSettings.setIdentity(null);
        start(NetworkConditions.BROADBAND, 3);
        assertTrue(network.runUntil(() -> client.reason != null, 5000));
        assertEquals("The server has a wrong identity", client.reason);
    }

    @Test
    public void testFullServer() {
        serverSettings.setMaxConnections(3);
        connect(NetworkConditions.BROADBAND, 1);
        TestClient second = newClient(3);
        TestClient third = newClient(4);
        network.runUntil(() -> second.connection != null && third.connection != null, 5000);
        TestClient fourth = newClient(5);
        assertTrue(network.runUntil(() -> fourth.reason != null, 5000));
        assertEquals("The server is full", fourth.reason);
        // also if the other address is a dead end
        TestClient unlucky = new TestClient(network, clientSettings, VirtualNetwork.address(12, 40000),
                VirtualNetwork.address(9, 9), server.address);
        assertTrue(network.runUntil(() -> unlucky.reason != null, 15000));
        assertEquals("The server is full", unlucky.reason);

        // A place becomes free
        client.core.close("Bye", network.now);
        network.run(500);
        TestClient fifth = newClient(6);
        assertTrue(network.runUntil(() -> fifth.connection != null, 5000));
        assertNotNull(second.connection);
    }

    @Test
    public void testSlowClient() {
        serverSettings.setMaxQueuedBytes(1_000_000);
        connect(NetworkConditions.PERFECT.withBandwidth(20_000), 1);
        for (int i = 0; i < 1000 && !server.connections.isEmpty(); i++) {
            server.send(0, DeliveryMode.RELIABLE_ORDERED, new byte[20_000]);
            network.run(16);
        }
        assertEquals(Arrays.asList("The connection is too slow"), server.reasons);
    }

    @Test
    public void testPacketNumbersBeyondHalf() {
        ReceiveWindow window = new ReceiveWindow();
        for (long number : new long[]{0, 1, 0x7ffffff0L, 0xfffffff0L, 0x100000001L, 0xffffffffL, 0x100000400L}) {
            assertEquals(number, window.expand((int) number));
            assertTrue(window.isNew(number));
            window.add(number);
            assertFalse(window.isNew(number));
        }
        assertFalse(window.isNew(0xffffffffL));
    }
}
