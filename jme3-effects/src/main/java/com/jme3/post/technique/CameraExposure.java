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
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.io.IOException;

/**
 * Sets the brightness of the picture with the settings of a real camera, and never changes it
 * by itself. For photo modes, films and scenes with a fixed look. For
 * {@link RenderSlots#EXPOSURE}, together with {@link ToneMapping}, whose own exposure is added
 * to this one.
 * <p>
 * With the defaults, the picture stays as it is. Each step to the next setting on a real
 * camera has the effect that photographers expect: a shutter that is open twice as long makes
 * the picture twice as bright.
 */
public class CameraExposure extends RenderTechnique {

    private float fStop = 4f;
    private float exposureTime = 1f / 60f;
    private float sensitivity = 100f;
    private float neutralValue = 9.906891f;
    private Material material;

    public float getFStop() {
        return fStop;
    }

    /**
     * Sets the size of the opening in the lens. Use the same value for
     * {@link DepthOfField#setFStop(float)} if you like, but games often need a smaller one
     * there.
     *
     * @param fStop greater than 0. Smaller values let in more light. (default 4)
     */
    public void setFStop(float fStop) {
        this.fStop = checkPositive(fStop, "f-stop");
    }

    public float getExposureTime() {
        return exposureTime;
    }

    /**
     * Sets how long the shutter is open.
     *
     * @param seconds greater than 0 (default 1/60)
     */
    public void setExposureTime(float seconds) {
        exposureTime = checkPositive(seconds, "exposure time");
    }

    public float getSensitivity() {
        return sensitivity;
    }

    /**
     * Sets how sensitive the film or the sensor is.
     *
     * @param iso the ISO value (greater than 0, default 100)
     */
    public void setSensitivity(float iso) {
        sensitivity = checkPositive(iso, "sensitivity");
    }

    public float getNeutralValue() {
        return neutralValue;
    }

    /**
     * Sets which exposure value (EV at ISO 100) leaves the picture as it is. This connects the
     * brightness of your lights with the real world: about 15 if they are made for a sunny
     * day, 7 for a lit room.
     *
     * @param ev100 the exposure value, -24 to 24 (default 9.9, that of the other defaults)
     */
    public void setNeutralValue(float ev100) {
        if (!(ev100 >= -24f && ev100 <= 24f)) {
            throw new IllegalArgumentException("must be between -24 and 24: " + ev100);
        }
        neutralValue = ev100;
    }

    /**
     * Returns how much brighter these settings make the picture.
     *
     * @return the exposure in stops, -24 to 24
     */
    public float getExposure() {
        float value = FastMath.log(fStop * fStop / exposureTime * 100f / sensitivity, 2f);
        return FastMath.clamp(neutralValue - value, -24f, 24f);
    }

    private static float checkPositive(float value, String name) {
        if (!(value > 0f && value < Float.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("The " + name + " must be greater than 0: " + value);
        }
        return value;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return (renderer.getCaps().contains(Caps.GLSL150) || renderer.getCaps().contains(Caps.OpenGLES30))
                && renderer.getCaps().contains(Caps.FloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        material = new Material(assetManager, "Common/MatDefs/FrameGraph/FixedExposure.j3md");
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture exposure = builder.createTexture("Exposure",
                TextureDesc.fixed(Format.RGBA32F, 1, 1).withLinearFilter(false));
        builder.addPass("Camera exposure").write(exposure).fullscreen(material)
                .prepare(context -> material.setFloat("Stops", getExposure()));
        builder.publish(FrameKeys.EXPOSURE, exposure);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        material = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(fStop, "fStop", 4f);
        oc.write(exposureTime, "exposureTime", 1f / 60f);
        oc.write(sensitivity, "sensitivity", 100f);
        oc.write(neutralValue, "neutralValue", 9.906891f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        fStop = ic.readFloat("fStop", 4f);
        exposureTime = ic.readFloat("exposureTime", 1f / 60f);
        sensitivity = ic.readFloat("sensitivity", 100f);
        neutralValue = ic.readFloat("neutralValue", 9.906891f);
    }
}
