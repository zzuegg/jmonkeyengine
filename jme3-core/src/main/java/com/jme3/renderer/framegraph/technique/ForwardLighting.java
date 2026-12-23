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

import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.IlluminationGrid;
import com.jme3.renderer.framegraph.LampShadowMaps;
import com.jme3.renderer.framegraph.PassExecutor;
import com.jme3.renderer.framegraph.ReflectionProbes;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.SunShadows;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.renderer.queue.RenderQueue.Bucket;

/**
 * Renders the opaque objects with their own materials, which compute the
 * lighting while drawing. Works with every material, and is the default for
 * {@link RenderSlots#LIGHTING}.
 */
public class ForwardLighting extends RenderTechnique {

    @Override
    protected void build(FrameGraphBuilder builder) {
        FrameTexture color = builder.createTexture("SceneColor",
                TextureDesc.screen(builder.getColorFormat()).withSamples(builder.getSamples()));
        // Not the depth of a G-buffer. Another shader rounds positions in another way, so
        // testing against it would leave holes.
        FrameTexture depth = builder.createTexture("SceneDepth",
                TextureDesc.screen(builder.getDepthFormat()).withSamples(builder.getSamples()));
        FramePass pass = builder.addPass("Opaque").write(color, builder.getClearColor()).clearDepth(depth);
        ClusteredLights lights = builder.find(FrameKeys.CLUSTERED_LIGHTS);
        LampShadowMaps lampShadows = lights == null ? null : builder.find(FrameKeys.LAMP_SHADOWS);
        ReflectionProbes reflections = lights == null ? null : builder.find(FrameKeys.LOCAL_REFLECTIONS);
        if (reflections != null) {
            reflections.read(pass);
        }
        PassExecutor draw = context -> context.renderQueue(Bucket.Opaque);
        PassExecutor lit = lights == null ? draw : context -> lights.render(context, lampShadows, reflections, draw);
        IlluminationGrid illumination = builder.find(FrameKeys.GLOBAL_ILLUMINATION);
        pass.execute(illumination == null ? lit : context -> illumination.render(context, lit));
        if (illumination != null) {
            illumination.read(pass);
        }
        SunShadows shadows = builder.find(FrameKeys.SUN_SHADOWS);
        if (shadows != null) {
            shadows.bindToScene(pass);
        }
        if (lampShadows != null) {
            lampShadows.bindToScene(pass);
        }
        builder.publish(FrameKeys.SCENE_COLOR, color);
        builder.publish(FrameKeys.SCENE_DEPTH, depth);
        if (lampShadows != null) {
            lampShadows.observe(builder);
        }
    }
}
