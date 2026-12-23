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
package org.jmonkeyengine.screenshottests.compute;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetKey;
import com.jme3.asset.AssetManager;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.TextureUnitException;
import com.jme3.shader.Shader;
import com.jme3.shader.ShaderBufferBlock.BufferType;
import com.jme3.shader.VarType;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.system.AppSettings;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture2D;
import com.jme3.texture.TextureImage;
import com.jme3.ui.Picture;

import org.jmonkeyengine.screenshottests.testframework.desktop.DesktopRunner;
import org.jmonkeyengine.screenshottests.testframework.desktop.ScreenshotTestDesktopBase;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Fills a buffer with one compute shader, and pictures from it with another one.
 */
public class TestComputeShader extends ScreenshotTestDesktopBase {

    private static final int SIZE = 256;

    @Test
    public void testComputeShader() {
        Assumptions.assumeFalse(AppSettings.ANGLE_GLES3.equals(System.getProperty("jme.screenshot.renderer")),
                "The renderer for OpenGL ES has no compute shaders");
        screenshotTest(new ComputeState()).setFramesToTakeScreenshotsOn(1, 4).run(new DesktopRunner());
    }

    private static class ComputeState extends BaseAppState {

        private final Texture2D[] results = {createResult(), createResult()};
        private final BufferObject colors = new BufferObject();
        private Shader colorShader;
        private Shader imageShader;
        private int frame;

        @Override
        protected void initialize(Application app) {
            colors.initializeEmpty(8 * 16);
            colorShader = load(app.getAssetManager(), "ComputeTest/Colors.comp");
            imageShader = load(app.getAssetManager(), "ComputeTest/Image.comp");
            for (int i = 0; i < results.length; i++) {
                Picture picture = new Picture("result " + i);
                picture.setTexture(app.getAssetManager(), results[i], false);
                picture.setPosition(i * 250f, 72f);
                picture.setWidth(240f);
                picture.setHeight(240f);
                ((SimpleApplication) app).getGuiNode().attachChild(picture);
            }
        }

        private static Texture2D createResult() {
            return new Texture2D(SIZE, SIZE, Format.RGBA8);
        }

        private static Shader load(AssetManager assetManager, String name) {
            Shader shader = new Shader();
            shader.addSource(Shader.ShaderType.Compute, name,
                    (String) assetManager.loadAsset(new AssetKey<>(name)), "", "GLSL430");
            return shader;
        }

        @Override
        public void render(RenderManager rm) {
            Renderer renderer = rm.getRenderer();
            colorShader.getUniform("m_Frame").setValue(VarType.Int, frame);
            bindColors(renderer, colorShader);
            renderer.dispatchCompute(colorShader, 1, 1, 1);

            // Both use the same texture unit, and the pictures are drawn with it as well.
            for (int i = 0; i < results.length; i++) {
                try {
                    renderer.setTextureImage(0, new TextureImage(results[i], TextureImage.Access.WriteOnly));
                } catch (TextureUnitException exception) {
                    throw new IllegalStateException(exception);
                }
                imageShader.getUniform("m_Result").setValue(VarType.Int, 0);
                imageShader.getUniform("m_Rings").setValue(VarType.Int, i);
                bindColors(renderer, imageShader);
                renderer.dispatchCompute(imageShader, SIZE / 8, SIZE / 8, 1);
            }
            frame++;
        }

        private void bindColors(Renderer renderer, Shader shader) {
            shader.getBufferBlock("m_Colors").setBufferObject(BufferType.ShaderStorageBufferObject, colors);
            renderer.setShaderStorageBufferObject(0, colors);
        }

        @Override
        protected void cleanup(Application app) {
        }

        @Override
        protected void onEnable() {
        }

        @Override
        protected void onDisable() {
        }
    }
}
