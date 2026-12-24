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
import com.jme3.light.AmbientLight;
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.light.LightProbe;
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
import com.jme3.renderer.framegraph.GBufferObjects;
import com.jme3.renderer.framegraph.IlluminationGrid;
import com.jme3.renderer.framegraph.LampShadowMaps;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.PassExecutor;
import com.jme3.renderer.framegraph.ReflectionProbes;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.SubsurfaceProfiles;
import com.jme3.renderer.framegraph.SunShadows;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.framegraph.TextureUnits;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.texture.Image.Format;
import java.util.List;

/**
 * Lights the scene after all surfaces are known, so that each pixel is lit once and
 * only by the lights that reach it. This makes many lights affordable. A replacement
 * for {@link ForwardLighting} in
 * {@link com.jme3.renderer.framegraph.RenderSlots#LIGHTING}:
 * <pre>
 * graph.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
 * </pre>
 * It uses the G-buffer of the technique in the geometry slot, such as
 * {@link GBufferGeometry}, and renders one itself in that place if there is none.
 * <p>
 * Objects that do not fit into the G-buffer look and work as before, because they are
 * drawn with their own materials afterwards. {@link GBufferObjects} describes which
 * these are. {@link FrameKeys#SHADOW_MASK} does not affect them, but
 * {@link FrameKeys#SUN_SHADOWS} does.
 * <p>
 * Give point and spot lights a radius. Lights without one are computed for all pixels.
 * <p>
 * What is different from forward lighting:
 * <ul>
 * <li>Specular anti-aliasing also smooths the reflections of light probes.</li>
 * <li>Base colors above 1 are cut off.</li>
 * <li>The light filter of the render manager only applies to objects outside the
 * G-buffer.</li>
 * <li>The scene is rendered to textures of the graph, without the samples, depth and
 * stencil of the output.</li>
 * </ul>
 */
public class DeferredLighting extends RenderTechnique {

    /** Used if no other technique fills a G-buffer. */
    private final GBufferObjects ownObjects = new GBufferObjects();
    private boolean usesOwnObjects;
    private GBufferObjects objects;
    private LightClusters clusters;
    /** For objects that are not in the G-buffer. */
    private ClusteredLights forwardLights;
    private Material material;
    private final LightList indirectLights = new LightList(new Geometry("Deferred lighting"));
    private RenderManager renderManager;

    @Override
    public boolean isSupported(Renderer renderer) {
        return GBufferGeometry.isGBufferSupported(renderer);
    }

    @Override
    protected void initialize(AssetManager assetManager, RenderManager renderManager) {
        this.renderManager = renderManager;
        material = new Material(assetManager, "Common/MatDefs/FrameGraph/DeferredLighting.j3md");
        clusters = new LightClusters(assetManager);
        forwardLights = new ClusteredLights(assetManager);
    }

    @Override
    protected void postQueue(ViewPort viewPort) {
        if (usesOwnObjects) {
            ownObjects.update(viewPort, renderManager);
        }
        // Not known before the graph was built. Then all objects are looked at.
        forwardLights.update(viewPort, renderManager, objects == null ? null : objects.negate());
    }

    @Override
    protected void declare(Requirements requirements) {
        // Early, so that shadows and ambient occlusion can use it.
        requirements.after(RenderSlots.GEOMETRY, builder -> {
            usesOwnObjects = builder.find(FrameKeys.GBUFFER_OBJECTS) == null;
            if (usesOwnObjects) {
                GBufferGeometry.addPass(builder, ownObjects);
            }
        });
    }

    @Override
    protected void build(FrameGraphBuilder builder) {
        GBufferObjects objects = builder.get(FrameKeys.GBUFFER_OBJECTS);
        this.objects = objects;
        FrameTexture depth = builder.get(FrameKeys.SCENE_DEPTH);
        FrameTexture color = builder.createTexture("SceneColor",
                TextureDesc.screen(builder.getColorFormat()));

        boolean needsSpecular = builder.isNeeded(FrameKeys.AMBIENT_SPECULAR);
        SubsurfaceProfiles subsurface = builder.find(FrameKeys.SUBSURFACE_PROFILES);
        FrameTexture specular = null;
        FrameTexture subsurfaceLight = null;
        if (needsSpecular || subsurface != null) {
            // A pass can only clear all of its targets to the same color.
            builder.addPass("Clear scene color").write(color, builder.getClearColor()).execute(context -> { });
        }
        if (needsSpecular) {
            specular = builder.createTexture("AmbientSpecular",
                    TextureDesc.screen(Format.RGBA16F).withLinearFilter(false));
            builder.addPass("Clear reflections").write(specular, new ColorRGBA(0f, 0f, 0f, 0f))
                    .execute(context -> { });
        }
        if (subsurface != null) {
            subsurfaceLight = builder.createTexture("SubsurfaceLight",
                    TextureDesc.screen(Format.RGBA16F).withLinearFilter(false));
            builder.addPass("Clear subsurface light").write(subsurfaceLight, new ColorRGBA(0f, 0f, 0f, 0f))
                    .execute(context -> { });
        }
        FramePass pass = builder.addPass("Deferred lighting");
        if (needsSpecular || subsurface != null) {
            pass.modify(color);
        } else {
            pass.write(color, builder.getClearColor());
        }
        // The shader expects the targets in this order.
        if (needsSpecular) {
            pass.modify(specular);
            builder.publish(FrameKeys.AMBIENT_SPECULAR, specular);
        }
        if (subsurface != null) {
            pass.modify(subsurfaceLight);
            builder.publish(FrameKeys.SUBSURFACE_LIGHT, subsurfaceLight);
        }
        pass.fullscreen(material)
                .param("AmbientSpecular", needsSpecular)
                .texture("GBufferColor", builder.get(FrameKeys.GBUFFER_COLOR))
                .texture("Normals", builder.get(FrameKeys.NORMALS))
                .texture("GBufferMaterial", builder.get(FrameKeys.GBUFFER_MATERIAL))
                .texture("GBufferEmissive", builder.get(FrameKeys.GBUFFER_EMISSIVE))
                .texture("Depth", depth);
        if (subsurface != null) {
            subsurface.bind(pass);
        } else {
            material.clearParam(SubsurfaceProfiles.DATA_PARAM);
        }
        FrameTexture occlusion = builder.find(FrameKeys.AMBIENT_OCCLUSION);
        if (occlusion != null) {
            pass.texture("AmbientOcclusion", occlusion);
        }
        IlluminationGrid illumination = builder.find(FrameKeys.GLOBAL_ILLUMINATION);
        if (illumination != null) {
            illumination.bind(pass);
        }
        FrameTexture indirectLight = builder.find(FrameKeys.INDIRECT_LIGHT);
        if (indirectLight != null) {
            pass.texture("IndirectLight", indirectLight);
        }
        FrameTexture bentNormals = builder.find(FrameKeys.BENT_NORMALS);
        if (bentNormals != null) {
            pass.texture("BentNormals", bentNormals);
        }
        FrameTexture shadowMask = builder.find(FrameKeys.SHADOW_MASK);
        Light[] shadowLights = shadowMask == null ? null : builder.get(FrameKeys.SHADOW_LIGHTS);
        if (shadowMask != null) {
            pass.texture("ShadowMask", shadowMask);
        }
        LampShadowMaps lampShadows = builder.find(FrameKeys.LAMP_SHADOWS);
        FrameTexture lampVisibility = builder.find(FrameKeys.LAMP_VISIBILITY);
        if (lampVisibility != null) {
            pass.texture("LampVisibility", lampVisibility);
        } else if (lampShadows != null) {
            lampShadows.bind(pass);
        }
        LampShadowMaps ownShadows = lampVisibility == null ? lampShadows : null;
        ReflectionProbes probes = builder.find(FrameKeys.LOCAL_REFLECTIONS);
        if (probes != null) {
            probes.bind(pass);
        }
        pass.lights(context -> prepareLights(context, objects, shadowLights, ownShadows, probes));

        PassExecutor draw = context -> forwardLights.render(context, lampShadows, probes,
                c -> c.renderQueue(Bucket.Opaque, objects.negate()));
        FramePass forward = builder.addPass("Forward objects").modify(color).modify(depth)
                .execute(illumination == null ? draw : context -> illumination.render(context, draw));
        if (illumination != null) {
            illumination.read(forward);
        }
        if (probes != null) {
            probes.read(forward);
        }
        builder.publish(FrameKeys.CLUSTERED_LIGHTS, forwardLights);
        SunShadows shadows = builder.find(FrameKeys.SUN_SHADOWS);
        if (shadows != null) {
            shadows.bindToScene(forward);
        }
        if (lampShadows != null) {
            lampShadows.bindToScene(forward);
        }
        builder.publish(FrameKeys.SCENE_COLOR, color);
        if (lampShadows != null) {
            lampShadows.observe(builder);
        }
    }

    private LightList prepareLights(PassContext context, GBufferObjects objects, Light[] shadowLights,
            LampShadowMaps lampShadows, ReflectionProbes localProbes) {
        List<Light> lights = objects.getLights();
        Camera camera = context.getCamera();
        clusters.update(camera, lights, shadowLights, lampShadows, localProbes);
        clusters.apply(material);

        // Ambient light and probes use the same code as in forward lighting.
        indirectLights.clear();
        for (int i = 0; i < lights.size(); i++) {
            if (lights.get(i) instanceof AmbientLight) {
                indirectLights.add(lights.get(i));
            }
        }
        List<LightProbe> probes = objects.getLightProbes();
        // Probes in clusters are found by the shader itself.
        for (int i = 0; localProbes == null && i < probes.size(); i++) {
            indirectLights.add(probes.get(i));
        }
        if (material.getTextureParam("BentNormals") != null
                && !TextureUnits.fit(material, indirectLights, context.getRenderManager())) {
            // Everything at once is too much for some hardware, and this is missed the least.
            material.clearParam("BentNormals");
        }
        if (material.getTextureParam("IndirectLight") != null
                && material.getTextureParam("AmbientOcclusion") != null
                && !TextureUnits.fit(material, indirectLights, context.getRenderManager())) {
            // The other texture knows about the occlusion too, only with less detail.
            material.clearParam("AmbientOcclusion");
        }
        return indirectLights;
    }

    @Override
    protected void cleanup(RenderManager renderManager) {
        clusters.dispose();
        clusters = null;
        forwardLights.cleanup();
        forwardLights = null;
        objects = null;
        material = null;
    }
}
