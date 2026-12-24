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
package org.jmonkeyengine.screenshottests.framegraph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.jme3.app.SimpleApplication;
import com.jme3.asset.AssetManager;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.material.TechniqueDef;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.instancing.InstancedNode;
import com.jme3.scene.shape.Sphere;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import com.jme3.util.mikktspace.MikktspaceTangentGenerator;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Checks normal maps on objects with an uneven scale. They must look like objects whose
 * vertices have that shape already.
 */
@Tag("integration")
public class TestStretchedNormalMaps {

    private static final int SIZE = 128;
    private static final Vector3f SCALE = new Vector3f(1.5f, 0.4f, 0.8f);

    @ParameterizedTest
    @CsvSource({
        "Common/MatDefs/Light/Lighting.j3md, false, false",
        "Common/MatDefs/Light/Lighting.j3md, true, false",
        "Common/MatDefs/Light/Lighting.j3md, false, true",
        "Common/MatDefs/Light/PBRLighting.j3md, false, false",
        "Common/MatDefs/Light/PBRLighting.j3md, false, true",
        "Common/MatDefs/Terrain/TerrainLighting.j3md, false, false",
        "Common/MatDefs/Terrain/TerrainLighting.j3md, true, false"
    })
    void looksLikeAStretchedMesh(String definition, boolean singlePass, boolean instanced) throws Exception {
        Consumer<SimpleApplication> setup = app -> {
            Mesh ball = new Sphere(48, 48, 1f);
            MikktspaceTangentGenerator.generate(ball);
            Material material = createMaterial(app.getAssetManager(), definition);
            Geometry scaled = new Geometry("Scaled", ball);
            scaled.setMaterial(material);
            scaled.setLocalScale(SCALE);
            Geometry baked = new Geometry("Baked", stretch(ball));
            baked.setMaterial(material);
            for (Geometry geometry : new Geometry[]{scaled, baked}) {
                geometry.setLocalRotation(new Quaternion().fromAngles(0.5f, 0.4f, 0.7f));
                if (instanced) {
                    InstancedNode node = new InstancedNode(geometry.getName());
                    node.attachChild(geometry);
                    app.getRootNode().attachChild(node);
                } else {
                    app.getRootNode().attachChild(geometry);
                }
            }
            if (instanced) {
                material.setBoolean("UseInstancing", true);
                app.getRootNode().getChildren().forEach(node -> ((InstancedNode) node).instance());
            }
            app.getRootNode().addLight(new AmbientLight(ColorRGBA.DarkGray));
            app.getRootNode().addLight(new DirectionalLight(new Vector3f(-1f, -0.5f, -0.6f).normalizeLocal()));
            app.getRenderManager().setPreferredLightMode(singlePass ? TechniqueDef.LightMode.SinglePass
                    : TechniqueDef.LightMode.MultiPass);
            app.getCamera().setLocation(new Vector3f(0f, 0f, 3.5f));
            app.getCamera().lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        };
        List<HdrRenderer.Frame> frames = HdrRenderer.render(SIZE, SIZE, setup,
                List.of(app -> show(app, "Scaled"), app -> show(app, "Baked")));
        HdrRenderer.Frame scaled = frames.get(0);
        HdrRenderer.Frame baked = frames.get(1);
        double difference = 0;
        double light = 0;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                light += baked.get(x, y, 1);
                difference += Math.abs(scaled.get(x, y, 1) - baked.get(x, y, 1));
            }
        }
        String message = definition + ": light " + light + ", difference " + difference;
        System.out.println(message);
        assertTrue(light > 100, message);
        assertEquals(0.0, difference / light, 0.002, message);
    }

    private static void show(SimpleApplication app, String name) {
        app.getRootNode().getChildren().forEach(child -> child.setCullHint(
                child.getName().equals(name) ? Geometry.CullHint.Never : Geometry.CullHint.Always));
    }

    private static Material createMaterial(AssetManager assetManager, String definition) {
        Material material = new Material(assetManager, definition);
        Texture white = createTexture(255, 255, 255);
        // The normal leans to the side and up.
        Texture bump = createTexture(200, 190, 215);
        if (definition.contains("Terrain")) {
            material.setTexture("DiffuseMap", white);
            material.setTexture("AlphaMap", createTexture(255, 0, 0));
            material.setFloat("DiffuseMap_0_scale", 1f);
            material.setTexture("NormalMap", bump);
        } else {
            material.setTexture("NormalMap", bump);
            if (material.getMaterialDef().getMaterialParam("Metallic") != null) {
                material.setFloat("Metallic", 0f);
                material.setFloat("Roughness", 0.5f);
            } else {
                material.setTexture("DiffuseMap", white);
            }
        }
        return material;
    }

    private static Texture createTexture(int red, int green, int blue) {
        ByteBuffer data = BufferUtils.createByteBuffer(4);
        data.put((byte) red).put((byte) green).put((byte) blue).put((byte) 255).flip();
        Texture2D texture = new Texture2D(new Image(Image.Format.RGBA8, 1, 1, data, ColorSpace.Linear));
        texture.setWrap(Texture.WrapMode.Repeat);
        return texture;
    }

    /** Copies a mesh, with the scale in its vertices. */
    private static Mesh stretch(Mesh mesh) {
        Mesh result = mesh.deepClone();
        FloatBuffer positions = result.getFloatBuffer(Type.Position);
        FloatBuffer normals = result.getFloatBuffer(Type.Normal);
        FloatBuffer tangents = result.getFloatBuffer(Type.Tangent);
        Vector3f vector = new Vector3f();
        for (int i = 0; i < result.getVertexCount(); i++) {
            BufferUtils.populateFromBuffer(vector, positions, i);
            BufferUtils.setInBuffer(vector.multLocal(SCALE), positions, i);
            BufferUtils.populateFromBuffer(vector, normals, i);
            BufferUtils.setInBuffer(vector.divideLocal(SCALE).normalizeLocal(), normals, i);
            vector.set(tangents.get(4 * i), tangents.get(4 * i + 1), tangents.get(4 * i + 2));
            vector.multLocal(SCALE).normalizeLocal();
            tangents.put(4 * i, vector.x).put(4 * i + 1, vector.y).put(4 * i + 2, vector.z);
        }
        result.updateBound();
        return result;
    }
}
