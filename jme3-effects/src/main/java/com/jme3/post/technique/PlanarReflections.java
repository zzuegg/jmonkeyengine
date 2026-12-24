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
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Plane;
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
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.Quality;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.technique.BucketSky;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.texture.Image.Format;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Exact reflections in flat surfaces, such as mirrors, polished floors and windows. For
 * {@link RenderSlots#REFLECTIONS}:
 * <pre>
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
 * graph.setTechnique(RenderSlots.REFLECTIONS, new PlanarReflections());
 * floor.addControl(new FlatMirror());
 * </pre>
 * The scene is drawn a second time as the mirror sees it. So unlike with
 * {@link ScreenSpaceReflections}, nothing is missing that is outside of the picture or hidden.
 * There is no noise, and rough mirrors are blurry, more so for what is farther away from them. The
 * price is the time for drawing the scene again for each plane with a {@link FlatMirror} that is
 * in view. Mirrors in the same plane, such as the tiles of a floor, share it.
 * <p>
 * All other surfaces keep the reflections they have. They can get theirs from another technique in
 * the same slot, which then leaves out the mirrors, in any order:
 * <pre>
 * graph.addTechnique(RenderSlots.REFLECTIONS, new ScreenSpaceReflections());
 * </pre>
 * Only objects in the G-buffer reflect, as with all techniques for this slot. Without deferred
 * lighting, this does nothing. All visible objects can be reflected, also transparent ones.
 * <p>
 * The mirrors have a {@link #setFrameGraph(FrameGraph) frame graph} of their own. The default one
 * has the same lights and the sky bucket, and with a {@link Quality quality} above LOW also shadows
 * of the sun if the graph of the picture has {@link CascadedSunShadows}. Mirrors that are seen in
 * mirrors show the reflections of light probes.
 */
public class PlanarReflections extends RenderTechnique {

    /** The mirrors in a view port. */
    private static final class View {
        /** All that were ever used, so that their textures can be used again. */
        final List<MirrorView> mirrors = new ArrayList<>();
        /** How many of them are visible. */
        int count;
        int idleFrames;
        long frame;
        final Vector2f shift = new Vector2f();
    }

    /** After this many frames without a mirror, its textures are freed. */
    private static final int MAX_IDLE_FRAMES = 120;

    private float intensity = 1f;
    private float maxRoughness = 0.6f;
    /** 0 to choose it by the quality. */
    private int maxMirrors;
    /** 0 to choose it by the quality. */
    private float resolution;
    private FrameGraph frameGraph;

    private RenderManager renderManager;
    private AssetManager assetManager;
    private FrameGraph defaultGraph;
    private final Map<ViewPort, View> views = new WeakHashMap<>();
    private final List<FlatMirror> found = new ArrayList<>();
    private Material trace;
    private Material mix;

    /**
     * Creates the technique.
     */
    public PlanarReflections() {
    }

    public float getIntensity() {
        return intensity;
    }

    /**
     * Sets how much of the reflections of light probes is replaced.
     *
     * @param intensity 0 for nothing, 1 for all of it (default)
     */
    public void setIntensity(float intensity) {
        if (!(intensity >= 0f && intensity <= 1f)) {
            throw new IllegalArgumentException("intensity must be from 0 to 1: " + intensity);
        }
        this.intensity = intensity;
    }

    public float getMaxRoughness() {
        return maxRoughness;
    }

    /**
     * Sets which parts of a mirror are too rough. They keep the reflections of the light probes.
     *
     * @param maxRoughness more than 0, up to 1 (default 0.6)
     */
    public void setMaxRoughness(float maxRoughness) {
        if (!(maxRoughness > 0f && maxRoughness <= 1f)) {
            throw new IllegalArgumentException("maxRoughness must be more than 0 and up to 1: " + maxRoughness);
        }
        this.maxRoughness = maxRoughness;
    }

    public int getMaxMirrors() {
        return maxMirrors > 0 ? maxMirrors : byQuality(1, 2, 4, 4);
    }

    /**
     * Sets for how many planes the scene is drawn again at most. If more are visible, the closest
     * ones reflect.
     *
     * @param maxMirrors at least 1 (default 2, or by the quality)
     */
    public void setMaxMirrors(int maxMirrors) {
        if (maxMirrors < 1) {
            throw new IllegalArgumentException("maxMirrors must be at least 1: " + maxMirrors);
        }
        this.maxMirrors = maxMirrors;
    }

    /**
     * Returns the resolution of the mirrors, in relation to that of the scene.
     *
     * @return 1 for the same resolution
     */
    public float getResolution() {
        return resolution > 0f ? resolution : byQuality(0.5f, 0.75f, 1f, 1.5f);
    }

    /**
     * Sets the resolution of the mirrors, in relation to that of the scene.
     *
     * @param resolution more than 0, up to 2 (default 0.75, or by the quality)
     */
    public void setResolution(float resolution) {
        if (!(resolution > 0f && resolution <= 2f)) {
            throw new IllegalArgumentException("resolution must be more than 0 and up to 2: " + resolution);
        }
        this.resolution = resolution;
    }

    /**
     * Returns the graph that draws what the mirrors show.
     *
     * @return the graph, or null for the default one
     */
    public FrameGraph getFrameGraph() {
        return frameGraph;
    }

    /**
     * Sets the graph that draws what the mirrors show, for example to add an atmosphere, or to
     * leave out what costs too much. It should not map tones, because that happens later. Its
     * quality is not changed, and it does not use reversed depth.
     *
     * @param frameGraph a graph that no view port uses, or null for the default one (alias created)
     */
    public void setFrameGraph(FrameGraph frameGraph) {
        this.frameGraph = frameGraph;
        if (frameGraph != null) {
            prepare(frameGraph);
        }
    }

    private static void prepare(FrameGraph graph) {
        graph.setDepthOutput(true);
        graph.setReversedDepth(false);
        RenderTechnique sky = graph.getTechnique(RenderSlots.SKY);
        if (sky != null && sky.getClass() == BucketSky.class) {
            graph.setTechnique(RenderSlots.SKY, new MirrorView.Sky());
        }
    }

    /** Returns the graph for the mirrors in a view port. */
    private FrameGraph findGraph(ViewPort viewPort) {
        if (frameGraph != null) {
            return frameGraph;
        }
        if (defaultGraph == null) {
            defaultGraph = new FrameGraph(assetManager);
            defaultGraph.setTechnique(RenderSlots.LIGHTING, new ForwardPlusLighting());
            prepare(defaultGraph);
        }
        int samples = byQuality(1, 2, 4, 4);
        if (defaultGraph.getSamples() != samples) {
            defaultGraph.setSamples(samples);
        }
        if (defaultGraph.getQuality() != getQuality()) {
            defaultGraph.setQuality(getQuality());
        }
        updateShadows(viewPort);
        return defaultGraph;
    }

    /** Gives the mirrors the same shadows as the picture. */
    private void updateShadows(ViewPort viewPort) {
        CascadedSunShadows original = null;
        if (getQuality() != Quality.LOW && viewPort.getPipeline() instanceof FrameGraph) {
            original = ((FrameGraph) viewPort.getPipeline()).getTechnique(CascadedSunShadows.class);
        }
        CascadedSunShadows copy = defaultGraph.getTechnique(CascadedSunShadows.class);
        if (original == null || !original.isEnabled()) {
            if (copy != null) {
                defaultGraph.setTechnique(RenderSlots.SHADOWS, null);
            }
            return;
        }
        if (copy == null) {
            copy = new CascadedSunShadows(original.getLight());
            copy.setCreatingMask(false);
            defaultGraph.setTechnique(RenderSlots.SHADOWS, copy);
        }
        // These are cheap to set, but some of them rebuild the graph.
        if (copy.getLight() != original.getLight()) {
            copy.setLight(original.getLight());
        }
        int mapSize = Math.max(256, original.getMapSize() / 2);
        if (copy.getMapSize() != mapSize) {
            copy.setMapSize(mapSize);
        }
        if (copy.getCascadeCount() != original.getCascadeCount()) {
            copy.setCascadeCount(original.getCascadeCount());
        }
        copy.setDistance(original.getDistance());
        copy.setSplitLambda(original.getSplitLambda());
        copy.setSunAngle(original.getSunAngle());
        copy.setMaxSoftness(original.getMaxSoftness());
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return (caps.contains(Caps.GLSL330) || caps.contains(Caps.OpenGLES30))
                && caps.contains(Caps.HalfFloatColorBufferRGBA);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.assetManager = assetManager;
        this.renderManager = renderManager;
        trace = new Material(assetManager, "Common/MatDefs/Reflections/PlanarTrace.j3md");
        mix = new Material(assetManager, "Common/MatDefs/Reflections/PlanarMix.j3md");
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.needs(FrameKeys.AMBIENT_SPECULAR);
        requirements.before(RenderSlots.REFLECTIONS, this::addPasses);
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        // Other techniques in this slot have to leave out the mirrors, so this comes before them.
    }

    // -------------------------------------------------------------- the mirrors

    @Override
    protected void preFrame(ViewPort viewPort, float tpf) {
        if (MirrorView.isMirror(viewPort)) {
            // This would never end.
            return;
        }
        View view = views.computeIfAbsent(viewPort, key -> new View());
        int before = view.count;
        findMirrors(viewPort, view);
        boolean changed = before != view.count;
        view.idleFrames = view.count == view.mirrors.size() ? 0 : view.idleFrames + 1;
        if (view.idleFrames > MAX_IDLE_FRAMES) {
            List<MirrorView> idle = view.mirrors.subList(view.count, view.mirrors.size());
            idle.forEach(MirrorView::dispose);
            idle.clear();
        }
        if (view.count > 0) {
            FrameGraph graph = findGraph(viewPort);
            Vector2f shift = findShift(viewPort, view);
            Camera camera = viewPort.getCamera();
            float scale = getResolution();
            if (viewPort.getPipeline() instanceof FrameGraph) {
                scale *= ((FrameGraph) viewPort.getPipeline()).getRenderScale();
            }
            int width = getSize(viewPort.getRenderTargetWidth(),
                    camera.getViewPortRight() - camera.getViewPortLeft(), scale);
            int height = getSize(viewPort.getRenderTargetHeight(),
                    camera.getViewPortTop() - camera.getViewPortBottom(), scale);
            for (int i = 0; i < view.count; i++) {
                MirrorView mirror = view.mirrors.get(i);
                changed |= mirror.resize(width, height);
                mirror.update(viewPort, shift);
                mirror.viewPort.setPipeline(graph);
                renderManager.renderViewPort(mirror.viewPort, tpf);
            }
        }
        if (changed) {
            invalidate();
        }
    }

    /**
     * Moves the picture of a mirror by a part of a pixel, differently in each frame. Then temporal
     * anti-aliasing smooths the edges in it too.
     */
    private Vector2f findShift(ViewPort viewPort, View view) {
        TemporalAntiAliasing antiAliasing = viewPort.getPipeline() instanceof FrameGraph
                ? ((FrameGraph) viewPort.getPipeline()).getTechnique(TemporalAntiAliasing.class) : null;
        if (antiAliasing == null || !antiAliasing.isEnabled()) {
            return view.shift.set(0f, 0f);
        }
        int index = (int) (view.frame++ % 16) + 1;
        return view.shift.set(TemporalAntiAliasing.halton(index, 2) - 0.5f,
                TemporalAntiAliasing.halton(index, 3) - 0.5f);
    }

    /** Smaller copies of sizes that can't be halved evenly would flicker. */
    private static int getSize(int size, float part, float scale) {
        return Math.max(1, (int) Math.ceil(size * part * scale / 32f)) * 32;
    }

    /** Finds the closest visible mirrors, one for each plane. */
    private void findMirrors(ViewPort viewPort, View view) {
        found.clear();
        FlatMirror.collect(viewPort.getScenes(), found);
        Camera camera = viewPort.getCamera();
        found.removeIf(mirror -> !isVisible(mirror, camera));
        Vector3f location = camera.getLocation();
        found.sort((a, b) -> Float.compare(getDistance(a, location), getDistance(b, location)));
        // What a parallel camera sees does not depend on where it is.
        Vector3f viewer = camera.isParallelProjection()
                ? location.subtract(camera.getDirection().multLocal(1e6f)) : location;
        Plane plane = new Plane();
        view.count = 0;
        for (FlatMirror mirror : found) {
            if (!mirror.findPlane(viewer, plane)) {
                continue;
            }
            boolean joined = false;
            for (int i = 0; i < view.count && !joined; i++) {
                joined = view.mirrors.get(i).join(mirror, plane);
            }
            if (!joined && view.count < getMaxMirrors()) {
                if (view.count == view.mirrors.size()) {
                    view.mirrors.add(new MirrorView());
                }
                view.mirrors.get(view.count++).set(mirror, plane);
            }
        }
        found.clear();
    }

    private static boolean isVisible(FlatMirror mirror, Camera camera) {
        if (mirror.getSpatial().getWorldBound() == null) {
            return false;
        }
        int planes = camera.getPlaneState();
        camera.setPlaneState(0);
        boolean visible = camera.contains(mirror.getSpatial().getWorldBound()) != Camera.FrustumIntersect.Outside;
        camera.setPlaneState(planes);
        return visible;
    }

    private static float getDistance(FlatMirror mirror, Vector3f location) {
        return mirror.getSpatial().getWorldBound().distanceToEdge(location);
    }

    // ------------------------------------------------------------------- passes

    private void addPasses(FrameGraphBuilder builder) {
        FrameTexture ambientSpecular = builder.find(FrameKeys.AMBIENT_SPECULAR);
        View view = views.get(builder.getViewPort());
        if (ambientSpecular == null || view == null || view.count == 0) {
            return;
        }
        FrameTexture reflection = builder.createTexture("Mirrored light",
                TextureDesc.screen(Format.RGBA16F).withLinearFilter(false));
        builder.addPass("Clear mirrored light").write(reflection, new ColorRGBA(0f, 0f, 0f, 0f))
                .execute(context -> { });
        for (int i = 0; i < view.count; i++) {
            MirrorView mirror = view.mirrors.get(i);
            FramePass pass = builder.addPass("Mirror " + (i + 1)).modify(reflection).fullscreen(trace)
                    .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH))
                    .texture("Normals", builder.get(FrameKeys.NORMALS))
                    .texture("GBufferMaterial", builder.get(FrameKeys.GBUFFER_MATERIAL))
                    .texture("AmbientSpecular", ambientSpecular)
                    .texture("MirrorColor", builder.importTexture("Mirror color", mirror.color))
                    .texture("MirrorDepth", builder.importTexture("Mirror depth", mirror.depth));
            int index = i;
            pass.param("Steps", byQuality(4, 6, 8, 12));
            pass.param("Samples", byQuality(4, 8, 16, 32)).prepare(context -> {
                trace.setInt("Index", index);
                update(context, mirror);
            });
        }
        FrameTexture result = builder.createTexture("Mirrors", TextureDesc.screen(builder.getColorFormat()));
        FrameTexture remaining = builder.createTexture("Reflections without mirrors",
                TextureDesc.screen(Format.RGBA16F).withLinearFilter(false));
        builder.addPass("Mirrors").write(result).write(remaining).fullscreen(mix)
                .texture("Color", builder.get(FrameKeys.SCENE_COLOR))
                .texture("Reflection", reflection)
                .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH))
                .texture("Normals", builder.get(FrameKeys.NORMALS))
                .texture("AmbientSpecular", ambientSpecular)
                .texture("GBufferColor", builder.get(FrameKeys.GBUFFER_COLOR))
                .texture("GBufferMaterial", builder.get(FrameKeys.GBUFFER_MATERIAL))
                .prepare(context -> {
                    mix.setFloat("Intensity", intensity);
                    mix.setFloat("MaxRoughness", maxRoughness);
                });
        builder.publish(FrameKeys.SCENE_COLOR, result);
        builder.publish(FrameKeys.AMBIENT_SPECULAR, remaining);
    }

    private void update(PassContext context, MirrorView mirror) {
        Vector3f location = context.getCamera().getLocation();
        Vector3f normal = mirror.plane.getNormal();
        trace.setVector4("Plane", new Vector4f(normal.x, normal.y, normal.z, mirror.plane.pseudoDistance(location)));
        trace.setFloat("Tolerance", mirror.tolerance);
        trace.setVector3("ToMirrorView", location.subtract(mirror.location));
        trace.setMatrix4("MirrorViewProjection", mirror.viewProjection);
        trace.setMatrix4("MirrorInverse", mirror.inverse);
        trace.setFloat("MaxRoughness", maxRoughness);
        // How many pixels something with a size of 1 has at a distance of 1
        trace.setFloat("PixelsPerUnit", 0.5f * mirror.color.getImage().getHeight()
                * FastMath.abs(context.getViewPort().getCamera().getProjectionMatrix().m11));
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        for (View view : views.values()) {
            view.mirrors.forEach(MirrorView::dispose);
        }
        views.clear();
        if (defaultGraph != null) {
            defaultGraph.cleanup(renderManager);
            defaultGraph = null;
        }
        if (frameGraph != null) {
            frameGraph.cleanup(renderManager);
        }
        trace = null;
        mix = null;
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        super.write(ex);
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(intensity, "intensity", 1f);
        oc.write(maxRoughness, "maxRoughness", 0.6f);
        oc.write(maxMirrors, "maxMirrors", 0);
        oc.write(resolution, "resolution", 0f);
        oc.write(frameGraph, "frameGraph", null);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        intensity = ic.readFloat("intensity", 1f);
        maxRoughness = ic.readFloat("maxRoughness", 0.6f);
        maxMirrors = ic.readInt("maxMirrors", 0);
        resolution = ic.readFloat("resolution", 0f);
        setFrameGraph((FrameGraph) ic.readSavable("frameGraph", null));
    }
}
