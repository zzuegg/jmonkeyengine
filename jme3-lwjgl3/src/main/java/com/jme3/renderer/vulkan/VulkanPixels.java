/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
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
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
 * OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
 * SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
 * LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
 * DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
 * THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.renderer.vulkan;

import com.jme3.math.FastMath;
import com.jme3.renderer.RendererException;
import com.jme3.texture.Image;
import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.Map;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.vulkan.VK13.*;

/**
 * Converts pixels that were read back from the GPU, as glReadPixels does.
 */
final class VulkanPixels {

    /** Formats whose memory layout is the same in the engine and in Vulkan. */
    private static final Map<Image.Format, Integer> SAME = new EnumMap<>(Image.Format.class);

    static {
        SAME.put(Image.Format.RGBA8, VK_FORMAT_R8G8B8A8_UNORM);
        SAME.put(Image.Format.BGRA8, VK_FORMAT_B8G8R8A8_UNORM);
        SAME.put(Image.Format.RGBA16F, VK_FORMAT_R16G16B16A16_SFLOAT);
        SAME.put(Image.Format.RGBA32F, VK_FORMAT_R32G32B32A32_SFLOAT);
        SAME.put(Image.Format.RGB111110F, VK_FORMAT_B10G11R11_UFLOAT_PACK32);
        SAME.put(Image.Format.R16F, VK_FORMAT_R16_SFLOAT);
        SAME.put(Image.Format.R32F, VK_FORMAT_R32_SFLOAT);
        SAME.put(Image.Format.RG16F, VK_FORMAT_R16G16_SFLOAT);
        SAME.put(Image.Format.RG32F, VK_FORMAT_R32G32_SFLOAT);
        SAME.put(Image.Format.RGB10A2, VK_FORMAT_A2B10G10R10_UNORM_PACK32);
        SAME.put(Image.Format.R8UI, VK_FORMAT_R8_UINT);
        SAME.put(Image.Format.R8I, VK_FORMAT_R8_SINT);
        SAME.put(Image.Format.R16UI, VK_FORMAT_R16_UINT);
        SAME.put(Image.Format.R16I, VK_FORMAT_R16_SINT);
        SAME.put(Image.Format.R32UI, VK_FORMAT_R32_UINT);
        SAME.put(Image.Format.R32I, VK_FORMAT_R32_SINT);
        SAME.put(Image.Format.RGBA8UI, VK_FORMAT_R8G8B8A8_UINT);
        SAME.put(Image.Format.RGBA32UI, VK_FORMAT_R32G32B32A32_UINT);
        SAME.put(Image.Format.RGBA32I, VK_FORMAT_R32G32B32A32_SINT);
    }

    private VulkanPixels() {
    }

    /**
     * Stores pixels at the position of a buffer. Like OpenGL, this doesn't move
     * the position.
     *
     * @param source the VkFormat of the pixels
     * @param src the address of the pixels
     * @param format the engine format to store
     * @param dst the buffer to write to
     * @param count the number of pixels
     * @param encodeSrgb true to convert the colors from linear to sRGB
     */
    static void read(int source, long src, Image.Format format, ByteBuffer dst, int count, boolean encodeSrgb) {
        long out = MemoryUtil.memAddress(dst);
        long bytes = (long) count * format.getBitsPerPixel() / 8;
        if (bytes > dst.remaining()) {
            throw new RendererException("The buffer is too small, " + bytes + " bytes are needed");
        }
        Integer same = SAME.get(format);
        if (!encodeSrgb && same != null && same == source) {
            MemoryUtil.memCopy(src, out, bytes);
            return;
        }
        float[] c = new float[4];
        for (int i = 0; i < count; i++) {
            src = load(source, src, c);
            for (int j = 0; encodeSrgb && j < 3; j++) {
                float value = c[j] > 0f ? Math.min(c[j], 1f) : 0f; // 0 for NaN too
                c[j] = value <= 0.0031308f ? value * 12.92f : 1.055f * FastMath.pow(value, 1f / 2.4f) - 0.055f;
            }
            out = store(format, out, c);
        }
    }

    private static long load(int format, long p, float[] c) {
        c[1] = 0f;
        c[2] = 0f;
        c[3] = 1f;
        switch (format) {
            case VK_FORMAT_R8_UNORM:
                c[0] = unorm8(p);
                return p + 1;
            case VK_FORMAT_R8G8_UNORM:
                c[0] = unorm8(p);
                c[1] = unorm8(p + 1);
                return p + 2;
            case VK_FORMAT_R8G8B8A8_UNORM:
                for (int i = 0; i < 4; i++) {
                    c[i] = unorm8(p + i);
                }
                return p + 4;
            case VK_FORMAT_B8G8R8A8_UNORM:
                c[0] = unorm8(p + 2);
                c[1] = unorm8(p + 1);
                c[2] = unorm8(p);
                c[3] = unorm8(p + 3);
                return p + 4;
            case VK_FORMAT_A2B10G10R10_UNORM_PACK32: {
                int v = MemoryUtil.memGetInt(p);
                c[0] = (v & 1023) / 1023f;
                c[1] = (v >> 10 & 1023) / 1023f;
                c[2] = (v >> 20 & 1023) / 1023f;
                c[3] = (v >>> 30) / 3f;
                return p + 4;
            }
            case VK_FORMAT_B10G11R11_UFLOAT_PACK32: {
                int v = MemoryUtil.memGetInt(p);
                c[0] = smallFloat(v & 2047, 6);
                c[1] = smallFloat(v >> 11 & 2047, 6);
                c[2] = smallFloat(v >>> 22, 5);
                return p + 4;
            }
            case VK_FORMAT_R16_SFLOAT:
                return halves(p, c, 1);
            case VK_FORMAT_R16G16_SFLOAT:
                return halves(p, c, 2);
            case VK_FORMAT_R16G16B16A16_SFLOAT:
                return halves(p, c, 4);
            case VK_FORMAT_R32_SFLOAT:
                return floats(p, c, 1);
            case VK_FORMAT_R32G32_SFLOAT:
                return floats(p, c, 2);
            case VK_FORMAT_R32G32B32A32_SFLOAT:
                return floats(p, c, 4);
            default:
                throw new RendererException("Reading pixels of VkFormat " + format + " is not supported");
        }
    }

    private static float unorm8(long p) {
        return (MemoryUtil.memGetByte(p) & 0xff) / 255f;
    }

    private static float smallFloat(int bits, int mantissaBits) {
        int exponent = bits >> mantissaBits;
        float mantissa = (bits & (1 << mantissaBits) - 1) / (float) (1 << mantissaBits);
        if (exponent == 0) {
            return mantissa / (1 << 14);
        } else if (exponent == 31) {
            return mantissa == 0f ? Float.POSITIVE_INFINITY : Float.NaN;
        }
        return Math.scalb(1f + mantissa, exponent - 15);
    }

    private static long halves(long p, float[] c, int count) {
        for (int i = 0; i < count; i++) {
            c[i] = FastMath.convertHalfToFloat(MemoryUtil.memGetShort(p + i * 2L));
        }
        return p + count * 2L;
    }

    private static long floats(long p, float[] c, int count) {
        for (int i = 0; i < count; i++) {
            c[i] = MemoryUtil.memGetFloat(p + i * 4L);
        }
        return p + count * 4L;
    }

    private static long store(Image.Format format, long p, float[] c) {
        switch (format) {
            case RGBA8:
                return bytes(p, c[0], c[1], c[2], c[3], 4);
            case BGRA8:
                return bytes(p, c[2], c[1], c[0], c[3], 4);
            case ABGR8:
                return bytes(p, c[3], c[2], c[1], c[0], 4);
            case ARGB8:
                return bytes(p, c[3], c[0], c[1], c[2], 4);
            case RGB8:
                return bytes(p, c[0], c[1], c[2], 0f, 3);
            case BGR8:
                return bytes(p, c[2], c[1], c[0], 0f, 3);
            case Luminance8:
                return bytes(p, c[0], 0f, 0f, 0f, 1);
            case Luminance8Alpha8:
                return bytes(p, c[0], c[3], 0f, 0f, 2);
            case RGB10A2:
                MemoryUtil.memPutInt(p, unorm(c[0], 1023) | unorm(c[1], 1023) << 10 | unorm(c[2], 1023) << 20
                        | unorm(c[3], 3) << 30);
                return p + 4;
            case RGB111110F:
                MemoryUtil.memPutInt(p, VulkanFormat.packFloat(c[0], c[1], c[2]));
                return p + 4;
            case RGB9E5:
                MemoryUtil.memPutInt(p, VulkanFormat.packSharedExponent(c[0], c[1], c[2]));
                return p + 4;
            case Luminance16F:
            case R16F:
                return putHalves(p, c, 1);
            case RG16F:
                return putHalves(p, c, 2);
            case RGB16F:
                return putHalves(p, c, 3);
            case RGBA16F:
                return putHalves(p, c, 4);
            case Luminance32F:
            case R32F:
                return putFloats(p, c, 1);
            case RG32F:
                return putFloats(p, c, 2);
            case RGB32F:
                return putFloats(p, c, 3);
            case RGBA32F:
                return putFloats(p, c, 4);
            default:
                throw new RendererException("Reading a framebuffer as " + format + " is not supported");
        }
    }

    private static int unorm(float value, int max) {
        return value > 0f ? (int) (Math.min(value, 1f) * max + 0.5f) : 0;
    }

    private static long bytes(long p, float a, float b, float c, float d, int count) {
        MemoryUtil.memPutByte(p, (byte) unorm(a, 255));
        if (count > 1) {
            MemoryUtil.memPutByte(p + 1, (byte) unorm(b, 255));
        }
        if (count > 2) {
            MemoryUtil.memPutByte(p + 2, (byte) unorm(c, 255));
        }
        if (count > 3) {
            MemoryUtil.memPutByte(p + 3, (byte) unorm(d, 255));
        }
        return p + count;
    }

    private static long putHalves(long p, float[] c, int count) {
        for (int i = 0; i < count; i++) {
            MemoryUtil.memPutShort(p + i * 2L, FastMath.convertFloatToHalf(c[i]));
        }
        return p + count * 2L;
    }

    private static long putFloats(long p, float[] c, int count) {
        for (int i = 0; i < count; i++) {
            MemoryUtil.memPutFloat(p + i * 4L, c[i]);
        }
        return p + count * 4L;
    }
}
