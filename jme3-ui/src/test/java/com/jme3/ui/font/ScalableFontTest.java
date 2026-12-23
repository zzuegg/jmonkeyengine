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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.asset.plugins.FileLocator;
import com.jme3.export.binary.BinaryExporter;
import com.jme3.system.JmeSystem;
import com.jme3.texture.Image;
import com.jme3.texture.Texture2D;
import com.jme3.ui.font.plugins.TrueTypeLoader;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests fonts as an application uses them.
 */
public class ScalableFontTest {

    private static final String INTER = "Interface/Fonts/Inter/Inter-Regular.ttf";
    private static final String SUBSET = "Interface/Fonts/InterSubset/InterSubset.otf";

    private AssetManager assetManager;

    @BeforeEach
    void createAssetManager() {
        assetManager = JmeSystem.newAssetManager(JmeSystem.getPlatformAssetConfigURL());
        assetManager.registerLoader(TrueTypeLoader.class, "ttf", "otf");
    }

    @Test
    void loadsThroughTheAssetManager() {
        UiFont font = (UiFont) assetManager.loadAsset(INTER);
        assertSame(font, assetManager.loadAsset(INTER));
        assertEquals(48, font.getAtlasEmSize());
        assertTrue(font.getAscent() > 0.7f && font.getAscent() < 1.2f);
        assertTrue(font.getDescent() > 0.1f && font.getDescent() < 0.5f);
        assertTrue(font.getLineHeight() >= font.getAscent() + font.getDescent());
        assertTrue(font.getKerning('A', 'V') < 0);
        assertEquals(0, font.getKerning('H', 'H'));
    }

    @Test
    void loadsWithOtherSettings() {
        UiFontKey key = new UiFontKey(INTER);
        key.setAtlasEmSize(24);
        key.setDistanceRange(4);
        UiFont font = assetManager.loadAsset(key);
        assertEquals(24, font.getAtlasEmSize());
        assertEquals(4, font.getDistanceRange());
        assertNotSame(font, assetManager.loadAsset(new AssetKey<UiFont>(INTER)));
    }

    @Test
    void createsGlyphsOnFirstUse() {
        UiFont font = (UiFont) assetManager.loadAsset(INTER);
        Glyph glyph = font.getGlyph('H');
        assertTrue(glyph.isVisible());
        assertSame(glyph, font.getGlyph('H'));
        Texture2D page = font.getPage(glyph.getPage());
        final Image image = page.getImage();
        image.clearUpdateNeeded();

        assertSame(page, font.getPage(font.getGlyph('W').getPage()));
        assertTrue(image.isUpdateNeeded(), "the new glyph must reach the graphics card");

        // Quad and texture must have the same scale: H stands on the baseline.
        float texels = (glyph.getU1() - glyph.getU0()) * image.getWidth();
        assertEquals(glyph.getRight() - glyph.getLeft(), texels / font.getAtlasEmSize(), 1e-5f);
        float v = glyph.getV0() - glyph.getBottom() * font.getAtlasEmSize() / image.getHeight();
        float u = glyph.getU0() + (0.14f - glyph.getLeft()) * font.getAtlasEmSize() / image.getWidth();
        assertTrue(alpha(image, u, v + 1.5f / 1024) > 128, "the stem is above the baseline");
        assertTrue(alpha(image, u, v - 1.5f / 1024) < 128, "nothing is below the baseline");
    }

    @Test
    void handlesSpacesAndUnknownCharacters() {
        UiFont font = (UiFont) assetManager.loadAsset(INTER);
        assertFalse(font.getGlyph(' ').isVisible());
        assertTrue(font.getGlyph(' ').getAdvance() > 0);
        Glyph missing = font.getGlyph(0x10fffd);
        assertEquals(0, missing.getIndex());
        assertTrue(missing.isVisible());
        assertFalse(font.getGlyph('\n').isVisible());
        assertEquals(0, font.getGlyph(0xfe0f).getAdvance());
    }

    @Test
    void addsPagesWithoutOverlap() {
        UiFontKey key = new UiFontKey(INTER);
        key.setPageSize(256);
        UiFont font = assetManager.loadAsset(key);
        List<Glyph> glyphs = new ArrayList<>();
        int pages = 0;
        for (int c = 0x21; c < 0x7f; c++) {
            Glyph glyph = font.getGlyph(c);
            pages = Math.max(pages, glyph.getPage() + 1);
            for (Glyph other : glyphs) {
                boolean apart = other.getPage() != glyph.getPage() || other.getU1() < glyph.getU0()
                        || other.getU0() > glyph.getU1() || other.getV1() < glyph.getV0()
                        || other.getV0() > glyph.getV1();
                assertTrue(apart, "overlaps " + (char) c);
            }
            glyphs.add(glyph);
        }
        assertTrue(pages > 1 && pages <= 5, pages + " pages");

        UiFontKey tiny = new UiFontKey(INTER);
        tiny.setPageSize(64);
        tiny.setAtlasEmSize(100);
        font = assetManager.loadAsset(tiny);
        Glyph large = font.getGlyph('W');
        assertTrue(font.getPage(large.getPage()).getImage().getWidth() > 100);
    }

    @Test
    void takesMissingCharactersFromFallbacks() {
        // The subset only has western letters.
        UiFontKey key = new UiFontKey(SUBSET);
        key.setFallbacks(INTER);
        UiFont font = assetManager.loadAsset(key);
        UiFont inter = (UiFont) assetManager.loadAsset(INTER);
        Glyph cyrillic = font.getGlyph(0x416);
        assertEquals(inter.getGlyph(0x416).getIndex(), cyrillic.getIndex());
        assertEquals(inter.getGlyph(0x416).getAdvance(), cyrillic.getAdvance());
        assertEquals(font.getGlyph('a').getPage(), cyrillic.getPage(), "fonts share the atlas");
        assertEquals(inter.getKerning(0x413, 0x43e), font.getKerning(0x413, 0x43e));
        assertTrue(font.getKerning(0x413, 0x43e) < 0);
        assertEquals(0, font.getKerning('T', 0x43e), "glyphs of two fonts have no kerning");
        assertEquals(0, ((UiFont) assetManager.loadAsset(SUBSET)).getGlyph(0x416).getIndex());
    }

    @Test
    void drawsInTheBackground() throws InterruptedException {
        UiFontKey key = new UiFontKey(INTER);
        key.setBackgroundLoading(true);
        UiFont font = assetManager.loadAsset(key);
        UiFont expected = (UiFont) assetManager.loadAsset(INTER);
        Glyph glyph = font.getGlyph('&');
        assertEquals(expected.getGlyph('&').getRight(), glyph.getRight());
        assertEquals(expected.getGlyph('&').getTop(), glyph.getTop());
        assertTrue(isEmpty(font.getPage(0).getImage()), "only update() may change the texture");
        for (int i = 0; i < 1000 && isEmpty(font.getPage(0).getImage()); i++) {
            Thread.sleep(5);
            font.update();
        }
        assertEquals(expected.getPage(0).getImage().getData(0), font.getPage(0).getImage().getData(0));
    }

    @Test
    void savesAndLoadsTheAtlas(@TempDir Path folder) throws IOException {
        String letters = "Sphinx of black quartz, judge my vow. \u0416";
        UiFontKey key = new UiFontKey(SUBSET);
        key.setFallbacks(INTER);
        ScalableFont font = (ScalableFont) assetManager.loadAsset(key);
        font.preload(letters);
        try (OutputStream out = Files.newOutputStream(folder.resolve("subset.atlas"))) {
            font.saveAtlas(out);
        }

        assetManager.registerLocator(folder.toString(), FileLocator.class);
        key = new UiFontKey(SUBSET);
        key.setFallbacks(INTER);
        key.setAtlasName("subset.atlas");
        UiFont loaded = assetManager.loadAsset(key);
        Image image = loaded.getPage(0).getImage();
        assertEquals(font.getPage(0).getImage().getData(0), image.getData(0));
        image.clearUpdateNeeded();
        letters.codePoints().forEach(c -> assertEquals(font.getGlyph(c).getU1(), loaded.getGlyph(c).getU1()));
        assertFalse(image.isUpdateNeeded(), "nothing had to be drawn");
        assertTrue(loaded.getGlyph('X').isVisible(), "other letters still work");

        // An atlas with other settings is ignored.
        key = new UiFontKey(SUBSET);
        key.setAtlasName("subset.atlas");
        key.setAtlasEmSize(32);
        assertTrue(assetManager.loadAsset(key).getGlyph('a').isVisible());
    }

    @Test
    void savesKeys() {
        UiFontKey key = new UiFontKey(SUBSET);
        key.setFallbacks(INTER);
        key.setAtlasName("some.atlas");
        key.setBackgroundLoading(true);
        key.setAtlasEmSize(32);
        UiFontKey copy = BinaryExporter.saveAndLoad(assetManager, key);
        assertEquals(key, copy);
        assertEquals(key.hashCode(), copy.hashCode());
    }

    private static boolean isEmpty(Image image) {
        ByteBuffer pixels = image.getData(0);
        for (int i = 0; i < pixels.limit(); i++) {
            if (pixels.get(i) != 0) {
                return false;
            }
        }
        return true;
    }

    private static int alpha(Image image, float u, float v) {
        ByteBuffer pixels = image.getData(0);
        int column = (int) (u * image.getWidth());
        int row = (int) (v * image.getHeight());
        return pixels.get((row * image.getWidth() + column) * 4 + 3) & 0xff;
    }
}
