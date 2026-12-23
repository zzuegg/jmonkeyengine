/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.decal;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.SunShadows;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Draws the {@link Decal}s of a scene in a frame graph:
 *
 * <pre>
 * graph.setTechnique(RenderSlots.GEOMETRY, new GBufferGeometry());
 * graph.setTechnique(RenderSlots.DECALS, new DecalTechnique());
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
 * </pre>
 *
 * With a technique in the geometry slot that fills the G-buffer, decals change the color, the
 * normals and the roughness of the surfaces before these are lit, so they get the same light and
 * shadows as everything else. Opaque objects that do not fit into the G-buffer, see
 * {@link com.jme3.renderer.framegraph.GBufferObjects}, then have no decals.
 *
 * <p>Without such a technique, or if the technique in the lighting slot does not use the
 * G-buffer, decals are lit on their own and drawn over the lit scene, with the limits that
 * {@link DecalFilter} describes.</p>
 */
public class DecalTechnique extends RenderTechnique {

    private static final ColorRGBA EMPTY = new ColorRGBA(0f, 0f, 0f, 0f);

    private AssetManager assetManager;
    /** A graph can serve several view ports. */
    private final Map<ViewPort, View> views = new WeakHashMap<>();

    private static class View {
        private DecalQueue queue;
        private DecalRenderer renderer;
        private Material surfaces;
        private Material blend;
        /** The G-buffer with decals, or null if there is none. */
        private FrameTexture surfaceColor;
    }

    /** What decals are blended into. */
    private static class Targets {
        private final FrameTexture color;
        private final FrameTexture normal;
        private final FrameTexture material;

        Targets(FrameGraphBuilder builder) {
            color = builder.createTexture("DecalColor", desc(DecalRenderer.COLOR_FORMAT));
            normal = builder.createTexture("DecalNormal", desc(DecalRenderer.NORMAL_FORMAT));
            material = builder.createTexture("DecalMaterial", desc(DecalRenderer.MATERIAL_FORMAT));
        }

        FramePass addPass(FrameGraphBuilder builder) {
            return builder.addPass("Decals").write(color, EMPTY).write(normal, EMPTY).write(material, EMPTY);
        }

        FramePass bind(FramePass pass) {
            return pass.texture("DecalColor", color)
                    .texture("DecalNormal", normal)
                    .texture("DecalMaterial", material);
        }
    }

    @Override
    public boolean isSupported(Renderer renderer) {
        return DecalRenderer.isSupported(renderer);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.assetManager = assetManager;
    }

    @Override
    protected void declare(Requirements requirements) {
        requirements.after(RenderSlots.LIGHTING, this::buildForward);
    }

    @Override
    protected void preFrame(ViewPort viewPort, float tpf) {
        getView(viewPort).queue.begin();
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        getView(viewPort).queue.finish(viewPort.getQueue());
    }

    private View getView(ViewPort viewPort) {
        return views.computeIfAbsent(viewPort, key -> {
            View view = new View();
            view.queue = DecalQueue.open(key);
            view.renderer = new DecalRenderer(assetManager);
            view.surfaces = new Material(assetManager, "Common/MatDefs/Decal/DecalSurfaces.j3md");
            view.blend = new Material(assetManager, "Common/MatDefs/Decal/DecalBlend.j3md");
            return view;
        });
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        View view = getView(builder.getViewPort());
        FrameTexture gBufferColor = builder.find(FrameKeys.GBUFFER_COLOR);
        view.surfaceColor = null;
        if (gBufferColor == null) {
            return;
        }
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        FrameTexture normals = builder.get(FrameKeys.NORMALS);
        FrameTexture material = builder.get(FrameKeys.GBUFFER_MATERIAL);
        Targets decals = new Targets(builder);
        decals.addPass(builder).read(depth).read(normals).read(material)
                .execute(context -> draw(view, context, depth, normals, material, null));

        FrameTexture newColor = builder.createTexture("GBufferColor", gBufferColor.getDesc());
        FrameTexture newNormals = builder.createTexture("Normals", normals.getDesc());
        FrameTexture newMaterial = builder.createTexture("GBufferMaterial", material.getDesc());
        decals.bind(builder.addPass("Decals to G-buffer")
                .write(newColor).write(newNormals).write(newMaterial)
                .fullscreen(view.surfaces))
                .texture("GBufferColor", gBufferColor)
                .texture("Normals", normals)
                .texture("GBufferMaterial", material);
        // If nothing reads it, the graph skips the passes above, and buildForward() adds others.
        view.surfaceColor = newColor;
        builder.publish(FrameKeys.GBUFFER_COLOR, newColor);
        builder.publish(FrameKeys.NORMALS, newNormals);
        builder.publish(FrameKeys.GBUFFER_MATERIAL, newMaterial);
    }

    /** Runs after lighting, for scenes that were lit without a G-buffer. */
    private void buildForward(FrameGraphBuilder builder) {
        View view = getView(builder.getViewPort());
        if (view.surfaceColor != null && builder.isRead(view.surfaceColor)) {
            return;
        }
        FrameTexture scene = builder.get(FrameKeys.SCENE_COLOR);
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        FrameTexture mask = builder.createTexture("DecalMask", desc(DecalRenderer.MASK_FORMAT));
        builder.addPass("Decal mask").write(mask, EMPTY).modify(depth)
                .execute(context -> view.renderer.drawMask(context.getRenderManager(), view.queue));
        Targets decals = new Targets(builder);
        decals.addPass(builder).read(depth).read(mask)
                .execute(context -> draw(view, context, depth, null, null, mask));

        FrameTexture light = builder.createTexture("DecalLight", desc(Format.RGBA16F));
        FrameTexture bumps = builder.createTexture("DecalBumps", desc(Format.RGBA16F));
        FramePass lighting = decals.bind(builder.addPass("Decal lighting").write(light, EMPTY).write(bumps, EMPTY)
                .fullscreen(view.renderer.getLightingMaterial()))
                .texture("DepthTexture", depth)
                .lights(context -> view.renderer.prepareLighting(view.queue));
        SunShadows shadows = builder.find(FrameKeys.SUN_SHADOWS);
        if (shadows != null) {
            shadows.bind(lighting);
        }

        FrameTexture result = builder.createTexture("SceneWithDecals", TextureDesc.screen(builder.getColorFormat()));
        builder.addPass("Decals to scene").write(result).fullscreen(view.blend)
                .texture("Texture", scene)
                .texture("DecalColor", decals.color)
                .texture("DecalLight", light)
                .texture("DecalBumps", bumps);
        builder.publish(FrameKeys.SCENE_COLOR, result);
    }

    private static void draw(View view, PassContext context, FrameTexture depth, FrameTexture normals,
            FrameTexture material, FrameTexture mask) {
        view.renderer.draw(context.getRenderManager(), view.queue, context.getCamera(), context.getHeight(),
                context.getTexture(depth),
                normals == null ? null : context.getTexture(normals),
                material == null ? null : context.getTexture(material),
                mask == null ? null : context.getTexture(mask));
    }

    private static TextureDesc desc(Format format) {
        return TextureDesc.screen(format).withLinearFilter(false);
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        for (Map.Entry<ViewPort, View> entry : views.entrySet()) {
            entry.getValue().queue.close(entry.getKey());
            entry.getValue().renderer.cleanup();
        }
        views.clear();
    }
}
