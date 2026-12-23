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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetManager;
import com.jme3.system.JmeSystem;
import com.jme3.ui.UiContext;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;

/**
 * Tests that the icon font and its constants belong together.
 */
public class IconsTest {

    @Test
    void hasAGlyphForEveryConstant() throws IllegalAccessException {
        AssetManager assetManager = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        UiContext.registerLoaders(assetManager);
        UiFont font = (UiFont) assetManager.loadAsset(Icons.FONT);
        int count = 0;
        for (Field field : Icons.class.getFields()) {
            if (field.getType() == char.class) {
                char icon = field.getChar(null);
                Glyph glyph = font.getGlyph(icon);
                assertTrue(glyph.getIndex() > 0 && glyph.isVisible(), field.getName());
                assertEquals(1, glyph.getAdvance(), field.getName());
                assertEquals(icon, Icons.find(field.getName().toLowerCase().replace('_', '-')));
                count++;
            }
        }
        assertTrue(count > 30);
        assertEquals(1, font.getLineHeight(), 1e-5f);
        assertNull(Icons.find("no such icon"));
    }
}
