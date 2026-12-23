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
package com.jme3.scene.plugins.gltf;

import com.jme3.asset.AssetLoadException;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Decodes the bitstreams and filters defined by the glTF extensions EXT_meshopt_compression and
 * KHR_meshopt_compression.
 *
 * <p>All methods throw an {@link AssetLoadException} when the compressed data is malformed.
 */
final class MeshoptDecoder {

    private static final int ATTRIBUTE_HEADER = 0xa0;
    private static final int TRIANGLE_HEADER = 0xe1;
    private static final int INDEX_HEADER = 0xd1;

    private static final int GROUP_SIZE = 16;
    private static final int MAX_BLOCK_BYTES = 8192;
    private static final int MAX_BLOCK_ELEMENTS = 256;

    /**
     * Bits per delta for each 2-bit group header, indexed by the control mode. The last row is used by
     * version 0 streams, which have no control modes.
     */
    private static final int[][] GROUP_BITS = {{0, 1, 2, 4}, {1, 2, 4, 8}, {0, 2, 4, 8}};
    private static final int CONTROL_ZERO = 2;
    private static final int CONTROL_LITERAL = 3;
    private static final int VERSION_0_BITS = 2;

    private MeshoptDecoder() {
    }

    /**
     * Decodes a compressed buffer view.
     *
     * @param source the compressed data (from position 0 to the limit, not modified)
     * @param count the number of elements
     * @param stride the size of an element in bytes
     * @param mode ATTRIBUTES, TRIANGLES or INDICES
     * @param filter NONE, OCTAHEDRAL, QUATERNION, EXPONENTIAL or COLOR
     * @return a new little-endian direct buffer of count * stride bytes
     */
    static ByteBuffer decode(ByteBuffer source, int count, int stride, String mode, String filter) {
        if (count < 0 || stride <= 0 || (long) count * stride > Integer.MAX_VALUE) {
            throw new AssetLoadException("Invalid meshopt element count " + count + " or stride " + stride);
        }
        byte[] data = new byte[source.limit()];
        ByteBuffer copy = source.duplicate();
        copy.rewind();
        copy.get(data);

        byte[] result;
        try {
            switch (mode) {
                case "ATTRIBUTES":
                    result = decodeAttributes(data, count, stride);
                    break;
                case "TRIANGLES":
                    result = decodeTriangles(data, count, stride);
                    break;
                case "INDICES":
                    result = decodeIndices(data, count, stride);
                    break;
                default:
                    throw new AssetLoadException("Unknown meshopt compression mode " + mode);
            }
        } catch (IndexOutOfBoundsException ex) {
            throw new AssetLoadException("Meshopt data ended prematurely", ex);
        }

        ByteBuffer out = BufferUtils.createByteBuffer(result.length).order(ByteOrder.LITTLE_ENDIAN);
        out.put(result);
        out.flip();
        applyFilter(out, count, stride, filter);
        return out;
    }

    private static byte[] decodeAttributes(byte[] data, int count, int stride) {
        if (stride % 4 != 0 || stride > 256) {
            throw new AssetLoadException("Invalid stride for meshopt attributes: " + stride);
        }
        int header = data[0] & 0xff;
        int version = header & 0x0f;
        if ((header & 0xf0) != ATTRIBUTE_HEADER || version > 1) {
            throw new AssetLoadException("Invalid header for meshopt attributes: " + header);
        }

        int channelCount = version == 0 ? 0 : stride / 4;
        int tailSize = Math.max(stride + channelCount, version == 0 ? 32 : 24);
        int tailStart = data.length - tailSize;
        if (tailStart < 1) {
            throw new AssetLoadException("Meshopt data ended prematurely");
        }
        int baseline = data.length - channelCount - stride;
        int channels = data.length - channelCount;

        int maxBlockElements = Math.min((MAX_BLOCK_BYTES / stride) & ~(GROUP_SIZE - 1), MAX_BLOCK_ELEMENTS);
        // Every block needs at least its control bytes, or in version 0 one header byte per byte of the stride.
        long minLength = ((long) count + maxBlockElements - 1) / maxBlockElements * (version == 0 ? stride : channelCount);
        if (tailStart - 1 < minLength) {
            throw new AssetLoadException("Meshopt data ended prematurely");
        }

        byte[] last = new byte[stride];
        System.arraycopy(data, baseline, last, 0, stride);

        byte[] result = new byte[count * stride];
        // The deltas of the 4 bytes of a channel, each with room for a complete block.
        byte[][] deltas = new byte[4][MAX_BLOCK_ELEMENTS];

        int position = 1;
        for (int first = 0; first < count; first += maxBlockElements) {
            int elements = Math.min(count - first, maxBlockElements);
            int groups = (elements + GROUP_SIZE - 1) / GROUP_SIZE;
            int control = position;
            position += channelCount;

            for (int offset = 0; offset < stride; offset += 4) {
                for (int k = 0; k < 4; k++) {
                    int[] bits = GROUP_BITS[VERSION_0_BITS];
                    if (version > 0) {
                        int mode = (data[control + offset / 4] >> (k * 2)) & 3;
                        if (mode == CONTROL_ZERO) {
                            Arrays.fill(deltas[k], (byte) 0);
                            continue;
                        } else if (mode == CONTROL_LITERAL) {
                            System.arraycopy(data, position, deltas[k], 0, elements);
                            position += elements;
                            continue;
                        }
                        bits = GROUP_BITS[mode];
                    }
                    position = decodeGroups(data, position, groups, bits, deltas[k]);
                }
                int channel = version == 0 ? 0 : data[channels + offset / 4] & 0xff;
                applyDeltas(deltas, elements, channel, last, offset, result, first * stride + offset, stride);
            }
            if (position > tailStart) {
                throw new AssetLoadException("Meshopt data ended prematurely");
            }
        }
        if (position != tailStart) {
            throw new AssetLoadException("Unexpected extra meshopt data");
        }
        return result;
    }

    private static int decodeGroups(byte[] data, int position, int groups, int[] headerBits, byte[] out) {
        int header = position;
        position += (groups + 3) / 4;
        for (int group = 0; group < groups; group++) {
            int bits = headerBits[(data[header + group / 4] >> ((group % 4) * 2)) & 3];
            int start = group * GROUP_SIZE;
            if (bits == 0) {
                Arrays.fill(out, start, start + GROUP_SIZE, (byte) 0);
            } else if (bits == 8) {
                System.arraycopy(data, position, out, start, GROUP_SIZE);
                position += GROUP_SIZE;
            } else {
                int packed = position;
                position += GROUP_SIZE * bits / 8;
                int sentinel = (1 << bits) - 1;
                int perByte = 8 / bits;
                for (int i = 0; i < GROUP_SIZE; i++) {
                    int slot = i % perByte;
                    // 1-bit deltas start at the lowest bit, all others at the highest.
                    int shift = bits == 1 ? slot : 8 - bits * (slot + 1);
                    int value = (data[packed + i / perByte] >> shift) & sentinel;
                    out[start + i] = value == sentinel ? data[position++] : (byte) value;
                }
            }
        }
        return position;
    }

    private static void applyDeltas(byte[][] deltas, int elements, int channel, byte[] last, int lastOffset,
            byte[] out, int outOffset, int stride) {
        byte[] d0 = deltas[0];
        byte[] d1 = deltas[1];
        byte[] d2 = deltas[2];
        byte[] d3 = deltas[3];
        int b0 = last[lastOffset] & 0xff;
        int b1 = last[lastOffset + 1] & 0xff;
        int b2 = last[lastOffset + 2] & 0xff;
        int b3 = last[lastOffset + 3] & 0xff;

        if (channel == 0) {
            for (int i = 0; i < elements; i++, outOffset += stride) {
                b0 += unzigzag(d0[i] & 0xff);
                b1 += unzigzag(d1[i] & 0xff);
                b2 += unzigzag(d2[i] & 0xff);
                b3 += unzigzag(d3[i] & 0xff);
                put(out, outOffset, b0, b1, b2, b3);
            }
        } else if (channel == 1) {
            int low = b0 | b1 << 8;
            int high = b2 | b3 << 8;
            for (int i = 0; i < elements; i++, outOffset += stride) {
                low += unzigzag((d0[i] & 0xff) | (d1[i] & 0xff) << 8);
                high += unzigzag((d2[i] & 0xff) | (d3[i] & 0xff) << 8);
                put(out, outOffset, low, low >> 8, high, high >> 8);
            }
            b0 = low;
            b1 = low >> 8;
            b2 = high;
            b3 = high >> 8;
        } else if ((channel & 0x0f) == 2) {
            // The specification defines the rotation of the encoder, so it is reversed here.
            int rotation = channel >> 4;
            int value = b0 | b1 << 8 | b2 << 16 | b3 << 24;
            for (int i = 0; i < elements; i++, outOffset += stride) {
                int delta = (d0[i] & 0xff) | (d1[i] & 0xff) << 8 | (d2[i] & 0xff) << 16 | d3[i] << 24;
                value ^= Integer.rotateRight(delta, rotation);
                put(out, outOffset, value, value >> 8, value >> 16, value >> 24);
            }
            b0 = value;
            b1 = value >> 8;
            b2 = value >> 16;
            b3 = value >> 24;
        } else {
            throw new AssetLoadException("Invalid meshopt channel mode " + channel);
        }
        put(last, lastOffset, b0, b1, b2, b3);
    }

    private static void put(byte[] out, int offset, int b0, int b1, int b2, int b3) {
        out[offset] = (byte) b0;
        out[offset + 1] = (byte) b1;
        out[offset + 2] = (byte) b2;
        out[offset + 3] = (byte) b3;
    }

    private static int unzigzag(int value) {
        return (value >>> 1) ^ -(value & 1);
    }

    /**
     * Reads the variable-length integers that the index bitstreams consist of.
     */
    private static final class IndexReader {
        final byte[] data;
        final int end;
        int position;
        int last;

        IndexReader(byte[] data, int position, int end) {
            this.data = data;
            this.position = position;
            this.end = end;
        }

        int readByte() {
            if (position >= end) {
                throw new AssetLoadException("Meshopt data ended prematurely");
            }
            return data[position++] & 0xff;
        }

        int readVarint() {
            int result = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                int b = readByte();
                result |= (b & 0x7f) << shift;
                if (b < 0x80) {
                    return result;
                }
            }
            throw new AssetLoadException("Invalid variable-length integer in meshopt data");
        }

        int readIndex() {
            last += unzigzag(readVarint());
            return last;
        }

        void checkEnd() {
            if (position != end) {
                throw new AssetLoadException("Unexpected extra meshopt data");
            }
        }
    }

    private static void checkIndexStride(int stride) {
        if (stride != 2 && stride != 4) {
            throw new AssetLoadException("Invalid stride for meshopt indices: " + stride);
        }
    }

    private static void putIndex(byte[] out, int index, int stride, int value) {
        int offset = index * stride;
        out[offset] = (byte) value;
        out[offset + 1] = (byte) (value >> 8);
        if (stride == 4) {
            out[offset + 2] = (byte) (value >> 16);
            out[offset + 3] = (byte) (value >> 24);
        }
    }

    private static byte[] decodeTriangles(byte[] data, int count, int stride) {
        checkIndexStride(stride);
        if (count % 3 != 0) {
            throw new AssetLoadException("Meshopt triangle index count is not a multiple of 3: " + count);
        }
        if ((data[0] & 0xff) != TRIANGLE_HEADER) {
            throw new AssetLoadException("Invalid header for meshopt triangles: " + (data[0] & 0xff));
        }
        int triangles = count / 3;
        int tail = data.length - 16;
        if (1 + triangles > tail) {
            throw new AssetLoadException("Meshopt data ended prematurely");
        }
        IndexReader reader = new IndexReader(data, 1 + triangles, tail);
        byte[] out = new byte[count * stride];

        int[] edgeA = new int[16];
        int[] edgeB = new int[16];
        int[] vertices = new int[16];
        // The FIFO positions point to the next slot to write.
        int edge = 0;
        int vertex = 0;
        int next = 0;

        for (int t = 0; t < triangles; t++) {
            int code = data[1 + t] & 0xff;
            int x = code >> 4;
            int y = code & 15;
            int a;
            int b;
            int c;
            if (x < 15) {
                a = edgeA[(edge - 1 - x) & 15];
                b = edgeB[(edge - 1 - x) & 15];
                boolean push = true;
                if (y == 0) {
                    c = next++;
                } else if (y < 13) {
                    c = vertices[(vertex - 1 - y) & 15];
                    push = false;
                } else if (y == 13) {
                    c = --reader.last;
                } else if (y == 14) {
                    c = ++reader.last;
                } else {
                    c = reader.readIndex();
                }
                if (push) {
                    vertices[vertex++ & 15] = c;
                }
            } else {
                int z;
                int w;
                boolean explicit = y >= 14;
                int aux = explicit ? reader.readByte() : data[tail + y] & 0xff;
                if (explicit && aux == 0) {
                    next = 0;
                }
                z = aux >> 4;
                w = aux & 15;
                a = y == 15 ? reader.readIndex() : next++;
                // The FIFO is only updated after all three vertices are known.
                b = z == 0 ? next++ : explicit && z == 15 ? reader.readIndex() : vertices[(vertex - z) & 15];
                c = w == 0 ? next++ : explicit && w == 15 ? reader.readIndex() : vertices[(vertex - w) & 15];
                vertices[vertex++ & 15] = a;
                if (z == 0 || explicit && z == 15) {
                    vertices[vertex++ & 15] = b;
                }
                if (w == 0 || explicit && w == 15) {
                    vertices[vertex++ & 15] = c;
                }
                edgeA[edge & 15] = b;
                edgeB[edge++ & 15] = a;
            }
            edgeA[edge & 15] = c;
            edgeB[edge++ & 15] = b;
            edgeA[edge & 15] = a;
            edgeB[edge++ & 15] = c;

            putIndex(out, t * 3, stride, a);
            putIndex(out, t * 3 + 1, stride, b);
            putIndex(out, t * 3 + 2, stride, c);
        }
        reader.checkEnd();
        return out;
    }

    private static byte[] decodeIndices(byte[] data, int count, int stride) {
        checkIndexStride(stride);
        if ((data[0] & 0xff) != INDEX_HEADER) {
            throw new AssetLoadException("Invalid header for meshopt indices: " + (data[0] & 0xff));
        }
        if (count > data.length - 5) {
            // Every index takes at least one byte.
            throw new AssetLoadException("Meshopt data ended prematurely");
        }
        IndexReader reader = new IndexReader(data, 1, data.length - 4);
        byte[] out = new byte[count * stride];
        int[] last = new int[2];
        for (int i = 0; i < count; i++) {
            int value = reader.readVarint();
            int baseline = value & 1;
            last[baseline] += unzigzag(value >>> 1);
            putIndex(out, i, stride, last[baseline]);
        }
        reader.checkEnd();
        return out;
    }

    private static void applyFilter(ByteBuffer data, int count, int stride, String filter) {
        boolean validStride;
        switch (filter) {
            case "NONE":
                return;
            case "OCTAHEDRAL":
            case "COLOR":
                validStride = stride == 4 || stride == 8;
                break;
            case "QUATERNION":
                validStride = stride == 8;
                break;
            case "EXPONENTIAL":
                validStride = stride % 4 == 0;
                break;
            default:
                throw new AssetLoadException("Unknown meshopt filter " + filter);
        }
        if (!validStride) {
            throw new AssetLoadException("Invalid stride for meshopt filter " + filter + ": " + stride);
        }

        switch (filter) {
            case "OCTAHEDRAL":
                for (int i = 0; i < count; i++) {
                    decodeOctahedral(data, i * stride, stride / 4);
                }
                break;
            case "COLOR":
                for (int i = 0; i < count; i++) {
                    decodeColor(data, i * stride, stride / 4);
                }
                break;
            case "QUATERNION":
                for (int i = 0; i < count; i++) {
                    decodeQuaternion(data, i * stride);
                }
                break;
            default:
                for (int i = 0; i < count * stride; i += 4) {
                    int value = data.getInt(i);
                    data.putFloat(i, Math.scalb((float) ((value << 8) >> 8), value >> 24));
                }
                break;
        }
    }

    private static int getComponent(ByteBuffer data, int offset, int size, int index) {
        return size == 1 ? data.get(offset + index) : data.getShort(offset + index * 2);
    }

    private static void putComponent(ByteBuffer data, int offset, int size, int index, int value) {
        if (size == 1) {
            data.put(offset + index, (byte) value);
        } else {
            data.putShort(offset + index * 2, (short) value);
        }
    }

    private static int round(float value) {
        // Halfway cases are rounded away from zero, unlike in Math.round().
        return (int) (value + (value >= 0 ? 0.5f : -0.5f));
    }

    private static void decodeOctahedral(ByteBuffer data, int offset, int size) {
        float one = getComponent(data, offset, size, 2);
        float x = getComponent(data, offset, size, 0) / one;
        float y = getComponent(data, offset, size, 1) / one;
        float z = 1f - Math.abs(x) - Math.abs(y);
        float t = Math.min(z, 0f);
        x += x >= 0 ? t : -t;
        y += y >= 0 ? t : -t;
        float scale = (size == 1 ? 127f : 32767f) / (float) Math.sqrt(x * x + y * y + z * z);
        putComponent(data, offset, size, 0, round(x * scale));
        putComponent(data, offset, size, 1, round(y * scale));
        putComponent(data, offset, size, 2, round(z * scale));
    }

    private static void decodeQuaternion(ByteBuffer data, int offset) {
        int last = data.getShort(offset + 6);
        float scale = (float) Math.sqrt(0.5) / (last | 3);
        float x = data.getShort(offset) * scale;
        float y = data.getShort(offset + 2) * scale;
        float z = data.getShort(offset + 4) * scale;
        float w = (float) Math.sqrt(Math.max(0f, 1f - x * x - y * y - z * z));
        int largest = last & 3;
        data.putShort(offset + ((largest + 1) & 3) * 2, (short) round(x * 32767f));
        data.putShort(offset + ((largest + 2) & 3) * 2, (short) round(y * 32767f));
        data.putShort(offset + ((largest + 3) & 3) * 2, (short) round(z * 32767f));
        data.putShort(offset + largest * 2, (short) round(w * 32767f));
    }

    private static void decodeColor(ByteBuffer data, int offset, int size) {
        int max = size == 1 ? 0xff : 0xffff;
        int luma = getComponent(data, offset, size, 0) & max;
        int co = getComponent(data, offset, size, 1);
        int cg = getComponent(data, offset, size, 2);
        int alpha = getComponent(data, offset, size, 3) & max;
        // The highest set bit of the alpha component marks the bit depth.
        int range = alpha == 0 ? 1 : (Integer.highestOneBit(alpha) << 1) - 1;
        float scale = max / (float) range;
        alpha &= range >> 1;
        alpha = alpha << 1 | alpha & 1;
        putComponent(data, offset, size, 0, round((luma + co - cg) * scale));
        putComponent(data, offset, size, 1, round((luma + cg) * scale));
        putComponent(data, offset, size, 2, round((luma - co - cg) * scale));
        putComponent(data, offset, size, 3, round(alpha * scale));
    }
}
