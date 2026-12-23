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
package com.jme3.renderer.framegraph.technique;

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.post.SceneProcessor;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.texture.FrameBuffer;
import java.io.IOException;
import java.util.Objects;

/**
 * Runs an existing scene processor that draws over the scene inside a slot, instead of after the whole graph.
 * This is the way to use the shadow renderers of the engine together with bloom or
 * tone mapping, because the shadows are then applied before those effects:
 * <pre>
 * DirectionalLightShadowRenderer shadows = new DirectionalLightShadowRenderer(assetManager, 2048, 3);
 * shadows.setLight(sun);
 * graph.setTechnique(RenderSlots.REFLECTIONS, new ProcessorTechnique(shadows));
 * </pre>
 * The processor draws over the lit scene. In a slot before {@link RenderSlots#LIGHTING} it
 * therefore runs right after the lighting. This makes shadow maps usable as the
 * replacement for a technique in {@link RenderSlots#SHADOWS} that the hardware
 * doesn't support. The processor must not be added to the view port as well. It belongs to one view port,
 * so the graph cannot be shared between view ports. Processors that replace the output
 * of the view port, such as {@link com.jme3.post.FilterPostProcessor}, are not
 * supported here. Use {@link com.jme3.post.FilterTechnique} for the filters.
 */
public class ProcessorTechnique extends RenderTechnique {

    private SceneProcessor processor;
    private RenderManager renderManager;
    private ViewPort viewPort;
    private int width;
    private int height;
    private boolean waitingForScene;

    /**
     * Wraps a processor.
     *
     * @param processor the processor (not null, alias created)
     */
    public ProcessorTechnique(SceneProcessor processor) {
        this.processor = Objects.requireNonNull(processor, "processor");
    }

    /**
     * For serialization only. Do not use.
     */
    protected ProcessorTechnique() {
    }

    public SceneProcessor getProcessor() {
        return processor;
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.renderManager = renderManager;
    }

    @Override
    protected void preFrame(ViewPort vp, float tpf) {
        if (viewPort != null && viewPort != vp) {
            throw new IllegalStateException(processor.getClass().getSimpleName() + " can only be used in one"
                    + " view port. Create a second frame graph for " + vp.getName());
        }
        int w = vp.getRenderTargetWidth();
        int h = vp.getRenderTargetHeight();
        FrameBuffer output = vp.getOutputFrameBuffer();
        if (!processor.isInitialized()) {
            processor.initialize(renderManager, vp);
        } else if (w != width || h != height) {
            processor.reshape(vp, w, h);
        }
        viewPort = vp;
        width = w;
        height = h;
        processor.setProfiler(renderManager.getProfiler());
        processor.preFrame(tpf);
        if (vp.getOutputFrameBuffer() != output) {
            throw new IllegalStateException(processor.getClass().getSimpleName() + " renders the scene to its"
                    + " own frame buffer, so it cannot run in a slot. Add it to the view port instead.");
        }
    }

    @Override
    protected void postQueue(ViewPort vp) {
        processor.postQueue(vp.getQueue());
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.after(RenderSlots.LIGHTING, builder -> {
            if (waitingForScene) {
                waitingForScene = false;
                addPass(builder);
            }
        });
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        waitingForScene = builder.find(FrameKeys.SCENE_COLOR) == null;
        if (!waitingForScene) {
            addPass(builder);
        }
    }

    private void addPass(FrameGraphBuilder builder) {
        FrameTexture color = builder.get(FrameKeys.SCENE_COLOR);
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        builder.addPass(processor.getClass().getSimpleName())
                .modify(color)
                .modify(depth)
                .execute(context -> processor.postFrame(context.getFrameBuffer()));
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        if (processor.isInitialized()) {
            processor.cleanup();
        }
        viewPort = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        if (!(processor instanceof Savable)) {
            throw new IOException(processor.getClass().getName() + " cannot be saved");
        }
        oc.write((Savable) processor, "processor", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        processor = (SceneProcessor) ic.readSavable("processor", null);
    }
}
