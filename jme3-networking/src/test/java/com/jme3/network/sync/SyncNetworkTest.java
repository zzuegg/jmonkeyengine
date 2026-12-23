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

import com.jme3.math.Vector3f;
import com.jme3.network.Client;
import com.jme3.network.HostedConnection;
import com.jme3.network.Network;
import com.jme3.network.Server;
import com.jme3.network.serializing.Serializer;
import com.jme3.network.transport.TransportSettings;
import com.jme3.network.transport.UdpNetwork;
import java.net.DatagramSocket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Keeps objects in sync over real connections on this computer.
 */
@Timeout(30)
public class SyncNetworkTest {

    private static final SyncSchema THING = new SyncSchema("thing");
    private static final VectorField POSITION = THING.vector("position", 0.01f);
    private static final SyncSchema INPUT = new SyncSchema("input");
    private static final NumberField SPEED = INPUT.number("speed", 0.01f);

    private Server server;
    private Client client;
    private int port;

    @BeforeEach
    public void setUp() throws Exception {
        Serializer.initialize();
        try (DatagramSocket socket = new DatagramSocket()) {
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

    @Test
    public void testWithNetwork() throws Exception {
        server = Network.createServer("test", 1, port, port);
        SyncHostedService sync = prepare();
        client = Network.connectToServer("test", 1, "127.0.0.1", port, port);
        play(sync);
    }

    @Test
    public void testWithUdpNetwork() throws Exception {
        server = UdpNetwork.createServer("test", 1, port, new TransportSettings());
        SyncHostedService sync = prepare();
        client = UdpNetwork.connectToServer("test", 1, "127.0.0.1", port, new TransportSettings());
        play(sync);
    }

    private SyncProtocol protocol() {
        return new SyncProtocol(200, 5).add(THING).setInput(INPUT);
    }

    private SyncHostedService prepare() {
        SyncHostedService sync = new SyncHostedService(protocol());
        server.getServices().addService(sync);
        server.start();
        return sync;
    }

    private void play(SyncHostedService serverSync) throws Exception {
        SyncClientService sync = new SyncClientService(protocol());
        client.getServices().addService(sync);
        client.start();

        SyncValues input = new SyncValues(INPUT);
        SyncValues state = new SyncValues(THING);
        PredictedSimulation simulation = new PredictedSimulation() {
            @Override
            public void readInput(SyncValues input) {
                SPEED.set(input, 0.5f);
            }

            @Override
            public void load(SyncValues values) {
                state.set(values);
            }

            @Override
            public void save(SyncValues values) {
                values.set(state);
            }

            @Override
            public void step(SyncValues input, int tick, boolean replay) {
                move(state, input);
            }
        };

        HostedObject kart = null;
        long start = System.nanoTime();
        int tick = 0;
        float x = 0;
        while (x < 100 && System.nanoTime() - start < 20_000_000_000L) {
            while (tick < (System.nanoTime() - start) / 5_000_000) {
                tick++;
                if (kart == null && !server.getConnections().isEmpty()) {
                    HostedConnection owner = server.getConnections().iterator().next();
                    kart = serverSync.create(THING);
                    kart.setOwner(owner);
                }
                if (kart != null) {
                    serverSync.getInput(kart.getOwner(), tick, input);
                    move(kart.getValues(), input);
                }
                serverSync.update(tick);
            }
            sync.update();
            if (sync.getPrediction() == null && !sync.getObjects().isEmpty()) {
                sync.predict(sync.getObjects().get(0), simulation);
            }
            if (kart != null) {
                x = POSITION.get(kart.getValues(), null).x;
            }
            Thread.sleep(3);
        }
        assertTrue(x >= 100, "The input doesn't arrive, x is " + x);
        assertTrue(sync.getPrediction().getTick() > tick);
        float predicted = POSITION.get(sync.getPrediction().getValues(), null).x;
        assertEquals(x, predicted, 20);

        // starting again on the same connection
        HostedConnection connection = kart.getOwner();
        RemoteObject old = sync.getObjects().get(0);
        serverSync.stopHostingOnConnection(connection);
        serverSync.startHostingOnConnection(connection);
        for (int i = 0; i < 500 && (sync.getObjects().isEmpty() || sync.getObjects().get(0) == old); i++) {
            serverSync.update(++tick);
            sync.update();
            Thread.sleep(5);
        }
        assertEquals(1, sync.getObjects().size());
        assertNotSame(old, sync.getObjects().get(0));

        kart.remove();
        for (int i = 0; i < 500 && !sync.getObjects().isEmpty(); i++) {
            serverSync.update(++tick);
            sync.update();
            Thread.sleep(5);
        }
        assertTrue(sync.getObjects().isEmpty());
        assertNull(sync.getPrediction());
    }

    private static void move(SyncValues values, SyncValues input) {
        POSITION.set(values, POSITION.get(values, null).add(new Vector3f(SPEED.get(input), 0, 0)));
    }
}
