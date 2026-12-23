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
package com.jme3.ui.font;

import com.jme3.asset.AssetKey;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import java.io.IOException;
import java.util.Arrays;
import java.util.Objects;

/**
 * Loads a {@link UiFont} with other atlas settings than the usual ones:
 * <pre>
 * UiFontKey key = new UiFontKey("Interface/Fonts/Inter/Inter-Bold.ttf");
 * key.setAtlasEmSize(64);
 * UiFont font = assetManager.loadAsset(key);
 * </pre>
 *
 * <p>Without a key, or without changes to it, the settings suit fonts for user
 * interfaces of any size. The settings must not change after loading.
 */
public class UiFontKey extends AssetKey<UiFont> {

    private static final int DEFAULT_EM_SIZE = 48;
    private static final int DEFAULT_RANGE = 8;
    private static final int DEFAULT_PAGE_SIZE = 1024;

    private int atlasEmSize = DEFAULT_EM_SIZE;
    private int distanceRange = DEFAULT_RANGE;
    private int pageSize = DEFAULT_PAGE_SIZE;
    private String[] fallbacks = {};
    private String atlasName;
    private boolean backgroundLoading;

    /**
     * Creates a key for a font file.
     *
     * @param name the asset path
     */
    public UiFontKey(String name) {
        super(name);
    }

    /**
     * For serialization only. Do not use.
     */
    protected UiFontKey() {
    }

    /**
     * Returns the size at which the atlas stores glyphs.
     *
     * @return the number of texels per em
     */
    public int getAtlasEmSize() {
        return atlasEmSize;
    }

    /**
     * Sets the size at which the atlas stores glyphs. Larger glyphs keep finer
     * details, such as thin serifs, but take more memory and time to create.
     * This does not limit the size at which text can be shown.
     *
     * @param atlasEmSize the number of texels per em (at least 8, default=48)
     */
    public void setAtlasEmSize(int atlasEmSize) {
        if (atlasEmSize < 8) {
            throw new IllegalArgumentException("The atlas em size must be at least 8: " + atlasEmSize);
        }
        this.atlasEmSize = atlasEmSize;
    }

    /**
     * Returns the width of the distance field ramp.
     *
     * @return the range in texels
     */
    public int getDistanceRange() {
        return distanceRange;
    }

    /**
     * Sets the width of the distance field ramp. Outlines and glows can reach
     * half this far from the glyph.
     *
     * @param distanceRange the range in texels (at least 2, default=8)
     */
    public void setDistanceRange(int distanceRange) {
        if (distanceRange < 2) {
            throw new IllegalArgumentException("The distance range must be at least 2: " + distanceRange);
        }
        this.distanceRange = distanceRange;
    }

    /**
     * Returns the size of the atlas textures.
     *
     * @return the width and height of a page in texels
     */
    public int getPageSize() {
        return pageSize;
    }

    /**
     * Sets the size of the atlas textures.
     *
     * @param pageSize the width and height of a page in texels (at least 64,
     *     default=1024)
     */
    public void setPageSize(int pageSize) {
        if (pageSize < 64) {
            throw new IllegalArgumentException("The page size must be at least 64: " + pageSize);
        }
        this.pageSize = pageSize;
    }

    /**
     * Returns the fonts that provide the characters that the main font lacks.
     *
     * @return a copy of the asset paths
     */
    public String[] getFallbacks() {
        return fallbacks.clone();
    }

    /**
     * Sets the fonts that provide the characters that the main font lacks. The
     * first one that has a character is used. Their glyphs share the atlas of the
     * main font, and the main font alone decides the line height.
     *
     * @param fallbacks the asset paths of the fonts, in order (default=none)
     */
    public void setFallbacks(String... fallbacks) {
        this.fallbacks = fallbacks.clone();
    }

    /**
     * Returns the asset with glyphs that are already drawn.
     *
     * @return the asset path, or null if there is none
     */
    public String getAtlasName() {
        return atlasName;
    }

    /**
     * Sets an asset with glyphs that are already drawn, as written by
     * {@link ScalableFont#saveAtlas(java.io.OutputStream)}. It saves time at
     * startup. Glyphs that are not in it are drawn as usual, and it is ignored if
     * it is missing or was made with other settings.
     *
     * @param atlasName the asset path, or null for none (default=null)
     */
    public void setAtlasName(String atlasName) {
        this.atlasName = atlasName;
    }

    /**
     * Tells whether new glyphs are drawn by other threads.
     *
     * @return true if they are
     */
    public boolean isBackgroundLoading() {
        return backgroundLoading;
    }

    /**
     * Sets whether new glyphs are drawn by other threads. Their size is known at
     * once, but they appear some frames later, so that text with many new
     * characters does not hold up a frame. This needs {@link UiFont#update()}.
     *
     * @param backgroundLoading true to use other threads (default=false)
     */
    public void setBackgroundLoading(boolean backgroundLoading) {
        this.backgroundLoading = backgroundLoading;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof UiFontKey) || !super.equals(other)) {
            return false;
        }
        UiFontKey key = (UiFontKey) other;
        return atlasEmSize == key.atlasEmSize && distanceRange == key.distanceRange && pageSize == key.pageSize
                && backgroundLoading == key.backgroundLoading && Arrays.equals(fallbacks, key.fallbacks)
                && Objects.equals(atlasName, key.atlasName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), atlasEmSize, distanceRange, pageSize, backgroundLoading,
                Arrays.hashCode(fallbacks), atlasName);
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(atlasEmSize, "atlasEmSize", DEFAULT_EM_SIZE);
        capsule.write(distanceRange, "distanceRange", DEFAULT_RANGE);
        capsule.write(pageSize, "pageSize", DEFAULT_PAGE_SIZE);
        capsule.write(fallbacks, "fallbacks", new String[0]);
        capsule.write(atlasName, "atlasName", null);
        capsule.write(backgroundLoading, "backgroundLoading", false);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        atlasEmSize = capsule.readInt("atlasEmSize", DEFAULT_EM_SIZE);
        distanceRange = capsule.readInt("distanceRange", DEFAULT_RANGE);
        pageSize = capsule.readInt("pageSize", DEFAULT_PAGE_SIZE);
        fallbacks = capsule.readStringArray("fallbacks", new String[0]);
        atlasName = capsule.readString("atlasName", null);
        backgroundLoading = capsule.readBoolean("backgroundLoading", false);
    }
}
