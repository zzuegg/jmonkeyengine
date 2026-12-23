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
package jme3test.terrain;

import com.jme3.app.SimpleApplication;
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.FogFilter;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.terrain.streaming.HeightMapTileSource;
import com.jme3.terrain.streaming.NoiseTileSource;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.stream.IntStream;

/**
 * Demonstrates a StreamingTerrain of 4 x 4 km with physically based materials. Its height map is
 * generated, and its splat map follows from the height and the slope of the ground.
 * <p>
 * For a landscape without bounds, pass a NoiseTileSource directly to the StreamingTerrain. To
 * stream tiles from files, see AssetTileSource.
 */
public class StreamingTerrainTest extends SimpleApplication {

    private static final int WORLD_SIZE = 4096;
    private static final float MAX_HEIGHT = 900f;

    private StreamingTerrain terrain;

    public static void main(String[] args) {
        new StreamingTerrainTest().start();
    }

    @Override
    public void simpleInitApp() {
        ColorRGBA skyColor = new ColorRGBA(0.45f, 0.6f, 0.85f, 1f);
        viewPort.setBackgroundColor(skyColor);
        flyCam.setMoveSpeed(150f);
        cam.setFrustumPerspective(60f, (float) cam.getWidth() / cam.getHeight(), 1f, 10000f);

        float[] heightMap = createHeightMap();
        terrain = new StreamingTerrain("terrain", new HeightMapTileSource(heightMap, 128));
        terrain.setMaterial(createMaterial(heightMap));
        terrain.setCamera(cam);
        terrain.setShadowMode(RenderQueue.ShadowMode.CastAndReceive);
        rootNode.attachChild(terrain);

        cam.setLocation(new Vector3f(0f, 350f, -900f));
        cam.lookAtDirection(new Vector3f(0.2f, -0.25f, 1f), Vector3f.UNIT_Y);

        LightProbe probe
                = (LightProbe) assetManager.loadAsset("Scenes/LightProbes/quarry_Probe.j3o");
        probe.setAreaType(LightProbe.AreaType.Spherical);
        probe.getArea().setRadius(2f * WORLD_SIZE);
        rootNode.addLight(probe);

        DirectionalLight sun = new DirectionalLight(
                new Vector3f(-0.8f, -0.5f, 0.35f).normalizeLocal(), ColorRGBA.White.mult(5f));
        rootNode.addLight(sun);
        DirectionalLightShadowRenderer shadows
                = new DirectionalLightShadowRenderer(assetManager, 2048, 4);
        shadows.setLight(sun);
        shadows.setShadowZExtend(2000f);
        shadows.setShadowIntensity(0.5f);
        viewPort.addProcessor(shadows);

        FilterPostProcessor postProcessor = new FilterPostProcessor(assetManager);
        postProcessor.addFilter(new FogFilter(skyColor, 0.8f, 2500f));
        viewPort.addProcessor(postProcessor);
    }

    private static float[] createHeightMap() {
        int tileSize = 256;
        int tilesPerSide = WORLD_SIZE / tileSize;
        int stride = WORLD_SIZE + 1;
        NoiseTileSource noise = new NoiseTileSource(tileSize, 1, 3, 1500f, MAX_HEIGHT);
        float[] heightMap = new float[stride * stride];
        IntStream.range(0, tilesPerSide * tilesPerSide).parallel().forEach(index -> {
            int tileX = index % tilesPerSide;
            int tileZ = index / tilesPerSide;
            // A tile has a border, which begins one vertex before its first row and column.
            float[] tile = new float[(tileSize + 3) * (tileSize + 3)];
            noise.loadTile(0, tileX, tileZ, tile);
            // Tiles share the vertices on their edges. Each is written by one of them.
            int rows = tileZ == tilesPerSide - 1 ? tileSize + 1 : tileSize;
            int columns = tileX == tilesPerSide - 1 ? tileSize + 1 : tileSize;
            for (int row = 0; row < rows; row++) {
                System.arraycopy(tile, (row + 1) * (tileSize + 3) + 1, heightMap,
                        (tileZ * tileSize + row) * stride + tileX * tileSize, columns);
            }
        });
        return heightMap;
    }

    private Material createMaterial(float[] heightMap) {
        Material material = new Material(assetManager, "Common/MatDefs/Terrain/PBRTerrain.j3md");
        material.setBoolean("useTriPlanarMapping", true);
        material.setBoolean("HideTiling", true);
        material.setTexture("AlphaMap", createSplatMap(heightMap));
        setLayer(material, 0, "PBR/Ground037_1K_Color.png", "PBR/Ground037_1K_Normal.png",
                1f / 12f, 1f);
        setLayer(material, 1, "Rock2/rock.jpg", "Rock/Rock_normal.png",
                1f / 24f, 0.92f);
        setLayer(material, 2, "PBR/Snow006_1K_Color.png", "PBR/Snow006_1K_Normal.png",
                1f / 12f, 0.55f);
        return material;
    }

    private void setLayer(Material material, int index, String color, String normal,
            float scale, float roughness) {
        material.setTexture("AlbedoMap_" + index, loadTexture(color));
        material.setTexture("NormalMap_" + index, loadTexture(normal));
        material.setFloat("AlbedoMap_" + index + "_scale", scale);
        material.setFloat("Roughness_" + index, roughness);
        material.setFloat("Metallic_" + index, 0f);
    }

    private Texture loadTexture(String name) {
        Texture texture = assetManager.loadTexture("Textures/Terrain/" + name);
        texture.setWrap(Texture.WrapMode.Repeat);
        texture.setAnisotropicFilter(8);
        return texture;
    }

    /**
     * Puts rock on steep slopes, snow on high ground, and grass everywhere else.
     */
    private static Texture createSplatMap(float[] heightMap) {
        int size = WORLD_SIZE / 2;
        ByteBuffer pixels = BufferUtils.createByteBuffer(size * size * 4);
        for (int y = 0; y < size; y++) {
            // The first row of an image is at its bottom, and so at the largest Z.
            int z = WORLD_SIZE - 2 * y - 1;
            for (int x = 0; x < size; x++) {
                int index = z * (WORLD_SIZE + 1) + 2 * x + 1;
                float height = heightMap[index];
                float slopeX = 0.5f * (heightMap[index + 1] - heightMap[index - 1]);
                float slopeZ = 0.5f * (heightMap[index + WORLD_SIZE + 1]
                        - heightMap[index - WORLD_SIZE - 1]);
                float slope = FastMath.sqrt(slopeX * slopeX + slopeZ * slopeZ);

                float rock = FastMath.saturate((slope - 0.45f) / 0.3f);
                float snow = (1f - rock) * FastMath.saturate((height - 130f) / 60f);
                // Each layer covers those before it.
                pixels.put(toByte(1f)).put(toByte(rock)).put(toByte(snow))
                        .put((byte) 0);
            }
        }
        pixels.flip();
        return new Texture2D(new Image(Image.Format.RGBA8, size, size, pixels, ColorSpace.Linear));
    }

    private static byte toByte(float value) {
        return (byte) Math.round(255f * FastMath.saturate(value));
    }

    @Override
    public void simpleUpdate(float tpf) {
        // Keep the camera above the ground. The height is unknown outside of the terrain, and
        // until the first tiles arrive.
        Vector3f location = cam.getLocation();
        float ground = terrain.getHeight(new Vector2f(location.x, location.z));
        if (!Float.isNaN(ground) && location.y < ground + 2f) {
            cam.setLocation(location.setY(ground + 2f));
        }
    }
}
