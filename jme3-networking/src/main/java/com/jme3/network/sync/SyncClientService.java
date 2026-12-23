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

import com.jme3.network.Client;
import com.jme3.network.Message;
import com.jme3.network.MessageListener;
import com.jme3.network.kernel.ConnectorException;
import com.jme3.network.service.AbstractClientService;
import com.jme3.network.service.ClientServiceManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Receives the objects of a {@link SyncHostedService} and moves them smoothly,
 * whatever the network does.
 *
 * <pre>
 * SyncClientService sync = new SyncClientService(protocol);
 * client.getServices().addService(sync);  // before starting the client
 *
 * // in each frame
 * sync.update();
 * for (RemoteObject kart : sync.getObjects()) {
 *     POSITION.get(kart.getValues(), position);
 * }
 * </pre>
 *
 * <p>Objects are shown a little in the past, so that there usually is a later
 * state to move to. How much depends on how evenly the updates arrive, and is
 * adjusted all the time. The player's own object can be shown without delay
 * with {@link #predict}.
 *
 * <p>All methods must be called by the same thread, which usually is the one
 * that updates the game.
 */
public class SyncClientService extends AbstractClientService
        implements MessageListener<Client> {

    /** The bits for the fraction of a tick when telling what is visible. */
    static final int VIEW_BITS = 4;

    /** So long without news, in seconds, means more than a late packet. */
    private static final double SILENCE = 0.2;
    private static final Logger log = Logger.getLogger(SyncClientService.class.getName());
    private static final int QUEUE = 1024;
    private static final double MIN_SEND_INTERVAL = 0.014;

    private static final class Received {
        final byte[] data;
        final double time;
        final int sequence;

        Received(byte[] data, double time) {
            this.data = data;
            this.time = time;
            BitReader in = new BitReader(data);
            in.bits(8);
            this.sequence = in.bits(32);
        }
    }

    /** What a packet says about an object, applied once all of it was read. */
    private static final class Change {
        RemoteObject object;
        boolean owned;
        int[] state;
        int[] rested;
        int restTick;
    }

    private final SyncProtocol protocol;
    private final int rate;
    private final List<SyncListener> listeners = new CopyOnWriteArrayList<>();
    private final ArrayBlockingQueue<Received> received = new ArrayBlockingQueue<>(QUEUE);
    private volatile SyncSetupMessage setup;
    private SyncSetupMessage answered;
    private ClientView.Sender sender;

    private final Map<Integer, RemoteObject> known = new HashMap<>();
    private final List<RemoteObject> all = new ArrayList<>();
    private final List<RemoteObject> visible = new ArrayList<>();
    private final List<RemoteObject> visibleView = java.util.Collections.unmodifiableList(visible);

    private int newestSequence;
    private long receivedMask;
    private boolean confirm;
    private int newestTick;
    private double newestTickTime;
    private double loss;
    private final Delays delays = new Delays(128);

    private double lastTime = Double.NaN;
    private double lastSend = Double.NEGATIVE_INFINITY;
    private double viewTick;
    private boolean viewing;
    /** For how many ticks the server seems to have stood still lately. */
    private double standstill;
    private double standstillEnd;
    private double delayBefore;
    /** How many delays were added in this frame, or since the standstill was noticed. */
    private int newDelays;
    private double maxExtrapolation = 0.1;
    private ClientPrediction prediction;
    private final BitWriter out = new BitWriter();

    /**
     * Creates the service.
     *
     * @param protocol the protocol, equal to the one of the server
     */
    public SyncClientService(SyncProtocol protocol) {
        protocol.lock();
        this.protocol = protocol;
        this.rate = protocol.getTicksPerSecond();
    }

    @Override
    protected void onInitialize(ClientServiceManager serviceManager) {
        Client client = serviceManager.getClient();
        client.addMessageListener(this, SyncSetupMessage.class, SyncDataMessage.class);
        sender = data -> {
            if (client.isConnected()) {
                try {
                    client.send(new SyncDataMessage(data));
                } catch (ConnectorException | IllegalStateException e) {
                    // it is just disconnecting
                    log.log(Level.FINE, "Can't send", e);
                }
            }
        };
    }

    @Override
    public void terminate(ClientServiceManager serviceManager) {
        serviceManager.getClient().removeMessageListener(this, SyncSetupMessage.class,
                SyncDataMessage.class);
    }

    /**
     * Called by the network.
     *
     * @param source the client
     * @param message the message
     */
    @Override
    public void messageReceived(Client source, Message message) {
        if (message instanceof SyncSetupMessage) {
            setup((SyncSetupMessage) message);
        } else if (message instanceof SyncDataMessage) {
            receive(((SyncDataMessage) message).getData(), System.nanoTime() * 1e-9);
        }
    }

    /**
     * Tells the server that it can start. Before, this side may not know the
     * classes of the messages yet, as unreliable ones can overtake others.
     */
    private void answer(SyncSetupMessage message) {
        Client client = getClient();
        if (client != null && client.isConnected()) {
            try {
                client.send(new SyncSetupMessage(protocol.fingerprint(), message.getSession()));
            } catch (ConnectorException | IllegalStateException e) {
                log.log(Level.FINE, "Can't send", e);
            }
        }
    }

    void setup(SyncSetupMessage message) {
        setup = message;
    }

    /** Forgets everything, because the server starts again. */
    private void reset() {
        for (RemoteObject object : known.values()) {
            object.removed = true;
            object.removedTick = Integer.MIN_VALUE;
        }
        known.clear();
        newestSequence = 0;
        confirm = false;
        delays.clear();
        standstill = 0;
        viewing = false;
    }

    void receive(byte[] data, double time) {
        if (data != null && data.length > 4) {
            // If the game doesn't call update, newer ones are dropped. As they
            // aren't confirmed, the server sends their content again.
            received.offer(new Received(data, time));
        }
    }

    void setSender(ClientView.Sender sender) {
        this.sender = sender;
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
     * Adds a listener for objects that appear and disappear.
     *
     * @param listener the listener
     */
    public void addListener(SyncListener listener) {
        listeners.add(listener);
    }

    /**
     * Removes a listener.
     *
     * @param listener the listener
     */
    public void removeListener(SyncListener listener) {
        listeners.remove(listener);
    }

    /**
     * Returns all objects that are visible now.
     *
     * @return a live, unmodifiable view
     */
    public List<RemoteObject> getObjects() {
        return visibleView;
    }

    /**
     * Finds a visible object.
     *
     * @param id its number, the same as on the server
     * @return the object, or null if there is none with this number
     */
    public RemoteObject getObject(int id) {
        for (RemoteObject object : visible) {
            if (object.getId() == id) {
                return object;
            }
        }
        return null;
    }

    /**
     * Returns the moment of the game that is visible now.
     *
     * @return the time in ticks, usually between two of them
     */
    public double getViewTick() {
        return viewTick;
    }

    /**
     * Returns how far the visible objects are behind the newest state that was
     * received.
     *
     * @return the delay in seconds
     */
    public double getViewDelay() {
        return Math.max(0, newestTick - viewTick) / rate;
    }

    /**
     * Returns how long ago the last news from the server came. More than half a
     * second means that the server stands still or the connection has trouble.
     *
     * @return the time in seconds at the last call of {@link #update()}, or 0
     *     before the first news
     */
    public double getSilence() {
        return newestSequence == 0 ? 0 : Math.max(0, lastTime - newestTickTime);
    }

    /**
     * Returns the part of the updates that got lost lately.
     *
     * @return the part, from 0 to 1
     */
    public double getLoss() {
        return loss;
    }

    /**
     * Sets for how long an object continues its movement if there is no news.
     *
     * @param seconds the time after which it stops. The default is 0.1.
     */
    public void setMaxExtrapolation(double seconds) {
        if (!(seconds >= 0)) {
            throw new IllegalArgumentException("Not a usable time: " + seconds);
        }
        this.maxExtrapolation = seconds;
    }

    /**
     * Starts to predict the player's own object, and to send the player's input
     * to the server. A client predicts one object at a time.
     *
     * @param object the object. The server must have made this client its
     * {@link HostedObject#setOwner owner}.
     * @param simulation simulates the object
     * @return the prediction, which has the values to show
     */
    public ClientPrediction predict(RemoteObject object, PredictedSimulation simulation) {
        if (protocol.getInput() == null) {
            throw new IllegalStateException("The protocol has no input");
        }
        if (!object.owned) {
            throw new IllegalArgumentException("Another client controls " + object);
        }
        prediction = new ClientPrediction(protocol, object, simulation);
        return prediction;
    }

    /**
     * Stops predicting and sending input.
     */
    public void stopPrediction() {
        prediction = null;
    }

    /**
     * Returns the running prediction. It ends when the object is removed or gets
     * another owner.
     *
     * @return the prediction, or null if there is none
     */
    public ClientPrediction getPrediction() {
        return prediction;
    }

    /**
     * Applies what was received, moves all objects, and sends the player's
     * input. Call it once per frame.
     *
     * @throws IllegalStateException if the server uses another protocol
     */
    public void update() {
        update(System.nanoTime() * 1e-9);
    }

    void update(double time) {
        SyncSetupMessage message = setup;
        if (message != null && message.getFingerprint() != protocol.fingerprint()) {
            throw new IllegalStateException("The server uses a different SyncProtocol. "
                    + "Both sides need the same schemas in the same order.");
        }
        if (message != answered) {
            answered = message;
            reset();
            answer(message);
        }
        double seconds = Double.isNaN(lastTime) ? 0 : Math.max(0, time - lastTime);
        lastTime = time;
        if (answered != null) {
            // Packets that overtook each other can only be used in their order.
            List<Received> packets = new ArrayList<>();
            received.drainTo(packets);
            packets.sort((a, b) -> Integer.compare(a.sequence, b.sequence));
            boolean running = newestSequence != 0;
            double lastNews = newestTickTime;
            double usualDelay = running ? delays.get() : 0;
            if (standstill == 0) {
                newDelays = 0;
            }
            for (Received packet : packets) {
                try {
                    read(new BitReader(packet.data), packet.time);
                } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
                    log.log(Level.WARNING, "Ignored a broken update", e);
                }
            }
            if (running && newestTickTime > lastNews) {
                noticeStandstill(lastNews, usualDelay);
            }
        }
        if (newestSequence != 0) {
            updateViewTick(time, seconds);
        }
        updateObjects(seconds);
        if (newestSequence == 0) {
            return;
        }
        if (prediction != null) {
            prediction.update(time, seconds, newestTick + (time - newestTickTime) * rate, time - newestTickTime);
        }
        send(time);
    }

    /**
     * The game of the server can stand still, for example while it loads
     * something. Afterwards all its ticks are later than before, for good.
     */
    private void noticeStandstill(double lastNews, double usualDelay) {
        double interval = (double) protocol.getTicksPerUpdate() / rate;
        double late = newestTickTime * rate - newestTick;
        if (standstill > 0) {
            // It may have been only the network, or the server catches up
            double real = Math.max(0, late - delayBefore);
            if (real < standstill) {
                changeDelays(real - standstill);
                standstill = real;
            }
            if (newestTickTime > standstillEnd) {
                standstill = 0;
            }
        } else if (newestTickTime - lastNews > Math.max(SILENCE, 3 * interval)
                && late - usualDelay > SILENCE / 2 * rate) {
            // If only packets got lost, the ticks went on
            standstill = late - usualDelay;
            standstillEnd = newestTickTime + Math.max(1, 3 * interval);
            delayBefore = usualDelay;
            changeDelays(standstill);
        }
    }

    private void changeDelays(double difference) {
        delays.shift(difference, newDelays);
        if (prediction != null) {
            prediction.serverStoodStill(difference, difference == standstill);
        }
    }

    private void read(BitReader in, double time) {
        if ((byte) in.bits(8) != answered.getSession()) {
            return;
        }
        int sequence = in.bits(32);
        if (sequence <= newestSequence) {
            // Something newer is already here. The server relies on this.
            return;
        }
        int tick = in.bits(32);
        int age = in.bits(ClientView.BASE_BITS);
        int base = age == 0 ? 0 : sequence - age;
        boolean hasInput = in.bit();
        int newestInput = 0;
        boolean report = false;
        int reportTick = 0;
        int reportMargin = 0;
        if (hasInput) {
            newestInput = tick + in.signed();
            report = in.bit();
            if (report) {
                reportTick = tick + in.signed();
                reportMargin = in.signed();
            }
        }
        List<RemoteObject> removed = new ArrayList<>();
        while (in.bit()) {
            RemoteObject object = known.get(in.var());
            // if a confirmation got lost, it is already gone
            if (object != null) {
                removed.add(object);
            }
        }
        List<Change> changes = new ArrayList<>();
        while (in.bit()) {
            changes.add(readObject(in, tick, base));
        }

        // all of it is readable
        for (RemoteObject object : removed) {
            known.remove(object.getId());
            object.removed = true;
            object.removedTick = tick;
        }
        ClientPrediction predicted = prediction;
        boolean predictedChanged = false;
        for (Change change : changes) {
            RemoteObject object = change.object;
            if (known.put(object.getId(), object) == null) {
                all.add(object);
            }
            object.owned = change.owned;
            object.receive(sequence, tick, change.state, change.rested, change.restTick);
            predictedChanged |= predicted != null && object == predicted.getObject();
        }

        int gap = newestSequence == 0 ? 1 : sequence - newestSequence;
        receivedMask = gap > 64 ? 0 : (gap == 64 ? 0 : receivedMask << gap) | 1L << (gap - 1);
        if (newestSequence == 0) {
            receivedMask = 0;
        }
        for (int i = 1; i < Math.min(gap, 64); i++) {
            loss += (1 - loss) / 64;
        }
        loss -= loss / 64;
        newestSequence = sequence;
        confirm = true;
        if (delays.isEmpty() || tick > newestTick) {
            newestTick = tick;
            newestTickTime = time;
            delays.add(time * rate - tick);
            newDelays++;
        }
        if (predicted != null) {
            if (hasInput) {
                predicted.inputConfirmed(newestInput);
            }
            if (report) {
                predicted.inputArrived(reportTick, reportMargin);
            }
            if (predictedChanged) {
                predicted.stateArrived(tick);
            }
        }
    }

    private Change readObject(BitReader in, int tick, int base) {
        Change change = new Change();
        int id = in.var();
        RemoteObject object = known.get(id);
        int[] state;
        if (in.bit()) {
            state = object == null ? null : object.base(base);
            if (state == null) {
                throw new IllegalArgumentException("The base of object " + id + " is missing");
            }
            change.owned = object.owned;
            if (in.bit()) {
                change.rested = state;
                change.restTick = tick - in.var();
            }
        } else {
            SyncSchema schema = protocol.schemas.get(in.var());
            change.owned = in.bit();
            if (object == null) {
                object = new RemoteObject(id, schema, tick);
            } else if (object.schema != schema) {
                throw new IllegalArgumentException("The kind of object " + id + " changed");
            }
            state = schema.quantizedDefaults();
        }
        change.object = object;
        change.state = object.schema.read(in, state, change.owned);
        return change;
    }

    private void updateViewTick(double time, double seconds) {
        // Almost all updates must be here when they are needed. If some get
        // lost, there has to be time for the one after it.
        double reserve = protocol.getTicksPerUpdate() * (1 + Math.min(1, loss * 20));
        double target = time * rate - delays.get() - reserve;
        // where it would be now at normal speed
        viewTick += seconds * rate;
        double error = target - viewTick;
        if (!viewing || Math.abs(error) > rate) {
            viewing = true;
            viewTick = target;
        } else {
            viewTick += seconds * rate * Math.max(-0.5, Math.min(0.5, 2 * error / rate));
        }
        // If the server or the network stands still, so does the picture. It
        // then goes on from there, instead of jumping to where it would be.
        viewTick = Math.min(viewTick, newestTick + maxExtrapolation * rate);
    }

    private void updateObjects(double seconds) {
        List<RemoteObject> added = new ArrayList<>();
        List<RemoteObject> gone = new ArrayList<>();
        for (Iterator<RemoteObject> it = all.iterator(); it.hasNext();) {
            RemoteObject object = it.next();
            object.show(viewTick, seconds, maxExtrapolation * rate);
            if (!object.announced && (object.owned || viewTick >= object.addedTick)) {
                object.announced = true;
                visible.add(object);
                added.add(object);
            }
            if (object.removed && (object.owned || viewTick >= object.removedTick)) {
                it.remove();
                if (object.announced) {
                    gone.add(object);
                }
            }
        }
        if (prediction != null && !prediction.getObject().owned) {
            prediction = null;
        }
        visible.removeAll(gone);
        if (prediction != null && gone.contains(prediction.getObject())) {
            prediction = null;
        }
        // the same id can come back at once as a new object
        for (RemoteObject object : gone) {
            if (!added.contains(object)) {
                fireRemoved(object);
            }
        }
        for (RemoteObject object : added) {
            for (SyncListener listener : listeners) {
                listener.objectAdded(object);
            }
            if (gone.contains(object)) {
                fireRemoved(object);
            }
        }
    }

    private void fireRemoved(RemoteObject object) {
        for (SyncListener listener : listeners) {
            listener.objectRemoved(object);
        }
    }

    private void send(double time) {
        if (time - lastSend < MIN_SEND_INTERVAL) {
            return;
        }
        out.clear();
        out.bits(answered.getSession(), 8);
        out.bit(confirm);
        if (confirm) {
            out.bits(newestSequence, 32);
            out.bits((int) receivedMask, 32);
            out.bits((int) (receivedMask >>> 32), 32);
        }
        out.bit(true);
        int whole = (int) Math.floor(viewTick);
        out.bits(whole, 32);
        out.bits((int) ((viewTick - whole) * (1 << VIEW_BITS)), VIEW_BITS);
        boolean input = prediction != null && prediction.write(out);
        if (!input) {
            out.bit(false);
        }
        if (confirm || input) {
            confirm = false;
            lastSend = time;
            sender.send(out.toBytes());
        }
    }
}
