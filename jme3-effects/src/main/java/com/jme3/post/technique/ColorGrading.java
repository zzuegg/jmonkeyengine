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
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix3f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.shader.VarType;
import java.io.IOException;

/**
 * Gives the picture a look: warmer or colder, more contrast, other colors in the shadows.
 * For {@link RenderSlots#COLOR_GRADING}.
 * <p>
 * Works on the HDR image, so bright areas keep their details. All settings can change in
 * every frame, for example to fade to another mood. For looks from a program for photos or
 * videos, see {@link ColorLookup}.
 */
public class ColorGrading extends RenderTechnique {

    /** The color temperature at which the colors stay as they are. */
    public static final float NEUTRAL_TEMPERATURE = 6500f;

    private static final Matrix3f RGB_TO_XYZ = new Matrix3f(
            0.4123908f, 0.3575843f, 0.1804808f,
            0.2126390f, 0.7151687f, 0.0721923f,
            0.0193308f, 0.1191948f, 0.9505322f);
    /** Bradford's matrix, for the three kinds of receptors in the eye. */
    private static final Matrix3f XYZ_TO_LMS = new Matrix3f(
            0.8951f, 0.2664f, -0.1614f,
            -0.7502f, 1.7135f, 0.0367f,
            0.0389f, -0.0685f, 1.0296f);

    private float temperature = NEUTRAL_TEMPERATURE;
    private float tint = 0f;
    private float contrast = 1f;
    private float saturation = 1f;
    private float middleGray = 0.18f;
    private final ColorRGBA shadows = new ColorRGBA(ColorRGBA.White);
    private final ColorRGBA midtones = new ColorRGBA(ColorRGBA.White);
    private final ColorRGBA highlights = new ColorRGBA(ColorRGBA.White);
    private Material material;

    public float getTemperature() {
        return temperature;
    }

    /**
     * Sets the white balance, like on a camera: the color of the light that looks white.
     *
     * @param temperature in kelvin. Higher values make the picture warmer, lower ones
     *     colder. (2000 to 15000, default 6500)
     */
    public void setTemperature(float temperature) {
        checkRange("temperature", temperature, 2000f, 15000f);
        boolean neutral = isNeutral();
        this.temperature = temperature;
        update(neutral);
    }

    public float getTint() {
        return tint;
    }

    /**
     * Moves the white balance between green and magenta.
     *
     * @param tint negative for green, positive for magenta (-1 to 1, default 0)
     */
    public void setTint(float tint) {
        checkRange("tint", tint, -1f, 1f);
        boolean neutral = isNeutral();
        this.tint = tint;
        update(neutral);
    }

    public float getContrast() {
        return contrast;
    }

    /**
     * Sets how far bright and dark areas are apart. Middle gray stays as it is.
     *
     * @param contrast 1 changes nothing (0.5 to 2, default 1)
     */
    public void setContrast(float contrast) {
        checkRange("contrast", contrast, 0.5f, 2f);
        boolean neutral = isNeutral();
        this.contrast = contrast;
        update(neutral);
    }

    public float getSaturation() {
        return saturation;
    }

    /**
     * Sets how strong the colors are.
     *
     * @param saturation 0 is black and white, 1 changes nothing (0 to 2, default 1)
     */
    public void setSaturation(float saturation) {
        checkRange("saturation", saturation, 0f, 2f);
        boolean neutral = isNeutral();
        this.saturation = saturation;
        update(neutral);
    }

    public float getMiddleGray() {
        return middleGray;
    }

    /**
     * Sets the brightness that the contrast keeps, and that divides the shadows from the
     * highlights. {@link AutoExposure} is taken into account. The exposure of
     * {@link ToneMapping} is not: with an exposure of 1 stop, use half of the default.
     *
     * @param middleGray the brightness (0.0001 to 10000, default 0.18)
     */
    public void setMiddleGray(float middleGray) {
        checkRange("middleGray", middleGray, 0.0001f, 10000f);
        this.middleGray = middleGray;
        update(isNeutral());
    }

    public ColorRGBA getShadows() {
        return shadows.clone();
    }

    /**
     * Multiplies dark areas with a color.
     *
     * @param color white changes nothing (each component is limited to 0.5 to 2, not null)
     */
    public void setShadows(ColorRGBA color) {
        setColor(shadows, color);
    }

    public ColorRGBA getMidtones() {
        return midtones.clone();
    }

    /**
     * Multiplies areas of medium brightness with a color.
     *
     * @param color white changes nothing (each component is limited to 0.5 to 2, not null)
     */
    public void setMidtones(ColorRGBA color) {
        setColor(midtones, color);
    }

    public ColorRGBA getHighlights() {
        return highlights.clone();
    }

    /**
     * Multiplies bright areas with a color.
     *
     * @param color white changes nothing (each component is limited to 0.5 to 2, not null)
     */
    public void setHighlights(ColorRGBA color) {
        setColor(highlights, color);
    }

    private void setColor(ColorRGBA target, ColorRGBA color) {
        boolean neutral = isNeutral();
        // With stronger colors, dark areas could become brighter than medium ones.
        target.set(FastMath.clamp(color.r, 0.5f, 2f), FastMath.clamp(color.g, 0.5f, 2f),
                FastMath.clamp(color.b, 0.5f, 2f), 1f);
        update(neutral);
    }

    private static void checkRange(String name, float value, float min, float max) {
        if (!(value >= min && value <= max)) {
            throw new IllegalArgumentException(name + " must be between " + min + " and " + max + ": " + value);
        }
    }

    private boolean isNeutral() {
        return temperature == NEUTRAL_TEMPERATURE && tint == 0f && contrast == 1f && saturation == 1f
                && shadows.equals(ColorRGBA.White) && midtones.equals(ColorRGBA.White)
                && highlights.equals(ColorRGBA.White);
    }

    private void update(boolean wasNeutral) {
        if (wasNeutral != isNeutral()) {
            invalidate();
        }
        updateMaterial();
    }

    private void updateMaterial() {
        if (material != null) {
            material.setParam("WhiteBalance", VarType.Matrix3, getWhiteBalance());
            material.setFloat("Contrast", contrast);
            material.setFloat("Saturation", saturation);
            material.setFloat("MiddleGray", middleGray);
            material.setVector3("Shadows", toStops(shadows));
            material.setVector3("Midtones", toStops(midtones));
            material.setVector3("Highlights", toStops(highlights));
        }
    }

    private static Vector3f toStops(ColorRGBA color) {
        return new Vector3f(FastMath.log(color.r, 2f), FastMath.log(color.g, 2f), FastMath.log(color.b, 2f));
    }

    /** Returns the matrix that turns the chosen white into the neutral one. */
    private Matrix3f getWhiteBalance() {
        if (temperature == NEUTRAL_TEMPERATURE && tint == 0f) {
            return new Matrix3f();
        }
        Matrix3f toEye = XYZ_TO_LMS.mult(RGB_TO_XYZ);
        Vector3f white = XYZ_TO_LMS.mult(getWhite(temperature, tint));
        Vector3f neutral = XYZ_TO_LMS.mult(getWhite(NEUTRAL_TEMPERATURE, 0f));
        Matrix3f scale = new Matrix3f(neutral.x / white.x, 0f, 0f, 0f, neutral.y / white.y, 0f,
                0f, 0f, neutral.z / white.z);
        return toEye.invert().mult(scale).mult(toEye);
    }

    /** Returns the color of a glowing body, as XYZ with a brightness of 1. */
    private static Vector3f getWhite(float temperature, float tint) {
        double u = getU(temperature);
        double v = getV(temperature);
        // Green and magenta are at right angles to the curve of the temperatures.
        double du = getU(temperature + 1.0) - getU(temperature - 1.0);
        double dv = getV(temperature + 1.0) - getV(temperature - 1.0);
        double length = Math.sqrt(du * du + dv * dv);
        double offset = tint * 0.02;
        u += offset * dv / length;
        v -= offset * du / length;
        double divisor = 2.0 * u - 8.0 * v + 4.0;
        double x = 3.0 * u / divisor;
        double y = 2.0 * v / divisor;
        return new Vector3f((float) (x / y), 1f, (float) ((1.0 - x - y) / y));
    }

    // Krystek, "An algorithm to calculate correlated colour temperature", 1985.
    private static double getU(double t) {
        return (0.860117757 + 1.54118254e-4 * t + 1.28641212e-7 * t * t)
                / (1.0 + 8.42420235e-4 * t + 7.08145163e-7 * t * t);
    }

    private static double getV(double t) {
        return (0.317398726 + 4.22806245e-5 * t + 4.20481691e-8 * t * t)
                / (1.0 - 2.89741816e-5 * t + 1.61456053e-7 * t * t);
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return renderer.getCaps().contains(Caps.GLSL150) || renderer.getCaps().contains(Caps.OpenGLES30);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        material = new Material(assetManager, "Common/MatDefs/ColorGrading/ColorGrading.j3md");
        updateMaterial();
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        if (isNeutral()) {
            return;
        }
        FrameTexture result = builder.createTexture("Graded color", TextureDesc.screen(builder.getColorFormat()));
        FramePass pass = builder.addPass("Color grading").write(result).fullscreen(material)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR));
        FrameTexture exposure = builder.find(FrameKeys.EXPOSURE);
        if (exposure != null) {
            pass.texture("SceneExposure", exposure);
        }
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        material = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(temperature, "temperature", NEUTRAL_TEMPERATURE);
        oc.write(tint, "tint", 0f);
        oc.write(contrast, "contrast", 1f);
        oc.write(saturation, "saturation", 1f);
        oc.write(middleGray, "middleGray", 0.18f);
        oc.write(shadows, "shadows", null);
        oc.write(midtones, "midtones", null);
        oc.write(highlights, "highlights", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        temperature = ic.readFloat("temperature", NEUTRAL_TEMPERATURE);
        tint = ic.readFloat("tint", 0f);
        contrast = ic.readFloat("contrast", 1f);
        saturation = ic.readFloat("saturation", 1f);
        middleGray = ic.readFloat("middleGray", 0.18f);
        shadows.set((ColorRGBA) ic.readSavable("shadows", ColorRGBA.White));
        midtones.set((ColorRGBA) ic.readSavable("midtones", ColorRGBA.White));
        highlights.set((ColorRGBA) ic.readSavable("highlights", ColorRGBA.White));
    }
}
