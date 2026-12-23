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

/**
 * Describes the quality of a connection at one moment.
 */
public final class TransportStats {

    private final float roundTripTime;
    private final float roundTripVariation;
    private final float loss;
    private final long bytesSent;
    private final long bytesReceived;
    private final long packetsSent;
    private final long packetsReceived;
    private final long queuedBytes;
    private final long bytesPerSecond;

    TransportStats(float roundTripTime, float roundTripVariation, float loss, long bytesSent,
            long bytesReceived, long packetsSent, long packetsReceived, long queuedBytes, long bytesPerSecond) {
        this.roundTripTime = roundTripTime;
        this.roundTripVariation = roundTripVariation;
        this.loss = loss;
        this.bytesSent = bytesSent;
        this.bytesReceived = bytesReceived;
        this.packetsSent = packetsSent;
        this.packetsReceived = packetsReceived;
        this.queuedBytes = queuedBytes;
        this.bytesPerSecond = bytesPerSecond;
    }

    /**
     * Returns the time from sending a packet to its confirmation, often called
     * ping.
     *
     * @return the smoothed time in milliseconds
     */
    public float getRoundTripTime() {
        return roundTripTime;
    }

    /**
     * Returns how much the round trip time varies.
     *
     * @return the average difference in milliseconds
     */
    public float getRoundTripVariation() {
        return roundTripVariation;
    }

    /**
     * Returns the share of sent packets that got lost recently.
     *
     * @return the share, from 0 to 1
     */
    public float getLoss() {
        return loss;
    }

    /**
     * Returns the size of all packets sent, without the headers of UDP and IP.
     *
     * @return the size in bytes
     */
    public long getBytesSent() {
        return bytesSent;
    }

    /**
     * Returns the size of all packets received, without the headers of UDP and
     * IP.
     *
     * @return the size in bytes
     */
    public long getBytesReceived() {
        return bytesReceived;
    }

    /**
     * Returns the number of packets sent.
     *
     * @return the number of packets
     */
    public long getPacketsSent() {
        return packetsSent;
    }

    /**
     * Returns the number of packets received.
     *
     * @return the number of packets
     */
    public long getPacketsReceived() {
        return packetsReceived;
    }

    /**
     * Returns the size of the messages that wait to be sent or confirmed.
     *
     * @return the size in bytes
     */
    public long getQueuedBytes() {
        return queuedBytes;
    }

    /**
     * Returns the estimate of how much can be sent at the moment.
     *
     * @return bytes per second
     */
    public long getBytesPerSecond() {
        return bytesPerSecond;
    }

    @Override
    public String toString() {
        return String.format(java.util.Locale.ROOT, "TransportStats[ping=%.1f ms (+-%.1f), loss=%.1f%%, "
                + "sent=%d, received=%d, queued=%d]", roundTripTime, roundTripVariation, loss * 100,
                bytesSent, bytesReceived, queuedBytes);
    }
}
