/*
 * Copyright (c) 2009-2025 jMonkeyEngine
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

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetLoader;
import com.jme3.audio.AudioBuffer;
import com.jme3.audio.AudioData;
import com.jme3.audio.AudioKey;
import com.jme3.audio.AudioStream;
import com.jme3.audio.SeekableStream;
import com.jme3.export.binary.ByteUtils;
import com.jme3.util.BufferUtils;
import com.jme3.util.LittleEndien;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * An {@code AssetLoader} for loading WAV audio files.
 * This loader supports PCM (Pulse Code Modulation) WAV files,
 * both as in-memory {@link AudioBuffer}s and streaming {@link AudioStream}s.
 * It handles samples of 8, 16, 24 and 32 bits, and floating point samples of 32
 * and 64 bits. Those with more than 16 bits are converted to 16 bits.
 *
 * <p>The WAV file format consists of chunks. This loader specifically parses
 * the 'RIFF', 'WAVE', 'fmt ', and 'data' chunks.
 */
public class WAVLoader implements AssetLoader {

    private static final Logger logger = Logger.getLogger(WAVLoader.class.getName());

    // RIFF chunk identifiers (Big-Endian representation of ASCII characters)
    private static final int i_RIFF = 0x46464952;
    private static final int i_WAVE = 0x45564157;
    private static final int i_fmt  = 0x20746D66;
    private static final int i_data = 0x61746164;

    private static final int ENCODING_PCM = 1;
    private static final int ENCODING_FLOAT = 3;
    private static final int ENCODING_EXTENSIBLE = 0xfffe;

    /**
     * How the samples are stored in the file.
     */
    private SampleFormat format;
    /**
     * The input stream for reading the chunks of the WAV file.
     */
    private ChunkReader in;

    /**
     * Reads the chunks of a file up to the sound data.
     */
    private static class ChunkReader extends LittleEndien {

        ChunkReader(InputStream in) {
            super(in);
        }

        /**
         * Skips the byte after a chunk of odd size, which is missing in some files.
         *
         * @return true if it was there
         */
        boolean skipPadding() throws IOException {
            in.mark(1);
            int padding = in.read();
            if (padding > 0) {
                in.reset();
            }
            return padding == 0;
        }

        /**
         * Guesses if another chunk begins here, and not sound data.
         *
         * @param remaining the size of the rest of the file
         */
        boolean isChunkNext(long remaining) throws IOException {
            byte[] header = new byte[8];
            in.mark(header.length);
            int length = 0;
            int numRead;
            while (length < header.length && (numRead = in.read(header, length, header.length - length)) > 0) {
                length += numRead;
            }
            in.reset();
            if (length < header.length) {
                return true; // There is no sound data either.
            }

            for (int i = 0; i < 4; i++) {
                if (header[i] != ' ' && !(header[i] > 0 && Character.isLetterOrDigit(header[i]))) {
                    return false;
                }
            }
            int size = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN).getInt(4);
            return size >= 0 && size <= remaining - header.length;
        }

        /**
         * Returns the stream with the rest of the file.
         */
        InputStream getRest() {
            return in;
        }
    }

    /**
     * Reads the sound data, starting at any time.
     */
    private static class SampleInputStream extends InputStream implements SeekableStream {

        private final AssetInfo info;
        private InputStream in;
        /** Where the sound data starts in the file. */
        private final long offset;
        /** The size of the sound data in the file. */
        private final long size;
        private final SampleFormat format;
        private final int sampleRate;
        /** The size of the samples of all channels in the file. */
        private final int frameSize;
        /** How much of the sound data was read. */
        private long position;
        /** Where to continue in the sound data. */
        private long nextPosition;
        private byte[] fileSamples = new byte[0];

        SampleInputStream(AssetInfo info, InputStream in, long offset, long size, SampleFormat format,
                int numChannels, int sampleRate) {
            this.info = info;
            this.in = in;
            this.offset = offset;
            this.size = size;
            this.format = format;
            this.sampleRate = sampleRate;
            this.frameSize = format.size * numChannels;
        }

        @Override
        public synchronized void setTime(float time) {
            if (time < 0f) {
                throw new IllegalArgumentException("Time cannot be negative");
            }
            // The file is opened when it is needed, because a sound that is
            // stopped is rewound and often never played again.
            nextPosition = Math.min(Math.round((double) time * sampleRate) * frameSize, size);
        }

        private void seek() throws IOException {
            if (nextPosition < position) {
                InputStream newStream;
                try {
                    newStream = info.openStream();
                } catch (RuntimeException ex) {
                    throw new IOException("Can't open the file again", ex);
                }
                in.close();
                in = new BufferedInputStream(newStream);
                position = 0;
                ByteUtils.skipFully(in, offset);
            }
            // The file can end before the sound data should.
            ByteUtils.skipFully(in, nextPosition - position, false);
            position = nextPosition;
        }

        @Override
        public synchronized int read() throws IOException {
            if (format.isConverted()) {
                throw new UnsupportedOperationException("Converted samples can't be read as single bytes");
            }
            byte[] value = new byte[1];
            return read(value, 0, 1) <= 0 ? -1 : value[0] & 0xff;
        }

        @Override
        public synchronized int read(byte[] buf, int off, int len) throws IOException {
            if (nextPosition != position) {
                seek();
            }
            if (position >= size) {
                return -1;
            }

            int numRead;
            if (format.isConverted()) {
                int fileLength = (int) Math.min((long) len / format.sizeInMemory * format.size, size - position);
                if (fileSamples.length < fileLength) {
                    fileSamples = new byte[fileLength];
                }
                numRead = readUpTo(fileLength);
                int count = numRead / format.size;
                format.convert(fileSamples, count, buf, off);
                advance(numRead);
                return count == 0 ? -1 : count * format.sizeInMemory;
            }

            numRead = in.read(buf, off, (int) Math.min(len, size - position));
            advance(numRead);
            return numRead;
        }

        private int readUpTo(int length) throws IOException {
            int total = 0;
            int numRead;
            while (total < length && (numRead = in.read(fileSamples, total, length - total)) > 0) {
                total += numRead;
            }
            return total;
        }

        private void advance(int numRead) {
            if (numRead > 0) {
                position += numRead;
                nextPosition = position;
            }
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }

    /**
     * How a sample is stored in the file. Those that OpenAL doesn't know are
     * converted to 16 bits.
     */
    private enum SampleFormat {

        Int8(1), Int16(2), Int24(3), Int32(4), Float32(4), Float64(8);

        /** The number of bytes of a sample in the file. */
        final int size;
        /** The number of bytes of a sample in the loaded sound. */
        final int sizeInMemory;

        SampleFormat(int size) {
            this.size = size;
            this.sizeInMemory = Math.min(size, 2);
        }

        boolean isConverted() {
            return size > 2;
        }

        static SampleFormat find(int encoding, int bits) throws IOException {
            if (encoding == ENCODING_PCM) {
                switch (bits) {
                    case 8: return Int8;
                    case 16: return Int16;
                    case 24: return Int24;
                    case 32: return Int32;
                    default: break;
                }
            } else if (encoding == ENCODING_FLOAT) {
                switch (bits) {
                    case 32: return Float32;
                    case 64: return Float64;
                    default: break;
                }
            } else {
                throw new IOException("WAV Loader only supports PCM wave files, not encoding 0x"
                        + Integer.toHexString(encoding));
            }
            throw new IOException("Unsupported number of bits per sample: " + bits);
        }

        void convert(byte[] in, int count, byte[] out, int off) {
            ByteBuffer source = ByteBuffer.wrap(in).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < count; i++) {
                int position = i * size;
                double value; // from -1 to 1
                switch (this) {
                    case Int24:
                        value = (source.getShort(position + 1) * 256 + (in[position] & 0xff)) / 8388608.0;
                        break;
                    case Int32:
                        value = source.getInt(position) / 2147483648.0;
                        break;
                    case Float32:
                        value = source.getFloat(position);
                        break;
                    case Float64:
                        value = source.getDouble(position);
                        break;
                    default:
                        throw new IllegalStateException();
                }
                long sample = Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(value * 32768.0)));
                out[off + 2 * i] = (byte) sample;
                out[off + 2 * i + 1] = (byte) (sample >> 8);
            }
        }
    }

    /**
     * Reads and parses the 'fmt ' (format) chunk of the WAV file.
     * This chunk contains information about the audio format such as
     * compression, channels, sample rate, bits per sample, etc.
     *
     * @param chunkSize The size of the 'fmt ' chunk in bytes.
     * @param audioData The {@link AudioData} object to set the format information on.
     * @throws IOException if the file is not a supported PCM WAV, or if format
     * parameters are invalid.
     */
    private void readFormatChunk(int chunkSize, AudioData audioData) throws IOException {
        int encoding = in.readUnsignedShort();
        int numChannels = in.readUnsignedShort();
        int sampleRate = in.readInt();
        int bytesPerSec = in.readInt(); // Average bytes per second
        int bytesPerFrame = in.readUnsignedShort(); // Bytes per sample of all channels
        int bitsPerSample = in.readUnsignedShort();
        int bytesRead = 16;

        if (encoding == ENCODING_EXTENSIBLE && chunkSize >= 26) {
            // Skip the size of the extension, the number of valid bits and the channel mask.
            ByteUtils.skipFully((InputStream) in, 8);
            // The first two bytes of the GUID of the format.
            encoding = in.readUnsignedShort();
            bytesRead += 10;
        }

        format = SampleFormat.find(encoding, bitsPerSample);
        if (numChannels == 0 || sampleRate <= 0) {
            throw new IOException("Invalid number of channels or sample rate");
        }
        if (format.size * numChannels != bytesPerFrame)
            throw new IOException("Invalid bytes per sample value");

        int expectedBytesPerSec = bytesPerFrame * sampleRate;
        if (expectedBytesPerSec != bytesPerSec) {
            // Nothing depends on this value.
            logger.log(Level.WARNING, "Expected {0} bytes per second, got {1}",
                    new Object[]{expectedBytesPerSec, bytesPerSec});
        }

        audioData.setupFormat(numChannels, format.sizeInMemory * 8, sampleRate);

        // Skip any extra parameters in the format chunk (e.g., for non-PCM formats)
        int remainingChunkBytes = chunkSize - bytesRead;
        if (remainingChunkBytes > 0) {
            ByteUtils.skipFully((InputStream)in, remainingChunkBytes);
        }
    }

    /**
     * Loads the sound data into a {@link ByteBuffer} in memory.
     *
     * @param samples     The sound data.
     * @param size        The size of the loaded data in bytes, or -1 if the file doesn't tell.
     * @param audioBuffer The {@link AudioBuffer} to update with the loaded data.
     * @throws IOException if an error occurs while reading the data.
     */
    private void readBuffer(InputStream samples, long size, AudioBuffer audioBuffer) throws IOException {
        byte[] buf = new byte[16384];
        int read;
        ByteBuffer data;
        if (size < 0) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            while ((read = samples.read(buf, 0, buf.length)) > 0) {
                all.write(buf, 0, read);
            }
            data = BufferUtils.createByteBuffer(all.size());
            data.put(all.toByteArray());
        } else if (size > Integer.MAX_VALUE) {
            throw new IOException("The sound is too long for a buffer, load it as a stream");
        } else {
            data = BufferUtils.createByteBuffer((int) size);
            while ((read = samples.read(buf, 0, buf.length)) > 0) {
                data.put(buf, 0, Math.min(read, data.remaining()));
            }
        }
        data.flip();
        audioBuffer.updateData(data);
    }

    /**
     * Main loading logic for WAV files. This method parses the RIFF, WAVE, fmt,
     * and data chunks to extract audio information and data.
     *
     * @param info        The {@link AssetInfo} for the WAV file.
     * @param inputStream The initial {@link InputStream} opened for the asset.
     * @param stream      A boolean indicating whether the audio should be loaded
     *                    as a stream (true) or an in-memory buffer (false).
     * @return The loaded {@link AudioData} (either {@link AudioBuffer} or {@link AudioStream}).
     * @throws IOException if the file is not a valid WAV, or if any I/O error occurs.
     */
    private AudioData load(AssetInfo info, InputStream inputStream, boolean stream) throws IOException {
        this.in = new ChunkReader(inputStream);
        int inOffset = 0;

        // Read RIFF chunk
        int riffId = in.readInt();
        if (riffId != i_RIFF) {
            throw new IOException("File is not a WAVE file");
        }

        // The size of the whole file
        long riffSize = 8 + (in.readInt() & 0xffffffffL);

        int waveId = in.readInt();
        if (waveId != i_WAVE)
            throw new IOException("WAVE File does not contain audio");

        inOffset += 4 * 3; // RIFF_ID + ChunkSize + WAVE_ID

        AudioData audioData;
        AudioBuffer audioBuffer = null;
        AudioStream audioStream = null;

        if (stream) {
            audioStream = new AudioStream();
            audioData = audioStream;
        } else {
            audioBuffer = new AudioBuffer();
            audioData = audioBuffer;
        }

        while (true) {
            int chunkType = in.readInt();
            int chunkSize = in.readInt();

            inOffset += 4 * 2; // ChunkType + ChunkSize

            switch (chunkType) {
                case i_fmt:
                    readFormatChunk(chunkSize, audioData);
                    inOffset += chunkSize;
                    break;
                case i_data:
                    if (format == null) {
                        throw new IOException("The format of the sound data is missing");
                    }
                    int numChannels = audioData.getChannels();
                    int sampleRate = audioData.getSampleRate();
                    // Recorders write one of these sizes first and never correct it if they are interrupted.
                    boolean sizeKnown = chunkSize == 0 ? in.isChunkNext(riffSize - inOffset) : chunkSize != -1;
                    long size = sizeKnown ? chunkSize & 0xffffffffL : Long.MAX_VALUE;
                    SampleInputStream samples = new SampleInputStream(info, in.getRest(), inOffset, size,
                            format, numChannels, sampleRate);
                    if (stream) {
                        float duration = sizeKnown
                                ? (float) ((double) size / format.size / numChannels / sampleRate) : -1f;
                        audioStream.updateData(samples, duration);
                    } else {
                        readBuffer(samples, sizeKnown ? size / format.size * format.sizeInMemory : -1, audioBuffer);
                    }
                    return audioData;
                default:
                    // Skip unknown chunks
                    int skippedBytes = 0;
                    while (skippedBytes < chunkSize) {
                        int skipped = in.skipBytes(chunkSize - skippedBytes);
                        if (skipped <= 0) {
                            break;
                        }
                        skippedBytes += skipped;
                    }

                    if (skippedBytes <= 0 && chunkSize != 0) {
                        logger.log(Level.WARNING, "Reached end of stream prematurely while skipping unknown chunk of size {0}. Asset: {1}",
                                new Object[]{chunkSize, info.getKey().getName()});
                        return null;
                    }
                    inOffset += skippedBytes;
                    // Chunks start at even positions, whatever their size.
                    if ((chunkSize & 1) != 0 && in.skipPadding()) {
                        inOffset++;
                    }
                    break;
            }
        }
    }
    
    @Override
    public Object load(AssetInfo info) throws IOException {
        InputStream is = null;
        try {
            is = info.openStream();
            boolean streamAudio = ((AudioKey) info.getKey()).isStream();
            AudioData loadedData = load(info, is, streamAudio);

            // If it's an AudioStream, the internal inputStream is managed by the stream itself
            // and should not be closed here.
            if (loadedData instanceof AudioStream) {
                // Prevent closing in finally block
                is = null;
            }
            return loadedData;
        } finally {
            // Nullify/reset instance variables to ensure the loader instance is clean
            // for the next load operation.
            in = null;
            format = null;

            if (is != null) {
                is.close();
            }
        }
    }
}
