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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;

/**
 * What the server knows about one client: which state of each object it has,
 * and the input it sent. Used by the thread of the game, except for
 * {@link #receive}.
 *
 * <p>Each packet has a sequence number and tells which earlier packet it is
 * based on: the newest one the client confirmed. The state of an object is
 * sent as the difference to the last one in any received packet up to that.
 * As the client ignores packets that arrive after a newer one, both sides
 * always agree about which state that is.
 */
final class ClientView {

    /** How many packets are remembered. */
    private static final int PACKETS = 512;
    static final int BASE_BITS = 9;
    /** How many updates ago the base of a packet can be. */
    static final int MAX_BASE_UPDATES = 60;
    /** How many packets before the newest one a confirmation covers. */
    private static final int CONFIRMED = 64;
    static final int INPUTS = 256;
    static final int NO_INPUT = Integer.MIN_VALUE;

    /** An object the client has or is about to get. */
    private static final class Entry {
        final HostedObject object;
        final boolean owner;
        /** The version the client surely has, or 0. */
        int confirmed;
        int confirmedTick;
        /** Whether it also knows that the object stayed that way. */
        boolean settled;
        /** Whether the client may have it. */
        boolean sent;
        boolean removing;
        /** Grows while the object waits for its turn. */
        float urgency;

        Entry(HostedObject object, boolean owner) {
            this.object = object;
            this.owner = owner;
        }
    }

    /** Remembers what a packet contained. */
    private static final class Packet {
        int sequence;
        int tick;
        int update;
        int count;
        Entry[] entries = new Entry[4];
        /** The version of each object, or 0 for a removal. */
        int[] versions = new int[4];

        void add(Entry entry, int version) {
            if (count == entries.length) {
                entries = Arrays.copyOf(entries, count * 2);
                versions = Arrays.copyOf(versions, count * 2);
            }
            entries[count] = entry;
            versions[count++] = version;
        }

        void clear() {
            Arrays.fill(entries, 0, count, null);
            count = 0;
        }
    }

    private static final class Received {
        final byte[] data;
        final int nextTick;

        Received(byte[] data, int nextTick) {
            this.data = data;
            this.nextTick = nextTick;
        }
    }

    interface Sender {
        void send(byte[] data);
    }

    final HostedConnection connection;
    private final SyncProtocol protocol;
    private final byte session;
    private final Sender sender;
    private final ArrayBlockingQueue<Received> received = new ArrayBlockingQueue<>(256);

    private final Map<HostedObject, Entry> entries = new HashMap<>();
    private final List<Entry> waiting = new ArrayList<>();
    private final Packet[] packets = new Packet[PACKETS];
    private int removalsLeft;
    private int sequence;
    private int confirmedSequence;
    /** The number of the current update, and of the one with that packet. */
    private int update;
    private int confirmedUpdate;
    /** Objects to remove from the client, those that waited longest first. */
    private final ArrayDeque<Entry> removing = new ArrayDeque<>();
    private final BitWriter out = new BitWriter();

    private final int[][] inputs = new int[INPUTS][];
    private final int[] inputTicks = new int[INPUTS];
    private final double[] viewTicks = new double[INPUTS];
    private int newestInput = NO_INPUT;
    private double newestViewTick = Double.NaN;
    /** The input that was too late or came closest to it, since the last packet. */
    private int reportTick;
    private int reportMargin;
    private boolean report;

    ClientView(HostedConnection connection, SyncProtocol protocol, byte session, Sender sender) {
        this.connection = connection;
        this.protocol = protocol;
        this.session = session;
        this.sender = sender;
        for (int i = 0; i < PACKETS; i++) {
            packets[i] = new Packet();
        }
        Arrays.fill(inputTicks, NO_INPUT);
    }

    // ---- what the client sent

    /**
     * Takes a message from the network. May be called by any thread.
     *
     * @param nextTick the tick the server simulates next
     */
    void receive(byte[] data, int nextTick) {
        // if the game doesn't read them, or a client sends too many, they are dropped
        received.offer(new Received(data, nextTick));
    }

    void processReceived() {
        Received message;
        while ((message = received.poll()) != null) {
            try {
                read(new BitReader(message.data), message.nextTick);
            } catch (IllegalArgumentException e) {
                SyncHostedService.log.log(java.util.logging.Level.FINE,
                        "Ignored a broken message from {0}: {1}", new Object[]{connection, e});
            }
        }
    }

    private void read(BitReader in, int nextTick) {
        if ((byte) in.bits(8) != session) {
            return;
        }
        if (in.bit()) {
            int newest = in.bits(32);
            long mask = in.bits(32) & 0xffffffffL | (long) in.bits(32) << 32;
            confirm(newest, mask);
        }
        if (in.bit()) {
            int whole = in.bits(32);
            int bits = SyncClientService.VIEW_BITS;
            newestViewTick = whole + in.bits(bits) / (double) (1 << bits);
        }
        SyncSchema schema = protocol.getInput();
        if (schema == null || !in.bit()) {
            return;
        }
        int tick = in.bits(32);
        int count = in.bits(7);
        int last = tick + count - 1;
        if (last - nextTick >= INPUTS - Math.min(INPUTS / 2, protocol.getTicksPerSecond() / 2)) {
            // It would overwrite what is needed. The client has to know, or it stays that early.
            if (!report) {
                report = true;
                // the others may have been made long ago
                reportTick = last;
                reportMargin = last - nextTick;
            }
            return;
        }
        int[] input = schema.quantizedDefaults();
        boolean first = true;
        for (int i = 0; i < count; i++, tick++) {
            if (in.bit()) {
                input = schema.read(in, input, true);
            }
            if (newestInput != NO_INPUT && tick <= newestInput) {
                continue;
            }
            if (first) {
                first = false;
                int margin = tick - nextTick;
                if (!report || margin < reportMargin) {
                    report = true;
                    reportTick = tick;
                    reportMargin = margin;
                }
            }
            newestInput = tick;
            int slot = Math.floorMod(tick, INPUTS);
            inputs[slot] = input;
            inputTicks[slot] = tick;
            // earlier inputs were made while an earlier moment was visible
            viewTicks[slot] = newestViewTick - (last - tick);
        }
    }

    /**
     * Copies the input for a tick. If it didn't arrive, that is the last one
     * before it, for at most half a second.
     */
    boolean getInput(int tick, SyncValues store) {
        processReceived();
        int slot = inputSlot(tick);
        if (slot < 0) {
            store.reset();
            return false;
        }
        store.dequantize(inputs[slot]);
        return inputTicks[slot] == tick;
    }

    private int inputSlot(int tick) {
        int oldest = tick - Math.min(INPUTS - 1, protocol.getTicksPerSecond() / 2);
        for (int t = tick; t >= oldest; t--) {
            int slot = Math.floorMod(t, INPUTS);
            if (inputTicks[slot] == t) {
                return slot;
            }
        }
        return -1;
    }

    /** Returns what the player saw during the input for a tick, or NaN. */
    double getViewTick(int tick) {
        processReceived();
        int slot = inputSlot(tick);
        return slot < 0 ? newestViewTick : viewTicks[slot];
    }

    // ---- what the client has

    private void confirm(int newest, long mask) {
        if (newest > sequence || newest <= confirmedSequence) {
            return;
        }
        for (int s = Math.max(confirmedSequence + 1, newest - PACKETS + 1); s <= newest; s++) {
            Packet packet = packets[s % PACKETS];
            if (packet.sequence != s) {
                continue;
            }
            if (newest - s > CONFIRMED) {
                forget(packet);
            } else if (s == newest || (mask >>> (newest - 1 - s) & 1) != 0) {
                for (int i = 0; i < packet.count; i++) {
                    confirm(packet.entries[i], packet.versions[i], packet.tick);
                }
            }
            packet.clear();
        }
        confirmedSequence = newest;
        confirmedUpdate = packets[newest % PACKETS].update;
    }

    private void confirm(Entry entry, int version, int tick) {
        if (version == 0) {
            // it may have been added again as a new entry since then
            entries.remove(entry.object, entry);
            removing.remove(entry);
        } else if (entry.confirmed != version) {
            entry.confirmed = version;
            entry.confirmedTick = tick;
            entry.settled = false;
        } else if (tick > entry.confirmedTick) {
            entry.settled = true;
        }
    }

    /** Stops hoping for a confirmation, because the packet is too old. */
    private void forget(Packet packet) {
        for (int i = 0; i < packet.count; i++) {
            // the client may or may not have that state, so there is no base
            packet.entries[i].confirmed = 0;
            packet.entries[i].settled = false;
        }
        packet.clear();
    }

    // ---- what the client gets

    /**
     * Sends the state of the given tick.
     *
     * @param packetSize the size of a packet in bytes
     * @param limit the number of packets
     */
    void send(int tick, Collection<HostedObject> objects, SyncFilter filter, int packetSize, int limit) {
        processReceived();
        update++;
        select(objects, filter);
        removalsLeft = removing.size();
        int next = 0;
        int packets = 0;
        do {
            next = sendPacket(tick, next, packetSize);
            packets++;
        } while ((next < waiting.size() || removalsLeft > 0) && packets < limit);
        waiting.clear();
    }

    /** Finds out what the client needs, most urgent first. */
    private void select(Collection<HostedObject> objects, SyncFilter filter) {
        for (HostedObject object : objects) {
            Entry entry = entries.get(object);
            boolean owner = object.getOwner() == connection && connection != null;
            float priority = owner || filter == null ? 1 : filter.getPriority(object, connection);
            if (!(priority > 0)) {
                if (entry != null) {
                    remove(entry);
                }
                continue;
            }
            if (entry == null || entry.removing || entry.owner != owner) {
                // For the client this may be an object it still has. The full
                // state it gets now is then simply the next one.
                boolean sent = entry != null && entry.sent;
                removing.remove(entry);
                entry = new Entry(object, owner);
                entry.sent = sent;
                entries.put(object, entry);
            }
            boolean needed = entry.confirmed != object.version() || !entry.settled;
            if (owner) {
                // to compare it with the prediction
                entry.urgency = Float.POSITIVE_INFINITY;
                waiting.add(entry);
            } else if (needed) {
                entry.urgency += priority;
                waiting.add(entry);
            } else {
                entry.urgency = 0;
            }
        }
        waiting.sort((a, b) -> Float.compare(b.urgency, a.urgency));
    }

    void removed(HostedObject object) {
        Entry entry = entries.get(object);
        if (entry != null) {
            remove(entry);
        }
    }

    private void remove(Entry entry) {
        if (entry.removing) {
            return;
        }
        if (entry.sent) {
            entry.removing = true;
            removing.add(entry);
        } else {
            entries.remove(entry.object);
        }
    }

    private int sendPacket(int tick, int next, int packetSize) {
        sequence++;
        Packet packet = packets[sequence % PACKETS];
        forget(packet);
        packet.sequence = sequence;
        packet.tick = tick;
        packet.update = update;
        int base = update - confirmedUpdate <= MAX_BASE_UPDATES
                && sequence - confirmedSequence < PACKETS ? confirmedSequence : 0;

        out.clear();
        out.bits(session, 8);
        out.bits(sequence, 32);
        out.bits(tick, 32);
        out.bits(base == 0 ? 0 : sequence - base, BASE_BITS);
        boolean hasInput = newestInput != NO_INPUT;
        out.bit(hasInput);
        if (hasInput) {
            out.signed(newestInput - tick);
            out.bit(report);
            if (report) {
                out.signed(reportTick - tick);
                out.signed(reportMargin);
                report = false;
            }
        }

        int limit = packetSize * 8 - 2;
        // half of the packet at most, so that the others keep moving
        while (removalsLeft > 0 && out.position() < limit / 2) {
            Entry entry = removing.poll();
            removing.add(entry);
            removalsLeft--;
            out.bit(true);
            out.var(entry.object.getId());
            packet.add(entry, 0);
        }
        out.bit(false);

        while (next < waiting.size()) {
            Entry entry = waiting.get(next);
            int mark = out.position();
            out.bit(true);
            write(entry, base != 0, tick);
            if (out.position() > limit && packet.count > 0) {
                out.rewind(mark);
                break;
            }
            entry.sent = true;
            entry.urgency = 0;
            packet.add(entry, entry.object.version());
            next++;
        }
        out.bit(false);
        sender.send(out.toBytes());
        return next;
    }

    private void write(Entry entry, boolean hasBase, int tick) {
        HostedObject object = entry.object;
        out.var(object.getId());
        int[] base = hasBase ? object.state(entry.confirmed) : null;
        out.bit(base != null);
        if (base == null) {
            out.var(object.schemaIndex);
            out.bit(entry.owner);
            base = object.schema.quantizedDefaults();
        } else {
            // If it didn't move for a while and does now, the client needs to
            // know when it started.
            int last = object.lastTick(entry.confirmed);
            boolean rested = entry.confirmed != object.version()
                    && last > object.firstTick(entry.confirmed);
            out.bit(rested);
            if (rested) {
                out.var(tick - last);
            }
        }
        object.schema.write(out, base, object.state(object.version()), entry.owner);
    }
}
