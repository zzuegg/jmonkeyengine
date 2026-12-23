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
package com.jme3.renderer.framegraph;

import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import java.util.Objects;

/**
 * Describes a texture that a frame graph should provide. Instances are immutable:
 * the {@code with} methods return a changed copy.
 */
public final class TextureDesc {

    private final Format format;
    private final float scale;
    private final int width;
    private final int height;
    private final boolean linearFilter;
    private final boolean repeat;
    private final boolean mipMaps;
    private final int samples;

    private TextureDesc(Format format, float scale, int width, int height, boolean linearFilter, boolean repeat,
            boolean mipMaps, int samples) {
        this.format = Objects.requireNonNull(format, "format");
        this.scale = scale;
        this.width = width;
        this.height = height;
        this.linearFilter = linearFilter;
        this.repeat = repeat;
        this.mipMaps = mipMaps;
        this.samples = samples;
    }

    /**
     * Describes a texture with the resolution the scene is rendered at.
     *
     * @param format the pixel format (not null)
     * @return a new description
     */
    public static TextureDesc screen(Format format) {
        return screen(format, 1f);
    }

    /**
     * Describes a texture whose size follows the resolution of the scene.
     *
     * @param format the pixel format (not null)
     * @param scale the size relative to the scene, such as 0.5 for half the width
     *     and height (greater than 0)
     * @return a new description
     */
    public static TextureDesc screen(Format format, float scale) {
        if (!(scale > 0f)) {
            throw new IllegalArgumentException("scale must be greater than 0: " + scale);
        }
        return new TextureDesc(format, scale, 0, 0, !format.isDepthFormat(), false, false, 1);
    }

    /**
     * Describes a texture with a fixed size.
     *
     * @param format the pixel format (not null)
     * @param width the width in pixels (at least 1)
     * @param height the height in pixels (at least 1)
     * @return a new description
     */
    public static TextureDesc fixed(Format format, int width, int height) {
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("size must be at least 1x1: " + width + "x" + height);
        }
        return new TextureDesc(format, 0f, width, height, !format.isDepthFormat(), false, false, 1);
    }

    public TextureDesc withFormat(Format format) {
        return new TextureDesc(format, scale, width, height, linearFilter, repeat, mipMaps, samples);
    }

    /**
     * Selects between bilinear filtering, the default for color textures, and
     * nearest filtering, the default for depth textures.
     *
     * @param linearFilter true for bilinear, false for nearest
     * @return a new description
     */
    public TextureDesc withLinearFilter(boolean linearFilter) {
        return new TextureDesc(format, scale, width, height, linearFilter, repeat, mipMaps, samples);
    }

    /**
     * Selects between repeating the texture and clamping to its edge, the default.
     *
     * @param repeat true to repeat, false to clamp
     * @return a new description
     */
    public TextureDesc withRepeat(boolean repeat) {
        return new TextureDesc(format, scale, width, height, linearFilter, repeat, mipMaps, samples);
    }

    /**
     * Sets whether the texture has smaller versions of itself. They are updated after
     * each pass that writes to the texture. Only for color textures with a linear filter.
     *
     * @param mipMaps true for mip maps (default is false)
     * @return a new description
     */
    public TextureDesc withMipMaps(boolean mipMaps) {
        if (mipMaps && format.isDepthFormat()) {
            throw new IllegalArgumentException("Depth textures have no mip maps");
        }
        return new TextureDesc(format, scale, width, height, linearFilter, repeat, mipMaps, samples);
    }

    /**
     * Sets how many samples each pixel has. Shaders read such a texture as
     * {@code sampler2DMS}, without filters or mip maps.
     *
     * @param samples the number of samples (at least 1, default 1)
     * @return a new description
     * @see FrameGraphBuilder#getSamples()
     */
    public TextureDesc withSamples(int samples) {
        if (samples < 1) {
            throw new IllegalArgumentException("samples must be at least 1: " + samples);
        }
        return new TextureDesc(format, scale, width, height, linearFilter, repeat, mipMaps, samples);
    }

    public Format getFormat() {
        return format;
    }

    public boolean isLinearFilter() {
        return linearFilter;
    }

    public boolean isRepeat() {
        return repeat;
    }

    public boolean hasMipMaps() {
        return mipMaps;
    }

    public int getSamples() {
        return samples;
    }

    /**
     * Turns a relative size into pixels.
     */
    TextureDesc resolve(int screenWidth, int screenHeight) {
        if (scale == 0f) {
            return this;
        }
        return new TextureDesc(format, 0f, Math.max(1, Math.round(screenWidth * scale)),
                Math.max(1, Math.round(screenHeight * scale)), linearFilter, repeat, mipMaps, samples);
    }

    /**
     * Returns the width in pixels, or 0 if the size follows the scene.
     *
     * @return the width in pixels
     */
    public int getWidth() {
        return width;
    }

    /**
     * Returns the height in pixels, or 0 if the size follows the scene.
     *
     * @return the height in pixels
     */
    public int getHeight() {
        return height;
    }

    void applySampler(Texture texture) {
        texture.setMinFilter(mipMaps ? Texture.MinFilter.Trilinear : linearFilter
                ? Texture.MinFilter.BilinearNoMipMaps : Texture.MinFilter.NearestNoMipMaps);
        texture.setMagFilter(linearFilter ? Texture.MagFilter.Bilinear : Texture.MagFilter.Nearest);
        texture.setWrap(repeat ? Texture.WrapMode.Repeat : Texture.WrapMode.EdgeClamp);
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof TextureDesc)) {
            return false;
        }
        TextureDesc d = (TextureDesc) o;
        return format == d.format && scale == d.scale && width == d.width && height == d.height
                && linearFilter == d.linearFilter && repeat == d.repeat && mipMaps == d.mipMaps
                && samples == d.samples;
    }

    @Override
    public int hashCode() {
        return Objects.hash(format, scale, width, height, linearFilter, repeat, mipMaps, samples);
    }

    @Override
    public String toString() {
        return (scale == 0f ? width + "x" + height : "screen*" + scale) + " " + format
                + (samples > 1 ? " " + samples + " samples" : "");
    }
}
