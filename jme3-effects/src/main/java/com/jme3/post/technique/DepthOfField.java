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
import com.jme3.math.Vector4f;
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
import com.jme3.shader.VarType;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * Blurs what is not in focus, like the lens of a camera. For
 * {@link RenderSlots#DEPTH_OF_FIELD}. By default, it focuses on what is in the center of the
 * picture.
 * <p>
 * The blur is that of a real lens. It gets stronger with a smaller
 * {@link #setFStop(float) f-stop}, with a narrower field of view, and when the focus is close.
 * <p>
 * Transparent objects are as sharp as what is behind them. Parallel cameras see everything
 * sharp.
 */
public class DepthOfField extends RenderTechnique {

    /** How many samples are used at most for the largest disks. */
    public enum Quality {
        /** For slow or mobile hardware. */
        LOW(3),
        /** The default. */
        MEDIUM(4),
        /** For fast hardware, high resolutions or very large disks. */
        HIGH(6);

        private final int rings;

        Quality(int rings) {
            this.rings = rings;
        }
    }

    private static final String MATERIALS = "Common/MatDefs/DepthOfField/";
    /** Of full frame cameras, in meters. */
    private static final float SENSOR_HEIGHT = 0.024f;
    /** The corners of a pentagon are this far away, compared with a disk of the same area. */
    private static final float LONGEST_CORNER = 1.15f;

    private boolean autoFocus = true;
    private float focusDistance = 10f;
    private final Vector2f focusPoint = new Vector2f(0.5f, 0.5f);
    private float focusTime = 0.25f;
    private float fStop = 1f;
    private float unitsPerMeter = 1f;
    private float maxRadius = 0.025f;
    private int bladeCount = 0;
    private float bladeRotation = 0f;
    private Quality quality = Quality.MEDIUM;

    private Material focus;
    private Material circles;
    private Material split;
    private Material tiles;
    private Material gather;
    private Material fill;
    private Material composite;
    private MotionVectors motionVectors;
    private Format focusFormat;
    private int resets;
    private final Map<ViewPort, Integer> seenResets = new WeakHashMap<>();
    private final Map<ViewPort, Boolean> parallel = new WeakHashMap<>();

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

    public int getBladeCount() {
        return bladeCount;
    }

    public float getBladeRotation() {
        return bladeRotation;
    }

    /**
     * Sets the shape of the disks, which is visible in blurred highlights.
     *
     * @param count the number of corners, 5 to 12, or 0 for round disks (default 0)
     * @param rotation the angle of the first corner in radians, counterclockwise from the
     *     right (default 0)
     */
    public void setBlades(int count, float rotation) {
        if (count != 0 && (count < 5 || count > 12)) {
            throw new IllegalArgumentException("count must be 0 or between 5 and 12: " + count);
        }
        if (!Float.isFinite(rotation)) {
            throw new IllegalArgumentException("rotation must be finite: " + rotation);
        }
        bladeCount = count;
        bladeRotation = rotation;
        updateKernel();
    }

    public Quality getQuality() {
        return quality;
    }

    /**
     * Sets how smooth large disks are.
     *
     * @param quality the quality (not null, default MEDIUM)
     */
    public void setQuality(Quality quality) {
        this.quality = Objects.requireNonNull(quality, "quality");
        updateKernel();
    }

    private static float checkPositive(float value, String name) {
        if (!(value > 0f && value < Float.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException(name + " must be greater than 0: " + value);
        }
        return value;
    }

    private void updateKernel() {
        if (gather == null) {
            return;
        }
        Vector4f[] kernel = new Vector4f[2 * quality.rings * (quality.rings + 1)];
        int index = 0;
        for (int ring = 1; ring <= quality.rings; ring++) {
            for (int i = 0; i < ring * 8; i++) {
                float angle = FastMath.TWO_PI * i / (ring * 8);
                // A pixel sees a disk from the other side.
                float length = -getApertureRadius(angle - bladeRotation);
                float x = FastMath.cos(angle) * length;
                float y = FastMath.sin(angle) * length;
                if (index % 2 == 0) {
                    kernel[index / 2] = new Vector4f(x, y, 0f, 0f);
                } else {
                    kernel[index / 2].z = x;
                    kernel[index / 2].w = y;
                }
                index++;
            }
        }
        gather.setInt("Rings", quality.rings);
        gather.setParam("Kernel", VarType.Vector4Array, kernel);
        fill.setInt("Rings", quality.rings);
    }

    /** Returns the distance of the edge from the center. The area is always that of a disk. */
    private float getApertureRadius(float angle) {
        if (bladeCount == 0) {
            return 1f;
        }
        float sector = FastMath.TWO_PI / bladeCount;
        float inSector = angle - sector * FastMath.floor(angle / sector);
        float corner = FastMath.sqrt(FastMath.TWO_PI / (bladeCount * FastMath.sin(sector)));
        return corner * FastMath.cos(sector / 2f) / FastMath.cos(inSector - sector / 2f);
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
        split = new Material(assetManager, MATERIALS + "Split.j3md");
        tiles = new Material(assetManager, MATERIALS + "Tiles.j3md");
        gather = new Material(assetManager, MATERIALS + "Gather.j3md");
        fill = new Material(assetManager, MATERIALS + "Fill.j3md");
        composite = new Material(assetManager, MATERIALS + "Composite.j3md");
        motionVectors = new MotionVectors();
        motionVectors.initialize(assetManager);
        // At high frame rates, the steps are too small for half floats.
        focusFormat = renderManager.getRenderer().getCaps().contains(Caps.FloatColorBufferRGBA)
                ? Format.RGBA32F : Format.RGBA16F;
        updateKernel();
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
    protected void build(FrameGraphBuilder builder) {
        if (builder.getViewPort().getCamera().isParallelProjection()) {
            return;
        }
        FrameTexture color = builder.get(FrameKeys.SCENE_COLOR);
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        FrameTexture radii = buildCircles(builder, depth);

        int width = Math.max(1, (builder.getWidth() + 1) / 2);
        int height = Math.max(1, (builder.getHeight() + 1) / 2);
        TextureDesc half = TextureDesc.fixed(Format.RGBA16F, width, height);
        FrameTexture back = builder.createTexture("Back", half);
        FrameTexture near = builder.createTexture("Near", half);
        builder.addPass("Depth of field split").write(back).write(near).fullscreen(split)
                .texture("Texture", color)
                .texture("Circles", radii)
                .param("Height", (float) height);

        int tileSize = (int) Math.ceil(maxRadius * height * LONGEST_CORNER) + 1;
        TextureDesc tileDesc = TextureDesc.fixed(Format.RG16F,
                (width + tileSize - 1) / tileSize, (height + tileSize - 1) / tileSize);
        FrameTexture largest = builder.createTexture("Tiles", tileDesc);
        FrameTexture around = builder.createTexture("Tiles around", tileDesc);
        builder.addPass("Depth of field tiles").write(largest).fullscreen(tiles)
                .texture("Texture", near)
                .prepare(context -> tiles.setInt("TileSize", tileSize));
        builder.addPass("Depth of field tiles around").write(around).fullscreen(tiles)
                .texture("Texture", largest)
                .prepare(context -> tiles.clearParam("TileSize"));

        FrameTexture blurredBack = builder.createTexture("Blurred back", half);
        FrameTexture blurredNear = builder.createTexture("Blurred near", half);
        builder.addPass("Depth of field gather").write(blurredBack).write(blurredNear).fullscreen(gather)
                .texture("Back", back)
                .texture("Near", near)
                .texture("Tiles", around)
                .param("TileSize", (float) tileSize);
        FrameTexture filledBack = builder.createTexture("Filled back", half);
        FrameTexture filledNear = builder.createTexture("Filled near", half);
        builder.addPass("Depth of field fill").write(filledBack).write(filledNear).fullscreen(fill)
                .texture("Back", blurredBack)
                .texture("Near", blurredNear)
                .texture("Tiles", around)
                .param("TileSize", (float) tileSize);

        FrameTexture result = builder.createTexture("Color with depth of field",
                TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Depth of field").write(result).fullscreen(composite)
                .texture("Texture", color)
                .texture("Circles", radii)
                .texture("Back", filledBack)
                .texture("Near", filledNear);
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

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
        FramePass pass = builder.addPass("Depth of field circles");
        FrameHistory history = null;
        FrameTexture result;
        // Without anti-aliasing, the depth does not move inside the pixels.
        if (builder.find(FrameKeys.VELOCITY) != null) {
            FrameTexture velocity = motionVectors.build(builder);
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
        split = null;
        tiles = null;
        gather = null;
        fill = null;
        composite = null;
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
        oc.write(bladeCount, "bladeCount", 0);
        oc.write(bladeRotation, "bladeRotation", 0f);
        oc.write(quality, "quality", Quality.MEDIUM);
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
        bladeCount = ic.readInt("bladeCount", 0);
        bladeRotation = ic.readFloat("bladeRotation", 0f);
        quality = ic.readEnum("quality", Quality.class, Quality.MEDIUM);
    }
}
