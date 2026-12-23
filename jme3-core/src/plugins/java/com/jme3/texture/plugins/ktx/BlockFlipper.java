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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Flips compressed images vertically without decoding them.
 */
final class BlockFlipper {

    private BlockFlipper() {
    }

    /**
     * Tells whether an image and its mipmaps can be flipped without a loss.
     *
     * @param format the format
     * @param height the height in pixels
     * @param levels the number of mipmap levels
     */
    static boolean canFlip(Format format, int height, int levels) {
        if (!format.isCompressed()) {
            return true;
        }
        for (int level = 0; level < levels; level++) {
            int levelHeight = height >> level;
            if (levelHeight > 4 && levelHeight % 4 != 0) {
                // The blocks would have to move by a part of a block.
                return false;
            }
        }
        switch (format) {
            case DXT1:
            case DXT1A:
            case DXT3:
            case DXT5:
            case RGTC1:
            case RGTC2:
            case SIGNED_RGTC1:
            case SIGNED_RGTC2:
                return true;
            default:
                return false;
        }
    }

    /**
     * Flips the content of a row of blocks.
     *
     * @param src the source
     * @param offset the start of the row
     * @param size the size of the row in bytes
     * @param format the format, which must be supported by {@link #canFlip}
     * @param height the number of rows of pixels, from 1 to 4
     * @param out the little endian buffer to append the result to
     */
    static void flipRow(byte[] src, int offset, int size, Format format, int height, ByteBuffer out) {
        ByteBuffer in = ByteBuffer.wrap(src).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = offset; i < offset + size; i += 8) {
            long block = in.getLong(i);
            // Most formats store two blocks for each block of pixels.
            boolean second = (i - offset & 8) != 0;
            switch (format) {
                case DXT1:
                case DXT1A:
                    out.putLong(flipCodes(block, 32, 8, height));
                    break;
                case DXT3:
                    out.putLong(second ? flipCodes(block, 32, 8, height) : flipCodes(block, 0, 16, height));
                    break;
                case DXT5:
                    out.putLong(second ? flipCodes(block, 32, 8, height) : flipCodes(block, 16, 12, height));
                    break;
                default:
                    out.putLong(flipCodes(block, 16, 12, height));
                    break;
            }
        }
    }

    /**
     * Reverses the order of the first rows of pixels of a block.
     *
     * @param block the block
     * @param start the position of the first row
     * @param size the number of bits in each row
     * @param height the number of rows
     */
    private static long flipCodes(long block, int start, int size, int height) {
        long mask = (1L << size) - 1;
        long result = start == 0 ? 0 : block & (1L << start) - 1;
        for (int row = 0; row < 4; row++) {
            int source = row < height ? height - 1 - row : row;
            result |= ((block >>> (start + source * size)) & mask) << (start + row * size);
        }
        return result;
    }
}
