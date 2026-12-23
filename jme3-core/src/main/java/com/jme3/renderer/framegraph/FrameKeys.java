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

/**
 * The keys that the built-in techniques use to exchange their results.
 */
public final class FrameKeys {

    /**
     * The image of the scene. Linear HDR until tone mapping, display-ready after it.
     * What this key holds after the last slot is what ends up on the screen.
     */
    public static final FrameKey<FrameTexture> SCENE_COLOR = FrameKey.texture("SceneColor");
    /**
     * The depth buffer of the scene.
     */
    public static final FrameKey<FrameTexture> SCENE_DEPTH = FrameKey.texture("SceneDepth");
    /**
     * World space normals.
     */
    public static final FrameKey<FrameTexture> NORMALS = FrameKey.texture("Normals");
    /**
     * Screen space motion since the previous frame, in texture coordinates.
     */
    public static final FrameKey<FrameTexture> VELOCITY = FrameKey.texture("Velocity");
    /**
     * Ambient occlusion in the red channel. 1 means not occluded.
     */
    public static final FrameKey<FrameTexture> AMBIENT_OCCLUSION = FrameKey.texture("AmbientOcclusion");

    private FrameKeys() {
    }
}
