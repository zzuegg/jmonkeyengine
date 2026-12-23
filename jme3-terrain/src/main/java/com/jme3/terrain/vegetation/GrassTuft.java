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
package com.jme3.terrain.vegetation;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer.Type;
import java.util.Random;

/**
 * Creates tufts of grass whose blades are made of triangles. They need no texture, and stay calm
 * in the distance, because blades become wider there while their number decreases.
 *
 * <pre>
 * GrassTuft tuft = new GrassTuft();
 * VegetationType grass = new VegetationType("grass");
 * grass.addModel(tuft.create(assetManager, 3), 20f);
 * grass.addModel(tuft.create(assetManager, 1), 90f);
 * grass.setDensity(4f);
 * grass.setAlignment(VegetationType.Alignment.Shear);
 * grass.setThinningStart(0.2f);
 * </pre>
 */
public class GrassTuft {

    private int numBlades = 24;
    private float radius = 0.35f;
    private float height = 0.5f;
    private float bladeWidth = 0.025f;
    private float curvature = 0.5f;
    private final ColorRGBA rootColor = new ColorRGBA(0.03f, 0.07f, 0.01f, 1f);
    private final ColorRGBA tipColor = new ColorRGBA(0.19f, 0.32f, 0.06f, 1f);
    private long seed = 1;

    /**
     * Sets the number of blades.
     *
     * @param numBlades the number (&ge;1, default=24)
     */
    public void setNumBlades(int numBlades) {
        this.numBlades = numBlades;
    }

    /**
     * Sets the size.
     *
     * @param radius the radius of the circle in which blades grow (default=0.35)
     * @param height the length of the longest blades (default=0.5)
     * @param bladeWidth the width of a blade at its root (default=0.025)
     */
    public void setSize(float radius, float height, float bladeWidth) {
        this.radius = radius;
        this.height = height;
        this.bladeWidth = bladeWidth;
    }

    /**
     * Sets how much the blades bend over.
     *
     * @param curvature from 0 for straight blades to 1 (default=0.5)
     */
    public void setCurvature(float curvature) {
        this.curvature = curvature;
    }

    /**
     * Sets the colors, in linear color space.
     *
     * @param root the color near the ground (unaffected)
     * @param tip the color of the tips (unaffected)
     */
    public void setColors(ColorRGBA root, ColorRGBA tip) {
        this.rootColor.set(root);
        this.tipColor.set(tip);
    }

    /**
     * Sets the seed. Tufts with the same seed have the same blades, whatever their detail.
     *
     * @param seed the seed (default=1)
     */
    public void setSeed(long seed) {
        this.seed = seed;
    }

    /**
     * Creates a tuft with its material.
     *
     * @param assetManager for loading the material definition
     * @param segments the number of segments of each blade (&ge;1). A blade has
     *     2 * segments - 1 triangles.
     * @return a new geometry
     */
    public Geometry create(AssetManager assetManager, int segments) {
        if (segments < 1) {
            throw new IllegalArgumentException("A blade needs at least one segment.");
        }
        int verticesPerBlade = 2 * segments + 1;
        int numVertices = numBlades * verticesPerBlade;
        float[] positions = new float[3 * numVertices];
        float[] normals = new float[3 * numVertices];
        float[] tangents = new float[4 * numVertices];
        float[] texCoords = new float[2 * numVertices];
        float[] sides = new float[2 * numVertices];
        float[] colors = new float[4 * numVertices];
        int[] indices = new int[numBlades * (2 * segments - 1) * 3];

        Random random = new Random(seed);
        int vertex = 0;
        int index = 0;
        Vector3f position = new Vector3f();
        ColorRGBA color = new ColorRGBA();
        for (int blade = 0; blade < numBlades; blade++) {
            float distance = radius * FastMath.sqrt(random.nextFloat());
            float angle = random.nextFloat() * FastMath.TWO_PI;
            float rootX = distance * FastMath.cos(angle);
            float rootZ = distance * FastMath.sin(angle);
            float direction = random.nextFloat() * FastMath.TWO_PI;
            float forwardX = FastMath.cos(direction);
            float forwardZ = FastMath.sin(direction);
            Vector3f side = new Vector3f(-forwardZ, 0f, forwardX);
            float length = height * (0.55f + 0.45f * random.nextFloat());
            float lean = length * curvature * (0.4f + 0.8f * random.nextFloat());
            float brightness = 0.8f + 0.4f * random.nextFloat();

            int first = vertex;
            for (int row = 0; row <= segments; row++) {
                float t = (float) row / segments;
                // a parabola that starts upright
                float forward = lean * t * t;
                float up = length * t * (1f - 0.25f * curvature * t);
                Vector3f along = new Vector3f(2f * lean * t * forwardX,
                        length * (1f - 0.5f * curvature * t), 2f * lean * t * forwardZ);
                Vector3f normal = along.cross(side).normalizeLocal();
                float halfWidth = 0.5f * bladeWidth * (1f - t * t);
                int numSides = row == segments ? 1 : 2;
                for (int i = 0; i < numSides; i++) {
                    float offset = numSides == 1 ? 0f : i == 0 ? -halfWidth : halfWidth;
                    position.set(rootX + forward * forwardX, up, rootZ + forward * forwardZ);
                    position.addLocal(side.x * offset, 0f, side.z * offset);
                    color.interpolateLocal(rootColor, tipColor, t);
                    positions[3 * vertex] = position.x;
                    positions[3 * vertex + 1] = position.y;
                    positions[3 * vertex + 2] = position.z;
                    normals[3 * vertex] = normal.x;
                    normals[3 * vertex + 1] = normal.y;
                    normals[3 * vertex + 2] = normal.z;
                    tangents[4 * vertex] = side.x;
                    tangents[4 * vertex + 1] = side.y;
                    tangents[4 * vertex + 2] = side.z;
                    tangents[4 * vertex + 3] = 1f;
                    texCoords[2 * vertex] = numSides == 1 ? 0.5f : i;
                    texCoords[2 * vertex + 1] = t;
                    // The shader needs this to change the width.
                    sides[2 * vertex] = offset;
                    sides[2 * vertex + 1] = 0.5f * bladeWidth;
                    colors[4 * vertex] = color.r * brightness;
                    colors[4 * vertex + 1] = color.g * brightness;
                    colors[4 * vertex + 2] = color.b * brightness;
                    colors[4 * vertex + 3] = 1f;
                    vertex++;
                }
            }
            for (int row = 0; row < segments; row++) {
                int corner = first + 2 * row;
                indices[index++] = corner;
                indices[index++] = corner + 1;
                indices[index++] = corner + 2;
                if (row < segments - 1) {
                    indices[index++] = corner + 2;
                    indices[index++] = corner + 1;
                    indices[index++] = corner + 3;
                }
            }
        }

        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3, positions);
        mesh.setBuffer(Type.Normal, 3, normals);
        mesh.setBuffer(Type.Tangent, 4, tangents);
        mesh.setBuffer(Type.TexCoord, 2, texCoords);
        mesh.setBuffer(Type.TexCoord2, 2, sides);
        mesh.setBuffer(Type.Color, 4, colors);
        if (numVertices <= 65536) {
            short[] shortIndices = new short[indices.length];
            for (int i = 0; i < indices.length; i++) {
                shortIndices[i] = (short) indices[i];
            }
            mesh.setBuffer(Type.Index, 3, shortIndices);
        } else {
            mesh.setBuffer(Type.Index, 3, indices);
        }
        mesh.setStatic();
        mesh.updateBound();

        Material material = new Material(assetManager, PlantModel.MATERIAL_DEFINITION);
        material.setBoolean("Blades", true);
        material.setBoolean("UseVertexColor", true);
        material.setFloat("Roughness", 0.65f);
        material.setFloat("Metallic", 0f);
        material.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
        Geometry result = new Geometry("grass tuft", mesh);
        result.setMaterial(material);
        return result;
    }
}
