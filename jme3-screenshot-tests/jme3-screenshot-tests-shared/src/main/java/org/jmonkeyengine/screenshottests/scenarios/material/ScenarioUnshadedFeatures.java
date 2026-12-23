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

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Caps;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.VertexBuffer;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Sphere;
import com.jme3.shader.VarType;
import com.jme3.texture.Texture;
import com.jme3.util.BufferUtils;
import org.jmonkeyengine.screenshottests.testframework.Scenario;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * Renders the features of the Unshaded material with its GLSL shaders and with
 * its Slang shaders. Both must look the same.
 */
public class ScenarioUnshadedFeatures {

    private ScenarioUnshadedFeatures() {
    }

    public static ScreenshotTest testUnshadedFeatures() {
        return new ScreenshotTest(
                new Scenario("GLSL", new UnshadedFeatures(false)),
                new Scenario("Slang", new UnshadedFeatures(true)))
                .setFramesToTakeScreenshotsOn(1, 5);
    }

    private static class UnshadedFeatures extends BaseAppState {

        private final boolean useSlang;
        private Node root;
        private AssetManager assetManager;
        private int count;

        UnshadedFeatures(boolean useSlang) {
            this.useSlang = useSlang;
        }

        @Override
        protected void initialize(Application app) {
            if (!useSlang) {
                app.getRenderer().getCaps().remove(Caps.Slang);
            } else if (!app.getRenderer().getCaps().contains(Caps.Slang)) {
                throw new IllegalStateException("This renderer cannot use Slang.");
            }
            assetManager = app.getAssetManager();
            root = ((SimpleApplication) app).getRootNode();
            app.getCamera().setLocation(new Vector3f(3.75f, -2.5f, 9));
            app.getViewPort().setBackgroundColor(new ColorRGBA(0.1f, 0.1f, 0.15f, 1));

            Texture monkey = assetManager.loadTexture("Interface/Logo/Monkey.jpg");
            Texture rock = assetManager.loadTexture("Textures/Terrain/splat/dirt.jpg");
            Texture leaves = assetManager.loadTexture(new TextureKey("Textures/Sky/Path.hdr", true));

            add().setColor("Color", new ColorRGBA(1, 0.5f, 0.1f, 1));
            add().setTexture("ColorMap", monkey);

            Material lightMap = add();
            lightMap.setTexture("ColorMap", monkey);
            lightMap.setTexture("LightMap", rock);

            Material separate = add();
            separate.setTexture("ColorMap", monkey);
            separate.setTexture("LightMap", rock);
            separate.setBoolean("SeparateTexCoord", true);

            add().setBoolean("VertexColor", true);

            Material hsv = add();
            hsv.setTexture("ColorMap", rock);
            hsv.setVector3("HSVOffset", new Vector3f(0.4f, 0.3f, 0.1f));

            Material gray = add();
            gray.setTexture("ColorMap", rock);
            gray.setFloat("DesaturationValue", 0.8f);

            Material discard = add();
            discard.setBoolean("VertexColor", true);
            discard.setFloat("AlphaDiscardThreshold", 0.5f);

            addSkinned();
            addMorphed(1);
            addMorphed(3);
            addInstanced();

            // Uses two materials with the same shader in turn, and changes one.
            Material tinted = add();
            tinted.setTexture("ColorMap", leaves);
            tinted.setColor("Color", ColorRGBA.Red);
            Material tinted2 = add();
            tinted2.setTexture("ColorMap", monkey);
            tinted2.setColor("Color", ColorRGBA.Green);

            Material points = add();
            points.setFloat("PointSize", 6);
            Geometry pointCloud = (Geometry) root.getChild(root.getQuantity() - 1);
            Mesh mesh = pointCloud.getMesh();
            mesh.setMode(Mesh.Mode.Points);
        }

        private Material add() {
            Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
            Geometry geometry = new Geometry("Feature " + count, createMesh());
            geometry.setMaterial(material);
            geometry.rotate(0.4f, 0.5f, 0);
            place(geometry);
            root.attachChild(geometry);
            return material;
        }

        private void place(Spatial spatial) {
            spatial.setLocalTranslation(count % 5 * 1.9f, count / 5 * -2f - 0.5f, 0);
            count++;
        }

        private static Mesh createMesh() {
            Mesh mesh = new Box(0.6f, 0.6f, 0.6f);
            int vertexCount = mesh.getVertexCount();
            float[] colors = new float[vertexCount * 4];
            float[] texCoords = new float[vertexCount * 2];
            for (int i = 0; i < vertexCount; i++) {
                colors[i * 4] = i % 2;
                colors[i * 4 + 1] = i % 3 / 2f;
                colors[i * 4 + 2] = i % 5 / 4f;
                colors[i * 4 + 3] = i % 4 / 3f;
                texCoords[i * 2] = i % 4 < 2 ? 0 : 0.5f;
                texCoords[i * 2 + 1] = i % 4 == 0 || i % 4 == 3 ? 0 : 0.5f;
            }
            mesh.setBuffer(VertexBuffer.Type.Color, 4, colors);
            mesh.setBuffer(VertexBuffer.Type.TexCoord2, 2, texCoords);
            return mesh;
        }

        private void addSkinned() {
            Material material = add();
            material.setTexture("ColorMap", assetManager.loadTexture("Interface/Logo/Monkey.jpg"));
            Mesh mesh = ((Geometry) root.getChild(root.getQuantity() - 1)).getMesh();
            int vertexCount = mesh.getVertexCount();
            float[] weights = new float[vertexCount * 4];
            byte[] indices = new byte[vertexCount * 4];
            for (int i = 0; i < vertexCount; i++) {
                weights[i * 4] = 0.75f;
                weights[i * 4 + 1] = 0.25f;
                indices[i * 4] = (byte) (i % 2);
                indices[i * 4 + 1] = 2;
            }
            mesh.setBuffer(VertexBuffer.Type.HWBoneWeight, 4, weights);
            VertexBuffer indexBuffer = new VertexBuffer(VertexBuffer.Type.HWBoneIndex);
            indexBuffer.setupData(VertexBuffer.Usage.Static, 4, VertexBuffer.Format.UnsignedByte,
                    BufferUtils.createByteBuffer(indices));
            mesh.setBuffer(indexBuffer);

            Matrix4f[] bones = {new Matrix4f(), new Matrix4f(), new Matrix4f()};
            bones[1].setTranslation(0.3f, 0.2f, 0);
            bones[2].setTransform(new Vector3f(0, 0.4f, 0), Vector3f.UNIT_XYZ,
                    new Quaternion().fromAngles(0, 0, FastMath.QUARTER_PI)
                            .toRotationMatrix());
            material.setInt("NumberOfBones", bones.length);
            material.setParam("BoneMatrices", VarType.Matrix4Array, bones);
        }

        private void addMorphed(int targetCount) {
            Material material = add();
            material.setBoolean("VertexColor", true);
            Mesh mesh = ((Geometry) root.getChild(root.getQuantity() - 1)).getMesh();
            float[] morphWeights = new float[targetCount];
            for (int target = 0; target < targetCount; target++) {
                float[] offsets = new float[mesh.getVertexCount() * 3];
                for (int i = 0; i < offsets.length; i++) {
                    offsets[i] = (i * (target + 3)) % 7 / 10f - 0.3f;
                }
                mesh.setBuffer(VertexBuffer.Type.values()[
                        VertexBuffer.Type.MorphTarget0.ordinal() + target], 3, offsets);
                morphWeights[target] = 0.8f - 0.2f * target;
            }
            material.setInt("NumberOfMorphTargets", targetCount);
            material.setInt("NumberOfTargetsBuffers", 1);
            material.setParam("MorphWeights", VarType.FloatArray, morphWeights);
        }

        private void addInstanced() {
            Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
            material.setBoolean("UseInstancing", true);
            material.setTexture("ColorMap", assetManager.loadTexture("Interface/Logo/Monkey.jpg"));
            InstancedNode node = new InstancedNode("Instanced");
            Mesh mesh = new Sphere(12, 12, 0.3f);
            for (int i = 0; i < 4; i++) {
                Geometry geometry = new Geometry("Instance " + i, mesh);
                geometry.setMaterial(material);
                geometry.setLocalTranslation(i % 2 * 0.7f - 0.35f, i / 2 * 0.7f - 0.35f, 0);
                geometry.rotate(i, i * 2, 0);
                geometry.setLocalScale(1, 0.6f + 0.1f * i, 1);
                node.attachChild(geometry);
            }
            place(node);
            node.instance();
            root.attachChild(node);
        }

        @Override
        public void update(float tpf) {
            Geometry changing = (Geometry) root.getChild("Feature 12");
            changing.getMaterial().setColor("Color",
                    ((ColorRGBA) changing.getMaterial().getParam("Color").getValue())
                            .add(new ColorRGBA(-0.1f, 0.1f, 0, 0)));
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
