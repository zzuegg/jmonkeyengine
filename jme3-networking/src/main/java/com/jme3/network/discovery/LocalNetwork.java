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
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Finds games in the local network: players ask everybody there, and hosts
 * answer.
 */
final class LocalNetwork {

    private static final Logger logger = Logger.getLogger(LocalNetwork.class.getName());
    private static final int MAX_SIZE = 1 << 15;

    /** Decides what a host answers. */
    interface Answer {

        /** Returns null to stay silent. */
        Map<String, Object> answer(Map<String, Object> question, InetAddress source);
    }

    private final DatagramSocket socket;
    private final Thread thread;

    private LocalNetwork(DatagramSocket socket, String name, BiConsumer<Map<String, Object>, InetSocketAddress> handler) {
        this.socket = socket;
        this.thread = new Thread(() -> receive(handler), name);
        thread.setDaemon(true);
        thread.start();
    }

    /** Starts to answer players. Several hosts on one computer can share the port. */
    static LocalNetwork host(int port, Answer answer) throws IOException {
        DatagramSocket socket = new DatagramSocket(null);
        try {
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(port));
        } catch (IOException e) {
            socket.close();
            throw e;
        }
        return new LocalNetwork(socket, "Local games", (question, source) -> {
            Map<String, Object> message = answer.answer(question, source.getAddress());
            if (message != null) {
                send(socket, message, source);
            }
        });
    }

    /** Opens a socket for asking. */
    static LocalNetwork search(BiConsumer<Map<String, Object>, InetSocketAddress> handler) throws IOException {
        DatagramSocket socket = new DatagramSocket();
        try {
            socket.setBroadcast(true);
        } catch (IOException e) {
            socket.close();
            throw e;
        }
        return new LocalNetwork(socket, "Local game search", handler);
    }

    private void receive(BiConsumer<Map<String, Object>, InetSocketAddress> handler) {
        DatagramPacket packet = new DatagramPacket(new byte[MAX_SIZE], MAX_SIZE);
        while (!socket.isClosed()) {
            try {
                packet.setLength(MAX_SIZE);
                socket.receive(packet);
                InetAddress source = packet.getAddress();
                // An answer is longer than its question. Nobody outside may make use of that.
                if (source.isSiteLocalAddress() || source.isLinkLocalAddress() || source.isLoopbackAddress()) {
                    handler.accept(Json.parseObject(new String(packet.getData(), 0, packet.getLength(),
                            StandardCharsets.UTF_8)), (InetSocketAddress) packet.getSocketAddress());
                }
            } catch (IllegalArgumentException e) {
                logger.log(Level.FINE, "Ignored a local packet: {0}", e.toString());
            } catch (IOException e) {
                if (!socket.isClosed()) {
                    logger.log(Level.FINE, "Could not receive a local packet", e);
                    try {
                        // it may go on and on
                        Thread.sleep(100);
                    } catch (InterruptedException interrupted) {
                        return;
                    }
                }
            }
        }
    }

    private static void send(DatagramSocket socket, Map<String, Object> message, InetSocketAddress target) {
        byte[] data = Json.write(message).getBytes(StandardCharsets.UTF_8);
        try {
            socket.send(new DatagramPacket(data, data.length, target));
        } catch (IOException e) {
            logger.log(Level.FINE, "Could not send to {0}: {1}", new Object[]{target, e});
        }
    }

    /** Asks all computers in all local networks, this one included. */
    void ask(Map<String, Object> question, int port) {
        Set<InetAddress> targets = new LinkedHashSet<>();
        try {
            targets.add(InetAddress.getByName("255.255.255.255"));
            targets.add(InetAddress.getByName("127.255.255.255"));
            for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (network.isUp()) {
                    for (InterfaceAddress address : network.getInterfaceAddresses()) {
                        if (address.getBroadcast() != null) {
                            targets.add(address.getBroadcast());
                        }
                    }
                }
            }
        } catch (IOException e) {
            logger.log(Level.FINE, "Could not list the networks", e);
        }
        for (InetAddress target : targets) {
            send(socket, question, new InetSocketAddress(target, port));
        }
    }

    void close() {
        socket.close();
    }
}
