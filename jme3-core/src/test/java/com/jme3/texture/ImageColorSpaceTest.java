/*
 * Copyright (c) 2009-2025 jMonkeyEngine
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

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.system.TestUtil;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests changes of the color space of an image that the renderer already has.
 */
public class ImageColorSpaceTest {

    /**
     * An image that was drawn as a color and becomes a normal map must be sent
     * again, because the graphics card converts sRGB images.
     */
    @Test
    public void testNormalMapAfterColorMap() {
        AssetManager assetManager = TestUtil.createAssetManager();
        Image image = new Image(Image.Format.RGBA8, 1, 1, BufferUtils.createByteBuffer(4), null, ColorSpace.sRGB);
        Texture2D texture = new Texture2D(image);
        Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        material.setTexture("DiffuseMap", texture);
        upload(image);

        material.setTexture("DiffuseMap", texture);
        Assertions.assertFalse(image.isUpdateNeeded());
        material.setTexture("NormalMap", texture);
        Assertions.assertEquals(ColorSpace.Linear, image.getColorSpace());
        Assertions.assertTrue(image.isUpdateNeeded());
    }

    /**
     * Sending an image without data again would erase what was rendered to it.
     */
    @Test
    public void testRenderTargetKeepsContents() {
        Image image = new Image(Image.Format.RGBA8, 1, 1, null, null, ColorSpace.sRGB);
        upload(image);
        image.setColorSpace(ColorSpace.Linear);
        Assertions.assertFalse(image.isUpdateNeeded());
    }

    private static void upload(Image image) {
        image.setId(1);
        image.clearUpdateNeeded();
    }
}
