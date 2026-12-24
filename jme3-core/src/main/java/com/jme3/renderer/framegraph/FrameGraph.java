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
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.HDRRenderer;
import com.jme3.post.SceneProcessor;
import com.jme3.profile.AppProfiler;
import com.jme3.profile.SpStep;
import com.jme3.profile.VpStep;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.RenderTechnique.Requirements;
import com.jme3.renderer.framegraph.RenderTechnique.Requirements.ExtraStep;
import com.jme3.renderer.framegraph.technique.BucketSky;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.ForwardTransparency;
import com.jme3.renderer.pipeline.PipelineContext;
import com.jme3.renderer.pipeline.RenderPipeline;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Spatial;
import com.jme3.shader.slang.SlangPrograms;
import com.jme3.shadow.AbstractShadowRenderer;
import com.jme3.shadow.BasicShadowRenderer;
import com.jme3.shadow.PssmShadowRenderer;
import com.jme3.texture.Image.Format;
import com.jme3.util.SafeArrayList;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Renders view ports with techniques that can be swapped at any time.
 * <pre>
 * FrameGraph graph = new FrameGraph(assetManager);
 * graph.setTechnique(RenderSlots.BLOOM, new MipBloom());
 * viewPort.setPipeline(graph);
 * </pre>
 * A new graph renders like the default pipeline: with forward lighting and no
 * effects. Scene processors of the view port keep working, including
 * {@link com.jme3.post.FilterPostProcessor}, and run after the last slot.
 * <p>
 * One graph can be used by several view ports. It must only be changed on the render
 * thread. When a graph is no longer used, call {@link #cleanup(RenderManager)} to free
 * its textures.
 *
 * @see RenderSlots
 * @see RenderTechnique
 */
public class FrameGraph implements RenderPipeline<PipelineContext>, Savable {

    private static final Logger logger = Logger.getLogger(FrameGraph.class.getName());

    /** After this many frames without rendering a view port, its textures are freed. */
    private static final int MAX_IDLE_FRAMES = 120;
    private static final String RESOLVE_MATERIAL = "Common/MatDefs/FrameGraph/ResolveSamples.j3md";

    /**
     * The texture parameters that passes have bound to a material. A pass clears the
     * ones it does not bind itself, so that it never sees a texture of another pass.
     */
    static final class BoundTextures {
        final List<String> params = new ArrayList<>(4);
    }

    private static final class Slot {
        final RenderSlot slot;
        /** What the user has set, in order of preference. */
        final List<RenderTechnique[]> choices = new ArrayList<>(1);
        /** The first supported technique of each choice. */
        final List<RenderTechnique> active = new ArrayList<>(1);

        Slot(RenderSlot slot) {
            this.slot = slot;
        }
    }

    private AssetManager assetManager;
    private final List<Slot> slots = new ArrayList<>();
    private Format colorFormat = Format.RGBA16F;
    private Format depthFormat = Format.Depth;
    private float renderScale = 1f;
    private int samples = 1;
    private Quality quality = Quality.MEDIUM;
    private int usedSamples = 1;
    private boolean depthOutput;
    private boolean reversedDepth;
    private boolean usesReversedDepth;

    private final Map<ViewPort, GraphInstance> instances = new IdentityHashMap<>();
    private final Map<Material, BoundTextures> boundTextures = new WeakHashMap<>();
    /** One pool for each level of view ports that are rendered while rendering another. */
    private final List<TransientPool> pools = new ArrayList<>(1);
    private final List<RenderTechnique> removed = new ArrayList<>();
    private Material presentMaterial;
    private Material resolveColorMaterial;
    private Material resolveDepthMaterial;
    private long version;
    private boolean choicesChanged = true;
    private boolean rendered;
    private int depth;

    /**
     * Creates a graph with the standard slots and forward lighting.
     *
     * @param assetManager for loading the materials of the techniques (not null)
     */
    public FrameGraph(AssetManager assetManager) {
        this();
        this.assetManager = Objects.requireNonNull(assetManager, "assetManager");
        for (RenderSlot slot : RenderSlots.STANDARD) {
            slots.add(new Slot(slot));
        }
        setTechnique(RenderSlots.LIGHTING, new ForwardLighting());
        setTechnique(RenderSlots.SKY, new BucketSky());
        setTechnique(RenderSlots.TRANSPARENCY, new ForwardTransparency());
    }

    /**
     * For serialization only. Do not use.
     */
    protected FrameGraph() {
    }

    // -------------------------------------------------------------------- slots

    /**
     * Puts a technique into a slot, replacing what was there before.
     *
     * @param slot the slot (not null)
     * @param technique the technique, or null to leave the slot empty
     * @param alternatives used instead, in this order, if the hardware does not
     *     support the technique. If it supports none of them, the slot stays empty, except
     *     {@link RenderSlots#LIGHTING}, which then gets {@link ForwardLighting}.
     */
    public void setTechnique(RenderSlot slot, RenderTechnique technique, RenderTechnique... alternatives) {
        Slot s = findSlot(slot);
        if (slot.equals(RenderSlots.LIGHTING)) {
            // Without lighting there is no picture.
            alternatives = Arrays.copyOf(alternatives, alternatives.length + 1);
            alternatives[alternatives.length - 1] = new ForwardLighting();
        }
        RenderTechnique[] choice = technique == null ? null : attach(technique, alternatives, s);
        for (RenderTechnique[] old : s.choices) {
            for (RenderTechnique t : old) {
                if (choice == null || indexOf(choice, t) < 0) {
                    detach(t);
                }
            }
        }
        s.choices.clear();
        if (choice != null) {
            s.choices.add(choice);
        }
        choicesChanged = true;
        invalidate();
    }

    /**
     * Adds a technique to a slot, after the ones that are already there.
     *
     * @param slot the slot (not null)
     * @param technique the technique (not null)
     * @param alternatives used instead, in this order, if the hardware does not
     *     support the technique
     */
    public void addTechnique(RenderSlot slot, RenderTechnique technique, RenderTechnique... alternatives) {
        Slot s = findSlot(slot);
        Objects.requireNonNull(technique, "technique");
        for (RenderTechnique[] choice : s.choices) {
            if (indexOf(choice, technique) >= 0) {
                throw new IllegalArgumentException(technique + " is already in slot " + slot);
            }
        }
        s.choices.add(attach(technique, alternatives, s));
        choicesChanged = true;
        invalidate();
    }

    /**
     * Removes a technique, together with its alternatives.
     *
     * @param technique the technique to remove
     * @return true if it was part of this graph
     */
    public boolean removeTechnique(RenderTechnique technique) {
        for (Slot s : slots) {
            for (Iterator<RenderTechnique[]> it = s.choices.iterator(); it.hasNext();) {
                RenderTechnique[] choice = it.next();
                if (indexOf(choice, technique) >= 0) {
                    it.remove();
                    for (RenderTechnique t : choice) {
                        detach(t);
                    }
                    choicesChanged = true;
                    invalidate();
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns the quality of all techniques that have none of their own.
     *
     * @return the quality (not null)
     */
    public Quality getQuality() {
        return quality;
    }

    /**
     * Sets how much time the techniques may take for a better picture, for example from the
     * settings menu of a game. A technique can have a
     * {@link RenderTechnique#setQuality(Quality) quality of its own}, and properties that were set
     * one by one stay as they are.
     * <p>
     * This does not change which techniques are used, nor
     * {@link #setRenderScale(float) the resolution}.
     *
     * @param quality the quality (not null, default=MEDIUM)
     */
    public void setQuality(Quality quality) {
        this.quality = Objects.requireNonNull(quality, "quality");
        for (Slot s : slots) {
            for (RenderTechnique[] choice : s.choices) {
                for (RenderTechnique t : choice) {
                    t.updateQuality();
                }
            }
        }
    }

    /**
     * Returns the technique in a slot. Before the first frame this is the preferred
     * one, and afterwards the one that the hardware supports.
     *
     * @param slot the slot (not null)
     * @return the first technique, or null if the slot is empty
     */
    public RenderTechnique getTechnique(RenderSlot slot) {
        Slot s = findSlot(slot);
        if (choicesChanged) {
            return s.choices.isEmpty() ? null : s.choices.get(0)[0];
        }
        return s.active.isEmpty() ? null : s.active.get(0);
    }

    /**
     * Finds a technique by its class.
     *
     * @param <T> the type of the technique
     * @param type the class (not null)
     * @return the first match in the order of the slots, or null
     */
    public <T extends RenderTechnique> T getTechnique(Class<T> type) {
        for (Slot s : slots) {
            for (RenderTechnique[] choice : s.choices) {
                for (RenderTechnique t : choice) {
                    if (type.isInstance(t)) {
                        return type.cast(t);
                    }
                }
            }
        }
        return null;
    }

    /**
     * Adds a custom slot in front of another one.
     *
     * @param existing a slot of this graph (not null)
     * @param slot the new slot (not null)
     */
    public void addSlotBefore(RenderSlot existing, RenderSlot slot) {
        addSlot(slots.indexOf(findSlot(existing)), slot);
    }

    /**
     * Adds a custom slot behind another one.
     *
     * @param existing a slot of this graph (not null)
     * @param slot the new slot (not null)
     */
    public void addSlotAfter(RenderSlot existing, RenderSlot slot) {
        addSlot(slots.indexOf(findSlot(existing)) + 1, slot);
    }

    /**
     * Returns the slots in the order they run.
     *
     * @return a new list
     */
    public List<RenderSlot> getSlots() {
        List<RenderSlot> result = new ArrayList<>(slots.size());
        for (Slot s : slots) {
            result.add(s.slot);
        }
        return result;
    }

    private void addSlot(int index, RenderSlot slot) {
        for (Slot s : slots) {
            if (s.slot.equals(slot)) {
                throw new IllegalArgumentException("Slot " + slot + " already exists");
            }
        }
        slots.add(index, new Slot(slot));
        invalidate();
    }

    private Slot findSlot(RenderSlot slot) {
        Objects.requireNonNull(slot, "slot");
        for (Slot s : slots) {
            if (s.slot.equals(slot)) {
                return s;
            }
        }
        throw new IllegalArgumentException("There is no slot " + slot + ", only " + getSlots());
    }

    private RenderTechnique[] attach(RenderTechnique technique, RenderTechnique[] alternatives, Slot s) {
        RenderTechnique[] choice = new RenderTechnique[alternatives.length + 1];
        choice[0] = technique;
        System.arraycopy(alternatives, 0, choice, 1, alternatives.length);
        for (RenderTechnique t : choice) {
            Objects.requireNonNull(t, "technique");
            boolean inSlot = false;
            for (RenderTechnique[] old : s.choices) {
                inSlot |= indexOf(old, t) >= 0;
            }
            if (t.graph != null && !inSlot) {
                throw new IllegalArgumentException(t + " is already used in "
                        + (t.graph == this ? "another slot" : "another frame graph"));
            }
        }
        for (RenderTechnique t : choice) {
            t.graph = this;
            if (t.cleanupOwner != null) {
                // Still initialized, so there is nothing to clean up after all.
                t.cleanupOwner.removed.remove(t);
                t.cleanupOwner = null;
            }
            t.updateQuality();
        }
        return choice;
    }

    private void detach(RenderTechnique technique) {
        technique.graph = null;
        technique.updateQuality();
        if (technique.initialized && !removed.contains(technique)) {
            removed.add(technique);
            technique.cleanupOwner = this;
        }
    }

    private static int indexOf(RenderTechnique[] choice, RenderTechnique technique) {
        for (int i = 0; i < choice.length; i++) {
            if (choice[i] == technique) {
                return i;
            }
        }
        return -1;
    }

    // ----------------------------------------------------------------- settings

    /**
     * Sets the format of the image of the scene. The default is RGBA16F, which can
     * store HDR colors.
     *
     * @param format the format (not null)
     */
    public void setColorFormat(Format format) {
        colorFormat = Objects.requireNonNull(format, "format");
        choicesChanged = true;
        invalidate();
    }

    public Format getColorFormat() {
        return colorFormat;
    }

    /**
     * Sets the format of the depth buffer of the scene. The default is Depth.
     *
     * @param format a depth format (not null)
     */
    public void setDepthFormat(Format format) {
        if (!format.isDepthFormat()) {
            throw new IllegalArgumentException(format + " is not a depth format");
        }
        depthFormat = format;
        choicesChanged = true;
        invalidate();
    }

    public Format getDepthFormat() {
        return depthFormat;
    }

    /**
     * Uses a depth buffer that is 1 at the near plane and 0 at the far plane, in 32 bit
     * floating point. Objects in the distance then no longer flicker through each other,
     * even if the near plane is close and the far plane is very far away. Cameras, render
     * states and materials stay as they are.
     * <p>
     * The scene is then always rendered to textures of the graph. Shaders that read
     * {@link FrameKeys#SCENE_DEPTH} must do so with Common/ShaderLib/Depth.glsllib
     * or Depth.slang. Everything after the graph, such as a
     * {@link com.jme3.post.FilterPostProcessor}, gets an ordinary depth buffer.
     * <p>
     * Without {@link com.jme3.renderer.Caps#ReversedDepth} this has no effect. If the
     * depth format has a stencil, it is kept, which makes the depth less precise.
     *
     * @param reversedDepth true to use reversed depth (default is false)
     */
    public void setReversedDepth(boolean reversedDepth) {
        this.reversedDepth = reversedDepth;
        choicesChanged = true;
        invalidate();
    }

    /**
     * Tests whether reversed depth was asked for.
     *
     * @return the value from {@link #setReversedDepth(boolean)}
     */
    public boolean isReversedDepth() {
        return reversedDepth;
    }

    /** Tests whether the depth is really reversed, which depends on the hardware. */
    boolean usesReversedDepth() {
        return usesReversedDepth;
    }

    Format getUsedDepthFormat() {
        return usesReversedDepth && depthFormat != Format.Depth24Stencil8 ? Format.Depth32F : depthFormat;
    }

    /**
     * Sets the resolution of the scene relative to the output. Values below 1 render
     * faster, and values above 1 look smoother.
     *
     * @param scale the factor for the width and the height (greater than 0, default 1)
     */
    public void setRenderScale(float scale) {
        if (!(scale > 0f)) {
            throw new IllegalArgumentException("scale must be greater than 0: " + scale);
        }
        renderScale = scale;
        invalidate();
    }

    public float getRenderScale() {
        return renderScale;
    }

    /**
     * Smooths the edges of objects with several samples for each pixel (MSAA). The image stays
     * as sharp as without it, and nothing is taken from earlier frames. It doesn't help
     * against flicker inside of surfaces, such as small highlights. For that, use
     * {@link RenderSlots#ANTI_ALIASING}, also together with this.
     * <p>
     * Works for {@link RenderSlots#LIGHTING} that draws objects with their own materials, such
     * as {@link com.jme3.renderer.framegraph.technique.ForwardLighting} and
     * {@link com.jme3.renderer.framegraph.technique.ForwardPlusLighting}. Deferred lighting
     * ignores it, and so do graphics cards without
     * {@link com.jme3.renderer.Caps#TextureMultisample}, for example on phones. If the graphics
     * card can't do as many, it takes as many as it can. A stencil in the depth buffer is
     * empty again after a technique has read the depth or the image of the scene.
     * <p>
     * This is for the textures of the graph. The samples in the
     * {@link com.jme3.system.AppSettings} are for the window, and only have an effect if the
     * graph draws the scene directly into it.
     *
     * @param samples 1 for no multisampling, or 2, 4, 8 or 16 (default is 1)
     */
    public void setSamples(int samples) {
        if (samples < 1 || samples > 16 || Integer.bitCount(samples) != 1) {
            throw new IllegalArgumentException("samples must be 1, 2, 4, 8 or 16: " + samples);
        }
        this.samples = samples;
        choicesChanged = true;
        invalidate();
    }

    public int getSamples() {
        return samples;
    }

    /** Returns the number of samples that the hardware can do. */
    int getUsedSamples() {
        return usedSamples;
    }

    private int findUsedSamples(Renderer renderer) {
        if (samples == 1) {
            return 1;
        }
        if (!renderer.getCaps().contains(Caps.TextureMultisample) || !renderer.getCaps().contains(Caps.GLSL150)) {
            logger.log(Level.WARNING, "The hardware does not support textures with several samples per pixel.");
            return 1;
        }
        for (int count = samples; count > 1; count /= 2) {
            // Both have to be the same.
            int colorSamples = renderer.getTextureSamples(colorFormat, count);
            if (colorSamples == renderer.getTextureSamples(getUsedDepthFormat(), count)) {
                return colorSamples;
            }
        }
        return 1;
    }

    /** Makes a pass write one value for each pixel of a texture with several samples. */
    void resolve(FramePass pass, FrameTexture source, FrameTexture result, boolean isDepth) {
        if (!isDepth) {
            if (resolveColorMaterial == null) {
                resolveColorMaterial = new Material(assetManager, RESOLVE_MATERIAL);
            }
            pass.write(result).fullscreen(resolveColorMaterial)
                    .texture("ColorSamples", source)
                    .param("Samples", source.desc.getSamples())
                    .param("ToneMapped", isUsed(RenderSlots.TONE_MAPPING));
            return;
        }
        if (resolveDepthMaterial == null) {
            resolveDepthMaterial = new Material(assetManager, RESOLVE_MATERIAL);
            RenderState state = resolveDepthMaterial.getAdditionalRenderState();
            state.setDepthTest(true);
            state.setDepthWrite(true);
            state.setDepthFunc(RenderState.TestFunction.Always);
        }
        Material material = resolveDepthMaterial;
        if (result.desc.getFormat() == Format.Depth24Stencil8) {
            // Shaders can't copy the stencil. At least it is not random.
            pass.clearDepth(result);
        } else {
            pass.write(result);
        }
        pass.read(source).execute(context -> {
            material.setTexture("DepthSamples", context.getTexture(source));
            material.setInt("Samples", source.desc.getSamples());
            context.drawFullscreen(material);
        });
    }

    /**
     * Makes the depth of the scene available in the output of the view port, for
     * another view port that draws over this one without clearing the depth. Costs
     * a copy when effects are active. View ports with scene processors always do
     * this.
     *
     * @param depthOutput true to write the depth (default is false)
     */
    public void setDepthOutput(boolean depthOutput) {
        this.depthOutput = depthOutput;
        invalidate();
    }

    public boolean isDepthOutput() {
        return depthOutput;
    }

    int getRenderWidth(int outputWidth) {
        return Math.max(1, Math.round(outputWidth * renderScale));
    }

    int getRenderHeight(int outputHeight) {
        return Math.max(1, Math.round(outputHeight * renderScale));
    }

    // ----------------------------------------------------------------- building

    /**
     * Makes the graph ask its techniques for their passes again before the next
     * frame.
     */
    public void invalidate() {
        version++;
    }

    long getVersion() {
        return version;
    }

    Material getPresentMaterial() {
        if (presentMaterial == null) {
            presentMaterial = new Material(assetManager, "Common/MatDefs/FrameGraph/Present.j3md");
        }
        return presentMaterial;
    }

    FrameGraphBuilder build(ViewPort vp, int outputWidth, int outputHeight) {
        FrameGraphBuilder builder = new FrameGraphBuilder(this, vp, getRenderWidth(outputWidth),
                getRenderHeight(outputHeight), outputWidth, outputHeight);

        List<RenderTechnique> stepOwners = new ArrayList<>();
        List<ExtraStep> steps = new ArrayList<>();
        for (Slot s : slots) {
            for (RenderTechnique t : s.active) {
                if (t.running) {
                    Requirements requirements = new Requirements();
                    t.declare(requirements);
                    builder.needs.addAll(requirements.needs);
                    for (ExtraStep step : requirements.steps) {
                        findSlot(step.slot);
                        steps.add(step);
                        stepOwners.add(t);
                    }
                }
            }
        }
        Slot sky = usedSamples > 1 ? findSlot(RenderSlots.SKY) : null;
        boolean skyDone = false;
        for (Slot s : slots) {
            buildExtraSteps(builder, s.slot, true, steps, stepOwners);
            for (RenderTechnique t : s.active) {
                if (t.running && !(skyDone && s == sky && t instanceof BucketSky)) {
                    builder.begin(s.slot, t);
                    build(builder, t::build);
                }
            }
            if (!skyDone && sky != null && builder.hasSamples()) {
                // Steps that follow can read the image. At edges it would then contain the
                // background instead of the sky.
                for (RenderTechnique t : sky.active) {
                    if (t.running && t instanceof BucketSky) {
                        builder.begin(sky.slot, t);
                        build(builder, t::build);
                    }
                }
                skyDone = true;
            }
            buildExtraSteps(builder, s.slot, false, steps, stepOwners);
        }
        return builder;
    }

    boolean isUsed(RenderSlot slot) {
        for (RenderTechnique technique : findSlot(slot).active) {
            if (technique.running) {
                return true;
            }
        }
        return false;
    }

    private static void buildExtraSteps(FrameGraphBuilder builder, RenderSlot slot, boolean before,
            List<ExtraStep> steps, List<RenderTechnique> owners) {
        for (int i = 0; i < steps.size(); i++) {
            ExtraStep step = steps.get(i);
            if (step.before == before && step.slot.equals(slot)) {
                builder.begin(slot, owners.get(i));
                build(builder, step.step);
            }
        }
    }

    private static void build(FrameGraphBuilder builder, RenderTechnique.Step step) {
        try {
            step.build(builder);
        } catch (FrameGraphException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new FrameGraphException("Could not build the passes of " + builder.getOwner(), e);
        }
    }

    BoundTextures getBoundTextures(Material material) {
        return boundTextures.computeIfAbsent(material, m -> new BoundTextures());
    }

    private void cleanupRemoved(RenderManager rm) {
        for (RenderTechnique t : removed) {
            t.initialized = false;
            t.cleanupOwner = null;
            t.cleanup(rm);
        }
        removed.clear();
    }

    private void updateTechniques(RenderManager rm) {
        cleanupRemoved(rm);
        if (!choicesChanged) {
            return;
        }
        for (Slot s : slots) {
            s.active.clear();
            for (RenderTechnique[] choice : s.choices) {
                reportUnsupported(rm.getRenderer(), s.slot, choice);
                for (RenderTechnique t : choice) {
                    if (t.isSupported(rm.getRenderer())) {
                        if (!t.initialized) {
                            t.initialize(assetManager, rm);
                            t.initialized = true;
                        }
                        s.active.add(t);
                        break;
                    }
                }
            }
        }
        usesReversedDepth = reversedDepth && rm.getRenderer().getCaps().contains(Caps.ReversedDepth);
        if (reversedDepth && !usesReversedDepth) {
            logger.log(Level.WARNING, "The hardware does not support reversed depth. Using ordinary depth.");
        }
        usedSamples = findUsedSamples(rm.getRenderer());
        choicesChanged = false;
        // The choices can have changed after this frame was built.
        invalidate();
    }

    /** Writes to the log which techniques can't run, once for each of them. */
    private static void reportUnsupported(Renderer renderer, RenderSlot slot, RenderTechnique[] choice) {
        List<String> skipped = new ArrayList<>();
        for (RenderTechnique t : choice) {
            boolean isSupported = t.isSupported(renderer);
            if (!isSupported && !t.reported) {
                skipped.add(getName(t));
            }
            t.reported = !isSupported;
            if (isSupported) {
                if (!skipped.isEmpty()) {
                    logger.log(Level.INFO, "{0} can''t run here, {1} is used for {2}.{3}", new Object[]{
                        String.join(", ", skipped), getName(t), slot, getSlangHint(renderer)});
                }
                return;
            }
        }
        if (!skipped.isEmpty()) {
            logger.log(Level.WARNING, "{0} can''t run here, and there is no replacement for {1}.{2}", new Object[]{
                String.join(", ", skipped), slot, getSlangHint(renderer)});
        }
    }

    private static String getName(RenderTechnique technique) {
        String name = technique.getClass().getSimpleName();
        return name.isEmpty() ? technique.getClass().getName() : name;
    }

    private static String getSlangHint(Renderer renderer) {
        return SlangPrograms.canCompile(renderer.getCaps()) ? ""
                : " Some techniques need the library jme3-slang, which is missing or can't be used.";
    }

    void updateCamera(Camera camera, int width, int height, long frame) {
        for (int i = 0; i < slots.size(); i++) {
            List<RenderTechnique> active = slots.get(i).active;
            for (int j = 0; j < active.size(); j++) {
                if (active.get(j).running) {
                    active.get(j).updateCamera(camera, width, height, frame);
                }
            }
        }
    }

    // ---------------------------------------------------------------- rendering

    @Override
    public PipelineContext fetchPipelineContext(RenderManager rm) {
        return rm.getDefaultContext();
    }

    @Override
    public boolean hasRenderedThisFrame() {
        return rendered;
    }

    @Override
    public void startRenderFrame(RenderManager rm) {
    }

    @Override
    public void pipelineRender(RenderManager rm, PipelineContext context, ViewPort vp, float tpf) {
        rendered = true;
        if (depth == 0) {
            updateTechniques(rm);
        }
        depth++;
        try {
            render(rm, vp, tpf);
        } finally {
            depth--;
        }
    }

    private void render(RenderManager rm, ViewPort vp, float tpf) {
        AppProfiler prof = rm.getProfiler();
        SafeArrayList<SceneProcessor> processors = vp.getProcessors();

        step(prof, VpStep.PreFrame, vp);
        for (SceneProcessor p : processors.getArray()) {
            if (!p.isInitialized()) {
                p.initialize(rm, vp);
            }
            p.setProfiler(prof);
            step(prof, SpStep.ProcPreFrame, p);
            p.preFrame(tpf);
        }
        if (depth == 1) {
            updateRunning();
        }
        for (int i = 0; i < slots.size(); i++) {
            List<RenderTechnique> active = slots.get(i).active;
            for (int j = 0; j < active.size(); j++) {
                if (active.get(j).running) {
                    active.get(j).preFrame(vp, tpf);
                }
            }
        }

        // After the processors, because they can replace the output frame buffer.
        GraphInstance instance = getInstance(vp);
        instance.update(vp);

        step(prof, VpStep.RenderScene, vp);
        rm.setCamera(vp.getCamera(), false, vp.getRenderTargetWidth(), vp.getRenderTargetHeight());
        List<Spatial> scenes = vp.getScenes();
        for (int i = scenes.size() - 1; i >= 0; i--) {
            rm.renderScene(scenes.get(i), vp);
        }

        step(prof, VpStep.PostQueue, vp);
        for (SceneProcessor p : processors.getArray()) {
            step(prof, SpStep.ProcPostQueue, p);
            p.postQueue(vp.getQueue());
        }
        for (int i = 0; i < slots.size(); i++) {
            List<RenderTechnique> active = slots.get(i).active;
            for (int j = 0; j < active.size(); j++) {
                if (active.get(j).running) {
                    active.get(j).postQueue(vp);
                }
            }
        }

        // A technique can find out only now that it needs more passes.
        instance.update(vp);

        step(prof, VpStep.FlushQueue, vp);
        instance.execute(rm, vp, tpf);

        Renderer renderer = rm.getRenderer();
        renderer.setFrameBuffer(vp.getOutputFrameBuffer());
        rm.setCamera(vp.getCamera(), false, vp.getRenderTargetWidth(), vp.getRenderTargetHeight());
        renderGui(rm, vp);

        step(prof, VpStep.PostFrame, vp);
        for (SceneProcessor p : processors.getArray()) {
            step(prof, SpStep.ProcPostFrame, p);
            p.postFrame(vp.getOutputFrameBuffer());
        }
        step(prof, VpStep.ProcEndRender, vp);
        if (isTranslucentLast(vp)) {
            rm.renderTranslucentQueue(vp);
        }

        rm.clearQueue(vp);
        // Must not affect a later Renderer.copyFrameBuffer().
        renderer.clearClipRect();
        step(prof, VpStep.EndRender, vp);
    }

    /**
     * Tells whether the translucent bucket is rendered after the scene processors, because one of
     * them draws over the finished picture: a {@link FilterPostProcessor}, a {@link HDRRenderer}
     * or a shadow renderer. Others don't change where the bucket is rendered, such as one that
     * takes a screenshot. A technique in {@link RenderSlots#TRANSPARENCY} renders it then, before tone
     * mapping.
     *
     * @param viewPort the view port (not null)
     * @return true if techniques must leave out the translucent bucket
     */
    public static boolean isTranslucentLast(ViewPort viewPort) {
        for (SceneProcessor processor : viewPort.getProcessors()) {
            if (processor instanceof FilterPostProcessor || processor instanceof HDRRenderer
                    || processor instanceof AbstractShadowRenderer
                    || processor instanceof PssmShadowRenderer
                    || processor instanceof BasicShadowRenderer) {
                return true;
            }
        }
        return false;
    }

    /**
     * Techniques that are turned on during a frame would miss its first methods.
     */
    private void updateRunning() {
        for (int i = 0; i < slots.size(); i++) {
            List<RenderTechnique> active = slots.get(i).active;
            for (int j = 0; j < active.size(); j++) {
                RenderTechnique technique = active.get(j);
                if (technique.running != technique.isEnabled()) {
                    technique.running = technique.isEnabled();
                    invalidate();
                }
            }
        }
    }

    private void renderGui(RenderManager rm, ViewPort vp) {
        RenderQueue queue = vp.getQueue();
        if (queue.isQueueEmpty(Bucket.Gui)) {
            return;
        }
        int width = vp.getRenderTargetWidth();
        int height = vp.getRenderTargetHeight();
        rm.getRenderer().setDepthRange(0, 0);
        rm.setCamera(vp.getCamera(), true, width, height);
        queue.renderQueue(Bucket.Gui, rm, vp.getCamera(), true);
        rm.setCamera(vp.getCamera(), false, width, height);
        rm.getRenderer().setDepthRange(0, 1);
    }

    private GraphInstance getInstance(ViewPort vp) {
        while (pools.size() < depth) {
            pools.add(new TransientPool());
        }
        TransientPool pool = pools.get(depth - 1);
        GraphInstance instance = instances.get(vp);
        if (instance != null && instance.getPool() != pool) {
            instance.dispose();
            instance = null;
        }
        if (instance == null) {
            instance = new GraphInstance(this, pool);
            instances.put(vp, instance);
        }
        return instance;
    }

    private static void step(AppProfiler prof, VpStep step, ViewPort vp) {
        if (prof != null) {
            prof.vpStep(step, vp, null);
        }
    }

    private static void step(AppProfiler prof, SpStep step, SceneProcessor processor) {
        if (prof != null) {
            prof.spStep(step, processor.getClass().getSimpleName());
        }
    }

    @Override
    public void endRenderFrame(RenderManager rm) {
        rendered = false;
        for (Iterator<GraphInstance> it = instances.values().iterator(); it.hasNext();) {
            GraphInstance instance = it.next();
            if (instance.nextIdleFrame() > MAX_IDLE_FRAMES) {
                instance.dispose();
                it.remove();
            }
        }
    }

    /**
     * Frees all textures and materials. They are created again if the graph is used
     * after this.
     *
     * @param rm the render manager (not null)
     */
    public void cleanup(RenderManager rm) {
        for (GraphInstance instance : instances.values()) {
            instance.dispose();
        }
        instances.clear();
        for (Slot s : slots) {
            for (RenderTechnique[] choice : s.choices) {
                for (RenderTechnique t : choice) {
                    if (t.initialized) {
                        t.initialized = false;
                        t.cleanup(rm);
                    }
                }
            }
        }
        cleanupRemoved(rm);
        presentMaterial = null;
        resolveColorMaterial = null;
        resolveDepthMaterial = null;
        choicesChanged = true;
    }

    /**
     * Describes what the graph does for a view port: its passes in order, the
     * textures they use, and which passes were skipped.
     *
     * @param vp a view port that has been rendered with this graph (not null)
     * @return a text with one line for each pass
     */
    public String describe(ViewPort vp) {
        GraphInstance instance = instances.get(vp);
        return instance == null ? "Not rendered yet" : instance.describe();
    }

    GraphInstance findInstance(ViewPort vp) {
        return instances.get(vp);
    }

    // ------------------------------------------------------------ serialization

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(colorFormat, "colorFormat", Format.RGBA16F);
        oc.write(depthFormat, "depthFormat", Format.Depth);
        oc.write(renderScale, "renderScale", 1f);
        oc.write(samples, "samples", 1);
        oc.write(quality, "quality", Quality.MEDIUM);
        oc.write(depthOutput, "depthOutput", false);
        oc.write(reversedDepth, "reversedDepth", false);
        String[] names = new String[slots.size()];
        for (int i = 0; i < names.length; i++) {
            Slot s = slots.get(i);
            names[i] = s.slot.getName();
            oc.write(s.choices.size(), "slot" + i + "Size", 0);
            for (int j = 0; j < s.choices.size(); j++) {
                oc.write(s.choices.get(j), "slot" + i + "Choice" + j, null);
            }
        }
        oc.write(names, "slots", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule ic = im.getCapsule(this);
        assetManager = im.getAssetManager();
        colorFormat = ic.readEnum("colorFormat", Format.class, Format.RGBA16F);
        depthFormat = ic.readEnum("depthFormat", Format.class, Format.Depth);
        renderScale = ic.readFloat("renderScale", 1f);
        samples = ic.readInt("samples", 1);
        quality = ic.readEnum("quality", Quality.class, Quality.MEDIUM);
        depthOutput = ic.readBoolean("depthOutput", false);
        reversedDepth = ic.readBoolean("reversedDepth", false);
        String[] names = ic.readStringArray("slots", new String[0]);
        slots.clear();
        for (int i = 0; i < names.length; i++) {
            Slot s = new Slot(new RenderSlot(names[i]));
            slots.add(s);
            int size = ic.readInt("slot" + i + "Size", 0);
            for (int j = 0; j < size; j++) {
                Savable[] saved = ic.readSavableArray("slot" + i + "Choice" + j, new Savable[0]);
                RenderTechnique[] choice = new RenderTechnique[saved.length];
                for (int k = 0; k < saved.length; k++) {
                    choice[k] = (RenderTechnique) saved[k];
                    choice[k].graph = this;
                    choice[k].updateQuality();
                }
                if (choice.length > 0) {
                    s.choices.add(choice);
                }
            }
        }
        // The graph can come from a version of the engine that had fewer slots.
        for (RenderSlot slot : RenderSlots.STANDARD) {
            List<RenderSlot> present = getSlots();
            if (!present.contains(slot)) {
                slots.add(findPlace(present, slot), new Slot(slot));
            }
        }
        choicesChanged = true;
        invalidate();
    }

    /**
     * Finds the index for a standard slot in a list without it, right after the standard
     * slot that comes before it.
     */
    static int findPlace(List<RenderSlot> present, RenderSlot missing) {
        for (int i = RenderSlots.STANDARD.indexOf(missing) - 1; i >= 0; i--) {
            int index = present.indexOf(RenderSlots.STANDARD.get(i));
            if (index >= 0) {
                return index + 1;
            }
        }
        return 0;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("FrameGraph[");
        for (Slot s : slots) {
            if (!s.choices.isEmpty()) {
                List<String> names = new ArrayList<>();
                for (RenderTechnique[] choice : s.choices) {
                    Collections.addAll(names, choice[0].toString());
                }
                sb.append(sb.length() > 11 ? ", " : "").append(s.slot).append('=').append(names);
            }
        }
        return sb.append(']').toString();
    }
}
