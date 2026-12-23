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
package com.jme3.water.ocean;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.scene.Geometry;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.TextureArray;
import com.jme3.texture.image.ColorSpace;
import com.jme3.ui.Picture;
import com.jme3.util.BufferUtils;
import com.jme3.util.NativeObject;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collection;

/**
 * Simulates {@link OceanWaves} on the graphics card, using only fragment
 * shaders, and provides the result as textures with one layer per cascade.
 * <p>
 * This class knows nothing about how the surface is drawn, so any renderer or
 * custom material can use it: call {@link #update(RenderManager)} once per
 * frame, then sample layer i of the textures at
 * {@code position.xz / cascadeLength[i] + 0.5 / resolution}.
 */
public class OceanWaveTextures {

    /**
     * Cascades of waves shorter than this don't form foam of their own.
     */
    private static final float SHORTEST_FOAMING_LENGTH = 10f;
    /**
     * How long a wave keeps breaking at one place (in seconds)
     */
    private static final float BREAKING_TIME = 1.5f;
    /**
     * How quickly foam gets dense beyond the threshold, relative to the usual
     * variation of the surface area
     */
    private static final float FOAM_GAIN = 1.2f;

    private final AssetManager assetManager;
    private final OceanWaves waves;
    private final Picture quad = new Picture("ocean simulation");

    private int size;
    private int cascadeCount;
    private int wavesRevision;
    private double lastTime = Double.NaN;
    private float foamAmount = 1f;
    private float foamLifetime = 6f;
    private float[] foamThresholds;
    private float[] foamGains;

    private Texture2D amplitudes;
    private Texture2D cycles;
    private final Texture2D[][] steps = new Texture2D[2][2];
    private final FrameBuffer[] stepBuffers = new FrameBuffer[2];
    private TextureArray displacement;
    private TextureArray derivatives;
    private final TextureArray[] moments = new TextureArray[2];
    private FrameBuffer[][] outputBuffers;
    private int current;

    private Material evolve;
    private Material fft;
    private Material assemble;
    private Camera stepCamera;
    private Camera outputCamera;

    /**
     * @param assetManager for loading the shaders (not null, alias created)
     * @param waves the waves to simulate (not null, alias created)
     */
    public OceanWaveTextures(AssetManager assetManager, OceanWaves waves) {
        if (assetManager == null || waves == null) {
            throw new IllegalArgumentException("assetManager and waves cannot be null.");
        }
        this.assetManager = assetManager;
        this.waves = waves;
        quad.setWidth(1f);
        quad.setHeight(1f);
    }

    /**
     * Tests whether a renderer can run the simulation. It takes OpenGL 3.3, or
     * OpenGL ES 3.0 with floating-point color buffers.
     *
     * @param renderer the renderer to test (not null)
     * @return true if it can, otherwise false
     */
    public static boolean isSupported(Renderer renderer) {
        Collection<Caps> caps = renderer.getCaps();
        return caps.contains(Caps.FloatColorBufferRGBA)
                && caps.contains(Caps.HalfFloatColorBufferRGBA)
                && caps.contains(Caps.TextureArray)
                && caps.contains(Caps.FrameBufferMRT)
                && (caps.contains(Caps.GLSL330) || caps.contains(Caps.OpenGLES30));
    }

    /**
     * @return the waves that are simulated (the pre-existing instance)
     */
    public OceanWaves getWaves() {
        return waves;
    }

    /**
     * @return the factor applied to the area covered by whitecaps
     */
    public float getFoamAmount() {
        return foamAmount;
    }

    /**
     * Scales the area covered by breaking waves. 1 is the average that has been
     * observed for the wind speed.
     *
     * @param foamAmount the factor (&ge;0, default=1)
     */
    public void setFoamAmount(float foamAmount) {
        if (!(foamAmount >= 0f)) {
            throw new IllegalArgumentException("foamAmount cannot be negative: " + foamAmount);
        }
        if (foamAmount != this.foamAmount) {
            this.foamAmount = foamAmount;
            foamThresholds = null;
        }
    }

    /**
     * @return the time in which foam fades to about a third (in seconds)
     */
    public float getFoamLifetime() {
        return foamLifetime;
    }

    /**
     * Sets how long foam stays after a wave broke.
     *
     * @param seconds the time to fade to about a third (in seconds, &gt;0, default=6)
     */
    public void setFoamLifetime(float seconds) {
        if (!(seconds > 0f)) {
            throw new IllegalArgumentException("The lifetime must be positive: " + seconds);
        }
        if (seconds != foamLifetime) {
            foamLifetime = seconds;
            foamThresholds = null;
        }
    }

    /**
     * @return the displacement of the surface in XYZ, or null before the first update
     */
    public TextureArray getDisplacement() {
        return displacement;
    }

    /**
     * @return the derivatives of the height by X and Z, of the X displacement
     * by X, and of the Z displacement by Z, or null before the first update
     */
    public TextureArray getDerivatives() {
        return derivatives;
    }

    /**
     * Returns the foam, the squares of both slopes and their product. The
     * instance alternates between updates.
     *
     * @return the texture, or null before the first update
     */
    public TextureArray getMoments() {
        return moments[current];
    }

    /**
     * Brings the textures up to the time of the waves. This changes the
     * framebuffer and camera, so set them again afterwards.
     *
     * @param renderManager for rendering (not null)
     */
    public void update(RenderManager renderManager) {
        int revision = waves.getRevision();
        if (displacement == null || revision != wavesRevision) {
            OceanCascade[] cascades = waves.getCascades();
            if (displacement == null || cascades.length != cascadeCount || waves.getResolution() != size) {
                cleanup();
                createTargets(cascades.length, waves.getResolution());
            }
            uploadWaves(cascades);
            wavesRevision = revision;
            foamThresholds = null;
        }
        if (foamThresholds == null) {
            calculateFoamThresholds();
        }

        if (displacement.getImage().getId() == NativeObject.INVALID_ID) {
            // The foam doesn't exist yet, or was lost with the graphics context.
            lastTime = Double.NaN;
        }
        double time = waves.getTime();
        float elapsed = (float) (time - lastTime);
        if (!(elapsed >= 0f)) {
            elapsed = Float.POSITIVE_INFINITY;
        }
        lastTime = time;

        renderManager.setCamera(stepCamera, false);
        double turns = time / OceanCascade.PERIOD;
        evolve.setFloat("Turns", (float) (turns - Math.floor(turns)));
        evolve.setFloat("Choppiness", waves.getSpectrum().getChoppiness());
        draw(renderManager, evolve, stepBuffers[0]);

        int source = transform(renderManager, false, 0);
        source = transform(renderManager, true, source);

        renderManager.setCamera(outputCamera, false);
        assemble.setTexture("SourceA", steps[source][0]);
        assemble.setTexture("SourceB", steps[source][1]);
        assemble.setTexture("History", moments[current]);
        assemble.setFloat("FoamRemaining", (float) Math.exp(-elapsed / foamLifetime));
        current = 1 - current;
        for (int c = 0; c < cascadeCount; c++) {
            assemble.setInt("Cascade", c);
            assemble.setFloat("FoamThreshold", foamThresholds[c]);
            assemble.setFloat("FoamGain", foamGains[c]);
            draw(renderManager, assemble, outputBuffers[current][c]);
        }
    }

    /**
     * Transforms all rows or all columns.
     *
     * @return the index of the step textures that hold the result
     */
    private int transform(RenderManager renderManager, boolean vertical, int source) {
        fft.setBoolean("Vertical", vertical);
        int done = 1;
        while (done < size) {
            int radix = size / done >= 4 ? 4 : 2;
            fft.setInt("Done", done);
            fft.setInt("Radix", radix);
            fft.setTexture("SourceA", steps[source][0]);
            fft.setTexture("SourceB", steps[source][1]);
            source = 1 - source;
            draw(renderManager, fft, stepBuffers[source]);
            done *= radix;
        }
        return source;
    }

    private void draw(RenderManager renderManager, Material material, FrameBuffer target) {
        quad.setMaterial(material);
        quad.updateGeometricState();
        renderManager.getRenderer().setFrameBuffer(target);
        renderManager.renderGeometry((Geometry) quad);
    }

    /**
     * Finds how far the surface has to be compressed to break, so that the
     * share of the sea that breaks matches observations.
     */
    private void calculateFoamThresholds() {
        OceanCascade[] cascades = waves.getCascades();
        OceanSpectrum spectrum = waves.getSpectrum();
        // Monahan and O'Muircheartaigh (1980)
        double coverage = 3.84e-6 * Math.pow(spectrum.getWindSpeed(), 3.41) * foamAmount;
        // Most of the foam that is observed is left over from earlier waves.
        coverage = Math.min(coverage, 0.5) * BREAKING_TIME / (BREAKING_TIME + foamLifetime);
        foamThresholds = new float[cascades.length];
        foamGains = new float[cascades.length];
        for (int c = 0; c < cascades.length; c++) {
            if (coverage <= 0.0 || cascades[c].length < SHORTEST_FOAMING_LENGTH) {
                // The area can't get this small.
                foamThresholds[c] = -1000f;
            } else {
                // The compression is close to normally distributed.
                double deviation = Math.sqrt(cascades[c].slopeVariance) * spectrum.getChoppiness();
                foamThresholds[c] = (float) (1.0 - deviation * upperTailQuantile(coverage));
                foamGains[c] = FOAM_GAIN / (float) Math.max(deviation, 1e-3);
            }
        }
    }

    /**
     * Returns the value that a standard normal variable exceeds with the
     * specified probability (Abramowitz and Stegun 26.2.23).
     */
    static double upperTailQuantile(double probability) {
        double t = Math.sqrt(-2.0 * Math.log(probability));
        return t - (2.515517 + t * (0.802853 + t * 0.010328))
                / (1.0 + t * (1.432788 + t * (0.189269 + t * 0.001308)));
    }

    private void createTargets(int newCascadeCount, int newSize) {
        cascadeCount = newCascadeCount;
        size = newSize;
        int width = size * cascadeCount;
        amplitudes = createDataTexture(width, size, Format.RGBA32F);
        cycles = createDataTexture(width, size, Format.R32F);
        for (int i = 0; i < 2; i++) {
            stepBuffers[i] = new FrameBuffer(width, size, 1);
            stepBuffers[i].setName("ocean FFT " + i);
            stepBuffers[i].setMultiTarget(true);
            for (int j = 0; j < 2; j++) {
                steps[i][j] = new Texture2D(width, size, Format.RGBA32F);
                steps[i][j].setMinFilter(Texture.MinFilter.NearestNoMipMaps);
                steps[i][j].setMagFilter(Texture.MagFilter.Nearest);
                stepBuffers[i].addColorTarget(FrameBufferTarget.newTarget(steps[i][j]));
            }
        }

        displacement = createLayers();
        derivatives = createLayers();
        outputBuffers = new FrameBuffer[2][cascadeCount];
        for (int i = 0; i < 2; i++) {
            moments[i] = createLayers();
            for (int c = 0; c < cascadeCount; c++) {
                FrameBuffer buffer = new FrameBuffer(size, size, 1);
                buffer.setName("ocean cascade " + c);
                buffer.setMultiTarget(true);
                buffer.addColorTarget(FrameBufferTarget.newTarget(displacement).layer(c));
                buffer.addColorTarget(FrameBufferTarget.newTarget(derivatives).layer(c));
                buffer.addColorTarget(FrameBufferTarget.newTarget(moments[i]).layer(c));
                // Generating mipmaps covers all layers, so do it once, at the end.
                buffer.setMipMapsGenerationHint(c == cascadeCount - 1);
                outputBuffers[i][c] = buffer;
            }
        }
        stepCamera = new Camera(width, size);
        outputCamera = new Camera(size, size);

        evolve = new Material(assetManager, "Common/MatDefs/Water/Ocean/OceanEvolve.j3md");
        evolve.setTexture("Amplitudes", amplitudes);
        evolve.setTexture("Cycles", cycles);
        evolve.setInt("Size", size);
        fft = new Material(assetManager, "Common/MatDefs/Water/Ocean/OceanFft.j3md");
        fft.setInt("Size", size);
        assemble = new Material(assetManager, "Common/MatDefs/Water/Ocean/OceanAssemble.j3md");
        assemble.setInt("Size", size);
        lastTime = Double.NaN;
        current = 0;
    }

    private static Texture2D createDataTexture(int width, int height, Format format) {
        ByteBuffer data = BufferUtils.createByteBuffer(width * height * format.getBitsPerPixel() / 8);
        Texture2D texture = new Texture2D(new Image(format, width, height, data, ColorSpace.Linear));
        texture.setMinFilter(Texture.MinFilter.NearestNoMipMaps);
        texture.setMagFilter(Texture.MagFilter.Nearest);
        return texture;
    }

    private TextureArray createLayers() {
        ArrayList<ByteBuffer> noData = new ArrayList<>(cascadeCount);
        for (int c = 0; c < cascadeCount; c++) {
            noData.add(null);
        }
        TextureArray texture = new TextureArray();
        texture.setImage(new Image(Format.RGBA16F, size, size, cascadeCount, noData, ColorSpace.Linear));
        texture.setWrap(Texture.WrapMode.Repeat);
        texture.setMinFilter(Texture.MinFilter.Trilinear);
        texture.setMagFilter(Texture.MagFilter.Bilinear);
        texture.setAnisotropicFilter(8);
        return texture;
    }

    /**
     * Copies the amplitudes and frequencies of the cascades side by side into
     * one texture each.
     */
    private void uploadWaves(OceanCascade[] cascades) {
        ByteBuffer amplitudeData = amplitudes.getImage().getData(0);
        ByteBuffer cycleData = cycles.getImage().getData(0);
        amplitudeData.clear();
        cycleData.clear();
        FloatBuffer amplitudeFloats = amplitudeData.asFloatBuffer();
        FloatBuffer cycleFloats = cycleData.asFloatBuffer();
        Vector4f lengths = new Vector4f(1f, 1f, 1f, 1f);
        for (int row = 0; row < size; row++) {
            for (OceanCascade cascade : cascades) {
                amplitudeFloats.put(cascade.amplitudes, 4 * row * size, 4 * size);
                cycleFloats.put(cascade.cycles, row * size, size);
            }
        }
        for (int c = 0; c < cascades.length; c++) {
            lengths.set(c, cascades[c].length);
        }
        amplitudes.getImage().setUpdateNeeded();
        cycles.getImage().setUpdateNeeded();
        evolve.setVector4("CascadeLengths", lengths);
    }

    /**
     * Frees the textures. The next update creates them again.
     */
    public void cleanup() {
        if (displacement == null) {
            return;
        }
        for (int i = 0; i < 2; i++) {
            stepBuffers[i].dispose();
            steps[i][0].getImage().dispose();
            steps[i][1].getImage().dispose();
            moments[i].getImage().dispose();
            moments[i] = null;
            for (FrameBuffer buffer : outputBuffers[i]) {
                buffer.dispose();
            }
        }
        amplitudes.getImage().dispose();
        cycles.getImage().dispose();
        displacement.getImage().dispose();
        derivatives.getImage().dispose();
        displacement = null;
        derivatives = null;
    }
}
