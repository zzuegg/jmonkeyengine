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
package com.jme3.ui.font.plugins;

import com.jme3.asset.AssetInfo;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetLoader;
import com.jme3.asset.AssetManager;
import com.jme3.ui.font.ScalableFont;
import com.jme3.ui.font.UiFontKey;
import com.jme3.ui.font.outline.FontFile;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Loads TrueType and OpenType fonts (.ttf, .otf) as {@link com.jme3.ui.font.UiFont}.
 */
public class TrueTypeLoader implements AssetLoader {

    private static final Logger logger = Logger.getLogger(TrueTypeLoader.class.getName());

    @Override
    public Object load(AssetInfo assetInfo) throws IOException {
        AssetKey<?> key = assetInfo.getKey();
        UiFontKey fontKey = key instanceof UiFontKey ? (UiFontKey) key : new UiFontKey(key.getName());
        FontFile file;
        try (InputStream in = assetInfo.openStream()) {
            file = new FontFile(readAll(in));
        }
        AssetManager manager = assetInfo.getManager();
        String[] names = fontKey.getFallbacks();
        FontFile[] fallbacks = new FontFile[names.length];
        for (int i = 0; i < names.length; i++) {
            fallbacks[i] = ((ScalableFont) manager.loadAsset(new UiFontKey(names[i]))).getFile();
        }
        ScalableFont font = new ScalableFont(fontKey, file, fallbacks);
        if (fontKey.getAtlasName() != null) {
            loadAtlas(font, manager, fontKey.getAtlasName());
        }
        return font;
    }

    /** The atlas only saves time, so a font also works if there is something wrong with it. */
    private static void loadAtlas(ScalableFont font, AssetManager manager, String name) {
        AssetInfo info = manager.locateAsset(new AssetKey<>(name));
        if (info == null) {
            logger.log(Level.WARNING, "Cannot find font atlas {0}", name);
            return;
        }
        try (InputStream in = info.openStream()) {
            font.loadAtlas(in);
        } catch (IOException ex) {
            logger.log(Level.WARNING, "Cannot use font atlas " + name, ex);
        }
    }

    /** Android has InputStream.readAllBytes only since version 13. */
    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 18);
        byte[] buffer = new byte[1 << 14];
        int count = in.read(buffer);
        while (count >= 0) {
            out.write(buffer, 0, count);
            count = in.read(buffer);
        }
        return out.toByteArray();
    }
}
