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

import com.jme3.network.HostedConnection;
import com.jme3.network.Message;
import com.jme3.network.MessageListener;
import com.jme3.network.serializing.Serializer;
import com.jme3.network.service.AbstractHostedConnectionService;
import com.jme3.network.service.HostedServiceManager;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Keeps the objects of a game in sync on all clients. The server part of
 * {@link SyncClientService}.
 *
 * <pre>
 * SyncHostedService sync = new SyncHostedService(protocol);
 * server.getServices().addService(sync);  // before starting the server
 *
 * HostedObject kart = sync.create(KART);
 * kart.setOwner(connection);
 *
 * // in each step of the simulation, which is numbered by tick
 * sync.getInput(connection, tick, input);
 * simulation.step(kart, input);
 * POSITION.set(kart.getValues(), position);
 * sync.update(tick);
 * </pre>
 *
 * <p>Works with every {@link com.jme3.network.Server}. All methods must be
 * called by the same thread, which usually is the one that updates the game.
 */
public class SyncHostedService extends AbstractHostedConnectionService {

    static final Logger log = Logger.getLogger(SyncHostedService.class.getName());

    private final SyncProtocol protocol;
    private final Map<HostedConnection, ClientView> clients = new ConcurrentHashMap<>();
    /** Those that haven't answered yet. */
    private final Map<HostedConnection, Byte> connecting = new ConcurrentHashMap<>();
    private final AtomicInteger sessions = new AtomicInteger();
    private final Map<Integer, HostedObject> objects = new LinkedHashMap<>();
    private final Collection<HostedObject> view = Collections.unmodifiableCollection(objects.values());
    private final Receiver receiver = new Receiver();
    private int lastId;
    private volatile int lastTick;
    private boolean updated;
    private int lastUpdate;
    private SyncFilter filter;
    private int packetSize = 1000;
    private int maxPackets = 3;
    private double maxRewind = 0.4;

    /**
     * Creates the service.
     *
     * @param protocol the protocol, equal to the one of the clients
     */
    public SyncHostedService(SyncProtocol protocol) {
        super(true);
        protocol.lock();
        this.protocol = protocol;
        Serializer.registerClasses(SyncSetupMessage.class, SyncDataMessage.class);
    }

    @Override
    protected void onInitialize(HostedServiceManager serviceManager) {
        serviceManager.getServer().addMessageListener(receiver, SyncSetupMessage.class,
                SyncDataMessage.class);
    }

    @Override
    public void terminate(HostedServiceManager serviceManager) {
        serviceManager.getServer().removeMessageListener(receiver, SyncSetupMessage.class,
                SyncDataMessage.class);
    }

    /**
     * Starts to send all objects to a client. Called for each new client,
     * unless that was turned off with {@link #setAutoHost(boolean)}.
     *
     * @param client the client
     */
    @Override
    public void startHostingOnConnection(HostedConnection client) {
        byte session = (byte) sessions.incrementAndGet();
        connecting.put(client, session);
        client.send(new SyncSetupMessage(protocol.fingerprint(), session));
    }

    private void clientReady(HostedConnection client, SyncSetupMessage answer) {
        // a client with another protocol finds that out by itself
        byte session = answer.getSession();
        if (answer.getFingerprint() == protocol.fingerprint() && connecting.remove(client, session)) {
            addClient(client, session, data -> client.send(new SyncDataMessage(data)));
        }
    }

    /**
     * Stops sending objects to a client. Called when it disconnects.
     *
     * @param client the client
     */
    @Override
    public void stopHostingOnConnection(HostedConnection client) {
        connecting.remove(client);
        clients.remove(client);
    }

    void addClient(HostedConnection client, byte session, ClientView.Sender sender) {
        clients.put(client, new ClientView(client, protocol, session, sender));
    }

    void receive(HostedConnection client, byte[] data) {
        ClientView clientView = clients.get(client);
        if (clientView != null && data != null) {
            clientView.receive(data, lastTick + 1);
        }
    }

    /**
     * Returns the protocol given to the constructor.
     *
     * @return the protocol
     */
    public SyncProtocol getProtocol() {
        return protocol;
    }

    /**
     * Creates an object that appears on the clients with the next update.
     *
     * @param schema its kind, which must be part of the protocol
     * @return the new object
     */
    public HostedObject create(SyncSchema schema) {
        return create(schema, null);
    }

    /**
     * Creates an object that appears on the clients with the next update.
     *
     * @param schema its kind, which must be part of the protocol
     * @param gameObject anything the game wants to find again with
     * {@link HostedObject#getGameObject()}, or null
     * @return the new object
     */
    public HostedObject create(SyncSchema schema, Object gameObject) {
        int index = protocol.schemas.indexOf(schema);
        if (index < 0) {
            throw new IllegalArgumentException("The protocol doesn't contain " + schema);
        }
        HostedObject object = new HostedObject(this, ++lastId, schema, index, gameObject);
        objects.put(object.getId(), object);
        return object;
    }

    void removed(HostedObject object) {
        objects.remove(object.getId());
        for (ClientView client : clients.values()) {
            client.removed(object);
        }
    }

    /**
     * Returns all objects that weren't removed.
     *
     * @return a live, unmodifiable view
     */
    public Collection<HostedObject> getObjects() {
        return view;
    }

    /**
     * Finds an object.
     *
     * @param id its number
     * @return the object, or null if there is none with this number
     */
    public HostedObject getObject(int id) {
        return objects.get(id);
    }

    /**
     * Ends a step of the simulation. If an update is due, it sends the current
     * values of all objects.
     *
     * @param tick the number of the step. Must grow by 1 with each step.
     */
    public void update(int tick) {
        lastTick = tick;
        if (updated && tick - lastUpdate < protocol.getTicksPerUpdate()) {
            return;
        }
        updated = true;
        lastUpdate = tick;
        for (HostedObject object : objects.values()) {
            object.capture(tick);
        }
        for (ClientView client : clients.values()) {
            try {
                client.send(tick, objects.values(), filter, packetSize, maxPackets);
            } catch (com.jme3.network.kernel.KernelException e) {
                // it is just disconnecting
                log.log(Level.FINE, "Can't send to " + client.connection, e);
            }
        }
    }

    /**
     * Returns what a player did in a step. A cheating player can send any
     * number, so check that they are in the usable range.
     *
     * @param client the player's connection
     * @param tick the number of the step
     * @param store receives the input. If it didn't arrive in time, it is the
     * last one that did, and after half a second without any, all zero.
     * @return true if the input is the real one for this step
     */
    public boolean getInput(HostedConnection client, int tick, SyncValues store) {
        if (protocol.getInput() == null) {
            throw new IllegalStateException("The protocol has no input");
        }
        ClientView clientView = clients.get(client);
        if (clientView == null) {
            store.reset();
            return false;
        }
        return clientView.getInput(tick, store);
    }

    /**
     * Returns which moment the player saw while giving the input for a step.
     * A player always sees the others a little in the past. Give the result to
     * {@link HostedObject#getValuesAt} to find out whether a shot hit what the
     * player aimed at.
     *
     * @param client the player's connection
     * @param tick the number of the step the player shoots in
     * @return the moment in ticks. Never before the limit set with
     * {@link #setMaxRewind(double)}, whatever the client claims.
     */
    public double getViewTick(HostedConnection client, int tick) {
        ClientView clientView = clients.get(client);
        double seen = clientView == null ? Double.NaN : clientView.getViewTick(tick);
        if (Double.isNaN(seen)) {
            return tick;
        }
        return Math.max(tick - maxRewind * protocol.getTicksPerSecond(), Math.min(tick, seen));
    }

    /**
     * Limits how far {@link #getViewTick} goes back. A higher limit is fair to
     * players with a slow connection, but the others may get hit after they
     * went behind a wall.
     *
     * @param seconds the limit. The default is 0.4.
     */
    public void setMaxRewind(double seconds) {
        if (!(seconds >= 0)) {
            throw new IllegalArgumentException("Not a usable limit: " + seconds);
        }
        this.maxRewind = seconds;
    }

    /**
     * Sets what decides which client gets which objects.
     *
     * @param filter the filter, or null to send everything to everybody, which
     * is the default
     */
    public void setFilter(SyncFilter filter) {
        this.filter = filter;
    }

    /**
     * Limits the traffic. What doesn't fit has to wait for the next update,
     * and gets more urgent the longer it waits.
     *
     * @param packetSize the size of a packet in bytes. The default of 1000 fits
     * through every network in one piece.
     * @param packetsPerUpdate the largest number of packets a client gets in
     * one update. The default is 3.
     */
    public void setLimits(int packetSize, int packetsPerUpdate) {
        if (packetSize < 100 || packetSize > 30000 || packetsPerUpdate < 1 || packetsPerUpdate > 16) {
            throw new IllegalArgumentException("Not usable: " + packetsPerUpdate + " packets with "
                    + packetSize + " bytes");
        }
        this.packetSize = packetSize;
        this.maxPackets = packetsPerUpdate;
    }

    private final class Receiver implements MessageListener<HostedConnection> {
        @Override
        public void messageReceived(HostedConnection source, Message message) {
            if (message instanceof SyncDataMessage) {
                receive(source, ((SyncDataMessage) message).getData());
            } else if (message instanceof SyncSetupMessage) {
                clientReady(source, (SyncSetupMessage) message);
            }
        }
    }
}
