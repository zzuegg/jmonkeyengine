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
package com.jme3.post.technique;

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.material.Material;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Limits;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.function.BooleanSupplier;

/**
 * A glow with the shape of a real lens, including the streaks that the blades of an
 * aperture cause around bright lights. It convolves the image with that shape by
 * means of a fast Fourier transform (FFT), so the cost does not depend on the size of
 * the glow.
 * <p>
 * Needs more video memory bandwidth than {@link MipBloom}, and hardware that can
 * render to 32 bit float textures. To fall back automatically:
 * <pre>
 * graph.setTechnique(RenderSlots.BLOOM, new FftBloom(), new MipBloom());
 * </pre>
 */
public class FftBloom extends Bloom {

    private static final int MAX_SIZE = 4096;

    /** 0 to choose it by the quality. */
    private int resolution;
    private float radius = 0.5f;
    private float coreSize = 0.01f;
    private int streaks = 3;
    private float streakStrength = 0.3f;
    private float rotation = 0.2f;
    private long kernelVersion;
    private int maxSize = MAX_SIZE;
    private Material pad;
    private Material kernel;
    private Material fft;
    private Material multiply;

    /**
     * Sets the number of rows of the transformed image. Higher values make the
     * streaks sharper, and need much more video memory: about 60 MB for 512, and four
     * times as much for each doubling.
     *
     * @param resolution a power of two between 64 and 2048 (default 256, or by the quality)
     */
    public void setResolution(int resolution) {
        if (resolution < 64 || resolution > 2048 || !FastMath.isPowerOfTwo(resolution)) {
            throw new IllegalArgumentException("resolution must be a power of two between 64 and 2048: "
                    + resolution);
        }
        if (this.resolution != resolution) {
            this.resolution = resolution;
            invalidate();
        }
    }

    public int getResolution() {
        return resolution > 0 ? resolution : byQuality(128, 256, 512, 1024);
    }

    /**
     * Sets the distance at which the glow ends.
     *
     * @param radius the distance relative to the height of the screen, between 0.05
     *     and 1 (default 0.5)
     */
    public void setRadius(float radius) {
        if (!(radius >= 0.05f && radius <= 1f)) {
            throw new IllegalArgumentException("radius must be between 0.05 and 1: " + radius);
        }
        if (this.radius != radius) {
            this.radius = radius;
            invalidate();
        }
    }

    public float getRadius() {
        return radius;
    }

    /**
     * Sets the size of the bright center of the glow.
     *
     * @param coreSize the size relative to the height of the screen (greater than 0,
     *     at most 1, default 0.01)
     */
    public void setCoreSize(float coreSize) {
        if (!(coreSize > 0f && coreSize <= 1f)) {
            throw new IllegalArgumentException("coreSize must be greater than 0 and at most 1: " + coreSize);
        }
        this.coreSize = coreSize;
        kernelVersion++;
    }

    public float getCoreSize() {
        return coreSize;
    }

    /**
     * Sets the streaks around bright lights.
     *
     * @param count the number of lines through the light, each making two streaks
     *     (0 to 8, default 3)
     * @param strength the part of the glow that is in the streaks, between 0 and 1
     *     (default 0.3)
     * @param rotation the angle of the first streak in radians (default 0.2)
     */
    public void setStreaks(int count, float strength, float rotation) {
        if (count < 0 || count > 8) {
            throw new IllegalArgumentException("count must be between 0 and 8: " + count);
        }
        if (!(strength >= 0f && strength <= 1f)) {
            throw new IllegalArgumentException("strength must be between 0 and 1: " + strength);
        }
        if (Float.isNaN(rotation) || Float.isInfinite(rotation)) {
            throw new IllegalArgumentException("rotation must be finite: " + rotation);
        }
        this.streaks = count;
        this.streakStrength = strength;
        this.rotation = rotation;
        kernelVersion++;
    }

    public int getStreakCount() {
        return streaks;
    }

    public float getStreakStrength() {
        return streakStrength;
    }

    public float getStreakRotation() {
        return rotation;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return super.isSupported(renderer)
                && renderer.getCaps().contains(Caps.FloatTexture)
                && renderer.getCaps().contains(Caps.FloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        super.initialize(assetManager, renderManager);
        maxSize = Math.min(MAX_SIZE, renderManager.getRenderer().getLimits()
                .getOrDefault(Limits.TextureSize, MAX_SIZE));
        pad = new Material(assetManager, "Common/MatDefs/FrameGraph/FftPad.j3md");
        kernel = new Material(assetManager, "Common/MatDefs/FrameGraph/FftKernel.j3md");
        fft = new Material(assetManager, "Common/MatDefs/FrameGraph/Fft.j3md");
        multiply = new Material(assetManager, "Common/MatDefs/FrameGraph/FftMultiply.j3md");
    }

    /** Tells the passes of one view port whether to render the glow shape again. */
    private final class KernelUpdate {
        private long rendered = -1;
        private boolean active;

        boolean begin() {
            active = rendered != kernelVersion;
            rendered = kernelVersion;
            if (active) {
                kernel.setFloat("CoreSize", coreSize);
                kernel.setInt("Streaks", streaks);
                kernel.setFloat("StreakStrength", streaks == 0 ? 0f : streakStrength);
                kernel.setFloat("Rotation", rotation);
            }
            return active;
        }
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture scene = builder.get(FrameKeys.SCENE_COLOR);
        // The transform treats the image as endlessly repeating. An empty border of the
        // size of the glow keeps light from appearing on the opposite side.
        float aspect = scene.getWidth() / (float) scene.getHeight();
        int rows = Math.min(getResolution(), maxSize);
        // Very wide view ports get wider pixels instead of more of them.
        int columns = Math.min(maxSize, nearestPowerOfTwo(rows * (aspect + radius) / (1f + radius)));
        int areaWidth = Math.max(1, (int) (columns * aspect / (aspect + radius)));
        int areaHeight = Math.max(1, (int) (rows / (1f + radius)));
        TextureDesc desc = TextureDesc.fixed(Format.RGBA32F, columns, rows).withLinearFilter(false);

        FrameTexture small = scene;
        for (int i = 0; small.getHeight() > 2 * areaHeight || small.getWidth() > 2 * areaWidth; i++) {
            small = halve(builder, "Bloom down " + i, small, i == 0);
        }
        FrameTexture image = builder.createTexture("Bloom input", desc);
        builder.addPass("Bloom input").write(image).fullscreen(pad)
                .texture("Texture", small)
                .param("Stabilize", small == scene && isStabilized())
                .param("AreaSize", new Vector2f(areaWidth, areaHeight));

        FrameTexture shape = buildKernel(builder, desc, areaWidth, areaHeight, aspect);

        image = transform(builder, image, true, false, null, null);
        image = transform(builder, image, false, false, null, null);
        FrameTexture product = builder.createTexture("Bloom product", desc);
        builder.addPass("Bloom multiply").write(product).fullscreen(multiply)
                .texture("Texture", image)
                .texture("Kernel", shape);
        image = transform(builder, product, false, true, null, null);
        image = transform(builder, image, true, true, null, null);
        composite(builder, image, new Vector2f(areaWidth / (float) columns, areaHeight / (float) rows));
    }

    /**
     * Renders the shape of the glow and transforms it. This only happens when the
     * shape changed.
     */
    private FrameTexture buildKernel(FrameGraphBuilder builder, TextureDesc desc, int areaWidth, int areaHeight,
            float aspect) {
        KernelUpdate update = new KernelUpdate();
        FrameTexture[] kept = {
            builder.createPersistentTexture("Bloom kernel A", desc),
            builder.createPersistentTexture("Bloom kernel B", desc)
        };
        builder.addPass("Bloom kernel").write(kept[0]).onlyIf(update::begin).fullscreen(kernel)
                .param("TexelSize", new Vector2f(aspect / areaWidth, 1f / areaHeight))
                .param("Radius", radius);
        FrameTexture result = transform(builder, kept[0], true, false, kept, () -> update.active);
        return transform(builder, result, false, false, kept, () -> update.active);
    }

    /**
     * Adds the passes that transform all rows or all columns. Each pass combines up to
     * eight values.
     */
    private FrameTexture transform(FrameGraphBuilder builder, FrameTexture source, boolean horizontal,
            boolean inverse, FrameTexture[] kept, BooleanSupplier condition) {
        int size = horizontal ? source.getWidth() : source.getHeight();
        String name = (kept == null ? "Bloom " : "Bloom kernel ") + (inverse ? "inverse " : "")
                + (horizontal ? "rows " : "columns ");
        FrameTexture input = source;
        for (int stride = 1; stride < size;) {
            int radix = Math.min(8, size / stride);
            boolean last = stride * radix == size;
            FrameTexture output;
            if (kept != null) {
                output = input == kept[0] ? kept[1] : kept[0];
            } else if (last && inverse && horizontal) {
                // The final result is filtered, which not all hardware can do with 32 bits.
                output = builder.createTexture("Bloom result", TextureDesc.fixed(Format.RGBA16F,
                        source.getWidth(), source.getHeight()));
            } else {
                output = builder.createTexture(name + stride, source.getDesc());
            }
            FramePass pass = builder.addPass(name + stride).write(output);
            if (condition != null) {
                pass.onlyIf(condition);
            }
            pass.fullscreen(fft)
                    .texture("Texture", input)
                    .param("Horizontal", horizontal)
                    .param("Inverse", inverse)
                    .param("Size", size)
                    .param("Stride", stride)
                    .param("Radix", radix);
            input = output;
            stride *= radix;
        }
        return input;
    }

    private static int nearestPowerOfTwo(float value) {
        return 1 << Math.max(6, Math.round(FastMath.log(value, 2f)));
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(resolution, "resolution", 0);
        oc.write(radius, "radius", 0.5f);
        oc.write(coreSize, "coreSize", 0.01f);
        oc.write(streaks, "streaks", 3);
        oc.write(streakStrength, "streakStrength", 0.3f);
        oc.write(rotation, "rotation", 0.2f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        resolution = ic.readInt("resolution", 0);
        radius = ic.readFloat("radius", 0.5f);
        coreSize = ic.readFloat("coreSize", 0.01f);
        streaks = ic.readInt("streaks", 3);
        streakStrength = ic.readFloat("streakStrength", 0.3f);
        rotation = ic.readFloat("rotation", 0.2f);
    }
}
