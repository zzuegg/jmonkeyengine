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
import com.jme3.texture.Image.Format;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

import static org.lwjgl.vulkan.VK13.*;

/**
 * Describes how an engine image format is stored in Vulkan. Formats that GPUs
 * rarely support, such as those with three 8-bit channels, are widened while
 * uploading.
 */
final class VulkanFormat {

    /** Pixel conversions applied while uploading. */
    private enum Convert {
        None, RGB8, BGR8, ABGR8, ARGB8, RGB565, RGB5A1, Luminance8, Luminance8Alpha8,
        RGB16Float, RGB16Int, RGB16Norm, RGB32Float, RGB32Int, RGB8Int, HalfToPackedFloat, HalfToSharedExponent
    }

    private enum Swizzle {
        Identity, OpaqueAlpha, Luminance, LuminanceAlpha, Alpha, Depth
    }

    /** The VkFormat used to store and to sample the image. */
    final int format;
    /** The same format without sRGB conversion. */
    final int linearFormat;
    private final Format source;
    private final Convert convert;
    private final Swizzle swizzle;
    /** Bytes for one pixel, or for one 4x4 block of a compressed format. */
    final int bytesPerBlock;
    private final int sourceBytesPerBlock;
    final boolean compressed;
    final int aspect;

    private VulkanFormat(Format source, int format, int linearFormat, Convert convert,
            Swizzle swizzle, int bytesPerBlock, int aspect) {
        this.source = source;
        this.format = format;
        this.linearFormat = linearFormat;
        this.convert = convert;
        this.swizzle = swizzle;
        this.compressed = source.isCompressed();
        this.sourceBytesPerBlock = source.getBlockSize();
        this.bytesPerBlock = bytesPerBlock;
        this.aspect = aspect;
    }

    boolean isSrgb() {
        return format != linearFormat;
    }

    boolean isDepth() {
        return (aspect & VK_IMAGE_ASPECT_DEPTH_BIT) != 0;
    }

    boolean isInteger() {
        switch (convert) {
            case RGB16Int:
            case RGB32Int:
            case RGB8Int:
                return true;
            default:
                String name = source.name();
                return name.startsWith("R") && name.endsWith("I");
        }
    }

    boolean isUnsignedInteger() {
        return isInteger() && source.name().endsWith("UI");
    }

    private static VulkanFormat color(Format f, int format, int bytes, Swizzle swizzle) {
        return new VulkanFormat(f, format, format, Convert.None, swizzle, bytes, VK_IMAGE_ASPECT_COLOR_BIT);
    }

    private static VulkanFormat color(Format f, int format, int bytes, Swizzle swizzle, Convert convert) {
        return new VulkanFormat(f, format, format, convert, swizzle, bytes, VK_IMAGE_ASPECT_COLOR_BIT);
    }

    private static VulkanFormat color(Format f, boolean srgb, int linear, int srgbFormat, int bytes,
            Swizzle swizzle, Convert convert) {
        return new VulkanFormat(f, srgb ? srgbFormat : linear, linear, convert, swizzle, bytes,
                VK_IMAGE_ASPECT_COLOR_BIT);
    }

    private static VulkanFormat depth(Format f, VulkanDevice device, boolean stencil, int... candidates) {
        for (int candidate : candidates) {
            if (device.supportsImage(candidate, VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT
                    | VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT)) {
                int bytes = candidate == VK_FORMAT_D16_UNORM ? 2 : 4;
                return new VulkanFormat(f, candidate, candidate, Convert.None, Swizzle.Depth, bytes,
                        VK_IMAGE_ASPECT_DEPTH_BIT | (stencil ? VK_IMAGE_ASPECT_STENCIL_BIT : 0));
            }
        }
        return null;
    }

    /**
     * Finds the Vulkan equivalent of an engine format.
     *
     * @param device the device
     * @param f the engine format
     * @param srgb true if sampling should convert from sRGB, where possible
     * @return the description, or null if the device can't store the format
     */
    static VulkanFormat of(VulkanDevice device, Format f, boolean srgb) {
        VulkanFormat result = describe(device, f, srgb);
        if (result == null || !device.supportsImage(result.format, VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT)) {
            return null;
        }
        return result;
    }

    private static VulkanFormat describe(VulkanDevice device, Format f, boolean srgb) {
        final Swizzle rgba = Swizzle.Identity;
        final Swizzle rgb = Swizzle.OpaqueAlpha;
        final int rgba8 = VK_FORMAT_R8G8B8A8_UNORM;
        final int rgba8s = VK_FORMAT_R8G8B8A8_SRGB;
        switch (f) {
            case Alpha8:
                return color(f, VK_FORMAT_R8_UNORM, 1, Swizzle.Alpha);
            case Luminance8:
                return srgb ? color(f, true, rgba8, rgba8s, 4, rgba, Convert.Luminance8)
                        : color(f, VK_FORMAT_R8_UNORM, 1, Swizzle.Luminance);
            case Luminance8Alpha8:
                return srgb ? color(f, true, rgba8, rgba8s, 4, rgba, Convert.Luminance8Alpha8)
                        : color(f, VK_FORMAT_R8G8_UNORM, 2, Swizzle.LuminanceAlpha);
            case Luminance16F:
                return color(f, VK_FORMAT_R16_SFLOAT, 2, Swizzle.Luminance);
            case Luminance32F:
                return color(f, VK_FORMAT_R32_SFLOAT, 4, Swizzle.Luminance);
            case Luminance16FAlpha16F:
                return color(f, VK_FORMAT_R16G16_SFLOAT, 4, Swizzle.LuminanceAlpha);
            case RGB8:
                return color(f, srgb, rgba8, rgba8s, 4, rgb, Convert.RGB8);
            case BGR8:
                return color(f, srgb, rgba8, rgba8s, 4, rgb, Convert.BGR8);
            case RGB565:
                return color(f, srgb, rgba8, rgba8s, 4, rgb, Convert.RGB565);
            case RGB5A1:
                return color(f, srgb, rgba8, rgba8s, 4, rgba, Convert.RGB5A1);
            case RGBA8:
                return color(f, srgb, rgba8, rgba8s, 4, rgba, Convert.None);
            case ABGR8:
                return color(f, srgb, rgba8, rgba8s, 4, rgba, Convert.ABGR8);
            case ARGB8:
                return color(f, srgb, rgba8, rgba8s, 4, rgba, Convert.ARGB8);
            case BGRA8:
                return color(f, srgb, VK_FORMAT_B8G8R8A8_UNORM, VK_FORMAT_B8G8R8A8_SRGB, 4, rgba, Convert.None);
            case RGB10A2:
                return color(f, VK_FORMAT_A2B10G10R10_UNORM_PACK32, 4, rgba);

            case DXT1:
                return color(f, srgb, VK_FORMAT_BC1_RGB_UNORM_BLOCK, VK_FORMAT_BC1_RGB_SRGB_BLOCK, 8, rgba, Convert.None);
            case DXT1A:
                return color(f, srgb, VK_FORMAT_BC1_RGBA_UNORM_BLOCK, VK_FORMAT_BC1_RGBA_SRGB_BLOCK, 8, rgba, Convert.None);
            case DXT3:
                return color(f, srgb, VK_FORMAT_BC2_UNORM_BLOCK, VK_FORMAT_BC2_SRGB_BLOCK, 16, rgba, Convert.None);
            case DXT5:
                return color(f, srgb, VK_FORMAT_BC3_UNORM_BLOCK, VK_FORMAT_BC3_SRGB_BLOCK, 16, rgba, Convert.None);
            case RGTC1:
                return color(f, VK_FORMAT_BC4_UNORM_BLOCK, 8, rgba);
            case SIGNED_RGTC1:
                return color(f, VK_FORMAT_BC4_SNORM_BLOCK, 8, rgba);
            case RGTC2:
                return color(f, VK_FORMAT_BC5_UNORM_BLOCK, 16, rgba);
            case SIGNED_RGTC2:
                return color(f, VK_FORMAT_BC5_SNORM_BLOCK, 16, rgba);
            case BC6H_SF16:
                return color(f, VK_FORMAT_BC6H_SFLOAT_BLOCK, 16, rgba);
            case BC6H_UF16:
                return color(f, VK_FORMAT_BC6H_UFLOAT_BLOCK, 16, rgba);
            case BC7_UNORM:
                return color(f, srgb, VK_FORMAT_BC7_UNORM_BLOCK, VK_FORMAT_BC7_SRGB_BLOCK, 16, rgba, Convert.None);
            case BC7_UNORM_SRGB:
                return color(f, true, VK_FORMAT_BC7_UNORM_BLOCK, VK_FORMAT_BC7_SRGB_BLOCK, 16, rgba, Convert.None);
            case ETC1:
                return color(f, srgb, VK_FORMAT_ETC2_R8G8B8_UNORM_BLOCK, VK_FORMAT_ETC2_R8G8B8_SRGB_BLOCK, 8, rgba, Convert.None);
            case ETC2:
                return color(f, srgb, VK_FORMAT_ETC2_R8G8B8A8_UNORM_BLOCK, VK_FORMAT_ETC2_R8G8B8A8_SRGB_BLOCK, 16, rgba, Convert.None);
            case ETC2_ALPHA1:
                return color(f, srgb, VK_FORMAT_ETC2_R8G8B8A1_UNORM_BLOCK, VK_FORMAT_ETC2_R8G8B8A1_SRGB_BLOCK, 8, rgba, Convert.None);

            case RGB111110F:
                return color(f, VK_FORMAT_B10G11R11_UFLOAT_PACK32, 4, rgba);
            case RGB9E5:
                return color(f, VK_FORMAT_E5B9G9R9_UFLOAT_PACK32, 4, rgba);
            case RGB16F_to_RGB111110F:
                return color(f, VK_FORMAT_B10G11R11_UFLOAT_PACK32, 4, rgba, Convert.HalfToPackedFloat);
            case RGB16F_to_RGB9E5:
                return color(f, VK_FORMAT_E5B9G9R9_UFLOAT_PACK32, 4, rgba, Convert.HalfToSharedExponent);
            case R16F:
                return color(f, VK_FORMAT_R16_SFLOAT, 2, rgba);
            case RG16F:
                return color(f, VK_FORMAT_R16G16_SFLOAT, 4, rgba);
            case RGB16F:
                return color(f, VK_FORMAT_R16G16B16A16_SFLOAT, 8, rgb, Convert.RGB16Float);
            case RGBA16F:
                return color(f, VK_FORMAT_R16G16B16A16_SFLOAT, 8, rgba);
            case R32F:
                return color(f, VK_FORMAT_R32_SFLOAT, 4, rgba);
            case RG32F:
                return color(f, VK_FORMAT_R32G32_SFLOAT, 8, rgba);
            case RGB32F:
                return color(f, VK_FORMAT_R32G32B32A32_SFLOAT, 16, rgb, Convert.RGB32Float);
            case RGBA32F:
                return color(f, VK_FORMAT_R32G32B32A32_SFLOAT, 16, rgba);

            case Depth16:
                return depth(f, device, false, VK_FORMAT_D16_UNORM, VK_FORMAT_D32_SFLOAT);
            case Depth:
            case Depth24:
                return depth(f, device, false, VK_FORMAT_X8_D24_UNORM_PACK32, VK_FORMAT_D32_SFLOAT);
            case Depth32:
            case Depth32F:
                return depth(f, device, false, VK_FORMAT_D32_SFLOAT);
            case Depth24Stencil8:
                return depth(f, device, true, VK_FORMAT_D24_UNORM_S8_UINT, VK_FORMAT_D32_SFLOAT_S8_UINT);

            case R8I:
                return color(f, VK_FORMAT_R8_SINT, 1, rgba);
            case R8UI:
                return color(f, VK_FORMAT_R8_UINT, 1, rgba);
            case R16I:
                return color(f, VK_FORMAT_R16_SINT, 2, rgba);
            case R16UI:
                return color(f, VK_FORMAT_R16_UINT, 2, rgba);
            case R32I:
                return color(f, VK_FORMAT_R32_SINT, 4, rgba);
            case R32UI:
                return color(f, VK_FORMAT_R32_UINT, 4, rgba);
            case RG8I:
                return color(f, VK_FORMAT_R8G8_SINT, 2, rgba);
            case RG8UI:
                return color(f, VK_FORMAT_R8G8_UINT, 2, rgba);
            case RG16I:
                return color(f, VK_FORMAT_R16G16_SINT, 4, rgba);
            case RG16UI:
                return color(f, VK_FORMAT_R16G16_UINT, 4, rgba);
            case RG32I:
                return color(f, VK_FORMAT_R32G32_SINT, 8, rgba);
            case RG32UI:
                return color(f, VK_FORMAT_R32G32_UINT, 8, rgba);
            case RGB8I:
                return color(f, VK_FORMAT_R8G8B8A8_SINT, 4, rgb, Convert.RGB8Int);
            case RGB8UI:
                return color(f, VK_FORMAT_R8G8B8A8_UINT, 4, rgb, Convert.RGB8Int);
            case RGB16I:
                return color(f, VK_FORMAT_R16G16B16A16_SINT, 8, rgb, Convert.RGB16Int);
            case RGB16UI:
                return color(f, VK_FORMAT_R16G16B16A16_UINT, 8, rgb, Convert.RGB16Int);
            case RGB32I:
                return color(f, VK_FORMAT_R32G32B32A32_SINT, 16, rgb, Convert.RGB32Int);
            case RGB32UI:
                return color(f, VK_FORMAT_R32G32B32A32_UINT, 16, rgb, Convert.RGB32Int);
            case RGBA8I:
                return color(f, VK_FORMAT_R8G8B8A8_SINT, 4, rgba);
            case RGBA8UI:
                return color(f, VK_FORMAT_R8G8B8A8_UINT, 4, rgba);
            case RGBA16I:
                return color(f, VK_FORMAT_R16G16B16A16_SINT, 8, rgba);
            case RGBA16UI:
                return color(f, VK_FORMAT_R16G16B16A16_UINT, 8, rgba);
            case RGBA32I:
                return color(f, VK_FORMAT_R32G32B32A32_SINT, 16, rgba);
            case RGBA32UI:
                return color(f, VK_FORMAT_R32G32B32A32_UINT, 16, rgba);
            case R8:
                return color(f, VK_FORMAT_R8_UNORM, 1, rgba);
            case RG8:
                return color(f, VK_FORMAT_R8G8_UNORM, 2, rgba);
            case R16:
                return color(f, VK_FORMAT_R16_UNORM, 2, rgba);
            case RG16:
                return color(f, VK_FORMAT_R16G16_UNORM, 4, rgba);
            case RGB16:
                return color(f, VK_FORMAT_R16G16B16A16_UNORM, 8, rgb, Convert.RGB16Norm);
            case RGBA16:
                return color(f, VK_FORMAT_R16G16B16A16_UNORM, 8, rgba);
            case EAC_R11:
                return color(f, VK_FORMAT_EAC_R11_UNORM_BLOCK, 8, rgba);
            case SIGNED_EAC_R11:
                return color(f, VK_FORMAT_EAC_R11_SNORM_BLOCK, 8, rgba);
            case EAC_RG11:
                return color(f, VK_FORMAT_EAC_R11G11_UNORM_BLOCK, 16, rgba);
            case SIGNED_EAC_RG11:
                return color(f, VK_FORMAT_EAC_R11G11_SNORM_BLOCK, 16, rgba);
            case ASTC_4x4:
                return color(f, srgb, VK_FORMAT_ASTC_4x4_UNORM_BLOCK, VK_FORMAT_ASTC_4x4_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_5x4:
                return color(f, srgb, VK_FORMAT_ASTC_5x4_UNORM_BLOCK, VK_FORMAT_ASTC_5x4_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_5x5:
                return color(f, srgb, VK_FORMAT_ASTC_5x5_UNORM_BLOCK, VK_FORMAT_ASTC_5x5_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_6x5:
                return color(f, srgb, VK_FORMAT_ASTC_6x5_UNORM_BLOCK, VK_FORMAT_ASTC_6x5_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_6x6:
                return color(f, srgb, VK_FORMAT_ASTC_6x6_UNORM_BLOCK, VK_FORMAT_ASTC_6x6_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_8x5:
                return color(f, srgb, VK_FORMAT_ASTC_8x5_UNORM_BLOCK, VK_FORMAT_ASTC_8x5_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_8x6:
                return color(f, srgb, VK_FORMAT_ASTC_8x6_UNORM_BLOCK, VK_FORMAT_ASTC_8x6_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_8x8:
                return color(f, srgb, VK_FORMAT_ASTC_8x8_UNORM_BLOCK, VK_FORMAT_ASTC_8x8_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_10x5:
                return color(f, srgb, VK_FORMAT_ASTC_10x5_UNORM_BLOCK, VK_FORMAT_ASTC_10x5_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_10x6:
                return color(f, srgb, VK_FORMAT_ASTC_10x6_UNORM_BLOCK, VK_FORMAT_ASTC_10x6_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_10x8:
                return color(f, srgb, VK_FORMAT_ASTC_10x8_UNORM_BLOCK, VK_FORMAT_ASTC_10x8_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_10x10:
                return color(f, srgb, VK_FORMAT_ASTC_10x10_UNORM_BLOCK, VK_FORMAT_ASTC_10x10_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_12x10:
                return color(f, srgb, VK_FORMAT_ASTC_12x10_UNORM_BLOCK, VK_FORMAT_ASTC_12x10_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            case ASTC_12x12:
                return color(f, srgb, VK_FORMAT_ASTC_12x12_UNORM_BLOCK, VK_FORMAT_ASTC_12x12_SRGB_BLOCK, 16, rgba,
                        Convert.None);
            default:
                return null;
        }
    }

    /**
     * @param channel 0 to 3 for red, green, blue and alpha
     * @return the VkComponentSwizzle that gives shaders the same result as OpenGL
     */
    int swizzle(int channel) {
        switch (swizzle) {
            case OpaqueAlpha:
                return channel == 3 ? VK_COMPONENT_SWIZZLE_ONE : VK_COMPONENT_SWIZZLE_IDENTITY;
            case Luminance:
                return channel == 3 ? VK_COMPONENT_SWIZZLE_ONE : VK_COMPONENT_SWIZZLE_R;
            case LuminanceAlpha:
                return channel == 3 ? VK_COMPONENT_SWIZZLE_G : VK_COMPONENT_SWIZZLE_R;
            case Alpha:
                return channel == 3 ? VK_COMPONENT_SWIZZLE_R : VK_COMPONENT_SWIZZLE_ZERO;
            case Depth:
                return channel == 0 ? VK_COMPONENT_SWIZZLE_R
                        : channel == 3 ? VK_COMPONENT_SWIZZLE_ONE : VK_COMPONENT_SWIZZLE_ZERO;
            default:
                return VK_COMPONENT_SWIZZLE_IDENTITY;
        }
    }

    private long blocks(int width, int height, int depth) {
        int columns = (width + source.getBlockWidth() - 1) / source.getBlockWidth();
        int rows = (height + source.getBlockHeight() - 1) / source.getBlockHeight();
        return (long) columns * rows * depth;
    }

    /** @return the size in bytes of the engine's data for one level of one layer */
    long sourceSize(int width, int height, int depth) {
        return blocks(width, height, depth) * sourceBytesPerBlock;
    }

    /** @return the size in bytes after conversion */
    long uploadSize(int width, int height, int depth) {
        return blocks(width, height, depth) * bytesPerBlock;
    }

    /** @return true if image data can be copied into this format */
    boolean isUploadable() {
        return !isDepth() || source == Format.Depth32F && format == VK_FORMAT_D32_SFLOAT
                || source == Format.Depth16 && format == VK_FORMAT_D16_UNORM;
    }

    /**
     * Copies pixels to upload memory, converting them if necessary.
     *
     * @param data the engine's data
     * @param offset the offset of the first byte to read
     * @param dst the destination address
     */
    void write(ByteBuffer data, int offset, int width, int height, int depth, long dst) {
        if (convert == Convert.None) {
            MemoryUtil.memCopy(MemoryUtil.memAddress(data, offset), dst, sourceSize(width, height, depth));
            return;
        }
        long src = MemoryUtil.memAddress(data, offset);
        long count = blocks(width, height, depth);
        for (long i = 0; i < count; i++, src += sourceBytesPerBlock, dst += bytesPerBlock) {
            switch (convert) {
                case RGB8:
                    put(dst, b(src), b(src + 1), b(src + 2), 255);
                    break;
                case BGR8:
                    put(dst, b(src + 2), b(src + 1), b(src), 255);
                    break;
                case ABGR8:
                    put(dst, b(src + 3), b(src + 2), b(src + 1), b(src));
                    break;
                case ARGB8:
                    put(dst, b(src + 1), b(src + 2), b(src + 3), b(src));
                    break;
                case Luminance8:
                    put(dst, b(src), b(src), b(src), 255);
                    break;
                case Luminance8Alpha8:
                    put(dst, b(src), b(src), b(src), b(src + 1));
                    break;
                case RGB565: {
                    int v = MemoryUtil.memGetShort(src) & 0xffff;
                    put(dst, expand5(v >> 11), expand6(v >> 5), expand5(v), 255);
                    break;
                }
                case RGB5A1: {
                    int v = MemoryUtil.memGetShort(src) & 0xffff;
                    put(dst, expand5(v >> 11), expand5(v >> 6), expand5(v >> 1), (v & 1) * 255);
                    break;
                }
                case RGB8Int:
                    put(dst, b(src), b(src + 1), b(src + 2), 1);
                    break;
                case RGB16Float:
                case RGB16Int:
                case RGB16Norm:
                    MemoryUtil.memPutInt(dst, MemoryUtil.memGetInt(src));
                    MemoryUtil.memPutShort(dst + 4, MemoryUtil.memGetShort(src + 4));
                    MemoryUtil.memPutShort(dst + 6, (short) (convert == Convert.RGB16Float ? 0x3c00
                            : convert == Convert.RGB16Norm ? 0xffff : 1));
                    break;
                case RGB32Float:
                case RGB32Int:
                    MemoryUtil.memPutLong(dst, MemoryUtil.memGetLong(src));
                    MemoryUtil.memPutInt(dst + 8, MemoryUtil.memGetInt(src + 8));
                    MemoryUtil.memPutInt(dst + 12, convert == Convert.RGB32Float
                            ? Float.floatToRawIntBits(1f) : 1);
                    break;
                case HalfToPackedFloat:
                    MemoryUtil.memPutInt(dst, packFloat(half(src), half(src + 2), half(src + 4)));
                    break;
                case HalfToSharedExponent:
                    MemoryUtil.memPutInt(dst, packSharedExponent(half(src), half(src + 2), half(src + 4)));
                    break;
                default:
                    throw new AssertionError(convert);
            }
        }
    }

    private static int b(long address) {
        return MemoryUtil.memGetByte(address) & 0xff;
    }

    private static float half(long address) {
        return FastMath.convertHalfToFloat(MemoryUtil.memGetShort(address));
    }

    private static int expand5(int v) {
        v &= 31;
        return v << 3 | v >> 2;
    }

    private static int expand6(int v) {
        v &= 63;
        return v << 2 | v >> 4;
    }

    private static void put(long dst, int r, int g, int b, int a) {
        MemoryUtil.memPutInt(dst, r | g << 8 | b << 16 | a << 24);
    }

    static int packFloat(float r, float g, float b) {
        return smallFloat(r, 6) | smallFloat(g, 6) << 11 | smallFloat(b, 5) << 22;
    }

    /** Converts to an unsigned float with a 5-bit exponent. */
    private static int smallFloat(float value, int mantissaBits) {
        int max = (30 << mantissaBits) | (1 << mantissaBits) - 1;
        if (!(value > 0f)) {
            return 0;
        }
        if (Float.isInfinite(value)) {
            return 31 << mantissaBits;
        }
        int bits = Float.floatToRawIntBits(value);
        int exponent = (bits >>> 23) - 127 + 15;
        int mantissa = bits & 0x7fffff;
        if (exponent <= 0) {
            return Math.min(Math.round(value * (1 << 14 + mantissaBits)), max);
        }
        int result = (exponent << mantissaBits) + (mantissa + (1 << 22 - mantissaBits) >> 23 - mantissaBits);
        return Math.min(result, max);
    }

    static int packSharedExponent(float r, float g, float b) {
        final float limit = 65408f;
        r = r > 0f ? Math.min(r, limit) : 0f;
        g = g > 0f ? Math.min(g, limit) : 0f;
        b = b > 0f ? Math.min(b, limit) : 0f;
        float max = Math.max(r, Math.max(g, b));
        if (max == 0f) {
            return 0;
        }
        int exponent = Math.max(-16, Math.getExponent(max)) + 16;
        double scale = Math.pow(2, exponent - 15 - 9);
        if ((int) Math.floor(max / scale + 0.5) == 512) {
            scale *= 2;
            exponent++;
        }
        int ri = (int) Math.floor(r / scale + 0.5);
        int gi = (int) Math.floor(g / scale + 0.5);
        int bi = (int) Math.floor(b / scale + 0.5);
        return ri | gi << 9 | bi << 18 | exponent << 27;
    }
}
