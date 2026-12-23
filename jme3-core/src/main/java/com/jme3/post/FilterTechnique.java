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
package com.jme3.post;

import com.jme3.asset.AssetManager;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.FrameBuffer;
import com.jme3.texture.Image.Format;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import java.io.IOException;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Runs an existing {@link Filter} inside a slot of a
 * {@link com.jme3.renderer.framegraph.FrameGraph}, instead of after the whole graph. Filters that
 * add something to the scene, such as water or fog, then come before bloom and tone mapping:
 * <pre>
 * graph.setTechnique(RenderSlots.WATER, new FilterTechnique(waterFilter));
 * </pre>
 * The filter must not be added to a {@link FilterPostProcessor} as well. It gets the image of the
 * scene and its depth like from a FilterPostProcessor without multisampling, and its result
 * becomes the new image of the scene. Turning the filter off with
 * {@link Filter#setEnabled(boolean)} works, too.
 * <p>
 * A filter belongs to one view port at a time. If several view ports share the graph, use
 * {@link #FilterTechnique(Supplier)}, which creates a filter for each of them.
 * <p>
 * Filters see the camera of the view port, without the sub-pixel jitter of temporal
 * anti-aliasing. Filters that draw into the scene themselves instead of returning an image, such as
 * TranslucentBucketFilter, are not supported.
 */
public class FilterTechnique extends RenderTechnique {

    /** The filter of a view port that was not rendered for so many frames is freed. */
    private static final int MAX_IDLE_FRAMES = 120;

    /** Stands in for the post processor that a filter expects. It never renders anything. */
    private final class Host extends FilterPostProcessor {
        private final Format format;

        Host(AssetManager assetManager, Format format) {
            super(assetManager);
            this.format = format;
        }

        @Override
        public Format getDefaultPassTextureFormat() {
            return format;
        }

        @Override
        protected void setFilterState(Filter filter, boolean enabled) {
            if (filter.enabled != enabled) {
                filter.enabled = enabled;
                invalidate();
            }
        }
    }

    /** The filter of a view port, and what it was initialized with. */
    private static final class Instance {
        final Filter filter;
        boolean initialized;
        int width;
        int height;
        Format format;
        Texture depth;
        long lastUsed;

        Instance(Filter filter) {
            this.filter = filter;
        }
    }

    private Filter filter;
    private Supplier<? extends Filter> factory;
    private final Map<ViewPort, Instance> instances = new IdentityHashMap<>();
    private final Camera camera = new Camera(1, 1);
    private final Camera queueCamera = new Camera(1, 1);
    private AssetManager assetManager;
    private RenderManager renderManager;
    private float tpf;
    private long time;
    private boolean queueFilled;

    /**
     * Wraps a filter, for a graph that renders one view port.
     *
     * @param filter the filter (not null, alias created)
     */
    public FilterTechnique(Filter filter) {
        this.filter = check(filter);
    }

    /**
     * Creates a filter for each view port that the graph renders.
     *
     * @param factory returns a new filter each time (not null, alias created)
     */
    public FilterTechnique(Supplier<? extends Filter> factory) {
        this.factory = Objects.requireNonNull(factory, "factory");
    }

    /**
     * For serialization only. Do not use.
     */
    protected FilterTechnique() {
    }

    private static Filter check(Filter filter) {
        Objects.requireNonNull(filter, "filter");
        if (!filter.isRequiresSceneTexture()) {
            throw new IllegalArgumentException(filter.getClass().getSimpleName() + " draws into the scene itself, so it"
                    + " cannot run in a slot. Instead of a TranslucentBucketFilter, use ForwardTransparency, which also"
                    + " draws the translucent bucket if the view port has no scene processors.");
        }
        return filter;
    }

    /**
     * Returns the wrapped filter.
     *
     * @return the filter, or null if this technique creates one for each view port
     */
    public Filter getFilter() {
        return filter;
    }

    /**
     * Returns the filter of a view port.
     *
     * @param viewPort the view port (not null)
     * @return the filter, or null if the view port has not been rendered yet
     */
    public Filter getFilter(ViewPort viewPort) {
        Instance instance = instances.get(viewPort);
        return instance == null ? null : instance.filter;
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.assetManager = assetManager;
        this.renderManager = renderManager;
    }

    @Override
    protected void preFrame(ViewPort viewPort, float tpf) {
        this.tpf = tpf;
        queueFilled = false;
        time++;
        Instance instance = instances.get(viewPort);
        if (instance != null) {
            instance.lastUsed = time;
            if (instance.initialized && instance.filter.isEnabled()) {
                instance.filter.preFrame(tpf);
            }
        }
        if (instances.size() > 1) {
            freeIdle();
        }
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        queueFilled = true;
        Instance instance = instances.get(viewPort);
        if (instance != null && instance.initialized && instance.filter.isEnabled()) {
            postQueue(instance, viewPort);
        }
    }

    /** Some filters draw the scene again now, into a buffer that has the size of the image. */
    private void postQueue(Instance instance, ViewPort viewPort) {
        fill(queueCamera, viewPort, instance.width, instance.height);
        renderManager.setCamera(queueCamera, false, instance.width, instance.height);
        instance.filter.postQueue(viewPort.getQueue());
        renderManager.setCamera(viewPort.getCamera(), false, viewPort.getRenderTargetWidth(),
                viewPort.getRenderTargetHeight());
    }

    /** Makes a camera show the same as that of a view port, but fill a whole buffer. */
    private static void fill(Camera store, ViewPort viewPort, int width, int height) {
        store.copyFrom(viewPort.getCamera());
        store.resize(width, height, false);
        store.setViewPort(0f, 1f, 0f, 1f);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        ViewPort viewPort = builder.getViewPort();
        Instance instance = instances.get(viewPort);
        if (instance == null) {
            instance = createInstance(viewPort);
        }
        Filter f = instance.filter;
        if (!f.isEnabled()) {
            return;
        }
        update(instance, builder);

        FrameTexture color = builder.get(FrameKeys.SCENE_COLOR);
        FrameTexture depth = needsDepth(f) ? getOrdinaryDepth(builder) : null;
        FrameTexture result = builder.createTexture(f.getName(), TextureDesc.screen(builder.getColorFormat()));
        FramePass pass = builder.addPass(f.getName()).read(color).write(result);
        if (depth != null) {
            pass.read(depth);
        }
        Instance current = instance;
        pass.execute(context -> render(context, current, color, depth));
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    /** Filters only know ordinary depth. */
    private FrameTexture getOrdinaryDepth(FrameGraphBuilder builder) {
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        if (!builder.isReversedDepth()) {
            return depth;
        }
        FrameTexture result = builder.createTexture("Ordinary depth", depth.getDesc());
        Material material = new Material(assetManager, "Common/MatDefs/FrameGraph/OrdinaryDepth.j3md");
        // Not fullscreen(), which turns the depth buffer off.
        builder.addPass("Ordinary depth").write(result).read(depth).execute(context -> {
            material.setTexture("Depth", context.getTexture(depth));
            context.drawFullscreen(material);
        });
        return result;
    }

    private Instance createInstance(ViewPort viewPort) {
        if (factory == null && !instances.isEmpty() && !freeUnused()) {
            throw new IllegalStateException(filter.getClass().getSimpleName() + " can only be used in one view port. For "
                    + viewPort.getName() + ", create a second frame graph, or give FilterTechnique a factory for filters.");
        }
        Instance instance = new Instance(factory == null ? filter : check(factory.get()));
        // Now, because it tells when a filter that starts turned off is turned on.
        instance.filter.setProcessor(new Host(assetManager, null));
        instance.lastUsed = time;
        instances.put(viewPort, instance);
        return instance;
    }

    /** Initializes the filter if it is new, or if the image has another size or format. */
    private void update(Instance instance, FrameGraphBuilder builder) {
        int width = builder.getWidth();
        int height = builder.getHeight();
        Format format = builder.getColorFormat();
        if (instance.initialized && instance.width == width && instance.height == height && instance.format == format) {
            return;
        }
        ViewPort viewPort = builder.getViewPort();
        free(instance);
        instance.width = width;
        instance.height = height;
        instance.format = format;
        instance.filter.setProcessor(new Host(assetManager, format));
        instance.filter.init(assetManager, renderManager, viewPort, width, height);
        instance.initialized = true;
        // The other filters have already been told about this frame.
        instance.filter.preFrame(tpf);
        if (queueFilled) {
            postQueue(instance, viewPort);
        }
    }

    private static boolean needsDepth(Filter filter) {
        if (filter.isRequiresDepthTexture()) {
            return true;
        }
        List<Filter.Pass> passes = filter.getPostRenderPasses();
        if (passes != null) {
            for (Filter.Pass pass : passes) {
                if (pass.requiresDepthAsTexture()) {
                    return true;
                }
            }
        }
        return false;
    }

    private void render(PassContext context, Instance instance, FrameTexture color, FrameTexture depth) {
        // The graph turns this on again for the next pass.
        renderManager.setReversedDepthTexture(false);
        Filter f = instance.filter;
        FrameBuffer target = context.getFrameBuffer();
        Texture2D colorTexture = context.getTexture(color);
        Texture2D depthTexture = depth == null ? null : context.getTexture(depth);
        if (f.isRequiresDepthTexture() && instance.depth != depthTexture) {
            instance.depth = depthTexture;
            f.setDepthTexture(depthTexture);
        }
        List<Filter.Pass> passes = f.getPostRenderPasses();
        if (passes != null) {
            for (Filter.Pass pass : passes) {
                pass.beforeRender();
                Material material = pass.getPassMaterial();
                if (pass.requiresSceneAsTexture()) {
                    material.setTexture("Texture", colorTexture);
                    material.clearParam("NumSamples");
                }
                if (pass.requiresDepthAsTexture()) {
                    material.setTexture("DepthTexture", depthTexture);
                    material.clearParam("NumSamplesDepth");
                }
                draw(context, pass.getRenderFrameBuffer(), material, true);
            }
        }
        f.postFrame(renderManager, context.getViewPort(), target, target);
        Material material = f.getMaterial();
        material.setTexture("Texture", colorTexture);
        material.clearParam("NumSamples");
        draw(context, target, material, false);
        f.postFilter(context.getRenderer(), target);
    }

    private void draw(PassContext context, FrameBuffer target, Material material, boolean depth) {
        Renderer renderer = context.getRenderer();
        fill(camera, context.getViewPort(), target.getWidth(), target.getHeight());
        renderer.setFrameBuffer(target);
        renderManager.setCamera(camera, false, target.getWidth(), target.getHeight());
        renderer.setBackgroundColor(ColorRGBA.BlackNoAlpha);
        renderer.clearBuffers(true, depth, false);
        material.getAdditionalRenderState().setDepthTest(depth);
        material.getAdditionalRenderState().setDepthWrite(depth);
        context.drawFullscreen(material);
    }

    private void free(Instance instance) {
        if (instance.initialized) {
            instance.filter.cleanup(renderManager.getRenderer());
            instance.initialized = false;
            instance.depth = null;
        }
    }

    /**
     * Takes the filter away from its view port if that is not rendered any more.
     *
     * @return true if the filter can have another view port
     */
    private boolean freeUnused() {
        Map.Entry<ViewPort, Instance> entry = instances.entrySet().iterator().next();
        ViewPort viewPort = entry.getKey();
        boolean rendered = viewPort.isEnabled() && (renderManager.getMainViews().contains(viewPort)
                || renderManager.getPreViews().contains(viewPort) || renderManager.getPostViews().contains(viewPort));
        if (rendered) {
            return false;
        }
        free(entry.getValue());
        instances.clear();
        return true;
    }

    private void freeIdle() {
        long limit = (long) MAX_IDLE_FRAMES * instances.size();
        for (Iterator<Instance> it = instances.values().iterator(); it.hasNext();) {
            Instance instance = it.next();
            if (time - instance.lastUsed > limit) {
                free(instance);
                it.remove();
            }
        }
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        for (Instance instance : instances.values()) {
            free(instance);
        }
        instances.clear();
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        if (filter == null) {
            throw new IOException("A FilterTechnique with a factory cannot be saved");
        }
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(filter, "filter", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        filter = (Filter) ic.readSavable("filter", null);
    }
}
