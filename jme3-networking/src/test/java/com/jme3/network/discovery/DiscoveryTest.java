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

import com.jme3.network.Client;
import com.jme3.network.Server;
import com.jme3.network.serializing.Serializer;
import com.jme3.network.transport.TransportSettings;
import com.jme3.network.transport.UdpNetwork;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What tests need to host and join real games on this computer.
 */
abstract class DiscoveryTest {

    static final String GAME = "Test Kart";

    final List<AutoCloseable> open = new ArrayList<>();
    TestRelay relay;
    int stunPort;
    /** So many questions about the own address get lost. */
    volatile int lostQuestions;
    int localPort;

    @BeforeEach
    public void setUp() throws Exception {
        Serializer.initialize();
        relay = add(new TestRelay());
        stunPort = startStun(0);
        try (DatagramSocket socket = new DatagramSocket()) {
            localPort = socket.getLocalPort();
        }
    }

    @AfterEach
    public void tearDown() throws Exception {
        Collections.reverse(open);
        for (AutoCloseable closeable : open) {
            closeable.close();
        }
        Serializer.initialize();
    }

    <T extends AutoCloseable> T add(T closeable) {
        open.add(closeable);
        return closeable;
    }

    /** @param shift how wrong the ports in the answers are, like behind a strict router */
    int startStun(int shift) throws IOException {
        DatagramSocket socket = add(new DatagramSocket(0, InetAddress.getLoopbackAddress()));
        Thread thread = new Thread(() -> {
            DatagramPacket packet = new DatagramPacket(new byte[1500], 1500);
            while (!socket.isClosed()) {
                try {
                    packet.setLength(1500);
                    socket.receive(packet);
                    if (lostQuestions-- > 0) {
                        continue;
                    }
                    byte[] answer = new byte[32];
                    System.arraycopy(packet.getData(), 0, answer, 0, 20);
                    int port = packet.getPort() + shift ^ 0x2112;
                    byte[] rest = {0, 0x20, 0, 8, 0, 1, (byte) (port >> 8), (byte) port,
                        127 ^ 0x21, 0x12, (byte) 0xA4, 1 ^ 0x42};
                    System.arraycopy(rest, 0, answer, 20, 12);
                    answer[0] = 1;
                    answer[1] = 1;
                    answer[3] = 12;
                    socket.send(new DatagramPacket(answer, 32, packet.getSocketAddress()));
                } catch (IOException e) {
                    // closed
                }
            }
        }, "Test STUN");
        thread.setDaemon(true);
        thread.start();
        return socket.getLocalPort();
    }

    /** For players who only meet on the internet. */
    DirectorySettings internet() {
        TransportSettings client = new TransportSettings();
        client.setTimeout(3000);
        return new DirectorySettings(GAME, 7).addRelay(relay.getAddress())
                .addStunServer("127.0.0.1:" + stunPort).setLocalPort(0).setPortMapping(false)
                .setClientSettings(client);
    }

    /** For players who only meet in the local network. */
    DirectorySettings nearby() {
        return new DirectorySettings(GAME, 7).setLocalPort(localPort);
    }

    GameDirectory directory(DirectorySettings settings) {
        return add(new GameDirectory(settings));
    }

    Server server() throws IOException {
        Serializer.initialize();
        TransportSettings settings = new TransportSettings();
        settings.setTimeout(3000);
        Server server = UdpNetwork.createServer(GAME, 7, 0, settings);
        server.start();
        open.add(() -> {
            if (server.isRunning()) {
                server.close();
            }
        });
        return server;
    }

    static void waitFor(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 4000 && !condition.getAsBoolean(); i++) {
            Thread.sleep(5);
        }
        assertTrue(condition.getAsBoolean());
    }

    static GameListing waitForGame(GameDirectory directory) throws InterruptedException {
        waitFor(() -> directory.getGames().size() == 1);
        return directory.getGames().get(0);
    }

    void play(Client client, Server server) throws InterruptedException {
        client.start();
        open.add(() -> {
            if (client.isStarted()) {
                client.close();
            }
        });
        waitFor(client::isConnected);
        waitFor(() -> server.getConnections().size() == 1);
    }
}
