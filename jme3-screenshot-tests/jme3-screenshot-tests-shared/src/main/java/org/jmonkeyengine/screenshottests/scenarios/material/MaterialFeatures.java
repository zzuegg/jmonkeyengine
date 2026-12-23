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
import com.jme3.util.BufferUtils;
import com.jme3.util.TangentBinormalGenerator;
import java.nio.FloatBuffer;
import java.util.function.Function;
import org.jmonkeyengine.screenshottests.testframework.Scenario;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * Shows the features of a material definition, each on an object of its own.
 */
abstract class MaterialFeatures extends BaseAppState {

    private static final int COLUMNS = 5;

    private String definition;
    private final boolean useSlang;
    private int count;
    protected AssetManager assetManager;
    protected Node root;

    /**
     * @param definition the asset path of the material definition
     * @param useSlang false to use the GLSL shaders
     */
    MaterialFeatures(String definition, boolean useSlang) {
        this.definition = definition;
        this.useSlang = useSlang;
    }

    /**
     * Creates a test that the GLSL and the Slang shaders look the same.
     *
     * @param create creates the features, with Slang if the argument is true
     */
    static ScreenshotTest compareLanguages(Function<Boolean, MaterialFeatures> create) {
        return new ScreenshotTest(
                new Scenario("GLSL", create.apply(false)),
                new Scenario("Slang", create.apply(true)));
    }

    /**
     * Adds the objects, by calls to {@link #add()} and similar methods.
     */
    protected abstract void addFeatures();

    @Override
    protected void initialize(Application app) {
        selectLanguage(app, useSlang);
        assetManager = app.getAssetManager();
        root = ((SimpleApplication) app).getRootNode();
        app.getViewPort().setBackgroundColor(new ColorRGBA(0.1f, 0.1f, 0.15f, 1));
        addFeatures();

        int rows = (count + COLUMNS - 1) / COLUMNS;
        app.getCamera().setLocation(new Vector3f(3.75f, 0.5f - rows, 3 * Math.max(rows, 4)));
    }

    /**
     * Chooses the shaders that the materials of an application use.
     */
    static void selectLanguage(Application app, boolean useSlang) {
        if (!useSlang) {
            app.getRenderer().getCaps().remove(Caps.Slang);
        } else if (!app.getRenderer().getCaps().contains(Caps.Slang)
                && !Boolean.getBoolean("jme.screenshot.precompiledSlang")) {
            throw new IllegalStateException("This renderer cannot use Slang.");
        }
    }

    /**
     * Changes the material definition of the objects that are added next.
     */
    protected void setDefinition(String definition) {
        this.definition = definition;
    }

    /**
     * Adds a box with a new material.
     *
     * @return the material, to be changed by the caller
     */
    protected Material add() {
        Material material = new Material(assetManager, definition);
        Geometry geometry = new Geometry("Feature " + count, createMesh());
        geometry.setMaterial(material);
        geometry.rotate(0.4f, 0.5f, 0);
        place(geometry);
        root.attachChild(geometry);
        return material;
    }

    /**
     * Adds a box with a tiny mesh that is scaled up, as large objects are.
     */
    protected Material addScaled() {
        Material material = add();
        FloatBuffer positions = getLast().getMesh().getFloatBuffer(VertexBuffer.Type.Position);
        for (int i = 0; i < positions.limit(); i++) {
            positions.put(i, positions.get(i) / 20000);
        }
        getLast().getMesh().updateBound();
        getLast().setLocalScale(20000);
        return material;
    }

    protected Geometry getLast() {
        return (Geometry) root.getChild(root.getQuantity() - 1);
    }

    private void place(Spatial spatial) {
        spatial.setLocalTranslation(count % COLUMNS * 1.9f, count / COLUMNS * -2f - 0.5f, 0);
        count++;
    }

    /**
     * Creates a box with colors, tangents and two sets of texture coordinates.
     */
    static Mesh createMesh() {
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
        TangentBinormalGenerator.generate(mesh);
        return mesh;
    }

    /**
     * Adds a box that is moved by bones.
     */
    protected Material addSkinned() {
        Material material = add();
        skin(getLast());
        return material;
    }

    /**
     * Moves a geometry by 3 bones.
     */
    static void skin(Geometry geometry) {
        Material material = geometry.getMaterial();
        Mesh mesh = geometry.getMesh();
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

    /**
     * Adds a box with morph targets.
     *
     * @param bufferCount 1 for positions, 2 for normals too, 3 for tangents
     *     too
     */
    protected Material addMorphed(int targetCount, int bufferCount) {
        Material material = add();
        morph(getLast(), targetCount, bufferCount);
        return material;
    }

    /**
     * Moves a geometry by morph targets, see {@link #addMorphed(int, int)}.
     */
    static void morph(Geometry geometry, int targetCount, int bufferCount) {
        Material material = geometry.getMaterial();
        Mesh mesh = geometry.getMesh();
        float[] morphWeights = new float[targetCount];
        for (int buffer = 0; buffer < targetCount * bufferCount; buffer++) {
            float[] offsets = new float[mesh.getVertexCount() * 3];
            for (int i = 0; i < offsets.length; i++) {
                offsets[i] = (i * (buffer + 3)) % 7 / 10f - 0.3f;
            }
            mesh.setBuffer(VertexBuffer.Type.values()[
                    VertexBuffer.Type.MorphTarget0.ordinal() + buffer], 3, offsets);
        }
        for (int target = 0; target < targetCount; target++) {
            morphWeights[target] = 0.8f - 0.2f * target;
        }
        material.setInt("NumberOfMorphTargets", targetCount);
        material.setInt("NumberOfTargetsBuffers", bufferCount);
        material.setParam("MorphWeights", VarType.FloatArray, morphWeights);
    }

    /**
     * Adds spheres that are drawn as instances of one mesh.
     */
    protected Material addInstanced() {
        return addInstanced(createSphere());
    }

    /**
     * Adds instances of a mesh, which should have a size of about 0.6.
     */
    protected Material addInstanced(Mesh mesh) {
        Material material = new Material(assetManager, definition);
        InstancedNode node = createInstances(mesh, material);
        place(node);
        root.attachChild(node);
        return material;
    }

    static Mesh createSphere() {
        Mesh mesh = new Sphere(12, 12, 0.3f);
        TangentBinormalGenerator.generate(mesh);
        return mesh;
    }

    /**
     * Creates a node that draws 4 instances of a mesh.
     */
    static InstancedNode createInstances(Mesh mesh, Material material) {
        material.setBoolean("UseInstancing", true);
        InstancedNode node = new InstancedNode("Instanced");
        for (int i = 0; i < 4; i++) {
            Geometry geometry = new Geometry("Instance " + i, mesh);
            geometry.setMaterial(material);
            geometry.setLocalTranslation(i % 2 * 0.7f - 0.35f, i / 2 * 0.7f - 0.35f, 0);
            geometry.rotate(i, i * 2, 0);
            geometry.setLocalScale(1, 0.6f + 0.1f * i, 1);
            node.attachChild(geometry);
        }
        node.instance();
        return node;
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
