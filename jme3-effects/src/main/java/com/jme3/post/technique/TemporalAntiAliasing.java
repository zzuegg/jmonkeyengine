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
import com.jme3.math.Matrix4f;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKey;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.MotionVectors;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Smooths edges, thin lines and highlights by combining several frames. Each frame shows
 * the scene from a slightly different point inside the pixels, and motion vectors tell
 * where a pixel was before. Goes into
 * {@link com.jme3.renderer.framegraph.RenderSlots#ANTI_ALIASING}.
 * <p>
 * If the graph renders the scene with fewer pixels than the output has, this technique makes
 * the full resolution from several frames. That saves most of the time of all techniques
 * before it:
 * <pre>
 * graph.setRenderScale(0.67f);
 * graph.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
 * </pre>
 * Techniques in later slots work with the full resolution. Values below 0.5 lose details.
 * <p>
 * The {@linkplain #setQuality quality} LOW is faster. It combines fewer frames, so thin lines are
 * less calm, but mistakes disappear sooner. HIGH keeps pictures sharper that move slowly. ULTRA remembers
 * the picture with twice the width and height, which is the sharpest and calmest, but this
 * technique then takes about four times as long and four times the memory.
 * <p>
 * Movement that {@link MotionVectors} does not cover, such as that of transparent objects, can
 * leave short trails. Objects in the translucent bucket are drawn after this technique if
 * the view port has scene processors. Their edges at solid objects can then tremble a
 * little, so use the transparent bucket for them. Small and fast transparent objects such as
 * sparks stay bright if they are drawn in the slots from TRANSPARENCY to PARTICLES.
 */
public class TemporalAntiAliasing extends RenderTechnique {

    /** For how many frames transparent objects are still watched after the last one was visible. */
    private static final int KEEP_FRAMES = 60;
    private static final FrameKey<FrameTexture> BRIGHTNESS = FrameKey.texture("BrightnessWithoutTransparentObjects");
    private static final FrameKey<FrameTexture> CHANGES = FrameKey.texture("TransparentChanges");

    /** What is known about a view port from its last frame. */
    private static final class View {
        /** For how many frames transparent objects are still watched. */
        int watched;
        /** The last frame that has looked for changes of transparent objects. */
        long changesFrame = -2;
        long frame = -2;
        final Matrix4f projection = new Matrix4f();
        final Matrix4f rotation = new Matrix4f();
        final Vector3f location = new Vector3f();
    }

    /** 0 to choose it by the quality. */
    private int frames;
    private MotionVectors motionVectors;
    private Material material;
    private Material brightness;
    private Material changes;
    private Material reduce;
    private Format brightnessFormat;
    private final Map<ViewPort, View> views = new WeakHashMap<>();
    /** More than 1 if the result is larger than the scene. */
    private float pixelsPerSample = 1f;
    private final Matrix4f projection = new Matrix4f();
    private final Matrix4f rotation = new Matrix4f();
    private final Vector2f jitter = new Vector2f();

    /**
     * Returns how many frames are combined.
     *
     * @return the number of frames
     */
    public int getFrames() {
        return frames > 0 ? frames : byQuality(8, 16, 16, 16);
    }

    /**
     * Sets how many frames are combined when nothing changes. More make a smoother and
     * calmer picture, fewer react faster to changes that motion vectors do not cover.
     *
     * @param frames the number of frames, 2 to 64 (default 16, or by the quality)
     */
    public void setFrames(int frames) {
        if (frames < 2 || frames > 64) {
            throw new IllegalArgumentException("frames must be between 2 and 64: " + frames);
        }
        this.frames = frames;
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return MotionVectors.isSupported(renderer)
                && renderer.getCaps().contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        motionVectors = new MotionVectors();
        motionVectors.initialize(assetManager);
        material = new Material(assetManager, "Common/MatDefs/FrameGraph/TemporalAntiAliasing.j3md");
        brightness = new Material(assetManager, "Common/MatDefs/FrameGraph/Brightness.j3md");
        changes = new Material(assetManager, "Common/MatDefs/FrameGraph/TransparentChanges.j3md");
        reduce = new Material(assetManager, "Common/MatDefs/FrameGraph/TemporalReduce.j3md");
        brightnessFormat = renderManager.getRenderer().getCaps().contains(Caps.HalfFloatColorBufferR)
                ? Format.R16F : Format.RGBA16F;
    }

    @Override
    protected void updateCamera(Camera camera, int width, int height, long frame) {
        findJitter(frame);
        projection.set(camera.getProjectionMatrix());
        // Adding a part of w moves everything on the screen by the same distance.
        float x = jitter.x * 2f / width;
        float y = jitter.y * 2f / height;
        projection.m00 += x * projection.m30;
        projection.m01 += x * projection.m31;
        projection.m02 += x * projection.m32;
        projection.m03 += x * projection.m33;
        projection.m10 += y * projection.m30;
        projection.m11 += y * projection.m31;
        projection.m12 += y * projection.m32;
        projection.m13 += y * projection.m33;
        camera.setProjectionMatrix(projection);
    }

    private void findJitter(long frame) {
        int index = (int) (frame % getJitterCount()) + 1;
        jitter.set(halton(index, 2) - 0.5f, halton(index, 3) - 0.5f);
    }

    /** Points that cover an area evenly, no matter how many of them are used. */
    private static float halton(int index, int base) {
        float result = 0f;
        float fraction = 1f;
        while (index > 0) {
            fraction /= base;
            result += fraction * (index % base);
            index /= base;
        }
        return result;
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        RenderQueue queue = viewPort.getQueue();
        View view = getView(viewPort);
        int before = view.watched;
        int now = Math.max(0, before - 1);
        if (!queue.isQueueEmpty(RenderQueue.Bucket.Transparent) || !queue.isQueueEmpty(RenderQueue.Bucket.Translucent)
                && !FrameGraph.isTranslucentLast(viewPort)) {
            now = KEEP_FRAMES;
        }
        view.watched = now;
        if (before > 0 != now > 0) {
            invalidate();
        }
    }

    private View getView(ViewPort viewPort) {
        return views.computeIfAbsent(viewPort, key -> new View());
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.before(RenderSlots.TRANSPARENCY, this::rememberBrightness);
        requirements.after(RenderSlots.PARTICLES, this::findChanges);
    }

    private void rememberBrightness(FrameGraphBuilder builder) {
        if (getView(builder.getViewPort()).watched == 0 && !builder.isUsed(RenderSlots.PARTICLES)) {
            return;
        }
        FrameTexture result = builder.createTexture("Brightness without transparent objects",
                TextureDesc.screen(brightnessFormat).withLinearFilter(false));
        builder.addPass("Brightness without transparent objects").write(result).fullscreen(brightness)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR));
        builder.publish(BRIGHTNESS, result);
    }

    /** Transparent objects have no motion vectors, so this finds out where they change the picture. */
    private void findChanges(FrameGraphBuilder builder) {
        FrameTexture before = builder.find(BRIGHTNESS);
        if (before == null) {
            return;
        }
        FrameTexture velocity = motionVectors.build(builder);
        FrameHistory history = builder.createHistory("Transparent changes", TextureDesc.screen(Format.RGBA16F));
        builder.addPass("Transparent changes").write(history.current()).fullscreen(changes)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .texture("Before", before)
                .texture("Velocity", velocity)
                .texture("History", history.previous())
                .prepare(context -> prepareChanges(context, history));
        builder.publish(CHANGES, history.current());
    }

    private void prepareChanges(PassContext context, FrameHistory history) {
        View view = getView(context.getViewPort());
        boolean valid = context.isHistoryValid(history);
        changes.setBoolean("HistoryValid", valid);
        changes.setBoolean("HistoryLost", !valid && view.changesFrame == context.getFrame() - 1);
        view.changesFrame = context.getFrame();
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture velocity = motionVectors.build(builder);
        FrameTexture scene = builder.get(FrameKeys.SCENE_COLOR);
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        int width = builder.getWidth();
        int height = builder.getHeight();
        if (width < builder.getOutputWidth() || height < builder.getOutputHeight()) {
            // The details of textures that fit to the full resolution
            builder.setTextureLodBias(Math.max(-2f,
                    FastMath.log((float) width / Math.max(width, builder.getOutputWidth()), 2f)));
            builder.setResolution(Math.max(width, builder.getOutputWidth()), Math.max(height, builder.getOutputHeight()));
        }
        int resultWidth = builder.getWidth();
        int resultHeight = builder.getHeight();
        float detail = getHistoryScale(width, resultWidth);
        if (detail > 1f) {
            builder.setResolution(Math.round(resultWidth * detail), Math.round(resultHeight * detail));
        }
        Vector2f sceneSize = new Vector2f(width, height);
        Vector2f size = new Vector2f(builder.getWidth(), builder.getHeight());
        pixelsPerSample = size.x * size.y / (sceneSize.x * sceneSize.y);
        FrameTexture result = builder.createTexture("SmoothColor", TextureDesc.screen(Format.RGBA16F));
        FrameHistory color = builder.createHistory("Color", TextureDesc.screen(Format.RGBA16F));
        FrameHistory length = builder.createHistory("Length", TextureDesc.screen(Format.RGBA16F));
        FramePass pass = builder.addPass("Temporal anti-aliasing")
                .write(result).write(color.current()).write(length.current())
                .fullscreen(material)
                .texture("Velocity", velocity)
                .texture("Texture", scene)
                .texture("Depth", depth)
                .texture("History", color.previous())
                .texture("HistoryLength", length.previous())
                .prepare(context -> prepare(context, color, sceneSize, size));
        FrameTexture transparentChanges = builder.find(CHANGES);
        if (transparentChanges != null) {
            pass.texture("Changes", transparentChanges);
        }
        if (detail > 1f) {
            builder.setResolution(resultWidth, resultHeight);
            FrameTexture smaller = builder.createTexture("Reduced color", TextureDesc.screen(Format.RGBA16F));
            builder.addPass("Reduce details").write(smaller).fullscreen(reduce)
                    .texture("Texture", color.current())
                    .texture("Lengths", length.current())
                    .param("Resolution", new Vector2f(resultWidth, resultHeight));
            result = smaller;
        }
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    /**
     * Returns how many times larger than the result the picture is that is kept for the next
     * frame. Each movement by a part of a pixel blurs it a little, and with smaller pixels less.
     */
    private float getHistoryScale(int sceneWidth, int resultWidth) {
        float scale = Math.min(byQuality(1f, 1f, 1f, 2f), 2f * sceneWidth / resultWidth);
        return scale < 1.2f ? 1f : scale;
    }

    private int getJitterCount() {
        return byQuality(8, 16, 16, 16) * Math.max(1, Math.round(pixelsPerSample));
    }

    private void prepare(PassContext context, FrameHistory history, Vector2f sceneSize, Vector2f size) {
        findJitter(context.getFrame());
        material.setVector2("Jitter", jitter);
        material.setVector2("Resolution", size);
        if (sceneSize.equals(size)) {
            material.clearParam("SceneResolution");
        } else {
            material.setVector2("SceneResolution", sceneSize);
            material.setFloat("LineFade", 2f / getJitterCount());
        }
        // With fewer samples in each frame, it takes more frames for the same quality.
        material.setFloat("MaxLength", (getFrames() - 1f) * Math.min(1f, 1.6f / pixelsPerSample));
        material.setInt("Quality", getQuality().ordinal());
        material.setBoolean("HistoryValid", context.isHistoryValid(history));
        prepareCamera(context);
    }

    /** Sets how the camera has moved, relative to it, to stay precise far from the origin. */
    private void prepareCamera(PassContext context) {
        View view = getView(context.getViewPort());
        // Without jitter
        Camera camera = context.getViewPort().getCamera();
        projection.set(camera.getProjectionMatrix());
        rotation.set(camera.getViewMatrix());
        rotation.setTranslation(0f, 0f, 0f);
        Vector3f location = camera.getLocation();
        if (view.frame != context.getFrame() - 1) {
            view.projection.set(projection);
            view.rotation.set(rotation);
            view.location.set(location);
        }
        Matrix4f previous = view.projection.mult(view.rotation);
        Vector4f offset = previous.mult(new Vector4f(location.x - view.location.x, location.y - view.location.y,
                location.z - view.location.z, 0f));
        material.setMatrix4("SceneProjection", context.getCamera().getProjectionMatrix());
        material.setMatrix4("ViewToClip", projection);
        material.setMatrix4("ViewToPreviousClip", previous.mult(rotation.transpose()));
        material.setVector4("PreviousClipOffset", offset);
        view.projection.set(projection);
        view.rotation.set(rotation);
        view.location.set(location);
        view.frame = context.getFrame();
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        motionVectors.cleanup();
        motionVectors = null;
        material = null;
        brightness = null;
        changes = null;
        reduce = null;
        views.clear();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(frames, "frames", 0);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        frames = ic.readInt("frames", 0);
    }
}
