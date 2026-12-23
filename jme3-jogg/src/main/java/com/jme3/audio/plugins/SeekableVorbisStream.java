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
package com.jme3.audio.plugins;

import de.jarnbjo.ogg.EndOfOggStreamException;
import de.jarnbjo.ogg.LogicalOggStream;
import de.jarnbjo.ogg.OggPage;
import de.jarnbjo.vorbis.VorbisStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Provides the packets of a Vorbis stream, starting at any time. A decoder that
 * reads from it gets the three headers first, wherever it starts.
 */
class SeekableVorbisStream implements LogicalOggStream {

    private static final Logger logger = Logger.getLogger(SeekableVorbisStream.class.getName());
    private static final int HEADER_COUNT = 3;

    private final List<OggPage> pages;
    private final byte[][] headers = new byte[HEADER_COUNT][];
    /** The page and the segment in which the last packet that ends on a page begins, or -1. */
    private final int[] lastPacketPage;
    private final int[] lastPacketSegment;
    /** The number of packets that end on a page. */
    private final int[] numPacketsOnPage;
    /** The position of the first sample. */
    private final long startPosition;
    /** The position after the headers. */
    private int firstPage;
    private int firstSegment;

    private int nextHeader;
    private int page;
    private int segment;
    private boolean open = true;

    /**
     * @param pages the pages of this stream only
     */
    SeekableVorbisStream(List<OggPage> pages) throws IOException {
        this.pages = pages;
        lastPacketPage = new int[pages.size()];
        lastPacketSegment = new int[pages.size()];
        numPacketsOnPage = new int[pages.size()];

        for (int i = 0; i < HEADER_COUNT; i++) {
            headers[i] = readPacket();
        }
        firstPage = page;
        firstSegment = segment;
        findPackets();
        long start = 0;
        try {
            start = findStartPosition();
        } catch (IOException | RuntimeException ex) {
            // The sound ends where it can't be decoded, but it can be loaded.
            logger.log(Level.FINE, "Can't decode the start of the sound", ex);
        }
        startPosition = start;
        reset();
    }

    /**
     * Finds the position of the first sample. It isn't 0 if the file was cut
     * out of a longer one.
     */
    private long findStartPosition() throws IOException {
        int numPackets = 0;
        for (int i = firstPage; i < pages.size() - 1; i++) {
            numPackets += numPacketsOnPage[i];
            long end = pages.get(i).getAbsoluteGranulePosition();
            if (numPackets == 0 || end < 0) {
                continue;
            }

            reset();
            VorbisStream decoder = new VorbisStream(this);
            // Most sounds begin with packets of the full size.
            int blockSize = decoder.getIdentificationHeader().getBlockSize1();
            if (end == (numPackets - 1L) * blockSize / 2) {
                return 0;
            }

            int frameSize = decoder.getIdentificationHeader().getChannels() * 2;
            byte[] packet = new byte[blockSize * frameSize];
            long numSamples = 0;
            // The first packet has no samples of its own.
            for (int j = 1; j < numPackets; j++) {
                numSamples += decoder.readPcm(packet, 0, packet.length) / frameSize;
            }
            return Math.max(0, end - numSamples);
        }
        return 0;
    }

    /**
     * Returns the number of samples in each channel.
     */
    long getLength() {
        return Math.max(0, getMaximumGranulePosition() - startPosition);
    }

    private void findPackets() {
        int startPage = firstPage;
        int startSegment = firstSegment;
        for (int i = 0; i < pages.size(); i++) {
            lastPacketPage[i] = -1;
            int[] lengths = pages.get(i).getSegmentLengths();
            for (int j = i == firstPage ? firstSegment : 0; i >= firstPage && j < lengths.length; j++) {
                if (lengths[j] < 255) {
                    numPacketsOnPage[i]++;
                    lastPacketPage[i] = startPage;
                    lastPacketSegment[i] = startSegment;
                    startPage = i;
                    startSegment = j + 1;
                }
            }
        }
    }

    private byte[] readPacket() throws IOException {
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        while (page < pages.size()) {
            OggPage current = pages.get(page);
            int[] lengths = current.getSegmentLengths();
            if (segment >= lengths.length) {
                page++;
                segment = 0;
                continue;
            }

            packet.write(current.getData(), current.getSegmentOffsets()[segment], lengths[segment]);
            if (lengths[segment++] < 255) {
                return packet.toByteArray();
            }
        }
        throw new EndOfOggStreamException();
    }

    @Override
    public byte[] getNextOggPacket() throws IOException {
        return nextHeader < HEADER_COUNT ? headers[nextHeader++] : readPacket();
    }

    /**
     * Moves to a position from which the given sample can be decoded.
     *
     * @param sample the number of the sample in its channel
     * @return the number of the first sample that a new decoder will return,
     * which isn't after the given one
     */
    long seek(long sample) {
        nextHeader = 0;
        // The position of the last page tells where the sound was cut, not where its packets end.
        for (int i = pages.size() - 2; i >= firstPage; i--) {
            long end = pages.get(i).getAbsoluteGranulePosition() - startPosition;
            if (end > 0 && end <= sample && lastPacketPage[i] >= 0) {
                // A decoder needs a packet before the one which it can play first.
                page = lastPacketPage[i];
                segment = lastPacketSegment[i];
                return end;
            }
        }
        page = firstPage;
        segment = firstSegment;
        return 0;
    }

    @Override
    public void reset() {
        seek(0);
    }

    @Override
    public void setTime(long granulePosition) {
        seek(granulePosition);
    }

    @Override
    public OggPage getNextOggPage() {
        throw new UnsupportedOperationException();
    }

    @Override
    public long getMaximumGranulePosition() {
        for (int i = pages.size() - 1; i >= 0; i--) {
            // Pages on which no packet ends have no position.
            if (pages.get(i).getAbsoluteGranulePosition() >= 0) {
                return pages.get(i).getAbsoluteGranulePosition();
            }
        }
        return 0;
    }

    @Override
    public long getTime() {
        return page < pages.size() ? pages.get(page).getAbsoluteGranulePosition() : -1;
    }

    @Override
    public String getFormat() {
        return FORMAT_VORBIS;
    }

    @Override
    public boolean isOpen() {
        return open;
    }

    @Override
    public void close() {
        open = false;
    }
}
