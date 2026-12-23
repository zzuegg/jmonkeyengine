/*
 * Copyright (c) 2009-2024 jMonkeyEngine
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
package com.jme3.renderer.opengl;

import com.jme3.renderer.Caps;
import com.jme3.renderer.RendererException;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.EnumSet;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Internal utility class used by {@link GLRenderer} to manage textures.
 * 
 * @author Kirill Vainer
 */
public final class TextureUtil {

    private static final int PACKED_PIXEL_BUFFER_SIZE = 32 * 1024 * 1024;

    private static final Logger logger = Logger.getLogger(TextureUtil.class.getName());

    private final GL gl;
    private final GL2 gl2;
    private final GLExt glext;
    private GLImageFormat[][] formats;
    private boolean supportUnpackRowLength;
    private boolean opengles;
    private ByteBuffer packedPixelBuffer;
    
    /**
     * Tests whether {@link com.jme3.renderer.Renderer#setTextureLodBias(float)} changes a texture.
     *
     * @param texture the texture, with an image
     * @return false for cube maps, for three-dimensional textures, and for images that the
     *     video hardware has drawn
     */
    public static boolean takesLodBias(Texture texture) {
        Texture.Type type = texture.getType();
        if (type != Texture.Type.TwoDimensional && type != Texture.Type.TwoDimensionalArray) {
            return false;
        }
        List<ByteBuffer> data = texture.getImage().getData();
        return data != null && !data.isEmpty() && data.get(0) != null;
    }

    public TextureUtil(GL gl, GL2 gl2, GLExt glext) {
        this.gl = gl;
        this.gl2 = gl2;
        this.glext = glext;
    }
    
    public void initialize(EnumSet<Caps> caps) {
        supportUnpackRowLength = caps.contains(Caps.UnpackRowLength);
        opengles = caps.contains(Caps.OpenGLES20);
        this.formats = GLImageFormats.getFormatsForCaps(caps);
        if (logger.isLoggable(Level.FINE)) {
            StringBuilder sb = new StringBuilder();
            sb.append("Supported texture formats: \n");
            for (int i = 0; i < Format.values().length; i++) {
                Format format = Format.values()[i];
                if (formats[0][i] != null) {
                    boolean srgb = formats[1][i] != null;
                    sb.append("\t").append(format.toString());
                    sb.append(" (Linear");
                    if (srgb) sb.append("/sRGB");
                    sb.append(")\n");
                }
            }
            logger.log(Level.FINE, sb.toString());
        }
    }

    public GLImageFormat getImageFormat(Format fmt, boolean isSrgb) {
        if (isSrgb) {
            return formats[1][fmt.ordinal()];
        } else {
            return formats[0][fmt.ordinal()];
        }
    }

    public GLImageFormat getImageFormatWithError(Format fmt, boolean isSrgb) {
        //if the passed format is one kind of depth there is no point in getting the srgb format;
        isSrgb = isSrgb && !fmt.isDepthFormat();
        GLImageFormat glFmt = getImageFormat(fmt, isSrgb);
        if (glFmt == null && isSrgb) {
            glFmt = getImageFormat(fmt, false);               
            logger.log(Level.WARNING, "No sRGB format available for ''{0}''. Falling back to linear.", fmt);
        }
        if (glFmt == null) { 
            throw new RendererException("Image format '" + fmt + "' is unsupported by the video hardware.");
        }
        return glFmt;
    }
    
    private void setupTextureSwizzle(int target, Format format) {
        // Swizzle state belongs to the cubemap, not to an individual image face.
        // OpenGL defines the six face enums contiguously (0x8515 through 0x851A).
        if (target >= GL.GL_TEXTURE_CUBE_MAP_POSITIVE_X
                && target <= GL.GL_TEXTURE_CUBE_MAP_NEGATIVE_Z) {
            target = GL.GL_TEXTURE_CUBE_MAP;
        }
        // Needed for OpenGL 3.3 to support luminance / alpha formats
        switch (format) {
            case Alpha8:
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_R, GL.GL_ZERO);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_G, GL.GL_ZERO);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_B, GL.GL_ZERO);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_A, GL.GL_RED);
                break;
            case Luminance8:
            case Luminance16F:
            case Luminance32F:
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_R, GL.GL_RED);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_G, GL.GL_RED);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_B, GL.GL_RED);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_A, GL.GL_ONE);
                break;
            case Luminance8Alpha8:
            case Luminance16FAlpha16F:
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_R, GL.GL_RED);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_G, GL.GL_RED);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_B, GL.GL_RED);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_A, GL.GL_GREEN);
                break;
            case RGB8:
            case RGB565:
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_R, GL.GL_RED);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_G, GL.GL_GREEN);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_B, GL.GL_BLUE);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_A, GL.GL_ONE);
                break;
            case BGR8:
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_R, GL.GL_BLUE);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_G, GL.GL_GREEN);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_B, GL.GL_RED);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_A, GL.GL_ONE);
                break;
            case ARGB8:
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_R, GL.GL_GREEN);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_G, GL.GL_BLUE);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_B, GL.GL_ALPHA);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_A, GL.GL_RED);
                break;
            case BGRA8:
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_R, GL.GL_BLUE);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_G, GL.GL_GREEN);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_B, GL.GL_RED);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_A, GL.GL_ALPHA);
                break;
            case ABGR8:
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_R, GL.GL_ALPHA);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_G, GL.GL_BLUE);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_B, GL.GL_GREEN);
                gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_A, GL.GL_RED);
                break;
            default:
                throw new UnsupportedOperationException();
        }
    }
    
    /**
     * Lets the GPU create the mipmaps of the bound texture.
     */
    void generateMipmaps(GLFbo glfbo, int target, Format format, boolean srgb) {
        GLImageFormat glFormat = getImageFormat(format, srgb);
        // ANGLE takes single pixels instead of averages if the texture has a swizzle,
        // which makes the texture flicker in the distance.
        boolean hideSwizzle = opengles && glFormat != null && glFormat.swizzleRequired;
        if (hideSwizzle) {
            gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_R, GL.GL_RED);
            gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_G, GL.GL_GREEN);
            gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_B, GL.GL_BLUE);
            gl.glTexParameteri(target, GL3.GL_TEXTURE_SWIZZLE_A, GL.GL_ALPHA);
        }
        glfbo.glGenerateMipmapEXT(target);
        if (hideSwizzle) {
            setupTextureSwizzle(target, format);
        }
    }

    /** Whether the pixels have to be converted to RGBA8, because the driver doesn't accept them. */
    private static boolean requiresExpansion(Format format, GLImageFormat glFormat) {
        if (glFormat.format != GL.GL_RGBA || glFormat.dataType != GL.GL_UNSIGNED_BYTE) {
            return false;
        }
        switch (format) {
            case RGB8:
            case BGR8:
            case RGB565:
            case RGB5A1:
            case Luminance8:
            case Luminance8Alpha8:
                return true;
            default:
                return false;
        }
    }

    private ByteBuffer expandPixels(ByteBuffer data, Format format, int pixelCount) {
        return expandPixels(data, format, pixelCount, 1, pixelCount);
    }

    private ByteBuffer expandPixels(ByteBuffer data, Format format, int width, int height, int rowLength) {
        ByteBuffer source = data.duplicate();
        int bytesPerPixel = format.getBitsPerPixel() / 8;
        long sourcePixels = width == 0 || height == 0 ? 0 : (long) (height - 1) * rowLength + width;
        if (width < 0 || height < 0 || rowLength < width || sourcePixels > source.remaining() / bytesPerPixel) {
            throw new IllegalArgumentException("Image data is too small for the requested dimensions");
        }
        int requiredBytes = Math.multiplyExact(Math.multiplyExact(width, height), 4);
        if (packedPixelBuffer == null) {
            packedPixelBuffer = BufferUtils.createByteBuffer(PACKED_PIXEL_BUFFER_SIZE);
        }
        // Keep a fixed scratch allocation; unusually large uploads must not enlarge it permanently.
        ByteBuffer expanded = requiredBytes <= PACKED_PIXEL_BUFFER_SIZE
                ? packedPixelBuffer : BufferUtils.createByteBuffer(requiredBytes);
        try {
            // Client-memory pixels have been consumed when the preceding GL upload returns.
            expanded.clear();
            int start = source.position();
            // Copying through small arrays is much faster than reading single bytes from the buffers.
            int chunk = Math.min(width, 1024);
            byte[] in = new byte[chunk * bytesPerPixel];
            byte[] out = new byte[chunk * 4];
            for (int row = 0; row < height && width != 0; row++) {
                source.position(start + Math.multiplyExact(Math.multiplyExact(row, rowLength), bytesPerPixel));
                for (int column = 0; column < width; column += chunk) {
                    int count = Math.min(chunk, width - column);
                    source.get(in, 0, count * bytesPerPixel);
                    expandPixels(in, out, count, format);
                    expanded.put(out, 0, count * 4);
                }
            }
            expanded.flip();
            return expanded;
        } catch (RuntimeException | Error exception) {
            releasePackedPixels(expanded);
            throw exception;
        }
    }

    /**
     * Converts pixels to RGBA8 and keeps the encoded sRGB values, because the texture
     * linearizes them when it is sampled. The order of BGR8 stays as it is and is
     * corrected by the swizzle of the texture.
     */
    private static void expandPixels(byte[] in, byte[] out, int count, Format format) {
        switch (format) {
            case RGB8:
            case BGR8:
                for (int i = 0, o = 0; o < count * 4; i += 3, o += 4) {
                    out[o] = in[i];
                    out[o + 1] = in[i + 1];
                    out[o + 2] = in[i + 2];
                    out[o + 3] = (byte) 255;
                }
                break;
            case Luminance8:
                for (int i = 0, o = 0; i < count; i++, o += 4) {
                    out[o] = in[i];
                    out[o + 1] = in[i];
                    out[o + 2] = in[i];
                    out[o + 3] = (byte) 255;
                }
                break;
            case Luminance8Alpha8:
                for (int i = 0, o = 0; o < count * 4; i += 2, o += 4) {
                    out[o] = in[i];
                    out[o + 1] = in[i];
                    out[o + 2] = in[i];
                    out[o + 3] = in[i + 1];
                }
                break;
            case RGB565:
            case RGB5A1:
                boolean hasAlpha = format == Format.RGB5A1;
                // GL reads packed shorts in native byte order, regardless of the ByteBuffer's byte-order metadata.
                int high = ByteOrder.nativeOrder() == ByteOrder.BIG_ENDIAN ? 0 : 1;
                for (int i = 0, o = 0; o < count * 4; i += 2, o += 4) {
                    int pixel = (in[i + high] & 0xff) << 8 | (in[i + 1 - high] & 0xff);
                    int red = pixel >> 11;
                    int green = hasAlpha ? (pixel >> 6) & 0x1f : (pixel >> 5) & 0x3f;
                    int blue = hasAlpha ? (pixel >> 1) & 0x1f : pixel & 0x1f;
                    out[o] = (byte) ((red * 255 + 15) / 31);
                    out[o + 1] = (byte) ((green * 255 + (hasAlpha ? 15 : 31)) / (hasAlpha ? 31 : 63));
                    out[o + 2] = (byte) ((blue * 255 + 15) / 31);
                    out[o + 3] = (byte) (hasAlpha ? (pixel & 1) * 255 : 255);
                }
                break;
            default:
                throw new UnsupportedOperationException("Can't expand " + format);
        }
    }

    private void releasePackedPixels(ByteBuffer buffer) {
        if (buffer != null && buffer != packedPixelBuffer) {
            BufferUtils.destroyDirectBuffer(buffer);
        }
    }

    /** Releases the owned CPU conversion scratch buffer; repeated calls are safe. */
    void cleanup() {
        ByteBuffer buffer = packedPixelBuffer;
        packedPixelBuffer = null;
        if (buffer != null) {
            BufferUtils.destroyDirectBuffer(buffer);
        }
    }

    private void uploadTextureLevel(GLImageFormat format, int target, int level, int slice, int sliceCount, int width, int height, int depth, int samples, ByteBuffer data) {
        if (format.compressed && data != null) {
            if (target == GL2.GL_TEXTURE_3D) {
                // For 3D textures, we upload the entire mipmap level.
                gl2.glCompressedTexImage3D(target,
                                            level,
                                            format.internalFormat,
                                            width,
                                            height,
                                            depth,
                                            0,
                                            data);
            } else if (target == GLExt.GL_TEXTURE_2D_ARRAY_EXT) {
                // For texture arrays, only upload 1 slice at a time.
                // zoffset specifies slice index, and depth is 1 to indicate
                // a single texture in the array.
                gl2.glCompressedTexSubImage3D(target,
                                              level,
                                              0,
                                              0,
                                              slice,
                                              width,
                                              height,
                                              1,
                                              format.internalFormat,
                                              data);
            } else {
                // Cubemaps also use 2D upload.
                gl2.glCompressedTexImage2D(target,
                                           level,
                                           format.internalFormat,
                                           width,
                                           height,
                                           0,
                                           data);
            }
        } else {
            // (Non-compressed OR allocating texture storage for FBO)
            if (target == GL2.GL_TEXTURE_3D) {
                gl2.glTexImage3D(target,
                                 level,
                                 format.internalFormat,
                                 width,
                                 height,
                                 depth,
                                 0,
                                 format.format,
                                 format.dataType,
                                 data);
            } else if (target == GLExt.GL_TEXTURE_2D_ARRAY_EXT) {
                if (slice == -1) {
                    // Allocate texture storage (data is NULL)
                    gl2.glTexImage3D(target,
                                     level,
                                     format.internalFormat,
                                     width,
                                     height,
                                     sliceCount, //# of slices
                                     0,
                                     format.format,
                                     format.dataType,
                                     data);
                } else {
                    // For texture arrays, only upload 1 slice at a time.
                    // zoffset specifies slice index, and depth is 1 to indicate
                    // a single texture in the array.
                    gl2.glTexSubImage3D(target,
                                        level,          // level
                                        0,              // xoffset
                                        0,              // yoffset
                                        slice,          // zoffset
                                        width,          // width
                                        height,         // height
                                        1,              // depth
                                        format.format,
                                        format.dataType,
                                        data);
                }
            } else {
                // 2D multisampled image.
                if (samples > 1) {
                    glext.glTexImage2DMultisample(target,
                                                  samples,
                                                  format.internalFormat,
                                                  width,
                                                  height,
                                                  true);
                } else {
                    // Regular 2D image
                    gl.glTexImage2D(target,
                                    level,
                                    format.internalFormat,
                                    width,
                                    height,
                                    0,
                                    format.format,
                                    format.dataType,
                                    data);
                }
            }
        }
    }

    /**
     * Tells whether the storage of a texture array is created together with its
     * content. OpenGL ES and most compressed formats of desktop OpenGL cannot
     * create empty compressed storage with glTexImage3D.
     *
     * @param image the image of the texture array (not null)
     * @return true if all slices are uploaded by the call that creates the storage
     */
    static boolean isArrayUploadedWithStorage(Image image) {
        return image.getFormat().isCompressed() && !image.getData().isEmpty()
                && !image.getData().contains(null);
    }

    private void uploadCompressedArray(Image image, int target, GLImageFormat format, int endLevel) {
        List<ByteBuffer> slices = image.getData();
        int[] mipSizes = image.getMipMapSizes();
        if (mipSizes == null) {
            mipSizes = new int[]{slices.get(0).capacity()};
        }
        // The levels get smaller, so the buffer of the first one fits all of them.
        int firstLevel = image.getFirstLevel();
        ByteBuffer level = BufferUtils.createByteBuffer(Math.multiplyExact(mipSizes[firstLevel], slices.size()));
        try {
            int pos = 0;
            for (int i = firstLevel; i < Math.min(mipSizes.length, endLevel); i++) {
                level.clear();
                for (ByteBuffer slice : slices) {
                    ByteBuffer source = slice.duplicate();
                    source.clear();
                    source.position(pos);
                    source.limit(pos + mipSizes[i]);
                    level.put(source);
                }
                level.flip();
                gl2.glCompressedTexImage3D(target, i, format.internalFormat,
                        Math.max(1, image.getWidth() >> i), Math.max(1, image.getHeight() >> i),
                        slices.size(), 0, level);
                pos += mipSizes[i];
            }
        } finally {
            BufferUtils.destroyDirectBuffer(level);
        }
    }

    public void uploadTexture(Image image,
                              int target,
                              int index,
                              boolean linearizeSrgb) {
        uploadTexture(image, target, index, linearizeSrgb, Integer.MAX_VALUE);
    }

    /**
     * Uploads the mipmap levels from the first one in memory up to an end.
     *
     * @param endLevel the index after the last level to upload
     */
    void uploadTexture(Image image, int target, int index, boolean linearizeSrgb, int endLevel) {
        boolean getSrgbFormat = image.getColorSpace() == ColorSpace.sRGB && linearizeSrgb;
        Image.Format jmeFormat = image.getFormat();
        final GLImageFormat oglFormat = getImageFormatWithError(jmeFormat, getSrgbFormat);

        if (index == -1 && target == GLExt.GL_TEXTURE_2D_ARRAY_EXT && isArrayUploadedWithStorage(image)) {
            uploadCompressedArray(image, target, oglFormat, endLevel);
            return;
        }

        ByteBuffer data = null;
        int sliceCount = 1;
        
        if (index >= 0) {
            ByteBuffer source = image.getData(index);
            if (source != null) {
                data = source.duplicate();
                data.clear();
            }
        }
        
        if (image.getData() != null && image.getData().size() > 0) {
            sliceCount = image.getData().size();
        }

        int width = image.getWidth();
        int height = image.getHeight();
        int depth = image.getDepth();
        
        int[] mipSizes = image.getMipMapSizes();
        int pos = 0;
        // TODO: Remove unnecessary allocation
        if (mipSizes == null) {
            if (data != null) {
                mipSizes = new int[]{data.capacity()};
            } else {
                mipSizes = new int[]{width * height * jmeFormat.getBitsPerPixel() / 8};
            }
        }

        int samples = image.getMultiSamples();
        
        // For OGL3 core: setup texture swizzle.
        if (oglFormat.swizzleRequired) {
            setupTextureSwizzle(target, jmeFormat);
        }

        for (int i = image.getFirstLevel(); i < Math.min(mipSizes.length, endLevel); i++) {
            int mipWidth = Math.max(1, width >> i);
            int mipHeight = Math.max(1, height >> i);
            int mipDepth = Math.max(1, depth >> i);

            if (data != null) {
                data.position(pos);
                data.limit(pos + mipSizes[i]);
            }

            ByteBuffer expanded = null;
            try {
                if (data != null && requiresExpansion(jmeFormat, oglFormat)) {
                    int pixelCount = Math.multiplyExact(mipWidth, mipHeight);
                    if (target == GL2.GL_TEXTURE_3D) {
                        pixelCount = Math.multiplyExact(pixelCount, mipDepth);
                    }
                    expanded = expandPixels(data, jmeFormat, pixelCount);
                }
                uploadTextureLevel(oglFormat, target, i, index, sliceCount,
                        mipWidth, mipHeight, mipDepth, samples, expanded != null ? expanded : data);
            } finally {
                releasePackedPixels(expanded);
            }

            pos += mipSizes[i];
        }
    }

    /**
     * @deprecated Use uploadSubTexture(int target,  Image src, int index,int targetX, int targetY,int srcX,int srcY,  int areaWidth,int areaHeight, boolean linearizeSrgb) 
     */
    @Deprecated
    public void uploadSubTexture(Image image, int target, int index, int x, int y, boolean linearizeSrgb) {
        if (target != GL.GL_TEXTURE_2D || image.getDepth() > 1) {
            throw new UnsupportedOperationException("Updating non-2D texture is not supported");
        }
        
        if (image.getMipMapSizes() != null) {
            throw new UnsupportedOperationException("Updating mip-mapped images is not supported");
        }
        
        if (image.getMultiSamples() > 1) {
            throw new UnsupportedOperationException("Updating multisampled images is not supported");
        }
        
        Image.Format jmeFormat = image.getFormat();
        
        if (jmeFormat.isCompressed()) {
            throw new UnsupportedOperationException("Updating compressed images is not supported");
        } else if (jmeFormat.isDepthFormat()) {
            throw new UnsupportedOperationException("Updating depth images is not supported");
        }
        
        boolean getSrgbFormat = image.getColorSpace() == ColorSpace.sRGB && linearizeSrgb;
        final GLImageFormat oglFormat = getImageFormatWithError(jmeFormat, getSrgbFormat);
        
        ByteBuffer data = null;
        
        if (index >= 0) {
            ByteBuffer source = image.getData(index);
            if (source != null) {
                data = source.duplicate();
                data.clear();
            }
        }
        
        if (data == null) {
            throw new IndexOutOfBoundsException("The image index " + index + " is not valid for the given image");
        }

        data.position(0);
        data.limit(data.capacity());
        ByteBuffer expanded = null;
        try {
            if (requiresExpansion(jmeFormat, oglFormat)) {
                expanded = expandPixels(data, jmeFormat,
                        Math.multiplyExact(image.getWidth(), image.getHeight()));
            }
            gl.glTexSubImage2D(target, 0, x, y, image.getWidth(), image.getHeight(),
                    oglFormat.format, oglFormat.dataType, expanded != null ? expanded : data);
        } finally {
            releasePackedPixels(expanded);
        }
    }

    public void uploadSubTexture(int target, Image src, int index, int targetX, int targetY, int areaX, int areaY, int areaWidth, int areaHeight, boolean linearizeSrgb) {
        uploadSubTexture(target, src, index, targetX, targetY, areaX, areaY, areaWidth, areaHeight,
                linearizeSrgb, src.getColorSpace());
    }

    void uploadSubTexture(int target, Image src, int index, int targetX, int targetY,
            int areaX, int areaY, int areaWidth, int areaHeight,
            boolean linearizeSrgb, ColorSpace destinationColorSpace) {
        if (target != GL.GL_TEXTURE_2D || src.getDepth() > 1) {
            throw new UnsupportedOperationException("Updating non-2D texture is not supported");
        }

        if (src.getMipMapSizes() != null) {
            throw new UnsupportedOperationException("Updating mip-mapped images is not supported");
        }

        if (src.getMultiSamples() > 1) {
            throw new UnsupportedOperationException("Updating multisampled images is not supported");
        }

        Image.Format jmeFormat = src.getFormat();

        if (jmeFormat.isCompressed()) {
            throw new UnsupportedOperationException("Updating compressed images is not supported");
        } else if (jmeFormat.isDepthFormat()) {
            throw new UnsupportedOperationException("Updating depth images is not supported");
        }

        // The destination storage determines which pixel types GLES3 accepts, even when the
        // source has a different color space. This is a raw copy, without CPU gamma conversion.
        boolean getSrgbFormat = destinationColorSpace == ColorSpace.sRGB && linearizeSrgb;
        final GLImageFormat oglFormat = getImageFormatWithError(jmeFormat, getSrgbFormat);

        ByteBuffer data = src.getData(index);

        if (data == null) {
            throw new IndexOutOfBoundsException("The image index " + index + " is not valid for the given image");
        }

        data = data.duplicate();
        int bytesPerPixel = src.getFormat().getBitsPerPixel() / 8;
        if (requiresExpansion(jmeFormat, oglFormat)) {
            if (areaX < 0 || areaY < 0 || areaWidth < 0 || areaHeight < 0
                    || areaX > src.getWidth() - areaWidth || areaY > src.getHeight() - areaHeight) {
                throw new IllegalArgumentException("The requested region is outside the source image");
            }
            data.clear();
            if (areaWidth != 0 && areaHeight != 0) {
                int firstPixel = Math.addExact(Math.multiplyExact(areaY, src.getWidth()), areaX);
                data.position(Math.multiplyExact(firstPixel, bytesPerPixel));
            }
            ByteBuffer expanded = null;
            try {
                expanded = expandPixels(data, jmeFormat, areaWidth, areaHeight, src.getWidth());
                gl.glTexSubImage2D(target, 0, targetX, targetY, areaWidth, areaHeight,
                        oglFormat.format, oglFormat.dataType, expanded);
            } finally {
                releasePackedPixels(expanded);
            }
            return;
        }

        int srcWidth = src.getWidth();
        int skip = areaX;
        skip += areaY * srcWidth;
        skip *= bytesPerPixel;

        data.position(skip);

        boolean needsStride = srcWidth != areaWidth;

        if (needsStride && (!supportUnpackRowLength)) { // doesn't support stride, copy row by row (slower).
            for (int i = 0; i < areaHeight; i++) {
                data.position(skip + (srcWidth * bytesPerPixel * i));
                gl.glTexSubImage2D(target, 0, targetX, targetY + i, areaWidth, 1,
                        oglFormat.format, oglFormat.dataType, data);
            }
        } else {
            if (needsStride)
                gl.glPixelStorei(GL.GL_UNPACK_ROW_LENGTH, srcWidth);
            try {
                gl.glTexSubImage2D(target, 0, targetX, targetY, areaWidth, areaHeight,
                        oglFormat.format, oglFormat.dataType, data);
            } finally {
                if (needsStride)
                    gl.glPixelStorei(GL.GL_UNPACK_ROW_LENGTH, 0);
            }
        }

    }

}
