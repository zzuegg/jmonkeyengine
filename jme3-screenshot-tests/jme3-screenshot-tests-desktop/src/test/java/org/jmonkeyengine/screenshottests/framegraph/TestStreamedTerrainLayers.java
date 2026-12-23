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
package org.jmonkeyengine.screenshottests.framegraph;

import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.material.TechniqueDef;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.shader.VarType;
import com.jme3.terrain.streaming.HeightMapTileSource;
import com.jme3.terrain.streaming.ImageWeightSource;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.TextureArray;
import com.jme3.texture.image.ColorSpace;
import com.jme3.texture.image.ImageRaster;
import com.jme3.util.BufferUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks that terrain looks the same with alpha maps that are streamed in tiles as with alpha maps
 * that cover all of it.
 */
@Tag("integration")
class TestStreamedTerrainLayers {

    private static final int WIDTH = 480;
    private static final int HEIGHT = 270;
    private static final int WORLD_SIZE = 256;
    /** The frame to compare. Only a few tiles are loaded per frame, the coarse ones first. */
    private static final int LAST = 40;

    private enum Mode { FORWARD, SINGLE_PASS, DEFERRED }

    /** Soft spots of three layers. */
    private static Image createMap(int size, boolean second) {
        Image image = new Image(Image.Format.RGBA8, size, size,
                BufferUtils.createByteBuffer(4 * size * size), ColorSpace.Linear);
        ImageRaster raster = ImageRaster.create(image);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float u = (x + 0.5f) / size * WORLD_SIZE;
                float v = (y + 0.5f) / size * WORLD_SIZE;
                float a = FastMath.saturate(0.5f + FastMath.sin(u * 0.13f) * FastMath.cos(v * 0.11f));
                float b = FastMath.saturate(0.5f + FastMath.sin(u * 0.07f + 1f) * FastMath.sin(v * 0.09f));
                raster.setPixel(x, y, second ? new ColorRGBA((1f - a) * (1f - b), 0f, 0f, 0f)
                        : new ColorRGBA(1f, a, (1f - a) * b, 0f));
            }
        }
        return image;
    }

    private static Material createMaterial(AssetManager assets, String definition) {
        Material material = new Material(assets, "Common/MatDefs/Terrain/" + definition + ".j3md");
        ColorRGBA[] colors = {new ColorRGBA(0.6f, 0.6f, 0.6f, 1f), new ColorRGBA(0.1f, 0.7f, 0.1f, 1f),
            new ColorRGBA(0.7f, 0.2f, 0.1f, 1f), null, new ColorRGBA(0.1f, 0.2f, 0.9f, 1f)};
        List<Image> images = new ArrayList<>();
        for (int i = 0; i < colors.length; i++) {
            if (colors[i] == null) {
                continue;
            }
            Image image = new Image(Image.Format.RGBA8, 4, 4, BufferUtils.createByteBuffer(64), ColorSpace.Linear);
            ImageRaster raster = ImageRaster.create(image);
            for (int pixel = 0; pixel < 16; pixel++) {
                raster.setPixel(pixel % 4, pixel / 4, colors[i]);
            }
            Texture texture = new Texture2D(image);
            texture.setWrap(Texture.WrapMode.Repeat);
            switch (definition) {
                case "Terrain":
                    if (i < 3) {
                        material.setTexture("Tex" + (i + 1), texture);
                        material.setFloat("Tex" + (i + 1) + "Scale", 32f);
                    }
                    break;
                case "TerrainLighting":
                    material.setTexture(i == 0 ? "DiffuseMap" : "DiffuseMap_" + i, texture);
                    material.setFloat("DiffuseMap_" + i + "_scale", 32f);
                    break;
                case "PBRTerrain":
                    material.setTexture("AlbedoMap_" + i, texture);
                    material.setFloat("AlbedoMap_" + i + "_scale", 32f);
                    material.setFloat("Metallic_" + i, 0f);
                    break;
                default:
                    material.setInt("AlbedoMap_" + i, images.size());
                    material.setFloat("AlbedoMap_" + i + "_scale", 32f);
                    material.setFloat("Metallic_" + i, 0f);
                    images.add(image);
                    break;
            }
        }
        if (!images.isEmpty()) {
            TextureArray array = new TextureArray(images);
            array.setWrap(Texture.WrapMode.Repeat);
            material.setParam("AlbedoTextureArray", VarType.TextureArray, array);
        }
        return material;
    }

    private static HdrRenderer.Frame render(String definition, boolean slang, int mapSize, Mode mode,
            boolean streamed) throws Exception {
        List<Consumer<SimpleApplication>> steps = new ArrayList<>(Collections.nCopies(LAST + 1, app -> { }));
        steps.set(LAST, app -> assertTrue(
                ((StreamingTerrain) app.getRootNode().getChild("terrain")).isFullyLoaded(), "still loading"));
        return HdrRenderer.render(WIDTH, HEIGHT, app -> {
            if (!slang) {
                app.getRenderer().getCaps().remove(Caps.Slang);
            } else {
                Assumptions.assumeTrue(app.getRenderer().getCaps().contains(Caps.Slang));
            }
            if (mode == Mode.SINGLE_PASS) {
                app.getRenderManager().setPreferredLightMode(TechniqueDef.LightMode.SinglePass);
            } else if (mode == Mode.DEFERRED) {
                FrameGraph graph = new FrameGraph(app.getAssetManager());
                graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
                graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting());
                app.getViewPort().setPipeline(graph);
            }
            app.getCamera().setLocation(new Vector3f(-20f, 25f, 90f));
            app.getCamera().lookAt(new Vector3f(10f, 0f, 20f), Vector3f.UNIT_Y);
            app.getRootNode().addLight(new DirectionalLight(
                    new Vector3f(-1f, -1.5f, -0.5f).normalizeLocal(), ColorRGBA.White.mult(2f)));
            app.getRootNode().addLight(new AmbientLight(ColorRGBA.White.mult(0.3f)));

            float[] heights = new float[(WORLD_SIZE + 1) * (WORLD_SIZE + 1)];
            for (int i = 0; i < heights.length; i++) {
                heights[i] = 4f * FastMath.sin(i % (WORLD_SIZE + 1) * 0.1f)
                        * FastMath.cos(i / (WORLD_SIZE + 1) * 0.08f);
            }
            HeightMapTileSource source = new HeightMapTileSource(heights, 32);
            StreamingTerrain terrain = new StreamingTerrain("terrain", source);
            Material material = createMaterial(app.getAssetManager(), definition);
            boolean simple = definition.equals("Terrain");
            Image[] maps = new Image[simple ? 1 : 2];
            for (int i = 0; i < maps.length; i++) {
                maps[i] = createMap(mapSize, i == 1);
                if (!streamed) {
                    material.setTexture(simple ? "Alpha" : i == 0 ? "AlphaMap" : "AlphaMap_1", new Texture2D(maps[i]));
                }
            }
            if (streamed) {
                terrain.setWeightSource(new ImageWeightSource(source, maps));
            }
            terrain.setMaterial(material);
            // Load at once, so that every run shows the same.
            terrain.setExecutor(Runnable::run);
            terrain.setMaxUploadsPerFrame(1000);
            terrain.setLodFadeTime(0f);
            terrain.setCamera(app.getCamera());
            app.getRootNode().attachChild(terrain);
        }, steps).get(LAST);
    }

    @ParameterizedTest
    @CsvSource({"Terrain,512,FORWARD", "TerrainLighting,512,FORWARD", "TerrainLighting,512,SINGLE_PASS",
        "PBRTerrain,512,FORWARD", "PBRTerrain,256,FORWARD", "PBRTerrain,512,DEFERRED",
        "AdvancedPBRTerrain,512,FORWARD", "AdvancedPBRTerrain,512,DEFERRED"})
    void looksLikeOneMap(String definition, int mapSize, Mode mode) throws Exception {
        for (boolean slang : new boolean[] {false, true}) {
            HdrRenderer.Frame expected = render(definition, slang, mapSize, mode, false);
            HdrRenderer.Frame actual = render(definition, slang, mapSize, mode, true);
            String name = "streamed-layers-" + definition + "-" + mapSize + "-" + mode + (slang ? "-slang" : "-glsl");
            expected.save(name + "-whole", 1f);
            actual.save(name + "-streamed", 1f);
            double sum = 0;
            int visible = 0;
            int wrong = 0;
            for (int i = 0; i < WIDTH * HEIGHT; i++) {
                float difference = 0f;
                float brightness = 0f;
                for (int channel = 0; channel < 3; channel++) {
                    float value = expected.get(i % WIDTH, i / WIDTH, channel);
                    brightness += value;
                    difference = Math.max(difference, Math.abs(value - actual.get(i % WIDTH, i / WIDTH, channel)));
                }
                if (brightness > 0.01f) {
                    visible++;
                    sum += difference;
                    if (difference > 0.04f) {
                        wrong++;
                    }
                }
            }
            System.out.printf("measure %s: mean difference %.5f, %d of %d pixels wrong%n",
                    name, sum / visible, wrong, visible);
            assertTrue(visible > WIDTH * HEIGHT / 2, "nothing to see");
            assertTrue(sum / visible < 0.005, "mean difference");
            // Edges of layers are softer in the distance.
            assertTrue(wrong < 0.01 * visible, "wrong pixels");
        }
    }
}
