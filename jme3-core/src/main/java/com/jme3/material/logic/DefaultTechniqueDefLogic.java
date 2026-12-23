/*
 * Copyright (c) 2009-2024 jMonkeyEngine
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
package com.jme3.material.logic;

import com.jme3.asset.AssetManager;
import com.jme3.light.*;
import com.jme3.material.RenderState;
import com.jme3.material.TechniqueDef;
import com.jme3.material.Material.BindUnits;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.shader.DefineList;
import com.jme3.shader.Shader;
import java.util.EnumSet;

public class DefaultTechniqueDefLogic implements TechniqueDefLogic {

    protected final TechniqueDef techniqueDef;

    public DefaultTechniqueDefLogic(TechniqueDef techniqueDef) {
        this.techniqueDef = techniqueDef;
    }

    @Override
    public Shader makeCurrent(AssetManager assetManager, RenderManager renderManager,
            EnumSet<Caps> rendererCaps, LightList lights, DefineList defines) {
        return techniqueDef.getShader(assetManager, rendererCaps, defines);
    }

    public static void renderMeshFromGeometry(Renderer renderer, Geometry geom) {
        Mesh mesh = geom.getMesh();
        int lodLevel = geom.getLodLevel();
        if (geom instanceof InstancedGeometry) {
            InstancedGeometry instGeom = (InstancedGeometry) geom;
            int numVisibleInstances = instGeom.getNumVisibleInstances();
            if (numVisibleInstances > 0) {
                renderer.renderMesh(mesh, lodLevel, numVisibleInstances, instGeom.getAllInstanceData());
            }
        } else {
            renderer.renderMesh(mesh, lodLevel, 1, null);
        }
    }

    /**
     * Applies the render state for the passes that add the light of further
     * light sources to a geometry. It differs from the state of the first pass
     * only in the blending and in that it doesn't write the depth.
     *
     * @param renderManager the RenderManager
     * @param geometry the geometry being drawn
     * @param additiveState temporary storage (modified)
     */
    void applyAdditiveState(RenderManager renderManager, Geometry geometry, RenderState additiveState) {
        RenderState techniqueState = techniqueDef.getRenderState();
        additiveState.copyFrom(RenderState.DEFAULT);
        if (renderManager.getForcedRenderState() != null) {
            additiveState.copyFrom(renderManager.getForcedRenderState());
        } else {
            (techniqueState != null ? techniqueState : RenderState.DEFAULT)
                    .copyMergedTo(geometry.getMaterial().getAdditionalRenderState(), additiveState);
        }
        Vector3f scale = geometry.getWorldScale();
        if (additiveState.isFaceCullFlippable() && scale.x * scale.y * scale.z < 0f) {
            additiveState.flipFaceCull();
        }
        if (additiveState.getBlendMode() == RenderState.BlendMode.Off) {
            // The first pass of an opaque surface ignores its alpha, so its other lights must too.
            // The alpha of the target is that of the first pass.
            additiveState.setBlendMode(RenderState.BlendMode.Custom);
            additiveState.setCustomBlendFactors(RenderState.BlendFunc.One, RenderState.BlendFunc.One,
                    RenderState.BlendFunc.Zero, RenderState.BlendFunc.One);
            additiveState.setBlendEquation(RenderState.BlendEquation.Add);
            additiveState.setBlendEquationAlpha(RenderState.BlendEquationAlpha.InheritColor);
        } else {
            additiveState.setBlendMode(RenderState.BlendMode.AlphaAdditive);
        }
        additiveState.setDepthWrite(false);
        // The first pass has written the depth of the same surface.
        if (additiveState.getDepthFunc() == RenderState.TestFunction.Less) {
            additiveState.setDepthFunc(RenderState.TestFunction.LessOrEqual);
        } else if (additiveState.getDepthFunc() == RenderState.TestFunction.Greater) {
            additiveState.setDepthFunc(RenderState.TestFunction.GreaterOrEqual);
        }
        renderManager.getRenderer().applyRenderState(additiveState);
    }

    protected static ColorRGBA getAmbientColor(LightList lightList, boolean removeLights, ColorRGBA ambientLightColor) {
        ambientLightColor.set(0, 0, 0, 1);
        for (int j = 0; j < lightList.size(); j++) {
            Light l = lightList.get(j);
            if (l instanceof AmbientLight) {
                ambientLightColor.addLocal(l.getColor());
                if (removeLights) {
                    lightList.remove(l);
                    j--;
                }
            }
        }
        ambientLightColor.a = 1.0f;
        return ambientLightColor;
    }



    @Override
    public void render(RenderManager renderManager, Shader shader, Geometry geometry, LightList lights, BindUnits lastBindUnits) {
        Renderer renderer = renderManager.getRenderer();
        renderer.setShader(shader);
        renderMeshFromGeometry(renderer, geometry);
    }
}
