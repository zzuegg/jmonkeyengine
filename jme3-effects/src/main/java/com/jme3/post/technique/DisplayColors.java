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
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.renderer.framegraph.FrameGraphBuilder;
import com.jme3.renderer.framegraph.FrameHistory;
import com.jme3.renderer.framegraph.FrameKey;
import com.jme3.renderer.framegraph.FrameKeys;
import com.jme3.renderer.framegraph.FramePass;
import com.jme3.renderer.framegraph.FrameTexture;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.TextureDesc;
import com.jme3.texture.Image.Format;

/**
 * Tells a technique in {@link RenderSlots#ANTI_ALIASING} how bright the scene is going to be on
 * the display, for shaders with DisplayColor.glsllib. The tone mapping only comes later.
 */
final class DisplayColors {

    /** The tone mapping of the graph, published before {@link RenderSlots#ANTI_ALIASING}. */
    static final FrameKey<ToneMapping> TONE_MAPPING = FrameKey.of("ToneMappingSettings", ToneMapping.class);

    private final FrameKey<FrameHistory> key;
    private Material copy;

    /**
     * @param technique the technique that uses this
     */
    DisplayColors(RenderTechnique technique) {
        key = FrameKey.of("EarlierExposureFor" + technique, FrameHistory.class);
    }

    void initialize(AssetManager assetManager) {
        copy = new Material(assetManager, "Common/MatDefs/FrameGraph/Present.j3md");
    }

    /** Call this from {@link RenderTechnique#declare}. */
    void declare(RenderTechnique.Requirements requirements) {
        requirements.after(RenderSlots.EXPOSURE, this::keepExposure);
    }

    /** Call this once in {@link RenderTechnique#build}, before {@link #apply}. */
    void begin(FrameGraphBuilder builder) {
        if (builder.isUsed(RenderSlots.TONE_MAPPING) && builder.isUsed(RenderSlots.EXPOSURE)) {
            builder.publish(key, builder.createHistory("Earlier exposure",
                    TextureDesc.fixed(Format.RGBA16F, 1, 1).withLinearFilter(false)));
        }
    }

    /** The exposure of a frame is only known after the anti-aliasing, so the next frame uses it. */
    private void keepExposure(FrameGraphBuilder builder) {
        FrameHistory history = builder.find(key);
        if (history == null) {
            return;
        }
        FrameTexture exposure = builder.find(FrameKeys.EXPOSURE);
        FramePass pass = builder.addPass("Keep exposure");
        if (exposure == null) {
            pass.write(history.current(), ColorRGBA.White).execute(context -> { });
        } else {
            pass.write(history.current()).fullscreen(copy).texture("Texture", exposure);
        }
    }

    /**
     * Adds a pass that makes a texture with the colors as seen on the display, and their
     * brightness in alpha.
     *
     * @param material a material of DisplayColor.j3md
     */
    FrameTexture buildTexture(FrameGraphBuilder builder, FrameTexture scene, Material material) {
        FrameTexture result = builder.createTexture("Display color", TextureDesc.screen(Format.RGBA8));
        FramePass pass = builder.addPass("Display color").write(result).fullscreen(material)
                .texture("Texture", scene);
        apply(builder, pass, material);
        return result;
    }

    /** Sets the parameters for DisplayColor.glsllib in a pass that draws a material. */
    void apply(FrameGraphBuilder builder, FramePass pass, Material material) {
        if (!builder.isUsed(RenderSlots.TONE_MAPPING)) {
            pass.param("ToneMapped", false);
            return;
        }
        ToneMapping toneMapping = builder.find(TONE_MAPPING);
        FrameHistory history = builder.find(key);
        pass.param("ToneMapped", true);
        if (history != null) {
            pass.texture("SceneExposure", history.previous());
        }
        pass.prepare(context -> {
            material.setFloat("Exposure", toneMapping == null ? 1f : FastMath.pow(2f, toneMapping.getExposure()));
            material.setBoolean("ExposureKnown", history != null && context.isHistoryValid(history));
        });
    }
}
