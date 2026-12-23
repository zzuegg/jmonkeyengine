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

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Creates a pine about 10 units high, so that the vegetation examples have a forest without
 * needing a model.
 */
final class PineFactory {

    private static final int TEXTURE_WIDTH = 512;
    private static final int TEXTURE_HEIGHT = 1024;
    private static final float HEIGHT = 10f;

    private final List<Vector3f> positions = new ArrayList<>();
    private final List<Vector3f> normals = new ArrayList<>();
    private final List<Float> texCoords = new ArrayList<>();
    private final List<Float> colors = new ArrayList<>();
    private final List<Integer> indices = new ArrayList<>();
    private final Random random = new Random(7);

    private PineFactory() {
    }

    /**
     * @param numBranches the number of branches, which get wider if there are fewer
     */
    static Node createPine(AssetManager assetManager, Texture needles, int numBranches) {
        Node pine = new Node("pine");
        PineFactory factory = new PineFactory();
        factory.addTrunk();
        Material bark = new Material(assetManager, "Common/MatDefs/Vegetation/Vegetation.j3md");
        pine.attachChild(factory.createGeometry("trunk", bark));

        factory = new PineFactory();
        float width = 0.42f * FastMath.sqrt(130f / numBranches);
        for (int i = 0; i < numBranches; i++) {
            factory.addBranch(i, (i + 0.5f) / numBranches, width);
        }
        Material leaves = new Material(assetManager, "Common/MatDefs/Vegetation/Vegetation.j3md");
        leaves.setTexture("BaseColorMap", needles);
        leaves.setFloat("AlphaDiscardThreshold", 0.4f);
        leaves.setFloat("Roughness", 0.9f);
        // They point away from the crown, which makes its light and dark sides clear.
        leaves.setBoolean("FixedNormals", true);
        leaves.getAdditionalRenderState().setFaceCullMode(RenderState.FaceCullMode.Off);
        pine.attachChild(factory.createGeometry("needles", leaves));

        bark.setColor("BaseColor", new ColorRGBA(0.09f, 0.055f, 0.035f, 1f));
        bark.setFloat("Roughness", 0.95f);
        return pine;
    }

    private void addTrunk() {
        int sides = 7;
        for (int i = 0; i <= sides; i++) {
            float angle = FastMath.TWO_PI * i / sides;
            Vector3f normal = new Vector3f(FastMath.cos(angle), 0.02f, FastMath.sin(angle));
            addVertex(new Vector3f(normal.x * 0.17f, -0.3f, normal.z * 0.17f), normal, i, 0f, 1f);
            addVertex(new Vector3f(normal.x * 0.01f, HEIGHT * 0.97f, normal.z * 0.01f), normal, i, 8f, 0.6f);
            if (i > 0) {
                addQuad(2 * i - 2, 2 * i, 2 * i - 1, 2 * i + 1);
            }
        }
    }

    private void addBranch(int index, float t, float width) {
        // The top has more branches for its height, since they are short there.
        float height = 1f - FastMath.pow(1f - t, 0.8f);
        float y = HEIGHT * (0.09f + 0.89f * height);
        // The golden angle spreads the branches evenly around the trunk.
        float yaw = 2.39996f * index + 0.6f * random.nextFloat();
        float length = 0.18f + 2.3f * FastMath.pow(1f - height, 0.8f) * (0.72f + 0.45f * random.nextFloat());
        float pitch = FastMath.interpolateLinear(height, -0.05f, 0.7f) + 0.25f * random.nextFloat();
        addBranch(y, yaw, pitch, length, Math.min(width * length, 0.75f));
    }

    /**
     * Adds a branch that hangs down at its end. Its two halves form a roof, so that it is visible
     * from all sides.
     */
    private void addBranch(float y, float yaw, float pitch, float length, float halfWidth) {
        Quaternion rotation = new Quaternion().fromAngles(0f, yaw, 0f);
        int first = positions.size();
        int segments = 3;
        for (int i = 0; i <= segments; i++) {
            float t = (float) i / segments;
            float out = length * t;
            float up = length * (FastMath.sin(pitch) * t - 0.28f * t * t);
            for (int side = -1; side <= 1; side++) {
                float drop = side == 0 ? 0f : -0.45f * halfWidth;
                Vector3f position = rotation.mult(new Vector3f(side * halfWidth, up + drop, out));
                position.y += y;
                Vector3f normal = new Vector3f(position.x, 0.6f * length, position.z)
                        .addLocal(rotation.mult(new Vector3f(side * 0.5f * length, 0f, 0f)));
                // It is dark inside the crown.
                addVertex(position, normal.normalizeLocal(), 0.5f + 0.5f * side, t,
                        0.2f + 0.95f * t);
            }
        }
        for (int i = 0; i < segments; i++) {
            for (int side = 0; side < 2; side++) {
                int corner = first + 3 * i + side;
                addQuad(corner, corner + 1, corner + 3, corner + 4);
            }
        }
    }

    private void addVertex(Vector3f position, Vector3f normal, float u, float v,
            float brightness) {
        positions.add(position);
        normals.add(normal);
        texCoords.add(u);
        texCoords.add(v);
        for (int i = 0; i < 4; i++) {
            colors.add(i < 3 ? brightness : 1f);
        }
    }

    private void addQuad(int a, int b, int c, int d) {
        for (int index : new int[]{a, b, c, c, b, d}) {
            indices.add(index);
        }
    }

    private Geometry createGeometry(String name, Material material) {
        Mesh mesh = new Mesh();
        mesh.setBuffer(Type.Position, 3,
                BufferUtils.createFloatBuffer(positions.toArray(new Vector3f[0])));
        mesh.setBuffer(Type.Normal, 3,
                BufferUtils.createFloatBuffer(normals.toArray(new Vector3f[0])));
        mesh.setBuffer(Type.TexCoord, 2, toArray(texCoords));
        mesh.setBuffer(Type.Color, 4, toArray(colors));
        short[] shortIndices = new short[indices.size()];
        for (int i = 0; i < shortIndices.length; i++) {
            shortIndices[i] = indices.get(i).shortValue();
        }
        mesh.setBuffer(Type.Index, 3, shortIndices);
        mesh.setStatic();
        mesh.updateBound();
        Geometry result = new Geometry(name, mesh);
        material.setBoolean("UseVertexColor", true);
        result.setMaterial(material);
        return result;
    }

    private static float[] toArray(List<Float> list) {
        float[] result = new float[list.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = list.get(i);
        }
        return result;
    }

    /**
     * Draws a branch with twigs and needles.
     */
    static Texture createNeedles() {
        float[] pixels = new float[TEXTURE_WIDTH * TEXTURE_HEIGHT * 4];
        Random random = new Random(3);
        for (int i = 0; i < pixels.length; i += 4) {
            // the color that shows at the edges of needles in the distance
            pixels[i] = 0.17f;
            pixels[i + 1] = 0.22f;
            pixels[i + 2] = 0.09f;
        }
        float middle = TEXTURE_WIDTH / 2f;
        int numTwigs = 26;
        drawTwig(pixels, random, middle, 0f, 0f, 1f, TEXTURE_HEIGHT * 0.97f, 5f);
        for (int i = 0; i < numTwigs; i++) {
            float t = (i + 1f) / (numTwigs + 1f);
            float side = (i & 1) == 0 ? -1f : 1f;
            float angle = 0.65f + 0.25f * random.nextFloat();
            float length = middle * 1.12f * (0.3f + 0.7f * FastMath.sin(FastMath.PI * (0.12f + 0.8f * t)))
                    * (0.8f + 0.2f * random.nextFloat());
            drawTwig(pixels, random, middle, t * TEXTURE_HEIGHT * 0.9f, side * FastMath.sin(angle),
                    FastMath.cos(angle), length, 3f);
        }

        ByteBuffer data = BufferUtils.createByteBuffer(pixels.length);
        for (float value : pixels) {
            data.put((byte) Math.round(255f * FastMath.saturate(value)));
        }
        data.flip();
        Texture2D texture = new Texture2D(new Image(Image.Format.RGBA8, TEXTURE_WIDTH,
                TEXTURE_HEIGHT, data, ColorSpace.sRGB));
        texture.setMinFilter(Texture.MinFilter.Trilinear);
        texture.setAnisotropicFilter(4);
        return texture;
    }

    private static void drawTwig(float[] pixels, Random random, float x, float y, float directionX,
            float directionY, float length, float width) {
        ColorRGBA wood = new ColorRGBA(0.26f, 0.19f, 0.12f, 1f);
        drawLine(pixels, x, y, x + directionX * length, y + directionY * length, width, wood);
        for (float position = 2f; position < length; position += 1.8f) {
            float side = random.nextBoolean() ? -1f : 1f;
            float forward = 0.5f + 0.4f * random.nextFloat();
            float needleX = directionX * forward - side * directionY * (1f - 0.4f * forward);
            float needleY = directionY * forward + side * directionX * (1f - 0.4f * forward);
            float size = 20f + 14f * random.nextFloat();
            // The needles at the tips are younger and lighter.
            float light = 0.6f + 0.5f * random.nextFloat() + 0.4f * position / length;
            ColorRGBA green = new ColorRGBA(0.21f * light, 0.27f * light, 0.10f * light, 1f);
            float startX = x + directionX * position;
            float startY = y + directionY * position;
            drawLine(pixels, startX, startY, startX + needleX * size, startY + needleY * size, 2f,
                    green);
        }
    }

    private static void drawLine(float[] pixels, float x0, float y0, float x1, float y1, float width,
            ColorRGBA color) {
        int steps = (int) (2f * Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0))) + 1;
        for (int i = 0; i <= steps; i++) {
            float t = (float) i / steps;
            float centerX = FastMath.interpolateLinear(t, x0, x1);
            float centerY = FastMath.interpolateLinear(t, y0, y1);
            for (int y = (int) (centerY - width); y <= centerY + width; y++) {
                for (int x = (int) (centerX - width); x <= centerX + width; x++) {
                    // Leave the border empty, since the texture would repeat there.
                    if (x < 1 || y < 0 || x >= TEXTURE_WIDTH - 1 || y >= TEXTURE_HEIGHT - 1) {
                        continue;
                    }
                    float distance = FastMath.sqrt(
                            FastMath.sqr(x + 0.5f - centerX) + FastMath.sqr(y + 0.5f - centerY));
                    float alpha = FastMath.saturate(0.5f * width + 0.5f - distance);
                    int index = 4 * (y * TEXTURE_WIDTH + x);
                    pixels[index] += alpha * (color.r - pixels[index]);
                    pixels[index + 1] += alpha * (color.g - pixels[index + 1]);
                    pixels[index + 2] += alpha * (color.b - pixels[index + 2]);
                    pixels[index + 3] = Math.max(pixels[index + 3], alpha);
                }
            }
        }
    }
}
