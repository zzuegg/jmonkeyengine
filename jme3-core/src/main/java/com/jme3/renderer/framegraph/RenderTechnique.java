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

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A rendering technique that can be plugged into a slot of a {@link FrameGraph},
 * such as a bloom or a lighting model.
 * <p>
 * A technique loads its materials in {@link #initialize(AssetManager, RenderManager)}
 * and describes its passes in {@link #build(FrameGraphBuilder)}. Build is not called
 * every frame, but only when the graph changes. A setter that changes which passes
 * are built must therefore call {@link #invalidate()}. Setters that only change
 * material parameters do not need to.
 * <p>
 * A technique should not modify a published texture that it did not create.
 * It creates a new one and publishes that instead, so that others can still use the
 * old contents.
 */
public abstract class RenderTechnique implements Savable {

    /**
     * Adds passes to the frame.
     */
    @FunctionalInterface
    public interface Step {
        void build(FrameGraphBuilder builder);
    }

    /**
     * What a technique needs besides the passes in its own slot.
     */
    public static final class Requirements {

        static final class ExtraStep {
            final RenderSlot slot;
            final boolean before;
            final Step step;

            ExtraStep(RenderSlot slot, boolean before, Step step) {
                this.slot = slot;
                this.before = before;
                this.step = step;
            }
        }

        final Set<FrameKey<?>> needs = new HashSet<>();
        final List<ExtraStep> steps = new ArrayList<>(2);

        Requirements() {
        }

        /**
         * Asks other techniques to publish a result that they only provide on
         * request, such as {@link FrameKeys#VELOCITY}.
         *
         * @param key the key (not null)
         * @return this instance
         */
        public Requirements needs(FrameKey<?> key) {
            needs.add(key);
            return this;
        }

        /**
         * Adds passes that run before the technique in another slot.
         *
         * @param slot the other slot (not null)
         * @param step adds the passes (not null)
         * @return this instance
         */
        public Requirements before(RenderSlot slot, Step step) {
            steps.add(new ExtraStep(slot, true, step));
            return this;
        }

        /**
         * Adds passes that run after the technique in another slot.
         *
         * @param slot the other slot (not null)
         * @param step adds the passes (not null)
         * @return this instance
         */
        public Requirements after(RenderSlot slot, Step step) {
            steps.add(new ExtraStep(slot, false, step));
            return this;
        }
    }

    private boolean enabled = true;
    /** Null to use the one of the graph. */
    private Quality quality;
    /** What the technique was told the last time. */
    private Quality knownQuality = Quality.MEDIUM;
    /** Whether it takes part in the current frame. */
    boolean running;
    FrameGraph graph;
    /** The graph this was removed from, until that graph has cleaned it up. */
    FrameGraph cleanupOwner;
    boolean initialized;
    /** True if the log already says that the hardware can't run this. */
    boolean reported;

    /**
     * Tests whether the hardware can run this technique. If it cannot, the graph
     * uses the next alternative given to
     * {@link FrameGraph#setTechnique(RenderSlot, RenderTechnique, RenderTechnique...)}.
     *
     * @param renderer the renderer (not null)
     * @return true if supported
     */
    public boolean isSupported(Renderer renderer) {
        return true;
    }

    /**
     * Loads materials and other resources. Called once, before the first build.
     *
     * @param assetManager for loading assets (not null)
     * @param renderManager the render manager (not null)
     */
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
    }

    /**
     * Declares what this technique needs from the rest of the graph. Most techniques
     * do not need this.
     *
     * @param requirements collects the declarations (not null)
     */
    protected void declare(Requirements requirements) {
    }

    /**
     * Adds the passes of this technique.
     *
     * @param builder creates passes and textures (not null)
     */
    protected abstract void build(FrameGraphBuilder builder);

    /**
     * Called every frame before the scene is culled.
     *
     * @param viewPort the view port that is about to be rendered (not null)
     * @param tpf the time per frame in seconds
     */
    protected void preFrame(ViewPort viewPort, float tpf) {
    }

    /**
     * Called every frame after the visible objects have been collected, and before
     * the first pass. Can still {@link #invalidate()} the graph, if the visible objects
     * need other passes.
     *
     * @param viewPort the view port that is being rendered (not null)
     */
    protected void postQueue(ViewPort viewPort) {
    }

    /**
     * Allows changing the camera that the passes render with, for example to add
     * sub-pixel jitter. The camera of the view port stays unchanged. Can be called
     * more than once in a frame, with different cameras.
     *
     * @param camera the camera to change (not null)
     * @param width the width the scene is rendered at, in pixels
     * @param height the height the scene is rendered at, in pixels
     * @param frame the frame number
     */
    protected void updateCamera(Camera camera, int width, int height, long frame) {
    }

    /**
     * Frees what {@link #initialize(AssetManager, RenderManager)} created. Called
     * after the technique was removed from its graph. Textures created through the
     * builder are freed by the graph.
     *
     * @param renderManager the render manager (not null)
     */
    protected void cleanup(RenderManager renderManager) {
    }

    /**
     * Makes the graph call {@link #build(FrameGraphBuilder)} again before the next
     * frame.
     */
    protected final void invalidate() {
        if (graph != null) {
            graph.invalidate();
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Turns this technique on or off. While it is off, the graph behaves as if its
     * slot was empty. Changes that are made while a frame is rendered count from the
     * next one on.
     *
     * @param enabled true to turn on, false to turn off
     */
    public void setEnabled(boolean enabled) {
        if (this.enabled != enabled) {
            this.enabled = enabled;
            invalidate();
        }
    }

    /**
     * Returns the quality this technique works with.
     *
     * @return its own quality if one was set, otherwise that of the graph
     */
    public final Quality getQuality() {
        return quality != null ? quality : graph != null ? graph.getQuality() : Quality.MEDIUM;
    }

    /**
     * Sets how much time this technique may take for a better picture. What exactly changes
     * depends on the technique. Properties that were set one by one, such as the size of a
     * shadow map, stay as they are.
     *
     * @param quality the quality, or null to use that of the graph (default=null)
     * @see FrameGraph#setQuality(Quality)
     */
    public final void setQuality(Quality quality) {
        this.quality = quality;
        updateQuality();
    }

    /**
     * Tests whether this technique has a quality of its own.
     *
     * @return false if it uses that of the graph
     */
    public final boolean hasOwnQuality() {
        return quality != null;
    }

    /** Called when the quality can be another one. */
    final void updateQuality() {
        Quality now = getQuality();
        if (now != knownQuality) {
            knownQuality = now;
            qualityChanged();
        }
    }

    /**
     * Called when {@link #getQuality()} returns something else than before, which can be before
     * {@link #initialize(AssetManager, RenderManager)}. At first it is MEDIUM. Calls
     * {@link #invalidate()}, so a technique only needs to override this if it keeps values that
     * depend on the quality somewhere else.
     */
    protected void qualityChanged() {
        invalidate();
    }

    /**
     * Chooses one of four values by the quality.
     *
     * @param low the value for {@link Quality#LOW}
     * @param medium the value for {@link Quality#MEDIUM}
     * @param high the value for {@link Quality#HIGH}
     * @param ultra the value for {@link Quality#ULTRA}
     * @return one of them
     */
    protected final int byQuality(int low, int medium, int high, int ultra) {
        return (int) byQuality((float) low, medium, high, ultra);
    }

    /**
     * Chooses one of four values by the quality.
     *
     * @param low the value for {@link Quality#LOW}
     * @param medium the value for {@link Quality#MEDIUM}
     * @param high the value for {@link Quality#HIGH}
     * @param ultra the value for {@link Quality#ULTRA}
     * @return one of them
     */
    protected final float byQuality(float low, float medium, float high, float ultra) {
        switch (getQuality()) {
            case LOW:
                return low;
            case HIGH:
                return high;
            case ULTRA:
                return ultra;
            default:
                return medium;
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(enabled, "enabled", true);
        oc.write(quality, "quality", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        enabled = ic.readBoolean("enabled", true);
        quality = ic.readEnum("quality", Quality.class, null);
        updateQuality();
    }

    @Override
    public String toString() {
        String name = getClass().getSimpleName();
        return name.isEmpty() ? getClass().getName() : name;
    }
}
