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
package com.jme3.texture;

import com.jme3.asset.AssetKey;
import com.jme3.asset.TextureKey;
import com.jme3.asset.cache.AssetCache;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import java.io.IOException;

/**
 * Loads mipmap levels of a texture whose image is incomplete.
 *
 * @see Image#getFirstLevel()
 */
public class ImageLevelsKey extends AssetKey<ImageLevels> {

    private TextureKey textureKey;
    private int firstLevel;

    /**
     * Creates a key for a level and all smaller ones.
     *
     * @param textureKey the key of the texture (not null, copied)
     * @param firstLevel the index of the largest level to load
     */
    public ImageLevelsKey(TextureKey textureKey, int firstLevel) {
        super(textureKey.getName());
        this.textureKey = (TextureKey) textureKey.clone();
        this.firstLevel = firstLevel;
    }

    /**
     * For serialization only. Do not use.
     */
    protected ImageLevelsKey() {
    }

    /**
     * Returns the key of the texture.
     *
     * @return the pre-existing key, which loaders can change
     */
    public TextureKey getTextureKey() {
        return textureKey;
    }

    /**
     * Returns the largest level to load.
     *
     * @return the index of the level
     */
    public int getFirstLevel() {
        return firstLevel;
    }

    @Override
    public AssetKey<ImageLevels> clone() {
        ImageLevelsKey clone = (ImageLevelsKey) super.clone();
        clone.textureKey = (TextureKey) textureKey.clone();
        return clone;
    }

    @Override
    public Class<? extends AssetCache> getCacheType() {
        return null;
    }

    @Override
    public boolean equals(Object other) {
        return super.equals(other) && other instanceof ImageLevelsKey
                && ((ImageLevelsKey) other).firstLevel == firstLevel
                && ((ImageLevelsKey) other).textureKey.equals(textureKey);
    }

    @Override
    public int hashCode() {
        return 31 * textureKey.hashCode() + firstLevel;
    }

    @Override
    public String toString() {
        return textureKey + " from level " + firstLevel;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(textureKey, "textureKey", null);
        capsule.write(firstLevel, "firstLevel", 0);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        textureKey = (TextureKey) capsule.readSavable("textureKey", null);
        firstLevel = capsule.readInt("firstLevel", 0);
    }
}
