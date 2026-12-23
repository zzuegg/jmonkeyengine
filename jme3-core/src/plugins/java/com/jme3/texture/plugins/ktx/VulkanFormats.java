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

/**
 * Finds the image format of a Vulkan format, which is how KTX2 files name them.
 */
final class VulkanFormats {

    static final int R8_UNORM = 9;
    static final int R8_SRGB = 15;
    static final int RG8_UNORM = 16;
    static final int RG8_SRGB = 22;
    private static final int ASTC_FIRST = 157;
    private static final int ASTC_LAST = 184;
    private static final Format[] ASTC = {
        Format.ASTC_4x4, Format.ASTC_5x4, Format.ASTC_5x5, Format.ASTC_6x5, Format.ASTC_6x6, Format.ASTC_8x5,
        Format.ASTC_8x6, Format.ASTC_8x8, Format.ASTC_10x5, Format.ASTC_10x6, Format.ASTC_10x8,
        Format.ASTC_10x10, Format.ASTC_12x10, Format.ASTC_12x12};

    private VulkanFormats() {
    }

    /**
     * Tells whether a format has sRGB colors.
     */
    static boolean isSrgb(int vkFormat) {
        switch (vkFormat) {
            case 15: // R8_SRGB
            case 22: // R8G8_SRGB
            case 29: // R8G8B8_SRGB
            case 36: // B8G8R8_SRGB
            case 43: // R8G8B8A8_SRGB
            case 50: // B8G8R8A8_SRGB
            case 132: // BC1_RGB_SRGB
            case 134: // BC1_RGBA_SRGB
            case 136: // BC2_SRGB
            case 138: // BC3_SRGB
            case 146: // BC7_SRGB
            case 148: // ETC2_R8G8B8_SRGB
            case 150: // ETC2_R8G8B8A1_SRGB
            case 152: // ETC2_R8G8B8A8_SRGB
                return true;
            default:
                return vkFormat >= ASTC_FIRST && vkFormat <= ASTC_LAST && (vkFormat - ASTC_FIRST) % 2 == 1;
        }
    }

    /**
     * Returns the image format, or null if there is none.
     */
    static Format getFormat(int vkFormat) {
        if (vkFormat >= ASTC_FIRST && vkFormat <= ASTC_LAST) {
            return ASTC[(vkFormat - ASTC_FIRST) / 2];
        }
        switch (vkFormat) {
            case 4: // R5G6B5_UNORM_PACK16
                return Format.RGB565;
            case 6: // R5G5B5A1_UNORM_PACK16
                return Format.RGB5A1;
            case R8_UNORM:
            case R8_SRGB:
                return Format.R8;
            case 13: // R8_UINT
                return Format.R8UI;
            case 14: // R8_SINT
                return Format.R8I;
            case RG8_UNORM:
            case RG8_SRGB:
                return Format.RG8;
            case 20: // R8G8_UINT
                return Format.RG8UI;
            case 21: // R8G8_SINT
                return Format.RG8I;
            case 23: // R8G8B8_UNORM
            case 29: // R8G8B8_SRGB
                return Format.RGB8;
            case 27: // R8G8B8_UINT
                return Format.RGB8UI;
            case 28: // R8G8B8_SINT
                return Format.RGB8I;
            case 30: // B8G8R8_UNORM
            case 36: // B8G8R8_SRGB
                return Format.BGR8;
            case 37: // R8G8B8A8_UNORM
            case 43: // R8G8B8A8_SRGB
                return Format.RGBA8;
            case 41: // R8G8B8A8_UINT
                return Format.RGBA8UI;
            case 42: // R8G8B8A8_SINT
                return Format.RGBA8I;
            case 44: // B8G8R8A8_UNORM
            case 50: // B8G8R8A8_SRGB
                return Format.BGRA8;
            case 64: // A2B10G10R10_UNORM_PACK32
                return Format.RGB10A2;
            case 70: // R16_UNORM
                return Format.R16;
            case 74: // R16_UINT
                return Format.R16UI;
            case 75: // R16_SINT
                return Format.R16I;
            case 76: // R16_SFLOAT
                return Format.R16F;
            case 77: // R16G16_UNORM
                return Format.RG16;
            case 81: // R16G16_UINT
                return Format.RG16UI;
            case 82: // R16G16_SINT
                return Format.RG16I;
            case 83: // R16G16_SFLOAT
                return Format.RG16F;
            case 84: // R16G16B16_UNORM
                return Format.RGB16;
            case 88: // R16G16B16_UINT
                return Format.RGB16UI;
            case 89: // R16G16B16_SINT
                return Format.RGB16I;
            case 90: // R16G16B16_SFLOAT
                return Format.RGB16F;
            case 91: // R16G16B16A16_UNORM
                return Format.RGBA16;
            case 95: // R16G16B16A16_UINT
                return Format.RGBA16UI;
            case 96: // R16G16B16A16_SINT
                return Format.RGBA16I;
            case 97: // R16G16B16A16_SFLOAT
                return Format.RGBA16F;
            case 98: // R32_UINT
                return Format.R32UI;
            case 99: // R32_SINT
                return Format.R32I;
            case 100: // R32_SFLOAT
                return Format.R32F;
            case 101: // R32G32_UINT
                return Format.RG32UI;
            case 102: // R32G32_SINT
                return Format.RG32I;
            case 103: // R32G32_SFLOAT
                return Format.RG32F;
            case 104: // R32G32B32_UINT
                return Format.RGB32UI;
            case 105: // R32G32B32_SINT
                return Format.RGB32I;
            case 106: // R32G32B32_SFLOAT
                return Format.RGB32F;
            case 107: // R32G32B32A32_UINT
                return Format.RGBA32UI;
            case 108: // R32G32B32A32_SINT
                return Format.RGBA32I;
            case 109: // R32G32B32A32_SFLOAT
                return Format.RGBA32F;
            case 122: // B10G11R11_UFLOAT_PACK32
                return Format.RGB111110F;
            case 123: // E5B9G9R9_UFLOAT_PACK32
                return Format.RGB9E5;
            case 124: // D16_UNORM
                return Format.Depth16;
            case 126: // D32_SFLOAT
                return Format.Depth32F;
            case 131: // BC1_RGB_UNORM
            case 132: // BC1_RGB_SRGB
                return Format.DXT1;
            case 133: // BC1_RGBA_UNORM
            case 134: // BC1_RGBA_SRGB
                return Format.DXT1A;
            case 135: // BC2_UNORM
            case 136: // BC2_SRGB
                return Format.DXT3;
            case 137: // BC3_UNORM
            case 138: // BC3_SRGB
                return Format.DXT5;
            case 139: // BC4_UNORM
                return Format.RGTC1;
            case 140: // BC4_SNORM
                return Format.SIGNED_RGTC1;
            case 141: // BC5_UNORM
                return Format.RGTC2;
            case 142: // BC5_SNORM
                return Format.SIGNED_RGTC2;
            case 143: // BC6H_UFLOAT
                return Format.BC6H_UF16;
            case 144: // BC6H_SFLOAT
                return Format.BC6H_SF16;
            case 145: // BC7_UNORM
            case 146: // BC7_SRGB, which is marked by the color space
                return Format.BC7_UNORM;
            case 147: // ETC2_R8G8B8_UNORM
            case 148: // ETC2_R8G8B8_SRGB
                return Format.ETC1;
            case 149: // ETC2_R8G8B8A1_UNORM
            case 150: // ETC2_R8G8B8A1_SRGB
                return Format.ETC2_ALPHA1;
            case 151: // ETC2_R8G8B8A8_UNORM
            case 152: // ETC2_R8G8B8A8_SRGB
                return Format.ETC2;
            case 153: // EAC_R11_UNORM
                return Format.EAC_R11;
            case 154: // EAC_R11_SNORM
                return Format.SIGNED_EAC_R11;
            case 155: // EAC_R11G11_UNORM
                return Format.EAC_RG11;
            case 156: // EAC_R11G11_SNORM
                return Format.SIGNED_EAC_RG11;
            default:
                return null;
        }
    }
}
