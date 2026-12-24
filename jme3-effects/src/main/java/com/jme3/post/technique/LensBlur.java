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
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.MotionVectors;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Base class of the effects for {@link RenderSlots#DEPTH_OF_FIELD}, which blur what is not in
 * focus, like the lens of a camera. By default, they focus on what is in the center of the
 * picture.
 * <p>
 * The amount of blur is that of a real lens. It gets stronger with a smaller
 * {@link #setFStop(float) f-stop}, with a narrower field of view, and when the focus is close.
 * <p>
 * Transparent objects are as sharp as what is behind them. Parallel cameras see everything
 * sharp.
 *
 * @see DepthOfField
 * @see FastDepthOfField
 */
public abstract class LensBlur extends RenderTechnique {

    private static final String MATERIALS = "Common/MatDefs/DepthOfField/";
    /** Of full frame cameras, in meters. */
    private static final float SENSOR_HEIGHT = 0.024f;

    private boolean autoFocus = true;
    private float focusDistance = 10f;
    private final Vector2f focusPoint = new Vector2f(0.5f, 0.5f);
    private float focusTime = 0.25f;
    private float fStop = 1f;
    private float unitsPerMeter = 1f;
    private float maxRadius = 0.025f;

    private Material focus;
    private Material circles;
    private MotionVectors motionVectors;
    private Format focusFormat;
    private int resets;
    private final Map<ViewPort, Integer> seenResets = new WeakHashMap<>();
    private final Map<ViewPort, Boolean> parallel = new WeakHashMap<>();

    /** Only for the engine, until it is clear what other techniques need. */
    LensBlur() {
    }

    public boolean isAutoFocus() {
        return autoFocus;
    }

    /**
     * Focuses on what is at the {@link #setFocusPoint(float, float) focus point}, or at the
     * fixed {@link #setFocusDistance(float) focus distance}.
     *
     * @param autoFocus true to follow the focus point (default true)
     */
    public void setAutoFocus(boolean autoFocus) {
        this.autoFocus = autoFocus;
        invalidate();
    }

    public float getFocusDistance() {
        return focusDistance;
    }

    /**
     * Sets a fixed distance that is in focus, and turns the automatic focus off.
     *
     * @param distance measured along the direction of the camera, in world units (&gt;0,
     *     default 10)
     */
    public void setFocusDistance(float distance) {
        focusDistance = checkPositive(distance, "distance");
        if (autoFocus) {
            setAutoFocus(false);
        }
    }

    public Vector2f getFocusPoint() {
        return focusPoint.clone();
    }

    /**
     * Sets where in the picture the automatic focus looks.
     *
     * @param x 0 for the left edge, 1 for the right one (default 0.5)
     * @param y 0 for the bottom, 1 for the top (default 0.5)
     */
    public void setFocusPoint(float x, float y) {
        if (!(x >= 0f && x <= 1f && y >= 0f && y <= 1f)) {
            throw new IllegalArgumentException("x and y must be between 0 and 1: " + x + ", " + y);
        }
        focusPoint.set(x, y);
    }

    public float getFocusTime() {
        return focusTime;
    }

    /**
     * Sets how fast the automatic focus moves to another object. After this time, about two
     * thirds of the way are done.
     *
     * @param time in seconds (&ge;0, default 0.25)
     */
    public void setFocusTime(float time) {
        if (!(time >= 0f)) {
            throw new IllegalArgumentException("time must not be negative: " + time);
        }
        focusTime = time;
    }

    /**
     * Focuses at once in the next frame, for example after the camera has jumped to another
     * place.
     */
    public void resetFocus() {
        resets++;
    }

    public float getFStop() {
        return fStop;
    }

    /**
     * Sets how far the aperture is open. Half the value makes disks twice as large. Real
     * lenses have 1.2 to 22, and smaller values exaggerate the effect.
     *
     * @param fStop the f-number (&gt;0, default 1)
     */
    public void setFStop(float fStop) {
        this.fStop = checkPositive(fStop, "fStop");
    }

    public float getUnitsPerMeter() {
        return unitsPerMeter;
    }

    /**
     * Sets the scale of the world. Small worlds look like models on a table if this is too
     * large.
     *
     * @param unitsPerMeter how many world units a meter has (&gt;0, default 1)
     */
    public void setUnitsPerMeter(float unitsPerMeter) {
        this.unitsPerMeter = checkPositive(unitsPerMeter, "unitsPerMeter");
    }

    public float getMaxRadius() {
        return maxRadius;
    }

    /**
     * Limits the size of the disks, and with it the cost.
     *
     * @param radius relative to the height of the picture (0.002 to 0.1, default 0.025)
     */
    public void setMaxRadius(float radius) {
        if (!(radius >= 0.002f && radius <= 0.1f)) {
            throw new IllegalArgumentException("radius must be between 0.002 and 0.1: " + radius);
        }
        maxRadius = radius;
        invalidate();
    }

    private static float checkPositive(float value, String name) {
        if (!(value > 0f && value < Float.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException(name + " must be greater than 0: " + value);
        }
        return value;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return MotionVectors.isSupported(renderer)
                && renderer.getCaps().contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        focus = new Material(assetManager, MATERIALS + "Focus.j3md");
        circles = new Material(assetManager, MATERIALS + "Circles.j3md");
        motionVectors = new MotionVectors();
        motionVectors.initialize(assetManager);
        // At high frame rates, the steps are too small for half floats.
        focusFormat = renderManager.getRenderer().getCaps().contains(Caps.FloatColorBufferRGBA)
                ? Format.RGBA32F : Format.RGBA16F;
    }

    @Override
    protected void preFrame(ViewPort viewPort, float tpf) {
        boolean isParallel = viewPort.getCamera().isParallelProjection();
        Boolean known = parallel.put(viewPort, isParallel);
        if (known != null && known != isParallel) {
            invalidate();
        }
    }

    @Override
    protected final void build(FrameGraphBuilder builder) {
        if (builder.getViewPort().getCamera().isParallelProjection()) {
            return;
        }
        build(builder, builder.get(FrameKeys.SCENE_COLOR), buildCircles(builder, builder.get(FrameKeys.SCENE_DEPTH)));
    }

    /**
     * Adds the passes that blur the picture, and publishes the result.
     *
     * @param builder creates passes and textures (not null)
     * @param color the sharp picture (not null)
     * @param radii has the radius of the disk of each pixel in red, relative to the height of
     *     the picture. Negative for what is closer than the focus. (not null)
     */
    protected abstract void build(FrameGraphBuilder builder, FrameTexture color, FrameTexture radii);

    private FrameTexture buildCircles(FrameGraphBuilder builder, FrameTexture depth) {
        FrameTexture focusTexture = null;
        if (autoFocus) {
            FrameHistory history = builder.createHistory("Focus",
                    TextureDesc.fixed(focusFormat, 1, 1).withLinearFilter(false));
            builder.addPass("Automatic focus").write(history.current()).fullscreen(focus)
                    .texture("Depth", depth)
                    .texture("Previous", history.previous())
                    .prepare(context -> prepareFocus(context, history));
            focusTexture = history.current();
        }
        TextureDesc desc = TextureDesc.screen(Format.RG16F).withLinearFilter(false);
        // Without anti-aliasing, the depth does not move inside the pixels. This can add passes of
        // its own, which have to come first.
        FrameTexture velocity = builder.find(FrameKeys.VELOCITY) == null ? null : motionVectors.build(builder);
        FramePass pass = builder.addPass("Depth of field circles");
        FrameHistory history = null;
        FrameTexture result;
        if (velocity != null) {
            history = builder.createHistory("Circles", desc);
            result = history.current();
            pass.write(result).fullscreen(circles)
                    .texture("Velocity", velocity)
                    .texture("History", history.previous());
        } else {
            result = builder.createTexture("Circles", desc);
            pass.write(result).fullscreen(circles);
        }
        pass.texture("Depth", depth);
        if (focusTexture != null) {
            pass.texture("FocusTexture", focusTexture);
        }
        FrameHistory circleHistory = history;
        pass.prepare(context -> prepareCircles(context, circleHistory));
        return result;
    }

    private void prepareFocus(PassContext context, FrameHistory history) {
        Integer seen = seenResets.put(context.getViewPort(), resets);
        focus.setBoolean("PreviousValid",
                context.isHistoryValid(history) && (seen == null || seen == resets));
        focus.setVector2("Point", focusPoint);
        Camera camera = context.getViewPort().getCamera();
        float size = 0.015f;
        focus.setVector2("Area", new Vector2f(size * camera.getHeight() / camera.getWidth(), size));
        focus.setFloat("Adaptation",
                focusTime <= 0f ? 1f : 1f - FastMath.exp(-context.getTpf() / focusTime));
    }

    private void prepareCircles(PassContext context, FrameHistory history) {
        circles.setBoolean("HistoryValid", history != null && context.isHistoryValid(history));
        circles.setFloat("Focus", 1f / focusDistance);
        circles.setFloat("MaxRadius", maxRadius);
        circles.setFloat("Strength", getStrength(context.getViewPort().getCamera()));
    }

    /**
     * Returns the radius of the disk of a point, relative to the height of the picture, for
     * each unit of the difference between the inverse distances of the focus and the point.
     */
    private float getStrength(Camera camera) {
        // One divided by the tangent of half the field of view.
        float zoom = camera.getProjectionMatrix().m11;
        float focalLength = zoom * SENSOR_HEIGHT / 2f;
        float lensRadius = focalLength / fStop / 2f * unitsPerMeter;
        return lensRadius * zoom / 2f;
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        motionVectors.cleanup();
        motionVectors = null;
        focus = null;
        circles = null;
        seenResets.clear();
        parallel.clear();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(autoFocus, "autoFocus", true);
        oc.write(focusDistance, "focusDistance", 10f);
        oc.write(focusPoint.x, "focusPointX", 0.5f);
        oc.write(focusPoint.y, "focusPointY", 0.5f);
        oc.write(focusTime, "focusTime", 0.25f);
        oc.write(fStop, "fStop", 1f);
        oc.write(unitsPerMeter, "unitsPerMeter", 1f);
        oc.write(maxRadius, "maxRadius", 0.025f);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        autoFocus = ic.readBoolean("autoFocus", true);
        focusDistance = ic.readFloat("focusDistance", 10f);
        focusPoint.set(ic.readFloat("focusPointX", 0.5f), ic.readFloat("focusPointY", 0.5f));
        focusTime = ic.readFloat("focusTime", 0.25f);
        fStop = ic.readFloat("fStop", 1f);
        unitsPerMeter = ic.readFloat("unitsPerMeter", 1f);
        maxRadius = ic.readFloat("maxRadius", 0.025f);
    }
}
