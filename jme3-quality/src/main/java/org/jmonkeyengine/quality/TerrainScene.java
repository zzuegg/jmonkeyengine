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
package org.jmonkeyengine.quality;

import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.terrain.streaming.NoiseTileSource;
import com.jme3.terrain.streaming.StreamingTerrain;
import com.jme3.terrain.streaming.TerrainWeightSource;
import com.jme3.texture.Texture;

/**
 * A low flight over streamed terrain whose material hides how often its textures repeat. Not
 * listed in {@link Scenes} because the released engine cannot draw it: select it by the name of its
 * class, and use --warmup=80, because the terrain takes some frames to load.
 */
public class TerrainScene implements QualityScene {

    private final boolean hideTiling;

    public TerrainScene() {
        this(true);
    }

    private TerrainScene(boolean hideTiling) {
        this.hideTiling = hideTiling;
    }

    /**
     * The same with plainly repeated textures, to compare with.
     */
    public static class Repeating extends TerrainScene {
        public Repeating() {
            super(false);
        }
    }

    /**
     * The same with a second layer of grass, whose alpha map is streamed.
     */
    public static class Painted extends TerrainScene {
        @Override
        protected void prepare(SceneContext context, StreamingTerrain terrain, Material material) {
            material.setTexture("AlbedoMap_1", loadTexture(context, "splat/grass.jpg"));
            material.setFloat("AlbedoMap_1_scale", 8f);
            material.setFloat("Roughness_1", 0.9f);
            terrain.setWeightSource(new Patches());
        }
    }

    /** Rock everywhere, with patches of grass on it. */
    private static class Patches extends NoiseTileSource implements TerrainWeightSource {

        Patches() {
            super(128, 6, 8, 120f, 6f);
        }

        @Override
        public int getNumMaps() {
            return 1;
        }

        @Override
        public int getSamplesPerCell() {
            return 1;
        }

        @Override
        public boolean loadWeights(int level, int x, int z, byte[] weights) {
            float[] noise = new float[weights.length / 4];
            loadTile(level, x, z, noise);
            for (int i = 0; i < noise.length; i++) {
                weights[4 * i] = (byte) 255;
                weights[4 * i + 1] = (byte) (255 * FastMath.saturate(0.5f + noise[i]));
            }
            return true;
        }
    }

    protected void prepare(SceneContext context, StreamingTerrain terrain, Material material) {
        // Nothing more to do with a single layer.
    }

    @Override
    public void init(SceneContext context) {
        context.getViewPort().setBackgroundColor(new ColorRGBA(0.4f, 0.55f, 0.8f, 1f));
        context.getCamera().setFrustumPerspective(60f,
                context.getCamera().getWidth() / (float) context.getCamera().getHeight(), 1f, 20000f);

        Material material
                = new Material(context.getAssetManager(), "Common/MatDefs/Terrain/PBRTerrain.j3md");
        material.setTexture("AlbedoMap_0", loadTexture(context, "Rock2/rock.jpg"));
        material.setTexture("NormalMap_0", loadTexture(context, "Rock/Rock_normal.png"));
        material.setFloat("AlbedoMap_0_scale", 8f);
        material.setFloat("Roughness_0", 0.9f);
        material.setBoolean("HideTiling", hideTiling);

        StreamingTerrain terrain = new StreamingTerrain(
                "terrain", new NoiseTileSource(128, 6, 3, 1500f, 300f));
        // No background threads, so that every recording is the same.
        terrain.setExecutor(Runnable::run);
        terrain.setMaxUploadsPerFrame(Integer.MAX_VALUE);
        terrain.setLodFadeTime(0f);
        prepare(context, terrain, material);
        terrain.setMaterial(material);
        terrain.setCamera(context.getCamera());
        context.getRootNode().attachChild(terrain);

        context.getRootNode().addLight(new AmbientLight(new ColorRGBA(0.3f, 0.3f, 0.35f, 1f)));
        context.getRootNode().addLight(new DirectionalLight(
                new Vector3f(-0.8f, -0.5f, 0.35f).normalizeLocal(), ColorRGBA.White.mult(3f)));
    }

    private static Texture loadTexture(SceneContext context, String name) {
        Texture texture = context.getAssetManager().loadTexture("Textures/Terrain/" + name);
        texture.setWrap(Texture.WrapMode.Repeat);
        return texture;
    }

    @Override
    public void update(SceneContext context, float time) {
        context.getCamera().setLocation(new Vector3f(10f * time, 200f, 60f * time));
        context.getCamera().setRotation(new Quaternion().fromAngles(0.35f, 0.1f * time, 0f));
    }
}
