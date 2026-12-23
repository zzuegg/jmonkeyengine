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
package org.jmonkeyengine.quality;

import com.jme3.atmosphere.Atmosphere;
import com.jme3.atmosphere.CloudShadowTechnique;
import com.jme3.atmosphere.CloudsTechnique;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Quad;

/**
 * The shadows of clouds on flat ground, seen from an aircraft, with a strong wind and a sun that
 * moves. The clouds are out of view. It is not in the list of {@link Scenes} because the released
 * engine cannot draw it: select it by the name of its class.
 */
public class CloudShadowScene implements QualityScene {

    private final DirectionalLight sun = new DirectionalLight();
    private Atmosphere atmosphere;

    @Override
    public void init(SceneContext context) {
        context.getViewPort().setBackgroundColor(new ColorRGBA(0.6f, 0.7f, 1f, 1f));
        context.getCamera().setFrustumPerspective(60f,
                context.getCamera().getWidth() / (float) context.getCamera().getHeight(), 1f, 100000f);
        context.getRootNode().addLight(sun);
        context.getRootNode().addLight(new AmbientLight(ColorRGBA.White.mult(0.2f)));
        Material material = new Material(context.getAssetManager(), "Common/MatDefs/Light/Lighting.j3md");
        Geometry ground = new Geometry("Ground", new Quad(200000f, 200000f));
        ground.setMaterial(material);
        ground.rotate(-FastMath.HALF_PI, 0f, 0f);
        ground.setLocalTranslation(-100000f, 0f, 100000f);
        context.getRootNode().attachChild(ground);

        atmosphere = new Atmosphere(context.getAssetManager());
        CloudsTechnique clouds = new CloudsTechnique(atmosphere);
        clouds.getParameters().setWind(new Vector2f(60f, 20f));
        FrameGraph graph = new FrameGraph(context.getAssetManager());
        graph.setTechnique(RenderSlots.SHADOWS, new CloudShadowTechnique(clouds));
        graph.addTechnique(RenderSlots.SHADOWS, new CascadedSunShadows(sun));
        context.getViewPort().setPipeline(graph);
    }

    @Override
    public void update(SceneContext context, float time) {
        float elevation = 0.7f + 0.01f * time;
        Vector3f toSun = new Vector3f(FastMath.cos(elevation), FastMath.sin(elevation), 0f);
        atmosphere.setSunDirection(toSun);
        sun.setDirection(toSun.negate());
        context.getCamera().setLocation(new Vector3f(60f * time, 900f, -200f * time));
        context.getCamera().setRotation(new Quaternion().fromAngles(0.25f, FastMath.PI - 0.1f * time, 0f));
    }
}
