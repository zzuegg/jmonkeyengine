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
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FogGrid;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.IlluminationGrid;
import com.jme3.renderer.framegraph.LampShadowMaps;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.PassExecutor;
import com.jme3.renderer.framegraph.ReflectionProbes;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.SunShadows;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import java.io.IOException;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Renders the transparent and then the translucent bucket over the scene, sorted
 * from back to front. If the view port has a {@link com.jme3.post.FilterPostProcessor} or
 * a shadow renderer, the translucent bucket is rendered after it, like in the default pipeline. The default for {@link RenderSlots#TRANSPARENCY}.
 * <p>
 * Materials in these buckets can show the scene behind them, see {@link OpaqueScene}. In
 * the translucent bucket that does not work together with these processors. While such a
 * material is visible, the scene goes through a texture. So without other effects in the
 * graph, multisampling of the output has no effect then; use
 * {@link RenderSlots#ANTI_ALIASING} instead.
 * <p>
 * To draw something between the two buckets, such as water that covers one of them, use two
 * of these techniques:
 * <pre>
 * graph.addTechnique(RenderSlots.CLOUDS, new ForwardTransparency(Bucket.Transparent));
 * graph.setTechnique(RenderSlots.WATER, water);
 * graph.setTechnique(RenderSlots.TRANSPARENCY, new ForwardTransparency(Bucket.Translucent));
 * </pre>
 */
public class ForwardTransparency extends RenderTechnique {

    /**
     * For how many frames the copy of the scene is still made after its last use, so that
     * the graph doesn't change all the time.
     */
    private static final int KEEP_FRAMES = 60;

    private final OpaqueScene opaqueScene = new OpaqueScene();
    /** For how many frames each view port still needs the copy. */
    private final Map<ViewPort, Integer> views = new WeakHashMap<>();
    private final Set<Bucket> buckets = EnumSet.noneOf(Bucket.class);
    private boolean opaqueSceneSupported;

    /** Creates a technique that renders both buckets. */
    public ForwardTransparency() {
        this(Bucket.Transparent, Bucket.Translucent);
    }

    /**
     * Creates a technique that renders some buckets. Another one has to render the rest.
     *
     * @param buckets Transparent, Translucent or both
     */
    public ForwardTransparency(Bucket... buckets) {
        for (Bucket bucket : buckets) {
            if (bucket != Bucket.Transparent && bucket != Bucket.Translucent) {
                throw new IllegalArgumentException("not a bucket for transparent objects: " + bucket);
            }
        }
        this.buckets.addAll(Arrays.asList(buckets));
    }

    private boolean isDrawn(Bucket bucket, ViewPort viewPort) {
        // The graph renders the translucent bucket itself after some scene processors.
        return buckets.contains(bucket)
                && (bucket == Bucket.Transparent || !FrameGraph.isTranslucentLast(viewPort));
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        opaqueSceneSupported = OpaqueScene.isSupported(renderManager.getRenderer());
        if (opaqueSceneSupported) {
            opaqueScene.initialize(assetManager, renderManager.getRenderer());
        }
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        if (!opaqueSceneSupported) {
            return;
        }
        RenderQueue queue = viewPort.getQueue();
        int before = views.getOrDefault(viewPort, 0);
        int now = Math.max(0, before - 1);
        if (isDrawn(Bucket.Transparent, viewPort) && OpaqueScene.isNeeded(queue.getList(Bucket.Transparent))
                || isDrawn(Bucket.Translucent, viewPort)
                && OpaqueScene.isNeeded(queue.getList(Bucket.Translucent))) {
            now = KEEP_FRAMES;
        }
        views.put(viewPort, now);
        if (before > 0 != now > 0) {
            invalidate();
        }
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        boolean copy = views.getOrDefault(builder.getViewPort(), 0) > 0;
        if (copy) {
            opaqueScene.build(builder);
        }
        ClusteredLights lights = builder.find(FrameKeys.CLUSTERED_LIGHTS);
        LampShadowMaps lampShadows = lights == null ? null : builder.find(FrameKeys.LAMP_SHADOWS);
        ReflectionProbes reflections = lights == null ? null : builder.find(FrameKeys.LOCAL_REFLECTIONS);
        PassExecutor draw = lights == null ? this::draw
                : context -> lights.render(context, lampShadows, reflections, this::draw);
        IlluminationGrid illumination = builder.find(FrameKeys.GLOBAL_ILLUMINATION);
        PassExecutor lit = illumination == null ? draw : context -> illumination.render(context, draw);
        FogGrid fog = builder.find(FrameKeys.FOG_GRID);
        FramePass pass = builder.addPass("Transparent")
                .modify(builder.get(FrameKeys.SCENE_COLOR))
                .modify(builder.get(FrameKeys.SCENE_DEPTH))
                .execute(fog == null ? lit : context -> fog.render(context, lit));
        if (fog != null) {
            pass.read(fog.getTexture());
        }
        if (illumination != null) {
            illumination.read(pass);
        }
        if (reflections != null) {
            reflections.read(pass);
        }
        SunShadows shadows = builder.find(FrameKeys.SUN_SHADOWS);
        if (shadows != null) {
            shadows.bindToScene(pass);
        }
        if (lampShadows != null) {
            lampShadows.bindToScene(pass);
        }
        if (copy) {
            opaqueScene.bind(pass);
        }
    }

    private void draw(PassContext context) {
        if (isDrawn(Bucket.Transparent, context.getViewPort())) {
            context.renderQueue(Bucket.Transparent);
        }
        if (isDrawn(Bucket.Translucent, context.getViewPort())
                && context.getRenderManager().isHandleTranslucentBucket()) {
            context.renderQueue(Bucket.Translucent);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(buckets.contains(Bucket.Transparent), "transparent", true);
        capsule.write(buckets.contains(Bucket.Translucent), "translucent", true);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule capsule = im.getCapsule(this);
        buckets.clear();
        if (capsule.readBoolean("transparent", true)) {
            buckets.add(Bucket.Transparent);
        }
        if (capsule.readBoolean("translucent", true)) {
            buckets.add(Bucket.Translucent);
        }
    }
}
