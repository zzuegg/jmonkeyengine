/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package org.jmonkeyengine.screenshottests.scenarios.material;

import static org.jmonkeyengine.screenshottests.testframework.ScreenshotTestBase.screenshotTest;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.Caps;
import com.jme3.shader.bufferobject.BufferObject;
import com.jme3.ui.Picture;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;
import org.jmonkeyengine.screenshottests.testframework.TestResolution;

/**
 * Two pictures use the same material with different storage buffers. The shader
 * declares the bindings in the opposite order of the parameters, which matters in
 * OpenGL ES. The left picture is red above blue, the right one green above yellow.
 * Devices without storage buffers show nothing.
 */
public class ScenarioStorageBuffers {

    private static final int SIZE = 128;

    private ScenarioStorageBuffers() {
    }

    public static ScreenshotTest testStorageBuffers() {
        return screenshotTest(new BaseAppState() {
            @Override
            protected void initialize(Application app) {
                if (!app.getRenderer().getCaps().contains(Caps.ShaderStorageBufferObject)) {
                    return;
                }
                attach(app, 0, ColorRGBA.Red, ColorRGBA.Blue);
                attach(app, 1, ColorRGBA.Green, ColorRGBA.Yellow);
            }

            private void attach(Application app, int index, ColorRGBA upper, ColorRGBA lower) {
                Material material = new Material(app.getAssetManager(), "TestMatDefs/StorageBuffers.j3md");
                material.setShaderStorageBufferObject("Upper", createBuffer(upper));
                material.setShaderStorageBufferObject("Lower", createBuffer(lower));
                Picture picture = new Picture("picture " + index);
                picture.setMaterial(material);
                picture.setPosition(index * SIZE, 0f);
                picture.setWidth(SIZE);
                picture.setHeight(SIZE);
                ((SimpleApplication) app).getGuiNode().attachChild(picture);
            }

            private BufferObject createBuffer(ColorRGBA color) {
                ByteBuffer data = BufferUtils.createByteBuffer(16);
                data.putFloat(color.r).putFloat(color.g).putFloat(color.b).putFloat(color.a);
                data.flip();
                BufferObject buffer = new BufferObject();
                buffer.setData(data);
                return buffer;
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
        })
        .setTestResolution(new TestResolution(SIZE * 2, SIZE))
        .setFramesToTakeScreenshotsOn(1, 4);
    }
}
