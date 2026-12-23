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
package org.jmonkeyengine.screenshottests.scenarios.material;

import com.jme3.asset.TextureKey;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.BloomFilter;
import com.jme3.post.filters.BloomFilter.GlowMode;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.shape.Quad;
import com.jme3.shader.VarType;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture.WrapMode;
import java.nio.FloatBuffer;
import org.jmonkeyengine.screenshottests.testframework.Scenario;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * Compares the texture transforms of the PBRLighting material with meshes whose
 * texture coordinates were changed in the same way.
 */
public class ScenarioTextureTransforms {

    private ScenarioTextureTransforms() {
    }

    public static ScreenshotTest testTextureTransforms() {
        return new ScreenshotTest(
                new Scenario("Mesh", new Transforms(false)),
                new Scenario("Material", new Transforms(true)))
                .setFramesToTakeScreenshotsOn(2);
    }

    private static class Transforms extends MaterialFeatures {

        private final boolean inMaterial;

        Transforms(boolean inMaterial) {
            super("Common/MatDefs/Light/PBRLighting.j3md", true);
            this.inMaterial = inMaterial;
        }

        @Override
        protected void addFeatures() {
            DirectionalLight sun = new DirectionalLight(
                    new Vector3f(-0.5f, -0.7f, -0.8f).normalizeLocal(), new ColorRGBA(3, 3, 3, 1));
            root.addLight(sun);
            // The other passes have to agree where the textures are.
            DirectionalLightShadowRenderer shadows = new DirectionalLightShadowRenderer(assetManager, 1024, 1);
            shadows.setLight(sun);
            getApplication().getViewPort().addProcessor(shadows);
            FilterPostProcessor filters = new FilterPostProcessor(assetManager);
            filters.addFilter(new BloomFilter(GlowMode.Objects));
            getApplication().getViewPort().addProcessor(filters);

            String monkey = "Textures/ColoredTex/Monkey.png";
            String bricks = "Textures/Terrain/BrickWall/BrickWall.jpg";
            String brickNormals = "Textures/Terrain/BrickWall/BrickWall_normal.jpg";

            addTexture(0, create(0, 2, 0, 0), "BaseColorMap", monkey);
            addTexture(0, create(0.5f, 1, 0, 0), "BaseColorMap", monkey);
            addTexture(0, create(0, 1, 0.3f, 0.1f), "BaseColorMap", monkey);
            addTexture(0, create(-0.8f, 1.7f, 0.2f, 0.4f), "BaseColorMap", monkey);
            addTexture(1, null, "BaseColorMap", monkey);
            addTexture(1, create(0.7f, 3, 0.2f, 0), "BaseColorMap", monkey);
            addTexture(0, create(0.4f, 1.5f, 0, 0.5f), "NormalMap", brickNormals);
            addTexture(1, create(0, 4, 0, 0), "NormalMap", brickNormals);
            Material material = addTexture(0, create(0.3f, 2, 0, 0), "BaseColorMap", bricks);
            setTexture(material, 0, create(0.3f, 2, 0, 0), "NormalMap", brickNormals);
            addTexture(0, create(0.3f, 2, 0, 0), "LightMap", bricks);
            addTexture(0, create(0.3f, 2, 0, 0), "MetallicRoughnessMap", monkey);

            material = addTexture(1, create(0.6f, 2, 0, 0.1f), "EmissiveMap", monkey);
            material.setColor("Emissive", ColorRGBA.White);
            for (int set = 0; set < 2; set++) {
                material = addTexture(set, create(0.6f, 3, 0, 0.1f), "BaseColorMap", monkey);
                material.setFloat("AlphaDiscardThreshold", 0.5f);
                getLast().setShadowMode(ShadowMode.CastAndReceive);
            }

            Geometry wall = new Geometry("Wall", new Quad(14, 12));
            wall.setLocalTranslation(-3, -9, -1.5f);
            wall.setMaterial(new Material(assetManager, "Common/MatDefs/Light/PBRLighting.j3md"));
            wall.getMaterial().setFloat("Metallic", 0);
            wall.setShadowMode(ShadowMode.Receive);
            root.attachChild(wall);
        }

        private static Matrix3f create(float angle, float scale, float offsetU, float offsetV) {
            float cos = FastMath.cos(angle) * scale;
            float sin = FastMath.sin(angle) * scale;
            // Not the same in both directions, to notice wrong orders
            return new Matrix3f(cos, sin * 0.7f, offsetU, -sin, cos * 0.7f, offsetV, 0, 0, 1);
        }

        private Material addTexture(int set, Matrix3f transform, String map, String texture) {
            Material material = add();
            material.setFloat("Metallic", 0);
            material.setFloat("Roughness", 0.5f);
            setTexture(material, set, transform, map, texture);
            if (!inMaterial) {
                Mesh mesh = getLast().getMesh();
                FloatBuffer source = mesh.getFloatBuffer(set == 0 ? Type.TexCoord : Type.TexCoord2);
                float[] texCoords = new float[source.limit()];
                for (int i = 0; i < texCoords.length; i += 2) {
                    Vector3f texCoord = new Vector3f(source.get(i), source.get(i + 1), 1);
                    if (transform != null) {
                        transform.mult(texCoord, texCoord);
                    }
                    texCoords[i] = texCoord.x;
                    texCoords[i + 1] = texCoord.y;
                }
                mesh.setBuffer(Type.TexCoord, 2, texCoords);
            }
            return material;
        }

        private void setTexture(Material material, int set, Matrix3f transform, String map, String name) {
            Texture texture = assetManager.loadTexture(new TextureKey(name, true));
            texture.setWrap(WrapMode.Repeat);
            material.setTexture(map, texture);
            if (inMaterial) {
                material.setBoolean("UseTextureTransforms", true);
                if (transform != null) {
                    material.setParam(map + "Transform", VarType.Matrix3, transform);
                }
                if (set != 0) {
                    material.setInt(map + "TexCoord", set);
                }
            }
        }
    }
}
