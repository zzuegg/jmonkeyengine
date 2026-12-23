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
package com.jme3.material;

import com.jme3.asset.AssetManager;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.system.NullRenderer;
import com.jme3.system.TestUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Checks which sides of an object are drawn by techniques that force a render state.
 */
public class ForcedRenderStateTest {

    private final RenderState applied = new RenderState();
    private RenderManager renderManager;
    private Geometry geometry;

    @BeforeEach
    public void setUp() {
        renderManager = new RenderManager(new NullRenderer() {
            @Override
            public void applyRenderState(RenderState state) {
                applied.copyFrom(state);
            }
        });
        renderManager.setCamera(new Camera(64, 64), false);
        AssetManager assetManager = TestUtil.createAssetManager();
        geometry = new Geometry("Box", new Box(1f, 1f, 1f));
        geometry.setMaterial(new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md"));
    }

    /** Shadows on the back of leaves and flags. */
    @Test
    public void shadowsAreDrawnOnTheVisibleSides() {
        assertEquals(FaceCullMode.Back, render("PostShadow"));
        assertEquals(BlendMode.Modulate, applied.getBlendMode());
        for (FaceCullMode mode : FaceCullMode.values()) {
            geometry.getMaterial().getAdditionalRenderState().setFaceCullMode(mode);
            assertEquals(mode, render("PostShadow"));
        }
        geometry.getMaterial().getAdditionalRenderState().setFaceCullMode(FaceCullMode.Back);
        geometry.setLocalScale(new Vector3f(-1f, 1f, 1f));
        assertEquals(FaceCullMode.Front, render("PostShadow"));
    }

    /** The far side of glass is not hidden by the near side, and would get the shadow twice. */
    @Test
    public void surfacesWithoutDepthGetShadowsOnce() {
        geometry.getMaterial().getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
        geometry.getMaterial().getAdditionalRenderState().setDepthWrite(false);
        assertEquals(FaceCullMode.Back, render("PostShadow"));
        geometry.getMaterial().getAdditionalRenderState().setFaceCullMode(FaceCullMode.Front);
        assertEquals(FaceCullMode.Front, render("PostShadow"));
    }

    @Test
    public void techniqueDecidesWhichSidesAreDrawn() {
        geometry.getMaterial().getAdditionalRenderState().setFaceCullMode(FaceCullMode.Front);
        assertEquals(FaceCullMode.Off, render("PreShadow"));

        RenderState state = new RenderState();
        state.setFaceCullMode(FaceCullMode.Back);
        renderManager.setForcedRenderState(state);
        assertEquals(FaceCullMode.Back, render(null));
    }

    private FaceCullMode render(String technique) {
        geometry.updateGeometricState();
        renderManager.setForcedTechnique(technique);
        renderManager.renderGeometry(geometry);
        return applied.getFaceCullMode();
    }
}
