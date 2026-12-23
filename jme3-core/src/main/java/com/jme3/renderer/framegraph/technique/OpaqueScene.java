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
import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.scene.Geometry;
import com.jme3.shader.VarType;
import com.jme3.texture.Image.Format;
import com.jme3.util.SafeArrayList;
import java.util.EnumSet;

/**
 * Copies the scene that has been drawn so far, for materials that show what is behind
 * them, such as glass and water. A technique that draws such materials creates one, and
 * calls {@link #initialize(AssetManager, Renderer)}, {@link #build(FrameGraphBuilder)} and
 * {@link #bind(FramePass)}.
 * <p>
 * Materials ask for it with the parameter {@value #USE_PARAM}, and read it with
 * {@code Common/ShaderLib/OpaqueScene.glsllib}, which lists the parameters that the
 * material definition needs.
 */
public final class OpaqueScene {

    /**
     * The Boolean material parameter that asks for the copy.
     */
    public static final String USE_PARAM = "UseOpaqueColorMap";

    private Material material;
    private Format distanceFormat;
    private final Vector3f info = new Vector3f();
    private FrameTexture color;
    private FrameTexture depth;

    /**
     * Tests whether one of the objects needs the copy.
     *
     * @param objects the objects (not null)
     * @return true if a material has {@value #USE_PARAM} set to true
     */
    public static boolean isNeeded(GeometryList objects) {
        for (int i = 0; i < objects.size(); i++) {
            Geometry object = objects.get(i);
            MatParam param = object.getMaterial().getParam(USE_PARAM);
            boolean needed = param != null && Boolean.TRUE.equals(param.getValue());
            SafeArrayList<MatParamOverride> overrides = object.getWorldMatParamOverrides();
            for (int j = 0; j < overrides.size(); j++) {
                MatParamOverride override = overrides.get(j);
                if (override.isEnabled() && override.getName().equals(USE_PARAM)) {
                    needed = Boolean.TRUE.equals(override.getValue());
                }
            }
            if (needed) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tests whether the hardware can make the copy. If not, the materials have to do
     * without it.
     *
     * @param renderer the renderer (not null)
     * @return true if it is supported
     */
    public static boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return (caps.contains(Caps.GLSL330) || caps.contains(Caps.OpenGLES30))
                && caps.contains(Caps.HalfFloatColorBufferRGBA) && caps.contains(Caps.HalfFloatColorBufferR);
    }

    /**
     * Loads the material.
     *
     * @param assetManager for loading assets (not null)
     * @param renderer the renderer (not null)
     */
    public void initialize(AssetManager assetManager, Renderer renderer) {
        boolean precise = renderer.getCaps().contains(Caps.FloatColorBufferR);
        material = new Material(assetManager, "Common/MatDefs/FrameGraph/OpaqueScene.j3md");
        distanceFormat = precise ? Format.R32F : Format.R16F;
        material.setFloat("MaxDistance", precise ? 1e30f : 60000f);
    }

    /**
     * Adds the pass that copies {@link FrameKeys#SCENE_COLOR} and
     * {@link FrameKeys#SCENE_DEPTH}. Publishes the result as {@link FrameKeys#OPAQUE_COLOR}
     * and {@link FrameKeys#OPAQUE_DEPTH}.
     *
     * @param builder the builder (not null)
     */
    public void build(FrameGraphBuilder builder) {
        // Mip maps of odd sizes leave out pixels, and then small lights flicker behind
        // frosted glass. So the size is one that can be halved as often as needed.
        int levels = Math.max(1, 29 - Integer.numberOfLeadingZeros(Math.max(builder.getWidth(), builder.getHeight())));
        int step = 1 << levels - 1;
        int width = (builder.getWidth() + step - 1) / step * step;
        int height = (builder.getHeight() + step - 1) / step * step;
        info.set((float) builder.getWidth() / width, (float) builder.getHeight() / height, levels);
        color = builder.createTexture("OpaqueColor",
                TextureDesc.fixed(Format.RGBA16F, width, height).withMipMaps(true));
        depth = builder.createTexture("OpaqueDepth",
                TextureDesc.fixed(distanceFormat, width, height).withLinearFilter(false));
        builder.addPass("Opaque scene").write(color).write(depth)
                .fullscreen(material)
                .texture("Texture", builder.get(FrameKeys.SCENE_COLOR))
                .texture("Depth", builder.get(FrameKeys.SCENE_DEPTH))
                .prepare(this::prepare);
        builder.publish(FrameKeys.OPAQUE_COLOR, color);
        builder.publish(FrameKeys.OPAQUE_DEPTH, depth);
    }

    private void prepare(PassContext context) {
        material.setMatrix4("ClipToView", context.getCamera().getProjectionMatrix().invert());
    }

    /**
     * Gives the copy to the objects of the scene that a pass draws.
     *
     * @param pass the pass, added after {@link #build(FrameGraphBuilder)} (not null)
     */
    public void bind(FramePass pass) {
        pass.sceneTexture("OpaqueColorMap", color)
                .sceneTexture("OpaqueDepthMap", depth)
                .sceneParam("OpaqueSceneInfo", VarType.Vector3, info.clone());
    }
}
