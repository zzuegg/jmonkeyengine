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
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import java.nio.ByteBuffer;

/**
 * Takes the pictures of an {@link Impostor}. This needs a renderer, so it must happen on the
 * render thread, for instance in simpleInitApp(). To save time when the game starts, do it once
 * and save the result.
 *
 * <pre>
 * Impostor impostor = new ImpostorBaker(assetManager).bake(renderManager, model);
 * BinaryExporter.getInstance().save(impostor, new File("assets/Models/Oak/OakImpostor.j3o"));
 * </pre>
 */
public class ImpostorBaker {

    /** Pictures are drawn at this multiple of their size, which smooths them. */
    private static final int SUPERSAMPLING = 4;
    /** The smallest size of a picture in the mipmaps. */
    private static final int MIN_FRAME_SIZE = 4;

    private final AssetManager assetManager;
    private int framesPerSide = 9;
    private int frameSize = 128;

    /**
     * Creates a baker.
     *
     * @param assetManager for loading the material definition
     */
    public ImpostorBaker(AssetManager assetManager) {
        this.assetManager = assetManager;
    }

    /**
     * Sets the number of directions to look from. More of them look sharper while the camera
     * moves around the model.
     *
     * @param framesPerSide the number of pictures along each edge of the textures (from 2 to 32,
     *     default=9)
     */
    public void setFramesPerSide(int framesPerSide) {
        if (framesPerSide < 2 || framesPerSide > 32) {
            throw new IllegalArgumentException(
                    "The number of pictures must be between 2 and 32: " + framesPerSide);
        }
        this.framesPerSide = framesPerSide;
    }

    /**
     * Sets the size of each picture. It should be about as many pixels as the model is high on the
     * screen where the impostor begins.
     *
     * @param frameSize the width in pixels (a power of two from 16 to 512, default=128)
     */
    public void setFrameSize(int frameSize) {
        if (frameSize < 16 || frameSize > 512 || !FastMath.isPowerOfTwo(frameSize)) {
            throw new IllegalArgumentException(
                    "The size must be a power of two between 16 and 512: " + frameSize);
        }
        this.frameSize = frameSize;
    }

    /**
     * Takes pictures of a model from all sides and from above.
     *
     * @param renderManager the render manager
     * @param model the model (unaffected), usually the one that the impostor replaces
     * @return a new instance
     */
    public Impostor bake(RenderManager renderManager, Spatial model) {
        PlantModel plant = PlantModel.create(assetManager, model, 0);
        if (plant.parts.isEmpty()) {
            throw new IllegalArgumentException("The model has no meshes: " + model);
        }
        Vector3f center = plant.bounds.getCenter().clone();
        float radius = 1.02f * plant.getRadius(center);
        boolean linear = renderManager.getRenderer().isLinearizeSrgbImages();
        float roughness = 0f;
        for (Geometry part : plant.parts) {
            Float value = part.getMaterial().getParamValue("Roughness");
            roughness += (value == null ? 1f : value) / plant.parts.size();
            part.getMaterial().setBoolean("BakeLeaf", PlantModel.isLeaf(part.getMaterial()));
            part.getMaterial().setBoolean("BakeSrgb", linear);
            part.updateGeometricState();
        }

        int numLevels = 1;
        while (frameSize >> numLevels >= MIN_FRAME_SIZE) {
            numLevels++;
        }
        byte[][] colors = new byte[numLevels][];
        byte[][] surfaces = new byte[numLevels][];
        for (int level = 0; level < numLevels; level++) {
            int width = (frameSize >> level) * framesPerSide;
            colors[level] = new byte[4 * width * width];
            surfaces[level] = new byte[4 * width * width];
        }

        int size = frameSize * SUPERSAMPLING;
        FrameBuffer frameBuffer = new FrameBuffer(size, size, 1);
        frameBuffer.addColorTarget(FrameBufferTarget.newTarget(
                new Texture2D(new Image(Image.Format.RGBA8, size, size, null, ColorSpace.Linear))));
        frameBuffer.setDepthTarget(FrameBufferTarget.newTarget(Image.Format.Depth));
        ByteBuffer pixels = BufferUtils.createByteBuffer(4 * size * size);
        byte[] colorPixels = new byte[4 * size * size];
        byte[] surfacePixels = new byte[4 * size * size];

        Camera camera = new Camera(size, size);
        camera.setParallelProjection(true);
        camera.setFrustum(radius, 3f * radius, -radius, radius, radius, -radius);

        Renderer renderer = renderManager.getRenderer();
        Camera previousCamera = renderManager.getCurrentCamera();
        FrameBuffer previousFrameBuffer = renderer.getCurrentFrameBuffer();
        String previousTechnique = renderManager.getForcedTechnique();
        renderManager.setForcedTechnique("ImpostorBake");
        try {
            for (int row = 0; row < framesPerSide; row++) {
                for (int column = 0; column < framesPerSide; column++) {
                    setView(camera, center, radius, column, row);
                    renderManager.setCamera(camera, false);
                    draw(renderManager, plant, frameBuffer, false, pixels, colorPixels);
                    draw(renderManager, plant, frameBuffer, true, pixels, surfacePixels);
                    ImpostorFrame frame = new ImpostorFrame(size, colorPixels, surfacePixels);
                    frame = frame.shrink(SUPERSAMPLING);
                    ImpostorFrame[] levels = frame.createMipmaps(numLevels);
                    for (int level = 0; level < numLevels; level++) {
                        levels[level].store(colors[level], surfaces[level],
                                framesPerSide * (frameSize >> level), column, row);
                    }
                }
            }
        } finally {
            renderManager.setForcedTechnique(previousTechnique);
            renderer.setFrameBuffer(previousFrameBuffer);
            if (previousCamera != null) {
                renderManager.setCamera(previousCamera, false);
            }
            frameBuffer.dispose();
        }
        return new Impostor(createTexture(colors, ColorSpace.sRGB),
                createTexture(surfaces, ColorSpace.Linear), framesPerSide, center, radius,
                roughness);
    }

    /**
     * Returns the direction from the model to the camera of a picture. The shader computes the
     * same: directions in the upper hemisphere are spread evenly over a square.
     *
     * @param column the column of the picture
     * @param row the row of the picture
     */
    static Vector3f getDirection(int column, int row, int framesPerSide) {
        float u = 2f * column / (framesPerSide - 1f) - 1f;
        float v = 2f * row / (framesPerSide - 1f) - 1f;
        float x = 0.5f * (u + v);
        float z = 0.5f * (u - v);
        return new Vector3f(x, 1f - Math.abs(x) - Math.abs(z), z).normalizeLocal();
    }

    private void setView(Camera camera, Vector3f center, float radius, int column, int row) {
        Vector3f toCamera = getDirection(column, row, framesPerSide);
        Vector3f right = toCamera.y > 0.999f ? Vector3f.UNIT_X.clone()
                : Vector3f.UNIT_Y.cross(toCamera).normalizeLocal();
        Vector3f up = toCamera.cross(right);
        camera.setLocation(toCamera.mult(2f * radius).addLocal(center));
        camera.setAxes(right.negate(), up, toCamera.negate());
        camera.update();
    }

    private static void draw(RenderManager renderManager, PlantModel plant, FrameBuffer frameBuffer,
            boolean surface, ByteBuffer buffer, byte[] result) {
        Renderer renderer = renderManager.getRenderer();
        renderer.setFrameBuffer(frameBuffer);
        renderer.setBackgroundColor(ColorRGBA.BlackNoAlpha);
        renderer.clearBuffers(true, true, true);
        for (Geometry part : plant.parts) {
            Material material = part.getMaterial();
            material.setBoolean("BakeSurface", surface);
            renderManager.renderGeometry(part);
        }
        buffer.clear();
        renderer.readFrameBufferWithFormat(frameBuffer, buffer, Image.Format.RGBA8);
        buffer.rewind();
        buffer.get(result);
    }

    private Texture2D createTexture(byte[][] levels, ColorSpace colorSpace) {
        int[] sizes = new int[levels.length];
        int total = 0;
        for (int i = 0; i < levels.length; i++) {
            sizes[i] = levels[i].length;
            total += sizes[i];
        }
        ByteBuffer data = BufferUtils.createByteBuffer(total);
        for (byte[] level : levels) {
            data.put(level);
        }
        data.flip();
        int width = framesPerSide * frameSize;
        Texture2D texture = new Texture2D(
                new Image(Image.Format.RGBA8, width, width, data, sizes, colorSpace));
        texture.setMinFilter(Texture.MinFilter.Trilinear);
        texture.setMagFilter(Texture.MagFilter.Bilinear);
        texture.setWrap(Texture.WrapMode.EdgeClamp);
        return texture;
    }
}
