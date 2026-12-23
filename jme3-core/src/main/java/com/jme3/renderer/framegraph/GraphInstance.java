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

import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.profile.AppProfiler;
import com.jme3.profile.SpStep;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FramePass.Access;
import com.jme3.renderer.framegraph.FramePass.LoadOp;
import com.jme3.renderer.framegraph.FramePass.Usage;
import com.jme3.renderer.framegraph.FrameTexture.Kind;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.FrameBuffer.FrameBufferTarget;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * A frame graph compiled for one view port.
 * <p>
 * Compiling drops passes whose results are not used, assigns textures, and renders
 * straight to the output where that saves the final copy. The result is reused until
 * the graph or the output changes, so that a normal frame only runs the passes.
 */
final class GraphInstance {

    private static final class HistoryEntry {
        final RenderTechnique owner;
        final String name;
        final FrameHistory.Storage storage;

        HistoryEntry(RenderTechnique owner, String name, FrameHistory.Storage storage) {
            this.owner = owner;
            this.name = name;
            this.storage = storage;
        }
    }

    /** Everything besides the graph that the compiled result depends on. */
    private static final class Target {
        int areaWidth;
        int areaHeight;
        boolean hasDepth;
        boolean clearColor;
        boolean keepDepth;

        void set(ViewPort vp, FrameBuffer output, boolean depthOutput) {
            Camera cam = vp.getCamera();
            int w = vp.getRenderTargetWidth();
            int h = vp.getRenderTargetHeight();
            // Rounded the same way as in RenderManager.setCamera().
            areaWidth = Math.max(1, (int) (cam.getViewPortRight() * w) - (int) (cam.getViewPortLeft() * w));
            areaHeight = Math.max(1, (int) (cam.getViewPortTop() * h) - (int) (cam.getViewPortBottom() * h));
            hasDepth = output == null || output.getDepthTarget() != null;
            clearColor = vp.isClearColor();
            // Scene processors and overlays may depth test against the scene.
            keepDepth = hasDepth && (depthOutput || !vp.getProcessors().isEmpty());
        }

        boolean matches(Target t) {
            return areaWidth == t.areaWidth && areaHeight == t.areaHeight && hasDepth == t.hasDepth
                    && clearColor == t.clearColor && keepDepth == t.keepDepth;
        }
    }

    private final FrameGraph graph;
    private final TransientPool pool;
    private final PassContext context = new PassContext();
    private final Camera renderCamera = new Camera(1, 1);
    private final Camera outputCamera = new Camera(1, 1);
    private final List<HistoryEntry> histories = new ArrayList<>();
    private final Target newTarget = new Target();
    private Target target;
    private TransientPool.Plan plan;
    private List<FramePass> passes = Collections.emptyList();
    private List<FramePass> culled = Collections.emptyList();
    private List<FrameHistory> liveHistories = Collections.emptyList();
    private int renderWidth;
    private int renderHeight;
    private float textureLodBias;
    private long compiledVersion = -1;
    private long frame;
    private int idleFrames;

    GraphInstance(FrameGraph graph, TransientPool pool) {
        this.graph = graph;
        this.pool = pool;
    }

    TransientPool getPool() {
        return pool;
    }

    int nextIdleFrame() {
        return ++idleFrames;
    }

    // ------------------------------------------------------------------ compile

    /**
     * Compiles the graph if anything changed since the last frame.
     */
    void update(ViewPort vp) {
        idleFrames = 0;
        newTarget.set(vp, vp.getOutputFrameBuffer(), graph.isDepthOutput());
        if (target != null && compiledVersion == graph.getVersion() && target.matches(newTarget)) {
            return;
        }
        // Techniques may invalidate the graph again while it is built.
        long version = graph.getVersion();
        FrameGraphBuilder builder = graph.build(vp, newTarget.areaWidth, newTarget.areaHeight);

        TransientPool.Plan oldPlan = plan;
        releasePasses();
        Target t = new Target();
        t.set(vp, vp.getOutputFrameBuffer(), graph.isDepthOutput());
        try {
            compile(builder, t);
        } catch (RuntimeException e) {
            // Try again next frame, instead of rendering half a graph.
            passes = Collections.emptyList();
            target = null;
            throw e;
        } finally {
            if (oldPlan != null) {
                oldPlan.dispose();
            }
            pool.trim();
        }
        target = t;
        renderWidth = graph.getRenderWidth(t.areaWidth);
        renderHeight = graph.getRenderHeight(t.areaHeight);
        textureLodBias = builder.textureLodBias;
        compiledVersion = version;
    }

    private void compile(FrameGraphBuilder builder, Target t) {
        plan = pool.newPlan();
        List<FramePass> all = builder.passes;
        FrameTexture color = builder.get(FrameKeys.SCENE_COLOR);
        FrameTexture depth = t.keepDepth ? builder.find(FrameKeys.SCENE_DEPTH) : null;
        validate(all, color);

        Set<FrameHistory> usedHistories = new HashSet<>();
        List<FramePass> live = cull(all, color, depth, usedHistories);

        // The output has ordinary depth, and maybe not enough bits.
        if (graph.usesReversedDepth() || !renderDirectly(live, color, depth, t, builder.getClearColor())) {
            live.add(createPresentPass(builder, color, depth, t));
        }
        assignHistories(builder, usedHistories);
        assignTextures(live);
        for (FramePass pass : live) {
            createFrameBuffers(pass);
        }

        culled = new ArrayList<>(all);
        culled.removeAll(live);
        passes = live;
        liveHistories = new ArrayList<>(usedHistories);
    }

    private static void validate(List<FramePass> all, FrameTexture color) {
        Set<FrameTexture> written = Collections.newSetFromMap(new IdentityHashMap<>());
        for (FramePass pass : all) {
            if (pass.executor == null) {
                throw pass.error("has no code, call fullscreen() or execute()");
            }
            ColorRGBA clearColor = null;
            boolean loads = false;
            for (Access access : pass.accesses) {
                boolean needsContents = access.load == null || access.load == LoadOp.LOAD;
                Kind kind = access.texture.kind;
                // A persistent texture still has what an earlier frame has written.
                boolean startsEmpty = kind == Kind.TRANSIENT
                        || kind == Kind.HISTORY_CURRENT && access.texture.history.previous != null;
                if (needsContents && startsEmpty && !written.contains(access.texture)) {
                    throw pass.error("uses '" + access.texture + "', which no earlier pass has written");
                }
                if (access.usage == Usage.COLOR_TARGET) {
                    loads |= access.load == LoadOp.LOAD;
                    if (access.load == LoadOp.CLEAR) {
                        if (clearColor != null && !clearColor.equals(access.clearColor)) {
                            throw pass.error("cannot clear its targets to different colors");
                        }
                        clearColor = access.clearColor;
                    }
                }
            }
            if (loads && clearColor != null) {
                throw pass.error("cannot clear some color targets and keep others");
            }
            for (Access access : pass.accesses) {
                if (access.isTarget()) {
                    if (pass.condition != null && access.texture.kind != Kind.IMPORTED
                            && (!access.texture.isHistory() || access.texture.history.previous != null)) {
                        throw pass.error("uses onlyIf(), so it cannot render to '" + access.texture
                                + "', which does not keep its contents");
                    }
                    written.add(access.texture);
                }
            }
        }
        for (FramePass pass : all) {
            for (Access access : pass.accesses) {
                if (access.texture.kind == Kind.HISTORY_CURRENT && !written.contains(access.texture)) {
                    throw pass.error("uses '" + access.texture + "', which no pass writes");
                }
            }
        }
        if (color.kind == Kind.TRANSIENT && !written.contains(color)) {
            throw new FrameGraphException("'" + color + "' was published as " + FrameKeys.SCENE_COLOR
                    + ", but no pass has written it");
        }
    }

    /**
     * Walks back from the final image and keeps the passes that contribute to it.
     */
    private static List<FramePass> cull(List<FramePass> all, FrameTexture color, FrameTexture depth,
            Set<FrameHistory> usedHistories) {
        while (true) {
            Set<FrameTexture> needed = Collections.newSetFromMap(new IdentityHashMap<>());
            needed.add(color);
            if (depth != null) {
                needed.add(depth);
            }
            for (FrameHistory history : usedHistories) {
                needed.add(history.current);
            }
            int known = usedHistories.size();
            List<FramePass> live = new ArrayList<>();
            for (int i = all.size() - 1; i >= 0; i--) {
                FramePass pass = all.get(i);
                boolean used = pass.keep;
                for (Access access : pass.accesses) {
                    used |= access.isTarget() && (needed.contains(access.texture)
                            || access.texture.kind == Kind.IMPORTED);
                }
                if (!used) {
                    continue;
                }
                live.add(pass);
                for (Access access : pass.accesses) {
                    if (access.isTarget() && access.load != LoadOp.LOAD && pass.condition == null) {
                        needed.remove(access.texture);
                    }
                }
                for (Access access : pass.accesses) {
                    if (!access.isTarget() || access.load == LoadOp.LOAD) {
                        needed.add(access.texture);
                    }
                    if (access.texture.isHistory()) {
                        usedHistories.add(access.texture.history);
                    }
                }
            }
            if (usedHistories.size() == known) {
                Collections.reverse(live);
                return live;
            }
            // A pass reads last frame's result, so the passes that write it are needed too.
        }
    }

    /**
     * Makes the passes that render the final image render to the output instead, if
     * nothing else needs that image.
     *
     * @return false if the image has to be copied to the output
     */
    private static boolean renderDirectly(List<FramePass> live, FrameTexture color, FrameTexture keptDepth,
            Target t, ColorRGBA viewPortColor) {
        if (color.kind != Kind.TRANSIENT
                || color.getWidth() != t.areaWidth || color.getHeight() != t.areaHeight) {
            return false;
        }
        FrameTexture depth = null;
        List<FramePass> direct = new ArrayList<>();
        for (FramePass pass : live) {
            Access colorAccess = null;
            Access depthAccess = null;
            int colorTargets = 0;
            for (Access access : pass.accesses) {
                if (access.texture == color) {
                    colorAccess = access;
                }
                if (access.usage == Usage.DEPTH_TARGET) {
                    depthAccess = access;
                } else if (access.usage == Usage.COLOR_TARGET) {
                    colorTargets++;
                }
            }
            if (colorAccess == null) {
                continue;
            }
            if (!colorAccess.isTarget() || colorTargets != 1
                    || depthAccess == null && !pass.isFullscreen()) {
                return false;
            }
            if (direct.isEmpty()) {
                // The output is cleared as the view port asks, so the pass must want the same.
                boolean sameClear = colorAccess.load == LoadOp.CLEAR
                        ? colorAccess.clearColor == viewPortColor : t.clearColor;
                if (!sameClear) {
                    return false;
                }
            }
            if (depthAccess != null) {
                if (!t.hasDepth || depthAccess.texture.kind != Kind.TRANSIENT
                        || depth != null && depth != depthAccess.texture) {
                    return false;
                }
                depth = depthAccess.texture;
            }
            direct.add(pass);
        }
        if (keptDepth != null && keptDepth != depth) {
            return false;
        }
        if (depth != null) {
            for (FramePass pass : live) {
                for (Access access : pass.accesses) {
                    if (access.texture == depth && !direct.contains(pass)) {
                        return false;
                    }
                }
            }
            depth.rendersToOutput = true;
        }
        color.rendersToOutput = true;
        for (FramePass pass : direct) {
            pass.rendersToOutput = true;
        }
        return true;
    }

    private FramePass createPresentPass(FrameGraphBuilder builder, FrameTexture color, FrameTexture depth,
            Target t) {
        Material material = graph.getPresentMaterial();
        FramePass pass = new FramePass("Present", "the frame graph", graph);
        pass.rendersToOutput = true;
        pass.read(color);
        if (depth != null) {
            pass.read(depth);
        }
        pass.execute(ctx -> {
            material.setTexture("Texture", ctx.getTexture(color));
            RenderState state = material.getAdditionalRenderState();
            state.setBlendMode(t.clearColor ? RenderState.BlendMode.Off : RenderState.BlendMode.PremultAlpha);
            state.setDepthTest(depth != null);
            state.setDepthWrite(depth != null);
            state.setDepthFunc(RenderState.TestFunction.Always);
            if (depth != null) {
                material.setTexture("DepthTexture", ctx.getTexture(depth));
                material.setBoolean("ReversedDepth", graph.usesReversedDepth());
            } else {
                material.clearParam("DepthTexture");
            }
            ctx.drawFullscreen(material);
        });
        return pass;
    }

    private void assignHistories(FrameGraphBuilder builder, Set<FrameHistory> usedHistories) {
        List<HistoryEntry> kept = new ArrayList<>();
        for (FrameHistory history : usedHistories) {
            RenderTechnique owner = builder.historyOwners.get(history);
            HistoryEntry entry = null;
            for (HistoryEntry old : histories) {
                if (old.owner == owner && old.name.equals(history.name)
                        && old.storage.desc.equals(history.desc)
                        && old.storage.swaps() == (history.previous != null)) {
                    entry = old;
                }
            }
            if (entry == null) {
                entry = new HistoryEntry(owner, history.name,
                        new FrameHistory.Storage(history.desc, history.previous != null));
            }
            kept.add(entry);
            FrameHistory.Storage storage = entry.storage;
            history.storage = storage;
            history.current.physical[0] = storage.textures[0];
            history.current.physical[1] = storage.textures[1];
            if (history.previous != null) {
                history.previous.physical[0] = storage.textures[1];
                history.previous.physical[1] = storage.textures[0];
            }
        }
        histories.removeAll(kept);
        disposeHistories();
        histories.addAll(kept);
    }

    private void assignTextures(List<FramePass> live) {
        List<FrameTexture> textures = new ArrayList<>();
        Set<FrameTexture> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = 0; i < live.size(); i++) {
            for (Access access : live.get(i).accesses) {
                FrameTexture texture = access.texture;
                if (seen.add(texture)) {
                    texture.firstUse = i;
                    textures.add(texture);
                }
                texture.lastUse = i;
            }
        }
        for (int i = 0; i < live.size(); i++) {
            for (FrameTexture texture : textures) {
                if (texture.firstUse == i && texture.kind == Kind.TRANSIENT && !texture.rendersToOutput) {
                    Texture2D physical = plan.acquire(texture.desc);
                    texture.physical[0] = physical;
                    texture.physical[1] = physical;
                }
            }
            for (FrameTexture texture : textures) {
                if (texture.lastUse == i && texture.kind == Kind.TRANSIENT && !texture.rendersToOutput) {
                    plan.release(texture.physical[0]);
                }
            }
        }
    }

    private static void createFrameBuffers(FramePass pass) {
        FrameTexture first = pass.firstTarget();
        if (first == null || pass.rendersToOutput) {
            return;
        }
        boolean alternates = false;
        for (Access access : pass.accesses) {
            alternates |= access.isTarget() && access.texture.isHistory();
        }
        pass.frameBuffers[0] = createFrameBuffer(pass, first, 0);
        pass.frameBuffers[1] = alternates ? createFrameBuffer(pass, first, 1) : pass.frameBuffers[0];
    }

    private static FrameBuffer createFrameBuffer(FramePass pass, FrameTexture first, int parity) {
        FrameBuffer frameBuffer = new FrameBuffer(first.getWidth(), first.getHeight(), first.getDesc().getSamples());
        frameBuffer.setName(pass.name);
        int colors = 0;
        for (Access access : pass.accesses) {
            if (access.usage == Usage.COLOR_TARGET) {
                frameBuffer.addColorTarget(FrameBufferTarget.newTarget(access.texture.physical[parity]));
                colors++;
            } else if (access.usage == Usage.DEPTH_TARGET) {
                frameBuffer.setDepthTarget(FrameBufferTarget.newTarget(access.texture.physical[parity]));
            }
        }
        frameBuffer.setMultiTarget(colors > 1);
        return frameBuffer;
    }

    // ------------------------------------------------------------------ execute

    /**
     * Runs the passes.
     */
    void execute(RenderManager rm, ViewPort vp, float tpf) {
        Camera viewCamera = vp.getCamera();
        outputCamera.copyFrom(viewCamera);
        graph.updateCamera(outputCamera, renderWidth, renderHeight, frame);
        renderCamera.copyFrom(outputCamera);
        renderCamera.resize(
                Math.max(1, (int) (viewCamera.getWidth()
                        * (viewCamera.getViewPortRight() - viewCamera.getViewPortLeft()))),
                Math.max(1, (int) (viewCamera.getHeight()
                        * (viewCamera.getViewPortTop() - viewCamera.getViewPortBottom()))), false);
        renderCamera.setViewPort(0f, 1f, 0f, 1f);

        context.renderManager = rm;
        context.viewPort = vp;
        context.tpf = tpf;
        context.frame = frame;

        Renderer renderer = rm.getRenderer();
        AppProfiler profiler = rm.getProfiler();
        int parity = (int) (frame & 1);
        boolean reversed = graph.usesReversedDepth();
        // A view port can be rendered while rendering another one.
        boolean outerReversed = rm.isReversedDepth();
        boolean outerReversedTexture = rm.isReversedDepthTexture();
        float outerLodBias = renderer.getTextureLodBias();
        boolean outputCleared = false;
        for (int i = 0; i < liveHistories.size(); i++) {
            liveHistories.get(i).storage.checkContents();
        }
        for (int i = 0; i < passes.size(); i++) {
            FramePass pass = passes.get(i);
            if (pass.condition != null && !pass.condition.getAsBoolean() && hasContents(pass)) {
                continue;
            }
            if (profiler != null) {
                profiler.spStep(SpStep.ProcPostFrame, "FrameGraph", pass.name);
            }
            renderer.pushDebugGroup(pass.name);
            try {
                renderer.setTextureLodBias(textureLodBias);
                rm.setReversedDepthTexture(reversed);
                rm.setReversedDepth(reversed && pass.drawsWithSceneDepth());
                if (pass.rendersToOutput) {
                    bindOutput(rm, vp, pass, !outputCleared);
                    outputCleared = true;
                } else {
                    bindTargets(rm, pass, parity);
                }
                context.pass = pass;
                pass.applySceneBindings(context);
                pass.executor.execute(context);
            } finally {
                pass.removeSceneBindings(context);
                rm.setReversedDepth(outerReversed);
                rm.setReversedDepthTexture(outerReversedTexture);
                renderer.setTextureLodBias(outerLodBias);
                renderer.popDebugGroup();
            }
        }
        context.pass = null;
        for (int i = 0; i < liveHistories.size(); i++) {
            liveHistories.get(i).storage.lastWritten = frame;
        }
        frame++;
    }

    private static boolean hasContents(FramePass pass) {
        for (int i = 0; i < pass.accesses.size(); i++) {
            Access access = pass.accesses.get(i);
            if (access.isTarget() && access.texture.isHistory()
                    && access.texture.history.storage.lastWritten < 0) {
                return false;
            }
        }
        return true;
    }

    private void bindTargets(RenderManager rm, FramePass pass, int parity) {
        Renderer renderer = rm.getRenderer();
        FrameBuffer frameBuffer = pass.frameBuffers[parity];
        context.camera = renderCamera;
        context.frameBuffer = frameBuffer;
        if (frameBuffer == null) {
            // The pass binds its own targets.
            context.width = renderWidth;
            context.height = renderHeight;
            return;
        }
        context.width = frameBuffer.getWidth();
        context.height = frameBuffer.getHeight();
        renderer.setFrameBuffer(frameBuffer);
        rm.setCamera(renderCamera, false, context.width, context.height);
        clear(renderer, pass);
    }

    private static void clear(Renderer renderer, FramePass pass) {
        boolean clearColor = false;
        boolean clearDepth = false;
        boolean clearStencil = false;
        for (int i = 0; i < pass.accesses.size(); i++) {
            Access access = pass.accesses.get(i);
            if (access.load == LoadOp.CLEAR) {
                if (access.usage == Usage.COLOR_TARGET) {
                    renderer.setBackgroundColor(access.clearColor);
                    clearColor = true;
                } else {
                    clearDepth = true;
                    clearStencil = access.texture.desc.getFormat() == Format.Depth24Stencil8;
                }
            }
        }
        if (clearColor || clearDepth) {
            renderer.clearBuffers(clearColor, clearDepth, clearStencil);
        }
    }

    private void bindOutput(RenderManager rm, ViewPort vp, FramePass pass, boolean first) {
        Renderer renderer = rm.getRenderer();
        FrameBuffer output = vp.getOutputFrameBuffer();
        context.camera = outputCamera;
        context.frameBuffer = output;
        context.width = target.areaWidth;
        context.height = target.areaHeight;
        renderer.setFrameBuffer(output);
        rm.setCamera(outputCamera, false, vp.getRenderTargetWidth(), vp.getRenderTargetHeight());
        if (first) {
            // The view port decides whether to keep what is already in the output.
            if (vp.isClearColor()) {
                renderer.setBackgroundColor(vp.getBackgroundColor());
            }
            if (vp.isClearColor() || vp.isClearDepth() || vp.isClearStencil()) {
                renderer.clearBuffers(vp.isClearColor(), vp.isClearDepth(), vp.isClearStencil());
            }
            return;
        }
        clear(renderer, pass);
    }

    // ------------------------------------------------------------------ dispose

    private void releasePasses() {
        for (FramePass pass : passes) {
            if (pass.frameBuffers[0] != null) {
                pass.frameBuffers[0].dispose();
            }
            if (pass.frameBuffers[1] != null && pass.frameBuffers[1] != pass.frameBuffers[0]) {
                pass.frameBuffers[1].dispose();
            }
        }
        passes = Collections.emptyList();
        plan = null;
    }

    private void disposeHistories() {
        for (HistoryEntry entry : histories) {
            entry.storage.dispose();
        }
        histories.clear();
    }

    void dispose() {
        TransientPool.Plan oldPlan = plan;
        releasePasses();
        if (oldPlan != null) {
            oldPlan.dispose();
        }
        disposeHistories();
        pool.trim();
        target = null;
    }

    /**
     * Describes the compiled passes, one per line.
     */
    String describe() {
        StringBuilder sb = new StringBuilder();
        for (FramePass pass : passes) {
            sb.append(pass.name).append(" [").append(pass.owner).append("]:");
            for (Access access : pass.accesses) {
                sb.append(access.isTarget() ? " -> " : " <- ").append(access.texture);
                if (access.load != null) {
                    sb.append(' ').append(access.load.name().toLowerCase(java.util.Locale.ROOT));
                }
            }
            if (pass.rendersToOutput) {
                sb.append(" => output");
            }
            sb.append('\n');
        }
        for (FramePass pass : culled) {
            sb.append("(skipped, not used) ").append(pass.name).append(" [").append(pass.owner).append("]\n");
        }
        sb.append("Shared textures: ").append(plan == null ? 0 : plan.size()).append('\n');
        return sb.toString();
    }

    List<FramePass> getPasses() {
        return passes;
    }
}
