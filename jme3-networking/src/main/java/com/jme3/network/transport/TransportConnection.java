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

import java.net.SocketAddress;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * One end of an established connection. It turns messages into encrypted
 * packets and back, repeats what got lost, and adapts to the speed of the
 * network.
 *
 * <p>This class neither knows sockets nor clocks nor threads of its own, so
 * tests can run it with a simulated network and a simulated time. All times are
 * in nanoseconds.
 *
 * <p>A packet consists of its type, the ID of the connection and the lower half
 * of its number, followed by encrypted frames. Reliable messages are cut into
 * fragments, which have consecutive numbers in each channel. Fragments and not
 * packets are repeated. The loss detection follows RFC 9002 (QUIC).
 */
final class TransportConnection {

    /** Receives what arrives. The calls happen while the connection is locked. */
    interface Listener {

        void messageReceived(TransportConnection connection, int channel, byte[] message);

        void connectionClosed(TransportConnection connection, String reason);

        /** The other side has shown that it can be reached at an address. */
        default void addressConfirmed(TransportConnection connection, SocketAddress address) {
        }
    }

    /** Sends the finished packets. */
    interface Link {

        void send(byte[] packet, int size, SocketAddress target);
    }

    static final int CHANNELS = 32;
    static final int CONTROL_CHANNEL = CHANNELS - 1;

    static final byte PACKET_DATA = 0x20;
    static final int HEADER_SIZE = 9;

    static final long MILLISECOND = 1_000_000L;
    static final long NEVER = Long.MAX_VALUE;

    private static final int FRAME_PADDING = 0;
    private static final int FRAME_PING = 1;
    private static final int FRAME_ACK = 2;
    private static final int FRAME_CLOSE = 3;
    private static final int FRAME_PATH_CHALLENGE = 4;
    private static final int FRAME_PATH_RESPONSE = 5;
    private static final int FRAME_RELIABLE = 0x10;
    private static final int FRAME_UNRELIABLE = 0x20;

    private static final int FLAG_FIRST = 1;
    private static final int FLAG_LAST = 2;
    private static final int FLAG_UNORDERED = 4;
    private static final int FLAG_FRAGMENT = 1;
    private static final int FLAG_SEQUENCED = 2;

    /** The most fragments of a channel that may be under way. */
    static final int WINDOW = 1024;
    /** Fragments are only smaller at the end of a message. */
    private static final int SMALLEST_FRAGMENT = 400;
    private static final int MAX_UNRELIABLE_FRAGMENTS = 256;
    private static final int MAX_PARTIAL_MESSAGES = 8;
    private static final int MAX_UNRELIABLE_QUEUE = 1 << 18;
    private static final long MAX_UNRELIABLE_AGE = 250 * MILLISECOND;
    private static final int MAX_BUFFERED = 1 << 22;

    private static final long INITIAL_ROUND_TRIP = 200 * MILLISECOND;
    private static final long MAX_ACK_DELAY = 20 * MILLISECOND;
    private static final long GRANULARITY = MILLISECOND;
    private static final long MAX_PROBE_TIMEOUT = 1000 * MILLISECOND;
    private static final long KEEP_ALIVE = 500 * MILLISECOND;
    private static final long FLUSH_TIMEOUT = 3000 * MILLISECOND;
    static final long DRAIN_TIME = 3000 * MILLISECOND;
    private static final int MAX_REORDERING = 64;
    private static final int BURST = 10;
    /** Longer queues in the network cost more time than sending faster is worth. */
    private static final long MAX_QUEUE_DELAY = 30 * MILLISECOND;
    /** Queues that others fill don't slow this connection down any further. */
    private static final long MIN_BYTES_PER_SECOND = 100_000;
    private static final long MIN_ROUND_TRIP_LIFETIME = 30_000 * MILLISECOND;

    private enum State { OPEN, FLUSHING, CLOSED }

    private final int id;
    private final Crypto.PacketCipher sendCipher;
    private final Crypto.PacketCipher receiveCipher;
    private final Listener listener;
    private final TransportSettings settings;
    private final int packetSize;
    private final int fragmentSize;
    private SocketAddress address;

    private State state = State.OPEN;
    private String closeReason;
    private boolean overflow;
    private volatile boolean changed;
    private long flushDeadline = NEVER;
    private long drainEnd = NEVER;
    private boolean remoteClosed;
    private int closePacketsToSend;

    // Receiving
    private final ReceiveWindow received = new ReceiveWindow();
    private final ReceiveChannel[] receiveChannels = new ReceiveChannel[CHANNELS];
    private long bufferedBytes;
    private long lastReceived;
    private long largestReceivedAt;
    private boolean ackPending;
    private int unacknowledged;
    private long ackDeadline = NEVER;

    // Sending
    private final byte[] packet;
    private final ByteBuffer packetBuffer;
    private final SendChannel[] sendChannels = new SendChannel[CHANNELS];
    private final Deque<Fragment> retransmissions = new ArrayDeque<>();
    private final Deque<UnreliableMessage> unreliable = new ArrayDeque<>();
    private int unreliableBytes;
    private long queuedBytes;
    private int nextChannel;
    private boolean reliableFirst;
    private long nextNumber;
    private long lastSent;
    private byte[] pathChallenge;
    private SocketAddress challengedAddress;
    private byte[] pathResponse;
    private boolean pingPending;

    // Loss detection and congestion control
    private final Deque<SentPacket> sentPackets = new ArrayDeque<>();
    private long bytesInFlight;
    private int elicitingInFlight;
    private long largestAcknowledged = -1;
    private long latestRoundTrip;
    private long smoothedRoundTrip;
    private long roundTripVariation;
    private long minRoundTrip = NEVER;
    private long minRoundTripTime;
    private long roundMin = NEVER;
    private long roundEnd;
    private long lossTime = NEVER;
    private long lastElicitingSent;
    private int probeCount;
    private int probesToSend;
    private int reorderingThreshold = 3;
    private double window;
    private double slowStartThreshold = Double.MAX_VALUE;
    private double windowBeforeRecovery;
    private double thresholdBeforeRecovery;
    private long recoveryStart = -1;
    private double tokens;
    private long tokensUpdated;

    // Statistics
    private float loss;
    private long bytesSent;
    private long bytesReceived;
    private long packetsSent;
    private long packetsReceived;

    TransportConnection(int id, Crypto.PacketCipher sendCipher, Crypto.PacketCipher receiveCipher,
            SocketAddress address, TransportSettings settings, Listener listener, long now, long roundTrip) {
        this.id = id;
        this.sendCipher = sendCipher;
        this.receiveCipher = receiveCipher;
        this.address = address;
        this.settings = settings;
        this.listener = listener;
        this.packetSize = settings.getMaxPacketSize();
        this.fragmentSize = packetSize - HEADER_SIZE - Crypto.TAG_SIZE - 40;
        this.packet = new byte[packetSize];
        this.packetBuffer = ByteBuffer.wrap(packet);
        this.lastReceived = now;
        this.lastSent = now;
        this.tokensUpdated = now;
        this.window = 10 * packetSize;
        this.tokens = BURST * packetSize;
        if (roundTrip > 0) {
            updateRoundTrip(roundTrip);
        }
    }

    int getId() {
        return id;
    }

    synchronized SocketAddress getAddress() {
        return address;
    }

    synchronized void setAddress(SocketAddress address) {
        this.address = address;
    }

    synchronized boolean isOpen() {
        return state == State.OPEN;
    }

    /** Returns true when nothing is left to do, and the connection can be forgotten. */
    synchronized boolean isFinished(long now) {
        return state == State.CLOSED && (remoteClosed || now - drainEnd >= 0);
    }

    /** Returns true if the other side knows that this connection is closed, as far as possible. */
    synchronized boolean isClosedAndSent() {
        return state == State.CLOSED && closePacketsToSend == 0;
    }

    /** Returns whether there is something new to send since the last call. */
    boolean takeChanged() {
        boolean result = changed;
        if (result) {
            changed = false;
        }
        return result;
    }

    synchronized TransportStats getStats() {
        long roundTrip = getRoundTrip();
        return new TransportStats(smoothedRoundTrip / 1e6f, roundTripVariation / 1e6f, loss, bytesSent,
                bytesReceived, packetsSent, packetsReceived, queuedBytes + unreliableBytes,
                (long) (window * 1e9 / Math.max(roundTrip, MILLISECOND)));
    }

    // ---- Sending messages ----

    /**
     * Queues a message. The array must not change afterwards.
     *
     * @return false if the connection is closed
     */
    synchronized boolean send(int channel, DeliveryMode mode, byte[] data, int offset, int length, long now) {
        if (state != State.OPEN) {
            return false;
        }
        if (mode.isReliable()) {
            if (length > settings.getMaxMessageSize()) {
                throw new IllegalArgumentException("Message too large: " + length + " bytes");
            }
            SendChannel target = sendChannels[channel];
            if (target == null) {
                target = new SendChannel();
                sendChannels[channel] = target;
            }
            // A message that is almost as large as the window has to take its turn
            boolean unordered = mode == DeliveryMode.RELIABLE_UNORDERED && length <= fragmentSize * (WINDOW / 2);
            int flags = FLAG_FIRST | (unordered ? FLAG_UNORDERED : 0);
            long start = target.nextNumber;
            int position = 0;
            do {
                int size = Math.min(fragmentSize, length - position);
                if (position + size == length) {
                    flags |= FLAG_LAST;
                }
                long number = target.nextNumber++;
                target.queue.add(new Fragment(channel, number, unordered ? start : number, flags, data,
                        offset + position, size));
                flags &= ~FLAG_FIRST;
                position += size;
            } while (position < length);
            queuedBytes += length;
            if (queuedBytes > settings.getMaxQueuedBytes()) {
                // Only the network thread may close connections
                overflow = true;
            }
        } else {
            if (length > fragmentSize * MAX_UNRELIABLE_FRAGMENTS) {
                throw new IllegalArgumentException("Message too large for unreliable delivery: " + length + " bytes");
            }
            SendChannel target = sendChannels[channel];
            if (target == null) {
                target = new SendChannel();
                sendChannels[channel] = target;
            }
            unreliable.add(new UnreliableMessage(channel, target.nextMessage++,
                    mode == DeliveryMode.UNRELIABLE_SEQUENCED, data, offset, length, now));
            unreliableBytes += length;
            while (unreliableBytes > MAX_UNRELIABLE_QUEUE) {
                unreliableBytes -= unreliable.poll().remaining();
            }
        }
        changed = true;
        return true;
    }

    /**
     * Closes the connection. Only the network thread may call this.
     *
     * @param reason the reason, which the other side gets as well
     * @param flush true to deliver the queued reliable messages first
     */
    synchronized void close(String reason, boolean flush, long now) {
        if (state == State.CLOSED || (state == State.FLUSHING && flush)) {
            return;
        }
        if (state == State.OPEN) {
            closeReason = reason;
        }
        if (flush && hasUnconfirmed()) {
            state = State.FLUSHING;
            changed = true;
            flushDeadline = now + FLUSH_TIMEOUT;
        } else {
            finish(now, 2);
        }
    }

    private boolean hasUnconfirmed() {
        for (SendChannel channel : sendChannels) {
            if (channel != null && !(channel.queue.isEmpty() && channel.unacknowledged.isEmpty())) {
                return true;
            }
        }
        return false;
    }

    private void finish(long now, int closePackets) {
        state = State.CLOSED;
        changed = true;
        drainEnd = now + DRAIN_TIME;
        closePacketsToSend = closePackets;
        // Free the memory, since the object may stay a bit longer
        Arrays.fill(sendChannels, null);
        Arrays.fill(receiveChannels, null);
        retransmissions.clear();
        unreliable.clear();
        sentPackets.clear();
        queuedBytes = 0;
        unreliableBytes = 0;
        listener.connectionClosed(this, closeReason);
    }

    // ---- Receiving packets ----

    /**
     * Handles a packet of type {@link #PACKET_DATA} with the ID of this
     * connection. The content of the array is changed.
     */
    synchronized void receive(byte[] data, int size, SocketAddress source, Link link, long now) {
        if (size < HEADER_SIZE + Crypto.TAG_SIZE) {
            return;
        }
        ByteBuffer buffer = ByteBuffer.wrap(data, 0, size);
        long number = received.expand(buffer.getInt(5));
        if (number < 0 || !received.isNew(number)) {
            return;
        }
        int end = receiveCipher.open(number, data, HEADER_SIZE, size);
        if (end < 0) {
            return;
        }
        boolean newest = number > received.getLargest();
        boolean outOfOrder = number != received.getLargest() + 1;
        received.add(number);
        if (newest) {
            largestReceivedAt = now;
        }
        lastReceived = now;
        packetsReceived++;
        bytesReceived += size;
        if (state == State.CLOSED) {
            if (end > HEADER_SIZE && data[HEADER_SIZE] == FRAME_CLOSE) {
                // Both sides have closed at the same time. Answering would never end.
                remoteClosed = true;
            } else if (!remoteClosed && closePacketsToSend == 0) {
                // The other side doesn't know yet
                closePacketsToSend = 1;
            }
            return;
        }
        if (newest && !source.equals(address)) {
            challengePath(source, link, now);
        }

        buffer.position(HEADER_SIZE).limit(end);
        try {
            if (readFrames(buffer, source, now)) {
                ackPending = true;
                unacknowledged++;
                if (outOfOrder || unacknowledged >= 4) {
                    ackDeadline = now;
                } else if (ackDeadline == NEVER) {
                    ackDeadline = now + MAX_ACK_DELAY;
                }
            }
        } catch (BufferUnderflowException | IllegalArgumentException e) {
            close("Protocol error", false, now);
        }
    }

    /**
     * Reads the content of a packet.
     *
     * @return true if the other side needs a confirmation
     */
    private boolean readFrames(ByteBuffer buffer, SocketAddress source, long now) {
        boolean eliciting = false;
        while (buffer.hasRemaining() && state != State.CLOSED) {
            int type = buffer.get() & 0xff;
            switch (type) {
                case FRAME_PADDING:
                    return eliciting;
                case FRAME_PING:
                    eliciting = true;
                    break;
                case FRAME_ACK:
                    readAck(buffer, now);
                    break;
                case FRAME_CLOSE:
                    byte[] reason = new byte[VarInt.read(buffer, buffer.remaining())];
                    buffer.get(reason);
                    remoteClosed = true;
                    closeReason = new String(reason, StandardCharsets.UTF_8);
                    finish(now, 0);
                    return false;
                case FRAME_PATH_CHALLENGE:
                    pathResponse = new byte[8];
                    buffer.get(pathResponse);
                    break;
                case FRAME_PATH_RESPONSE:
                    byte[] response = new byte[8];
                    buffer.get(response);
                    if (pathChallenge != null && Arrays.equals(response, pathChallenge)
                            && source.equals(challengedAddress)) {
                        pathChallenge = null;
                        address = source;
                        listener.addressConfirmed(this, source);
                    }
                    break;
                default:
                    if ((type & 0xf8) == FRAME_RELIABLE) {
                        readReliable(type & 7, buffer);
                    } else if ((type & 0xfc) == FRAME_UNRELIABLE) {
                        readUnreliable(type & 3, buffer);
                    } else {
                        throw new IllegalArgumentException("Unknown frame: " + type);
                    }
                    eliciting = true;
            }
        }
        return eliciting;
    }

    private ReceiveChannel getReceiveChannel(ByteBuffer buffer) {
        int index = buffer.get() & 0xff;
        if (index >= CHANNELS) {
            throw new IllegalArgumentException("Unknown channel: " + index);
        }
        if (receiveChannels[index] == null) {
            receiveChannels[index] = new ReceiveChannel(index);
        }
        return receiveChannels[index];
    }

    private byte[] readData(ByteBuffer buffer) {
        byte[] data = new byte[VarInt.read(buffer, buffer.remaining())];
        buffer.get(data);
        return data;
    }

    private void readReliable(int flags, ByteBuffer buffer) {
        ReceiveChannel channel = getReceiveChannel(buffer);
        long number = VarInt.read(buffer);
        byte[] data = readData(buffer);
        if (data.length < SMALLEST_FRAGMENT && (flags & FLAG_LAST) == 0) {
            // Many tiny parts would need much more memory than the limits allow for
            throw new IllegalArgumentException("Fragment too small");
        }
        if (number < channel.nextFragment) {
            return;
        }
        if (number >= channel.nextFragment + WINDOW) {
            throw new IllegalArgumentException("Too many fragments");
        }
        int index = (int) (number % WINDOW);
        if (channel.fragments[index] != null) {
            return;
        }
        channel.fragments[index] = new ReceivedFragment(flags, data);
        addBuffered(data.length);

        if ((flags & FLAG_UNORDERED) != 0) {
            deliverUnordered(channel, number);
        }
        while (state != State.CLOSED) {
            index = (int) (channel.nextFragment % WINDOW);
            ReceivedFragment fragment = channel.fragments[index];
            if (fragment == null) {
                break;
            }
            if (!fragment.delivered && (fragment.flags & FLAG_UNORDERED) != 0) {
                // The rest of this message is still missing
                break;
            }
            channel.fragments[index] = null;
            channel.nextFragment++;
            if (!fragment.delivered) {
                deliverOrdered(channel, fragment);
            }
        }
    }

    private void addBuffered(int bytes) {
        bufferedBytes += bytes;
        if (bufferedBytes > MAX_BUFFERED) {
            throw new IllegalArgumentException("Too much incomplete data");
        }
    }

    private void deliverOrdered(ReceiveChannel channel, ReceivedFragment fragment) {
        boolean first = (fragment.flags & FLAG_FIRST) != 0;
        if (first != channel.parts.isEmpty()) {
            throw new IllegalArgumentException("Invalid fragment");
        }
        channel.parts.add(fragment);
        channel.partsSize += fragment.data.length;
        if (channel.partsSize > settings.getMaxMessageSize()) {
            throw new IllegalArgumentException("Message too large");
        }
        if ((fragment.flags & FLAG_LAST) != 0) {
            byte[] message = join(channel.parts, channel.partsSize);
            channel.parts.clear();
            channel.partsSize = 0;
            deliver(channel, message);
        }
    }

    private void deliverUnordered(ReceiveChannel channel, long number) {
        long first = number;
        while ((channel.get(first).flags & FLAG_FIRST) == 0) {
            first--;
            if (first < channel.nextFragment || channel.get(first) == null || channel.get(first).delivered) {
                return;
            }
        }
        long last = number;
        while ((channel.get(last).flags & FLAG_LAST) == 0) {
            last++;
            if (last >= channel.nextFragment + WINDOW || channel.get(last) == null || channel.get(last).delivered) {
                return;
            }
        }
        List<ReceivedFragment> parts = new ArrayList<>((int) (last - first + 1));
        int size = 0;
        for (long i = first; i <= last; i++) {
            ReceivedFragment part = channel.get(i);
            parts.add(part);
            size += part.data.length;
        }
        byte[] message = join(parts, size);
        for (ReceivedFragment part : parts) {
            part.delivered = true;
            part.data = null;
        }
        deliver(channel, message);
    }

    private static byte[] join(List<ReceivedFragment> parts, int size) {
        if (parts.size() == 1) {
            return parts.get(0).data;
        }
        byte[] message = new byte[size];
        int position = 0;
        for (ReceivedFragment part : parts) {
            System.arraycopy(part.data, 0, message, position, part.data.length);
            position += part.data.length;
        }
        return message;
    }

    private void deliver(ReceiveChannel channel, byte[] message) {
        bufferedBytes -= message.length;
        listener.messageReceived(this, channel.index, message);
    }

    private void readUnreliable(int flags, ByteBuffer buffer) {
        ReceiveChannel channel = getReceiveChannel(buffer);
        long number = -1;
        if (flags != 0) {
            number = VarInt.read(buffer);
        }
        boolean sequenced = (flags & FLAG_SEQUENCED) != 0;
        if ((flags & FLAG_FRAGMENT) == 0) {
            byte[] data = readData(buffer);
            if (sequenced) {
                if (number <= channel.newestMessage) {
                    return;
                }
                channel.newestMessage = number;
            }
            listener.messageReceived(this, channel.index, data);
            return;
        }

        int index = VarInt.read(buffer, MAX_UNRELIABLE_FRAGMENTS - 1);
        int count = VarInt.read(buffer, MAX_UNRELIABLE_FRAGMENTS);
        byte[] data = readData(buffer);
        if (index >= count) {
            throw new IllegalArgumentException("Invalid fragment");
        }
        if (sequenced && number <= channel.newestMessage) {
            return;
        }
        PartialMessage partial = channel.partial.get(number);
        if (partial == null) {
            if (channel.partial.size() >= MAX_PARTIAL_MESSAGES) {
                long oldest = NEVER;
                for (long key : channel.partial.keySet()) {
                    oldest = Math.min(oldest, key);
                }
                if (number < oldest) {
                    return;
                }
                bufferedBytes -= channel.partial.remove(oldest).size;
            }
            partial = new PartialMessage(count);
            channel.partial.put(number, partial);
        }
        if (partial.parts.length != count) {
            throw new IllegalArgumentException("Invalid fragment");
        }
        if (partial.parts[index] != null) {
            return;
        }
        partial.parts[index] = new ReceivedFragment(0, data);
        partial.size += data.length;
        partial.missing--;
        addBuffered(data.length);
        if (partial.missing == 0) {
            channel.partial.remove(number);
            if (sequenced) {
                channel.newestMessage = number;
            }
            deliver(channel, join(Arrays.asList(partial.parts), partial.size));
        }
    }

    // ---- Confirmations and loss detection (RFC 9002) ----

    private void readAck(ByteBuffer buffer, long now) {
        long largest = VarInt.read(buffer);
        long delay = Math.min(VarInt.read(buffer), 10_000) * 100_000L;
        int count = buffer.get() & 0xff;
        if (largest >= nextNumber || count == 0) {
            throw new IllegalArgumentException("Invalid confirmation");
        }
        long[] ranges = new long[count * 2];
        long end = largest;
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                end -= VarInt.read(buffer) + 1;
            }
            long start = end - VarInt.read(buffer);
            if (start < 0 || start > end) {
                throw new IllegalArgumentException("Invalid confirmation");
            }
            ranges[i * 2] = start;
            ranges[i * 2 + 1] = end;
            end = start - 1;
        }

        long inFlightBefore = bytesInFlight;
        long acknowledgedBytes = 0;
        boolean newEliciting = false;
        SentPacket newest = null;
        for (Iterator<SentPacket> i = sentPackets.iterator(); i.hasNext();) {
            SentPacket sent = i.next();
            if (sent.number > largest) {
                break;
            }
            if (!contains(ranges, sent.number)) {
                continue;
            }
            i.remove();
            if (sent.lost) {
                notLostAfterAll(sent, largest);
            } else {
                bytesInFlight -= sent.size;
                elicitingInFlight--;
                loss *= 0.99f;
                if (sent.number > recoveryStart) {
                    acknowledgedBytes += sent.size;
                }
            }
            for (Fragment fragment : sent.fragments) {
                acknowledge(fragment);
            }
            newEliciting = true;
            newest = sent;
        }
        if (newest != null && newest.number == largest && !newest.lost) {
            long sample = now - newest.time;
            if (minRoundTrip != NEVER && sample - delay >= minRoundTrip) {
                sample -= delay;
            }
            updateRoundTrip(sample);
            limitQueue(sample, largest, now);
        }
        largestAcknowledged = Math.max(largestAcknowledged, largest);
        if (newEliciting) {
            probeCount = 0;
            // Growing makes no sense while the window isn't even used
            if (inFlightBefore * 2 >= window) {
                if (window < slowStartThreshold) {
                    window += acknowledgedBytes;
                } else {
                    window += (double) packetSize * acknowledgedBytes / window;
                }
                window = Math.min(window, (double) WINDOW * packetSize * 2);
            }
        }
        detectLoss(now);
    }

    private static boolean contains(long[] ranges, long number) {
        for (int i = 0; i < ranges.length; i += 2) {
            if (number >= ranges[i]) {
                return number <= ranges[i + 1];
            }
        }
        return false;
    }

    /**
     * Takes back the reaction to a loss, because the packet was only late.
     */
    private void notLostAfterAll(SentPacket sent, long largest) {
        reorderingThreshold = (int) Math.min(MAX_REORDERING,
                Math.max(reorderingThreshold, largest - sent.number + 1));
        loss = Math.max(0, loss - 0.01f);
        if (sent.number <= recoveryStart && windowBeforeRecovery > window) {
            window = windowBeforeRecovery;
            slowStartThreshold = thresholdBeforeRecovery;
            recoveryStart = -1;
        }
    }

    /**
     * Sends less when packets begin to queue up somewhere on the way. Waiting
     * for losses instead would fill the queues, and delay everything.
     */
    private void limitQueue(long sample, long number, long now) {
        roundMin = Math.min(roundMin, sample);
        if (number < roundEnd) {
            return;
        }
        if (now - minRoundTripTime > MIN_ROUND_TRIP_LIFETIME || roundMin <= minRoundTrip) {
            // The way through the network can change
            minRoundTrip = roundMin;
            minRoundTripTime = now;
        } else if (roundMin - minRoundTrip > MAX_QUEUE_DELAY) {
            double smallest = Math.max(4 * packetSize, MIN_BYTES_PER_SECOND * (getRoundTrip() / 1e9));
            window = Math.min(window, Math.max(window * 0.8, smallest));
            slowStartThreshold = Math.min(slowStartThreshold, window);
        }
        roundMin = NEVER;
        roundEnd = nextNumber;
    }

    private void updateRoundTrip(long sample) {
        sample = Math.max(sample, 1);
        latestRoundTrip = sample;
        minRoundTrip = Math.min(minRoundTrip, sample);
        if (smoothedRoundTrip == 0) {
            smoothedRoundTrip = sample;
            roundTripVariation = sample / 2;
        } else {
            roundTripVariation = (3 * roundTripVariation + Math.abs(smoothedRoundTrip - sample)) / 4;
            smoothedRoundTrip = (7 * smoothedRoundTrip + sample) / 8;
        }
    }

    private long getRoundTrip() {
        return smoothedRoundTrip == 0 ? INITIAL_ROUND_TRIP : smoothedRoundTrip;
    }

    private long getProbeTimeout() {
        long timeout = getRoundTrip() + MAX_ACK_DELAY + (smoothedRoundTrip == 0
                ? INITIAL_ROUND_TRIP : Math.max(4 * roundTripVariation, GRANULARITY));
        return Math.min(timeout << Math.min(probeCount, 6), Math.max(MAX_PROBE_TIMEOUT, timeout));
    }

    private void acknowledge(Fragment fragment) {
        if (fragment.acknowledged) {
            return;
        }
        fragment.acknowledged = true;
        queuedBytes -= fragment.length;
        Deque<Fragment> unacknowledgedFragments = sendChannels[fragment.channel].unacknowledged;
        while (!unacknowledgedFragments.isEmpty() && unacknowledgedFragments.peek().acknowledged) {
            unacknowledgedFragments.poll();
        }
    }

    private void detectLoss(long now) {
        lossTime = NEVER;
        long delay = Math.max(9 * Math.max(getRoundTrip(), latestRoundTrip) / 8, GRANULARITY);
        long forget = now - 3 * getProbeTimeout();
        for (Iterator<SentPacket> i = sentPackets.iterator(); i.hasNext();) {
            SentPacket sent = i.next();
            if (sent.number > largestAcknowledged) {
                break;
            }
            if (sent.lost) {
                if (sent.time - forget < 0) {
                    i.remove();
                }
            } else if (now - sent.time >= delay || largestAcknowledged - sent.number >= reorderingThreshold) {
                sent.lost = true;
                bytesInFlight -= sent.size;
                elicitingInFlight--;
                loss += (1 - loss) * 0.01f;
                repeat(sent);
                if (sent.number > recoveryStart) {
                    windowBeforeRecovery = window;
                    thresholdBeforeRecovery = slowStartThreshold;
                    recoveryStart = nextNumber - 1;
                    window = Math.max(window * 0.7, 4 * packetSize);
                    slowStartThreshold = window;
                }
            } else {
                lossTime = Math.min(lossTime, sent.time + delay);
            }
        }
    }

    private void repeat(SentPacket sent) {
        for (Fragment fragment : sent.fragments) {
            if (!fragment.acknowledged && !fragment.waiting) {
                fragment.waiting = true;
                retransmissions.add(fragment);
            }
        }
    }

    // ---- Sending packets ----

    private void challengePath(SocketAddress source, Link link, long now) {
        if (!source.equals(challengedAddress)) {
            challengedAddress = source;
            pathChallenge = Crypto.randomBytes(8);
        } else if (pathChallenge == null) {
            pathChallenge = Crypto.randomBytes(8);
        }
        startPacket();
        packetBuffer.put((byte) FRAME_PATH_CHALLENGE).put(pathChallenge);
        sendPacket(link, source, now);
    }

    /**
     * Sends everything that can be sent now, and handles timeouts.
     *
     * @return the time of the next call, unless something happens before
     */
    synchronized long poll(Link link, long now) {
        if (state != State.CLOSED) {
            if (now - lastReceived >= settings.getTimeout() * MILLISECOND) {
                closeReason = "The connection timed out";
                finish(now, 1);
            } else if (overflow) {
                closeReason = "The connection is too slow";
                finish(now, 2);
            } else if (state == State.FLUSHING && (!hasUnconfirmed() || now - flushDeadline >= 0)) {
                finish(now, 2);
            }
        }
        if (state == State.CLOSED) {
            for (; closePacketsToSend > 0; closePacketsToSend--) {
                sendClosePacket(link, now);
            }
            return isFinished(now) ? NEVER : drainEnd;
        }

        if (lossTime != NEVER && now - lossTime >= 0) {
            detectLoss(now);
        }
        if (elicitingInFlight > 0 && now - lastElicitingSent >= getProbeTimeout()) {
            probe();
        }
        if (now - lastSent >= KEEP_ALIVE && elicitingInFlight == 0) {
            pingPending = true;
        }

        while (unreliable.peek() != null && unreliable.peek().nextFragment == 0
                && now - unreliable.peek().time > MAX_UNRELIABLE_AGE) {
            unreliableBytes -= unreliable.poll().remaining();
        }
        if (pathResponse != null) {
            startPacket();
            packetBuffer.put((byte) FRAME_PATH_RESPONSE).put(pathResponse);
            pathResponse = null;
            sendPacket(link, address, now);
        }

        long next = NEVER;
        updateTokens(now);
        while (hasData()) {
            boolean probing = probesToSend > 0;
            if (!probing && bytesInFlight + packetSize > window) {
                break;
            }
            if (!probing && tokens <= 0) {
                next = now + Math.max((long) (-tokens / getPacingRate()), 0) + 1;
                break;
            }
            if (!sendData(link, now)) {
                break;
            }
            if (probing) {
                probesToSend--;
            }
        }
        probesToSend = 0;
        if (ackPending && now - ackDeadline >= 0) {
            startPacket();
            writeAck(now);
            sendPacket(link, address, now);
        }
        return Math.min(next, nextTimeout());
    }

    private long nextTimeout() {
        long next = lastReceived + settings.getTimeout() * MILLISECOND;
        next = Math.min(next, lossTime);
        next = Math.min(next, ackDeadline);
        next = Math.min(next, flushDeadline);
        if (elicitingInFlight > 0) {
            next = Math.min(next, lastElicitingSent + getProbeTimeout());
        } else {
            next = Math.min(next, lastSent + KEEP_ALIVE);
        }
        return next;
    }

    private void probe() {
        probeCount++;
        probesToSend = 2;
        int count = 0;
        for (SentPacket sent : sentPackets) {
            if (!sent.lost && !sent.fragments.isEmpty()) {
                repeat(sent);
                if (++count == 2) {
                    break;
                }
            }
        }
        if (!hasData()) {
            pingPending = true;
        }
        if (probeCount == 3) {
            // Nothing got through for a while
            window = 4 * packetSize;
        }
    }

    private void updateTokens(long now) {
        tokens = Math.min(BURST * packetSize, tokens + (now - tokensUpdated) * getPacingRate());
        tokensUpdated = now;
    }

    /** Returns the bytes per nanosecond. */
    private double getPacingRate() {
        double gain = window < slowStartThreshold ? 2 : 1.25;
        return gain * window / Math.max(getRoundTrip(), MILLISECOND);
    }

    private boolean hasData() {
        return pingPending || !retransmissions.isEmpty() || !unreliable.isEmpty() || hasNewFragments();
    }

    private boolean hasNewFragments() {
        for (SendChannel channel : sendChannels) {
            if (channel != null && channel.canSend()) {
                return true;
            }
        }
        return false;
    }

    private void startPacket() {
        packetBuffer.clear();
        packetBuffer.limit(packetSize - Crypto.TAG_SIZE);
        packetBuffer.position(HEADER_SIZE);
    }

    private void sendPacket(Link link, SocketAddress target, long now) {
        long number = nextNumber++;
        packetBuffer.put(0, PACKET_DATA).putInt(1, id).putInt(5, (int) number);
        int size = sendCipher.seal(number, packet, HEADER_SIZE, packetBuffer.position());
        lastSent = now;
        packetsSent++;
        bytesSent += size;
        link.send(packet, size, target);
    }

    private void sendClosePacket(Link link, long now) {
        startPacket();
        byte[] reason = String.valueOf(closeReason).getBytes(StandardCharsets.UTF_8);
        int length = Math.min(reason.length, 300);
        packetBuffer.put((byte) FRAME_CLOSE);
        VarInt.write(packetBuffer, length);
        packetBuffer.put(reason, 0, length);
        sendPacket(link, address, now);
    }

    private void writeAck(long now) {
        packetBuffer.put((byte) FRAME_ACK);
        received.write(packetBuffer, Math.max(0, now - largestReceivedAt) / 100_000L);
        ackPending = false;
        unacknowledged = 0;
        ackDeadline = NEVER;
    }

    private boolean sendData(Link link, long now) {
        startPacket();
        if (ackPending) {
            writeAck(now);
        }
        int start = packetBuffer.position();
        List<Fragment> fragments = new ArrayList<>(4);
        if (pingPending) {
            pingPending = false;
            packetBuffer.put((byte) FRAME_PING);
        }
        writeRetransmissions(fragments);
        // Take turns, so that neither kind of data can block the other one
        if (reliableFirst) {
            writeReliable(fragments);
            writeUnreliable();
        } else {
            writeUnreliable();
            writeReliable(fragments);
        }
        reliableFirst = !reliableFirst;
        if (packetBuffer.position() == start) {
            // A long confirmation can leave too little room for a fragment
            if (start > HEADER_SIZE) {
                sendPacket(link, address, now);
                return true;
            }
            return false;
        }

        long number = nextNumber;
        int size = packetBuffer.position() + Crypto.TAG_SIZE;
        sentPackets.add(new SentPacket(number, now, size, fragments));
        bytesInFlight += size;
        elicitingInFlight++;
        lastElicitingSent = now;
        tokens -= size;
        sendPacket(link, address, now);
        return true;
    }

    private void writeRetransmissions(List<Fragment> fragments) {
        while (!retransmissions.isEmpty()) {
            Fragment fragment = retransmissions.peek();
            if (!fragment.acknowledged) {
                if (packetBuffer.remaining() < fragment.getFrameSize()) {
                    return;
                }
                fragment.write(packetBuffer);
                fragments.add(fragment);
            }
            fragment.waiting = false;
            retransmissions.poll();
        }
    }

    private void writeReliable(List<Fragment> fragments) {
        for (int i = 0; i < CHANNELS; i++) {
            int index = (nextChannel + i) % CHANNELS;
            SendChannel channel = sendChannels[index];
            while (channel != null && channel.canSend()) {
                Fragment fragment = channel.queue.peek();
                if (packetBuffer.remaining() < fragment.getFrameSize()) {
                    nextChannel = (index + 1) % CHANNELS;
                    return;
                }
                channel.queue.poll();
                channel.unacknowledged.add(fragment);
                fragment.write(packetBuffer);
                fragments.add(fragment);
            }
        }
    }

    private void writeUnreliable() {
        while (!unreliable.isEmpty()) {
            UnreliableMessage message = unreliable.peek();
            int written = message.write(packetBuffer, fragmentSize);
            if (written < 0) {
                return;
            }
            unreliableBytes -= written;
            if (message.isFinished(fragmentSize)) {
                unreliable.poll();
            }
        }
    }

    // ---- Data ----

    private static final class SendChannel {

        private final Deque<Fragment> queue = new ArrayDeque<>();
        private final Deque<Fragment> unacknowledged = new ArrayDeque<>();
        private long nextNumber;
        private long nextMessage;

        boolean canSend() {
            return !queue.isEmpty() && (unacknowledged.isEmpty()
                    || queue.peek().number < unacknowledged.peek().dependsOn + WINDOW);
        }
    }

    private static final class Fragment {

        private final int channel;
        private final long number;
        /** The first fragment that the receiver has to keep until this one arrives. */
        private final long dependsOn;
        private final int flags;
        private final byte[] data;
        private final int offset;
        private final int length;
        private boolean acknowledged;
        private boolean waiting;

        Fragment(int channel, long number, long dependsOn, int flags, byte[] data, int offset, int length) {
            this.channel = channel;
            this.number = number;
            this.dependsOn = dependsOn;
            this.flags = flags;
            this.data = data;
            this.offset = offset;
            this.length = length;
        }

        int getFrameSize() {
            return 2 + VarInt.size(number) + VarInt.size(length) + length;
        }

        void write(ByteBuffer target) {
            target.put((byte) (FRAME_RELIABLE | flags)).put((byte) channel);
            VarInt.write(target, number);
            VarInt.write(target, length);
            target.put(data, offset, length);
        }
    }

    private static final class UnreliableMessage {

        private final int channel;
        private final long number;
        private final boolean sequenced;
        private final byte[] data;
        private final int offset;
        private final int length;
        private final long time;
        private int nextFragment;
        private int written;

        UnreliableMessage(int channel, long number, boolean sequenced, byte[] data, int offset, int length,
                long time) {
            this.channel = channel;
            this.number = number;
            this.sequenced = sequenced;
            this.data = data;
            this.offset = offset;
            this.length = length;
            this.time = time;
        }

        private int getCount(int fragmentSize) {
            return Math.max(1, (length + fragmentSize - 1) / fragmentSize);
        }

        boolean isFinished(int fragmentSize) {
            return nextFragment == getCount(fragmentSize);
        }

        /** Returns the size of the part that isn't sent yet. */
        int remaining() {
            return Math.max(0, length - written);
        }

        /** Writes the next part, and returns its size, or -1 if it doesn't fit. */
        int write(ByteBuffer target, int fragmentSize) {
            int count = getCount(fragmentSize);
            int size = Math.min(fragmentSize, length - written);
            int flags = (count > 1 ? FLAG_FRAGMENT : 0) | (sequenced ? FLAG_SEQUENCED : 0);
            int frameSize = 2 + (flags != 0 ? VarInt.size(number) : 0) + (count > 1 ? VarInt.size(nextFragment) + VarInt.size(count) : 0)
                    + VarInt.size(size) + size;
            if (target.remaining() < frameSize) {
                return -1;
            }
            target.put((byte) (FRAME_UNRELIABLE | flags)).put((byte) channel);
            if (flags != 0) {
                VarInt.write(target, number);
            }
            if (count > 1) {
                VarInt.write(target, nextFragment);
                VarInt.write(target, count);
            }
            VarInt.write(target, size);
            target.put(data, offset + written, size);
            written += size;
            nextFragment++;
            return size;
        }
    }

    private static final class SentPacket {

        private final long number;
        private final long time;
        private final int size;
        private final List<Fragment> fragments;
        private boolean lost;

        SentPacket(long number, long time, int size, List<Fragment> fragments) {
            this.number = number;
            this.time = time;
            this.size = size;
            this.fragments = fragments;
        }
    }

    private static final class ReceivedFragment {

        private final int flags;
        private byte[] data;
        private boolean delivered;

        ReceivedFragment(int flags, byte[] data) {
            this.flags = flags;
            this.data = data;
        }
    }

    private static final class PartialMessage {

        private final ReceivedFragment[] parts;
        private int missing;
        private int size;

        PartialMessage(int count) {
            this.parts = new ReceivedFragment[count];
            this.missing = count;
        }
    }

    private static final class ReceiveChannel {

        private final int index;
        private final ReceivedFragment[] fragments = new ReceivedFragment[WINDOW];
        private long nextFragment;
        private final List<ReceivedFragment> parts = new ArrayList<>();
        private int partsSize;
        private long newestMessage = -1;
        private final Map<Long, PartialMessage> partial = new HashMap<>();

        ReceiveChannel(int index) {
            this.index = index;
        }

        ReceivedFragment get(long number) {
            return fragments[(int) (number % WINDOW)];
        }
    }
}
