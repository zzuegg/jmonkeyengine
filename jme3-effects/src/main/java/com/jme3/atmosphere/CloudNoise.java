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
package com.jme3.atmosphere;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.RenderManager;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.Texture3D;

/**
 * The textures that give clouds their shape. They repeat, so they cover any
 * area. Clouds.glsllib reads them.
 */
final class CloudNoise {

    private static final int SHAPE_SIZE = 128;
    private static final int DETAIL_SIZE = 32;
    private static final int WEATHER_SIZE = 512;
    /** Edge length of the noise tiles in kilometers. Each must divide the first. */
    private static final double WEATHER_TILE = 64.0;
    private static final double SHAPE_TILE = 8.0;
    private static final double DETAIL_TILE = 1.0;

    private final Texture3D shapeNoise = createNoise(SHAPE_SIZE);
    private final Texture3D detailNoise = createNoise(DETAIL_SIZE);
    private final Texture2D weatherMap;
    private final FullscreenPass pass;

    CloudNoise(AssetManager assetManager) {
        weatherMap = new Texture2D(WEATHER_SIZE, WEATHER_SIZE, Image.Format.RGBA16F);
        weatherMap.setWrap(Texture.WrapMode.Repeat);
        weatherMap.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        weatherMap.setMagFilter(Texture.MagFilter.Bilinear);
        pass = new FullscreenPass(assetManager, "Common/MatDefs/Atmosphere/CloudNoise.j3md", null);
    }

    /**
     * Renders the textures if they are missing. This changes the current frame
     * buffer and camera.
     *
     * @return true if they were rendered
     */
    boolean update(RenderManager renderManager) {
        if (!Clouds.isLost(shapeNoise) && !Clouds.isLost(detailNoise) && !Clouds.isLost(weatherMap)) {
            return false;
        }
        render(renderManager);
        return true;
    }

    /**
     * Passes the shape of the clouds to a material that imports Clouds.glsllib.
     *
     * @param material the material to modify (not null)
     * @param parameters describes the clouds (not null)
     * @param x the X coordinate that offsets are relative to, in kilometers,
     *     minus the drift of the clouds
     * @param z the same for the Z coordinate
     */
    void applyTo(Material material, CloudParameters parameters, double x, double z) {
        material.setTexture("ShapeNoise", shapeNoise);
        material.setTexture("DetailNoise", detailNoise);
        material.setTexture("WeatherMap", weatherMap);
        double scale = parameters.getScale();
        // Wrapping in double precision keeps the noise sharp far away from the origin.
        double tile = WEATHER_TILE * scale;
        material.setVector3("CloudOrigin", new Vector3f((float) (x % tile), 0f, (float) (z % tile)));
        material.setVector3("CloudFrequency", new Vector3f((float) (1.0 / tile),
                (float) (1.0 / (SHAPE_TILE * scale)), (float) (1.0 / (DETAIL_TILE * scale))));
        material.setVector2("CloudLayer", new Vector2f(parameters.getBaseAltitude(), parameters.getThickness()));
        material.setVector4("CloudShape", new Vector4f(parameters.getCoverage(), parameters.getDevelopment(),
                parameters.getDensity(), parameters.getDetail()));
    }

    /** Frees the textures. The next update renders them again. */
    void cleanup() {
        shapeNoise.getImage().dispose();
        detailNoise.getImage().dispose();
        weatherMap.getImage().dispose();
    }

    private void render(RenderManager renderManager) {
        Material material = pass.getMaterial();
        material.setBoolean("Weather", false);
        material.setBoolean("Detail", false);
        renderLayers(renderManager, shapeNoise, SHAPE_SIZE);
        material.setBoolean("Detail", true);
        renderLayers(renderManager, detailNoise, DETAIL_SIZE);
        material.setBoolean("Weather", true);
        material.setFloat("Layer", 0.5f);
        FrameBuffer target = new FrameBuffer(WEATHER_SIZE, WEATHER_SIZE, 1);
        target.addColorTarget(FrameBufferTarget.newTarget(weatherMap));
        pass.render(renderManager, target);
        renderManager.getRenderer().setFrameBuffer(null);
        target.dispose();
    }

    private void renderLayers(RenderManager renderManager, Texture3D texture, int size) {
        for (int layer = 0; layer < size; layer++) {
            FrameBuffer target = new FrameBuffer(size, size, 1);
            target.addColorTarget(FrameBufferTarget.newTarget(texture).layer(layer));
            // Generating mipmaps covers all layers, so do it once, at the end.
            target.setMipMapsGenerationHint(layer == size - 1);
            pass.getMaterial().setFloat("Layer", (layer + 0.5f) / size);
            pass.render(renderManager, target);
            renderManager.getRenderer().setFrameBuffer(null);
            target.dispose();
        }
    }

    private static Texture3D createNoise(int size) {
        Texture3D texture = new Texture3D(size, size, size, Image.Format.RGBA16F);
        texture.setWrap(Texture.WrapMode.Repeat);
        texture.setMinFilter(Texture.MinFilter.Trilinear);
        texture.setMagFilter(Texture.MagFilter.Bilinear);
        return texture;
    }
}
