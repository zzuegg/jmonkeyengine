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
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture.WrapMode;
import com.jme3.util.BufferUtils;

/**
 * Shows the features of a terrain material, each on a hill of its own.
 */
abstract class GroundFeatures extends MaterialFeatures {

    private static final int CELLS = 80;

    private final Mesh ground = createGround();

    GroundFeatures(String definition, boolean useSlang) {
        super(definition, useSlang);
    }

    protected Texture load(String name) {
        Texture texture = assetManager.loadTexture(new TextureKey(name, true));
        texture.setWrap(WrapMode.Repeat);
        return texture;
    }

    /**
     * Adds a hill with a new material.
     */
    protected Material addGround() {
        Material material = add();
        getLast().setMesh(ground);
        getLast().rotate(0.5f, 0, 0);
        return material;
    }

    protected void addLights() {
        LightProbe probe = (LightProbe) assetManager.loadAsset(
                "Scenes/LightProbes/quarry_Probe.j3o");
        probe.setAreaType(LightProbe.AreaType.Spherical);
        probe.setPosition(new Vector3f(3, -4, 2));
        probe.getArea().setRadius(30);
        root.addLight(probe);
        root.addLight(new AmbientLight(new ColorRGBA(0.6f, 0.6f, 0.7f, 1)));
        root.addLight(new DirectionalLight(new Vector3f(-0.3f, -0.6f, -1).normalizeLocal(),
                new ColorRGBA(1.5f, 1.4f, 1.2f, 1)));
        root.addLight(new PointLight(new Vector3f(1, -3, 2), new ColorRGBA(8, 1, 1, 1), 6));
        root.addLight(new SpotLight(new Vector3f(8, 0, 3), new Vector3f(-1, -0.7f, -0.6f)
                .normalizeLocal(), 20, new ColorRGBA(8, 8, 40, 1), 0.2f, 0.4f));
    }

    /**
     * Lets the first layers of a material blend.
     */
    protected void setAlphaMap(Material material) {
        material.setTexture("AlphaMap", load("Textures/Terrain/splat/alphamap.png"));
    }

    /**
     * Creates ground with a hill, which is steep enough for tri-planar mapping.
     */
    private static Mesh createGround() {
        int size = CELLS + 1;
        Vector3f[] positions = new Vector3f[size * size];
        Vector3f[] normals = new Vector3f[size * size];
        Vector3f[] tangents = new Vector3f[size * size];
        Vector2f[] texCoords = new Vector2f[size * size];
        ColorRGBA[] colors = new ColorRGBA[size * size];
        int[] indices = new int[CELLS * CELLS * 6];
        int next = 0;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int vertex = z * size + x;
                float u = (float) x / CELLS;
                float v = (float) z / CELLS;
                float fromX = u - 0.5f;
                float fromZ = v - 0.5f;
                float height = 0.7f * (float) Math.exp(-12 * (fromX * fromX + fromZ * fromZ));
                positions[vertex] = new Vector3f(1.6f * fromX, height, 1.6f * fromZ);
                normals[vertex] = new Vector3f(24 * fromX * height / 1.6f, 1,
                        24 * fromZ * height / 1.6f).normalizeLocal();
                tangents[vertex] = new Vector3f(normals[vertex].y, -normals[vertex].x, 0)
                        .normalizeLocal();
                texCoords[vertex] = new Vector2f(u, 1 - v);
                colors[vertex] = new ColorRGBA(u, v, 1, 1);
                if (x < CELLS && z < CELLS) {
                    int[] cell = {vertex, vertex + size, vertex + 1,
                        vertex + 1, vertex + size, vertex + size + 1};
                    for (int index : cell) {
                        indices[next++] = index;
                    }
                }
            }
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, BufferUtils.createFloatBuffer(positions));
        mesh.setBuffer(VertexBuffer.Type.Normal, 3, BufferUtils.createFloatBuffer(normals));
        mesh.setBuffer(VertexBuffer.Type.Tangent, 3, BufferUtils.createFloatBuffer(tangents));
        mesh.setBuffer(VertexBuffer.Type.TexCoord, 2, BufferUtils.createFloatBuffer(texCoords));
        mesh.setBuffer(VertexBuffer.Type.Color, 4, BufferUtils.createFloatBuffer(colors));
        mesh.setBuffer(VertexBuffer.Type.Index, 3, indices);
        mesh.updateBound();
        return mesh;
    }
}
