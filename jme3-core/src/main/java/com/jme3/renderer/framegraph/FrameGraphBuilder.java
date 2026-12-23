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
package com.jme3.renderer.framegraph;

import com.jme3.math.ColorRGBA;
import com.jme3.renderer.ViewPort;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Passed to {@link RenderTechnique#build(FrameGraphBuilder)} to describe a frame.
 */
public final class FrameGraphBuilder {

    private static final ColorRGBA TRANSPARENT = new ColorRGBA(0f, 0f, 0f, 0f);

    final List<FramePass> passes = new ArrayList<>();
    final List<FrameHistory> histories = new ArrayList<>();
    final Map<FrameHistory, RenderTechnique> historyOwners = new HashMap<>();
    final Set<FrameKey<?>> needs = new HashSet<>();
    private final Map<FrameKey<?>, Object> published = new HashMap<>();
    private final FrameGraph graph;
    private final ViewPort viewPort;
    private final int outputWidth;
    float textureLodBias;
    private final int outputHeight;
    private int width;
    private int height;

    /** The image and the depth of the scene with all samples, or null. */
    private FrameTexture multisampledColor;
    private FrameTexture multisampledDepth;

    // The step that is being built.
    private RenderSlot slot;
    private RenderTechnique technique;
    private String owner = "the frame graph";

    FrameGraphBuilder(FrameGraph graph, ViewPort viewPort, int width, int height,
            int outputWidth, int outputHeight) {
        this.graph = graph;
        this.viewPort = viewPort;
        this.width = width;
        this.height = height;
        this.outputWidth = outputWidth;
        this.outputHeight = outputHeight;
    }

    void begin(RenderSlot slot, RenderTechnique technique) {
        this.slot = slot;
        this.technique = technique;
        this.owner = technique + " (slot " + slot + ")";
    }

    String getOwner() {
        return owner;
    }

    /**
     * Returns the latest published value of a key.
     *
     * @param <T> the type of the value
     * @param key the key (not null)
     * @return the value (not null)
     * @throws FrameGraphException if nothing has been published yet
     */
    public <T> T get(FrameKey<T> key) {
        T value = find(key);
        if (value == null) {
            throw new FrameGraphException(owner + " needs '" + key
                    + "', but no technique in an earlier slot has published it. Published so far: "
                    + published.keySet());
        }
        return value;
    }

    /**
     * Returns the latest published value of a key, if there is one.
     *
     * @param <T> the type of the value
     * @param key the key (not null)
     * @return the value, or null
     */
    public <T> T find(FrameKey<T> key) {
        if (key.equals(FrameKeys.SCENE_COLOR) || key.equals(FrameKeys.SCENE_DEPTH)) {
            resolveSamples(key);
        }
        return key.getType().cast(published.get(key));
    }

    /**
     * Publishes a value for the techniques that follow, replacing the previous one.
     * <p>
     * {@link FrameKeys#SCENE_COLOR} and {@link FrameKeys#SCENE_DEPTH} can have more than one
     * sample per pixel, see {@link #getSamples()}. Who gets them later finds ordinary textures.
     *
     * @param <T> the type of the value
     * @param key the key (not null)
     * @param value the value (not null)
     */
    public <T> void publish(FrameKey<T> key, T value) {
        published.put(key, key.getType().cast(Objects.requireNonNull(value, "value")));
        if (key.equals(FrameKeys.SCENE_DEPTH)) {
            FrameTexture depth = (FrameTexture) value;
            depth.sceneDepth = true;
            multisampledDepth = depth.desc.getSamples() > 1 ? depth : null;
        } else if (key.equals(FrameKeys.SCENE_COLOR)) {
            FrameTexture color = (FrameTexture) value;
            multisampledColor = color.desc.getSamples() > 1 ? color : null;
        }
    }

    /**
     * Adds a pass that turns the samples of each pixel into one value, if the published
     * texture has several.
     */
    private void resolveSamples(FrameKey<?> key) {
        Object value = published.get(key);
        if (!(value instanceof FrameTexture) || ((FrameTexture) value).desc.getSamples() == 1) {
            return;
        }
        FrameTexture samples = (FrameTexture) value;
        boolean isDepth = key.equals(FrameKeys.SCENE_DEPTH);
        FrameTexture result = createResolved(samples);
        result.sceneDepth = isDepth;
        result.resolvedSamples = samples.desc.getSamples();
        FramePass pass = new FramePass("Resolve " + samples.name, "the frame graph", graph);
        graph.resolve(pass, samples, result, isDepth);
        // The caller may already have added the pass that needs the result.
        int index = passes.size();
        while (index > 0 && !writes(passes.get(index - 1), samples)) {
            index--;
        }
        passes.add(index, pass);
        published.put(key, result);
        if (!isDepth) {
            // Whoever draws from now on has to draw into the result.
            multisampledColor = null;
        }
    }

    boolean hasSamples() {
        return multisampledColor != null;
    }

    private static FrameTexture createResolved(FrameTexture samples) {
        return new FrameTexture(samples.name, samples.desc.withSamples(1), FrameTexture.Kind.TRANSIENT, null);
    }

    private static boolean writes(FramePass pass, FrameTexture texture) {
        for (FramePass.Access access : pass.accesses) {
            if (access.texture == texture && access.isTarget()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tests whether any active technique asked for a key in
     * {@link RenderTechnique#declare(RenderTechnique.Requirements)}. Use it to skip
     * work that nobody needs.
     *
     * @param key the key (not null)
     * @return true if the value is needed
     */
    public boolean isNeeded(FrameKey<?> key) {
        return needs.contains(key);
    }

    /**
     * Tests whether any pass that was added so far reads a texture. This tells a
     * technique whether the ones before it have used its results. Every pass counts, even one
     * that the graph skips later because nothing uses its own results.
     *
     * @param texture the texture (not null)
     * @return true if a pass samples it
     */
    public boolean isRead(FrameTexture texture) {
        for (FramePass pass : passes) {
            for (FramePass.Access access : pass.accesses) {
                if (access.texture == texture && access.usage == FramePass.Usage.SAMPLED) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Adds a pass. Passes run in the order they are added.
     *
     * @param name a name for error messages, profilers and debuggers (not null)
     * @return the new pass
     */
    public FramePass addPass(String name) {
        FramePass pass = new FramePass(name, owner, graph);
        passes.add(pass);
        return pass;
    }

    /**
     * Adds a pass that draws objects into the image of the scene, tested against its depth. It
     * {@link FramePass#modify(FrameTexture) modifies} {@link FrameKeys#SCENE_COLOR} and
     * {@link FrameKeys#SCENE_DEPTH}. With {@link FrameGraph#setSamples(int) multisampling},
     * the edges of these objects are smooth too, as long as no technique has asked for the
     * image of the scene before.
     *
     * @param name a name for error messages, profilers and debuggers (not null)
     * @return the new pass
     */
    public FramePass addScenePass(String name) {
        if (multisampledColor != null && multisampledDepth != null) {
            // What was made from its samples before is outdated then.
            published.put(FrameKeys.SCENE_DEPTH, multisampledDepth);
            return addPass(name).modify(multisampledColor).modify(multisampledDepth);
        }
        FrameTexture color = get(FrameKeys.SCENE_COLOR);
        FrameTexture depth = get(FrameKeys.SCENE_DEPTH);
        return addPass(name).modify(color).modify(depth);
    }

    /**
     * Creates a texture that only exists during the frame. Its contents are
     * undefined until a pass writes to it.
     *
     * @param name a name for error messages (not null)
     * @param desc the size and format (not null)
     * @return a new handle
     */
    public FrameTexture createTexture(String name, TextureDesc desc) {
        return new FrameTexture(name, desc.resolve(width, height), FrameTexture.Kind.TRANSIENT, null);
    }

    /**
     * Creates a texture that can be read again in the next frame.
     *
     * @param name a name that is unique within the technique (not null)
     * @param desc the size and format (not null)
     * @return the pair of textures
     */
    public FrameHistory createHistory(String name, TextureDesc desc) {
        return createHistory(name, desc, true);
    }

    /**
     * Creates a texture that keeps its contents until the graph changes its size or
     * format, or stops using it. Together with
     * {@link FramePass#onlyIf(java.util.function.BooleanSupplier)} this is for
     * results that are expensive and rarely change, such as lookup tables. A pass can also
     * {@link FramePass#modify(FrameTexture) change} a part of it in each frame, or read what
     * an earlier frame has left. In the first frame, the contents are undefined then.
     *
     * @param name a name that is unique within the technique (not null)
     * @param desc the size and format (not null)
     * @return a new handle
     */
    public FrameTexture createPersistentTexture(String name, TextureDesc desc) {
        return createHistory(name, desc, false).current;
    }

    private FrameHistory createHistory(String name, TextureDesc desc, boolean swaps) {
        for (FrameHistory other : histories) {
            if (other.name.equals(name) && historyOwners.get(other) == technique) {
                throw new FrameGraphException(owner + " creates the texture '" + name + "' twice");
            }
        }
        FrameHistory history = new FrameHistory(name, desc.resolve(width, height), swaps);
        histories.add(history);
        historyOwners.put(history, technique);
        return history;
    }

    /**
     * Makes a texture from outside the graph available to passes. The caller stays
     * its owner.
     *
     * @param name a name for error messages (not null)
     * @param texture the texture (not null, alias created)
     * @return a new handle
     */
    public FrameTexture importTexture(String name, Texture2D texture) {
        TextureDesc desc = TextureDesc.fixed(texture.getImage().getFormat(),
                texture.getImage().getWidth(), texture.getImage().getHeight());
        FrameTexture handle = new FrameTexture(name, desc, FrameTexture.Kind.IMPORTED, null);
        handle.physical[0] = texture;
        handle.physical[1] = texture;
        return handle;
    }

    /**
     * Tests whether a slot has a technique that takes part in the current frame.
     *
     * @param slot a slot of this graph (not null)
     * @return true if there is one
     */
    public boolean isUsed(RenderSlot slot) {
        return graph.isUsed(slot);
    }

    /**
     * Returns the width that {@link TextureDesc#screen(Format)} refers to.
     *
     * @return the width in pixels
     */
    public int getWidth() {
        return width;
    }

    /**
     * Returns the height that {@link TextureDesc#screen(Format)} refers to.
     *
     * @return the height in pixels
     */
    public int getHeight() {
        return height;
    }

    /**
     * Changes the resolution for this technique and the ones that follow. For
     * techniques that upscale the scene.
     *
     * @param width the new width in pixels (at least 1)
     * @param height the new height in pixels (at least 1)
     */
    public void setResolution(int width, int height) {
        if (width < 1 || height < 1) {
            throw new IllegalArgumentException("size must be at least 1x1: " + width + "x" + height);
        }
        this.width = width;
        this.height = height;
    }

    /**
     * Makes textures in all passes of this frame graph more or less detailed. For techniques
     * that upscale the scene from several frames.
     *
     * @param bias what is added to the mipmap level, usually less than 0
     * @see com.jme3.renderer.Renderer#setTextureLodBias(float)
     */
    public void setTextureLodBias(float bias) {
        this.textureLodBias = bias;
    }

    /**
     * Returns the width of the final image. It differs from {@link #getWidth()} if
     * the scene is rendered at a different resolution.
     *
     * @return the width in pixels
     */
    public int getOutputWidth() {
        return outputWidth;
    }

    /**
     * Returns the height of the final image.
     *
     * @return the height in pixels
     */
    public int getOutputHeight() {
        return outputHeight;
    }

    public ViewPort getViewPort() {
        return viewPort;
    }

    /**
     * Returns the slot whose passes are being added.
     *
     * @return the slot
     */
    public RenderSlot getSlot() {
        return slot;
    }

    /**
     * Returns the format for textures that hold the image of the scene.
     *
     * @return the format (not null)
     */
    public Format getColorFormat() {
        return graph.getColorFormat();
    }

    /**
     * Tests whether {@link FrameKeys#SCENE_DEPTH} is 1 at the near plane and 0 at the far
     * plane. Shaders don't need this if they use Common/ShaderLib/Depth.glsllib.
     *
     * @return true for reversed depth, false for ordinary depth
     * @see FrameGraph#setReversedDepth(boolean)
     */
    public boolean isReversedDepth() {
        return graph.usesReversedDepth();
    }

    /**
     * Returns how many samples per pixel the application wants for objects that are drawn
     * into the image of the scene. Techniques for {@link RenderSlots#LIGHTING} that support it
     * publish textures with this number of samples as {@link FrameKeys#SCENE_COLOR} and
     * {@link FrameKeys#SCENE_DEPTH}.
     *
     * @return the number of samples, 1 for no multisampling
     * @see FrameGraph#setSamples(int)
     */
    public int getSamples() {
        return graph.getUsedSamples();
    }

    /**
     * Returns the format for the depth buffer of the scene.
     *
     * @return the format (not null)
     */
    public Format getDepthFormat() {
        return graph.getUsedDepthFormat();
    }

    /**
     * Returns the color the image of the scene should start with: the background
     * color of the view port, or transparent if the view port is drawn on top of
     * another one.
     * <p>
     * In the second case the finished image is blended over the output by its alpha.
     * Objects that are transparent themselves let more of the other view port through
     * than with the default pipeline, and materials that write an alpha below 1
     * become see-through.
     *
     * @return the color, which follows later changes (not null)
     */
    public ColorRGBA getClearColor() {
        return viewPort.isClearColor() ? viewPort.getBackgroundColor() : TRANSPARENT;
    }
}
