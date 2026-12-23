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
package com.jme3.texture.plugins.ktx;

import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Converts Basis Universal images to a format that the GPU can read. An instance is
 * only used by one thread.
 */
final class BasisTranscoder {

    /**
     * What the channels of the images mean.
     */
    enum Channels {
        /** Colors with optional alpha, or red and green. */
        COLOR,
        /** Only red, which the file repeats in the other channels. */
        RED,
        /** Red and green, with green stored as alpha. */
        RED_GREEN_IN_ALPHA
    }

    private final byte[] src;
    private final ByteBuffer blocks;
    private final Format target;
    /** Decodes ETC1S images, or null for UASTC. */
    private final Etc1sDecoder decoder;
    private final Etc1sTranscoder etc1s;
    private final Channels channels;

    private final UastcBlock uastc = new UastcBlock();
    private final BlockEncoder encoder = new BlockEncoder();
    private final BlockBits bits = new BlockBits();
    private final int[] blockPixels = new int[16];
    private final int[] alphaPixels = new int[16];

    // The palette indices of the current ETC1S image
    private int[] endpoints = new int[0];
    private int[] selectors = new int[0];
    private int[] alphaEndpoints = new int[0];
    private int[] alphaSelectors = new int[0];
    private boolean alpha;
    /** The start of the current UASTC image. */
    private int offset;
    private int width;
    private int height;

    /**
     * Creates a transcoder.
     *
     * @param src the data, followed by at least {@link Etc1sDecoder#PADDING} more bytes
     * @param decoder the decoder for ETC1S images, or null for UASTC
     * @param target the format to create: one of RGBA8, RG8, R8, Luminance8,
     * Luminance8Alpha8, DXT1, DXT5, RGTC1, RGTC2, BC7_UNORM, ETC1, ETC2, EAC_R11,
     * EAC_RG11 or ASTC_4x4. Formats with one or two channels use the first two
     * channels of the image.
     * @param channels the meaning of the channels
     */
    BasisTranscoder(byte[] src, Etc1sDecoder decoder, Format target, Channels channels) {
        this.src = src;
        this.blocks = ByteBuffer.wrap(src).order(ByteOrder.LITTLE_ENDIAN);
        this.decoder = decoder;
        this.target = target;
        this.channels = channels;
        etc1s = decoder == null ? null : new Etc1sTranscoder(decoder.getEndpoints(), decoder.getSelectors());
    }

    /**
     * Selects a UASTC image.
     *
     * @param offset the start of the image
     * @param width the width in pixels
     * @param height the height in pixels
     */
    void setUastcImage(int offset, int width, int height) {
        this.offset = offset;
        this.width = width;
        this.height = height;
    }

    /**
     * Selects and decodes an ETC1S image.
     *
     * @param offset the start of the colors
     * @param length the length of the colors
     * @param alphaOffset the start of the alpha channel
     * @param alphaLength the length of the alpha channel, or 0 if there is none
     * @param width the width in pixels
     * @param height the height in pixels
     * @throws IOException if the data is damaged
     */
    void setEtc1sImage(int offset, int length, int alphaOffset, int alphaLength, int width, int height)
            throws IOException {
        this.width = width;
        this.height = height;
        int columns = (width + 3) / 4;
        int rows = (height + 3) / 4;
        int count = columns * rows;
        if (endpoints.length < count) {
            endpoints = new int[count];
            selectors = new int[count];
        }
        decoder.decode(offset, length, columns, rows, endpoints, selectors);
        alpha = alphaLength > 0;
        if (alpha) {
            if (alphaEndpoints.length < count) {
                alphaEndpoints = new int[count];
                alphaSelectors = new int[count];
            }
            decoder.decode(alphaOffset, alphaLength, columns, rows, alphaEndpoints, alphaSelectors);
        }
    }

    /**
     * Converts the current image.
     *
     * @param flip true to flip the image vertically
     * @param out the little endian buffer to append the image to
     * @throws IOException if the data is damaged
     */
    void transcode(boolean flip, ByteBuffer out) throws IOException {
        if (!target.isCompressed() || flip && height % 4 != 0) {
            encode(decode(flip), width, height, out);
            return;
        }
        int columns = (width + 3) / 4;
        int rows = (height + 3) / 4;
        for (int y = 0; y < rows; y++) {
            int row = flip ? rows - 1 - y : y;
            for (int x = 0; x < columns; x++) {
                if (etc1s != null) {
                    convertEtc1s(row * columns + x, flip, out);
                } else {
                    readUastc(row * columns + x, flip);
                    convertUastc(out);
                }
            }
        }
    }

    private void readUastc(int block, boolean flip) throws IOException {
        int start = offset + block * 16;
        if (!uastc.read(blocks.getLong(start), blocks.getLong(start + 8))) {
            throw new IOException("Damaged UASTC block");
        }
        if (flip) {
            uastc.flip();
        }
    }

    private void convertUastc(ByteBuffer out) {
        int second = channels == Channels.RED_GREEN_IN_ALPHA ? 3 : 1;
        switch (target) {
            case DXT1:
                out.putLong(uastc.toBc1());
                break;
            case DXT5:
                out.putLong(uastc.toBc4(3));
                out.putLong(uastc.toBc1());
                break;
            case RGTC1:
                out.putLong(uastc.toBc4(0));
                break;
            case RGTC2:
                out.putLong(uastc.toBc4(0));
                out.putLong(uastc.toBc4(second));
                break;
            case BC7_UNORM:
                uastc.toBc7(bits);
                putBits(out);
                break;
            case ETC1:
                out.putLong(uastc.toEtc1());
                break;
            case ETC2:
                out.putLong(uastc.toEac(3));
                out.putLong(uastc.toEtc1());
                break;
            case EAC_R11:
                out.putLong(uastc.toEac(0));
                break;
            case EAC_RG11:
                out.putLong(uastc.toEac(0));
                out.putLong(uastc.toEac(second));
                break;
            case ASTC_4x4:
                uastc.toAstc(bits);
                putBits(out);
                break;
            default:
                throw new IllegalStateException("Unsupported format: " + target);
        }
    }

    private void convertEtc1s(int block, boolean flip, ByteBuffer out) {
        int endpoint = endpoints[block];
        int selector = selectors[block];
        int alphaEndpoint = alpha ? alphaEndpoints[block] : -1;
        int alphaSelector = alpha ? alphaSelectors[block] : 0;
        switch (target) {
            case DXT1:
                out.putLong(etc1s.toBc1(endpoint, selector, flip));
                break;
            case DXT5:
                out.putLong(alpha ? etc1s.toBc4(alphaEndpoint, alphaSelector, flip) : 0xFFFF);
                out.putLong(etc1s.toBc1(endpoint, selector, flip));
                break;
            case RGTC1:
                out.putLong(etc1s.toBc4(endpoint, selector, flip));
                break;
            case RGTC2:
                out.putLong(etc1s.toBc4(endpoint, selector, flip));
                out.putLong(alpha ? etc1s.toBc4(alphaEndpoint, alphaSelector, flip) : 0xFFFF);
                break;
            case BC7_UNORM:
                etc1s.toBc7(endpoint, selector, alphaEndpoint, alphaSelector, flip, bits);
                putBits(out);
                break;
            case ETC1:
                out.putLong(etc1s.toEtc1(endpoint, selector, flip));
                break;
            case ETC2:
                out.putLong(alpha ? etc1s.toEac(alphaEndpoint, alphaSelector, flip) : BlockEncoder.OPAQUE_EAC);
                out.putLong(etc1s.toEtc1(endpoint, selector, flip));
                break;
            case EAC_R11:
                out.putLong(etc1s.toEac(endpoint, selector, flip));
                break;
            case EAC_RG11:
                out.putLong(etc1s.toEac(endpoint, selector, flip));
                out.putLong(alpha ? etc1s.toEac(alphaEndpoint, alphaSelector, flip) : BlockEncoder.OPAQUE_EAC);
                break;
            default:
                throw new IllegalStateException("Unsupported format: " + target);
        }
    }

    private void putBits(ByteBuffer out) {
        out.putLong(bits.low);
        out.putLong(bits.high);
    }

    /**
     * Decodes the current image.
     *
     * @param flip true to flip the image vertically
     * @return RGBA8 values with red in the lowest byte
     * @throws IOException if the data is damaged
     */
    int[] decode(boolean flip) throws IOException {
        int[] result = new int[width * height];
        int columns = (width + 3) / 4;
        for (int y = 0; y < height; y += 4) {
            for (int x = 0; x < width; x += 4) {
                int block = y / 4 * columns + x / 4;
                if (etc1s == null) {
                    readUastc(block, false);
                    uastc.toPixels(blockPixels);
                } else {
                    etc1s.toPixels(endpoints[block], selectors[block], false, blockPixels);
                    if (alpha) {
                        etc1s.toPixels(alphaEndpoints[block], alphaSelectors[block], false, alphaPixels);
                        for (int i = 0; i < 16; i++) {
                            // The alpha channel is stored as green.
                            blockPixels[i] = blockPixels[i] & 0xFFFFFF | (alphaPixels[i] & 0xFF00) << 16;
                        }
                    }
                }
                for (int i = 0; i < 16; i++) {
                    int px = x + (i & 3);
                    int py = y + (i >> 2);
                    if (px < width && py < height) {
                        int pixel = blockPixels[i];
                        if (channels == Channels.RED_GREEN_IN_ALPHA) {
                            pixel = pixel & 0xFF | (pixel >>> 24) << 8 | 0xFF000000;
                        } else if (channels == Channels.RED) {
                            pixel = pixel & 0xFF | 0xFF000000;
                        }
                        result[(flip ? height - 1 - py : py) * width + px] = pixel;
                    }
                }
            }
        }
        return result;
    }

    private int getChannels() {
        switch (target) {
            case R8:
            case Luminance8:
            case RGTC1:
            case EAC_R11:
                return 1;
            case RG8:
            case Luminance8Alpha8:
            case RGTC2:
            case EAC_RG11:
                return 2;
            case DXT1:
            case ETC1:
                return 3;
            default:
                return 4;
        }
    }

    /**
     * Encodes pixels in the target format.
     *
     * @param pixels the result of {@link #decode(boolean)} or a smaller version of it
     * @param width the width in pixels
     * @param height the height in pixels
     * @param out the little endian buffer to append the image to
     */
    void encode(int[] pixels, int width, int height, ByteBuffer out) {
        int channels = getChannels();
        if (!target.isCompressed()) {
            for (int pixel : pixels) {
                if (channels == 4) {
                    out.putInt(pixel);
                } else if (channels == 2) {
                    out.putShort((short) pixel);
                } else {
                    out.put((byte) pixel);
                }
            }
            return;
        }
        int[] block = blockPixels;
        for (int y = 0; y < height; y += 4) {
            for (int x = 0; x < width; x += 4) {
                boolean transparent = false;
                for (int i = 0; i < 16; i++) {
                    // Repeat the last pixels at the border.
                    int px = Math.min(width - 1, x + (i & 3));
                    int py = Math.min(height - 1, y + (i >> 2));
                    block[i] = pixels[py * width + px];
                    transparent |= block[i] >>> 24 != 255;
                }
                encodeBlock(block, transparent, out);
            }
        }
    }

    private void encodeBlock(int[] block, boolean transparent, ByteBuffer out) {
        switch (target) {
            case DXT1:
                out.putLong(encoder.encodeBc1(block));
                break;
            case DXT5:
                out.putLong(encoder.encodeBc4(block, 3));
                out.putLong(encoder.encodeBc1(block));
                break;
            case RGTC1:
                out.putLong(encoder.encodeBc4(block, 0));
                break;
            case RGTC2:
                out.putLong(encoder.encodeBc4(block, 0));
                out.putLong(encoder.encodeBc4(block, 1));
                break;
            case BC7_UNORM:
                uastc.encode(block, transparent);
                uastc.toBc7(bits);
                putBits(out);
                break;
            case ETC1:
                out.putLong(encoder.encodeEtc1(block));
                break;
            case ETC2:
                out.putLong(encoder.encodeEac(block, 3));
                out.putLong(encoder.encodeEtc1(block));
                break;
            case EAC_R11:
                out.putLong(encoder.encodeEac(block, 0));
                break;
            case EAC_RG11:
                out.putLong(encoder.encodeEac(block, 0));
                out.putLong(encoder.encodeEac(block, 1));
                break;
            case ASTC_4x4:
                uastc.encode(block, transparent);
                uastc.toAstc(bits);
                putBits(out);
                break;
            default:
                throw new IllegalStateException("Unsupported format: " + target);
        }
    }
}
