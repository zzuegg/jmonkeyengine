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

import com.jme3.atmosphere.AerialPerspectiveFilter;
import com.jme3.atmosphere.AirShadowFilter;
import com.jme3.atmosphere.Atmosphere;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.ToneMapFilter;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Sphere;

/**
 * Hills that keep a low sun from the haze in front of them, seen from an aircraft. It is not in the
 * list of {@link Scenes} because the released engine cannot draw it: select it by the name of its
 * class.
 */
public class AirShadowScene implements QualityScene {

    @Override
    public void init(SceneContext context) {
        context.getViewPort().setBackgroundColor(new ColorRGBA(0.6f, 0.7f, 1f, 1f));
        context.getCamera().setFrustumPerspective(60f,
                context.getCamera().getWidth() / (float) context.getCamera().getHeight(), 1f, 100000f);
        Atmosphere atmosphere = new Atmosphere(context.getAssetManager());
        atmosphere.setSunDirection(new Vector3f(0.2f, 0.2f, -1f).normalizeLocal());
        atmosphere.getParameters().setHaze(10f);

        Material material = new Material(context.getAssetManager(), "Common/MatDefs/Misc/Unshaded.j3md");
        material.setColor("Color", new ColorRGBA(0.05f, 0.08f, 0.04f, 1f));
        for (int i = 0; i < 12; i++) {
            Geometry hill = new Geometry("Hill " + i, new Sphere(48, 64, 1f));
            hill.setMaterial(material);
            hill.setShadowMode(RenderQueue.ShadowMode.Cast);
            hill.setLocalScale(900f, 500f + 250f * (i % 5), 900f);
            hill.setLocalTranslation(1500f * (i * 5 % 12 - 5.5f), 0f, -3000f - 700f * i);
            context.getRootNode().attachChild(hill);
        }

        FilterPostProcessor filters = new FilterPostProcessor(context.getAssetManager());
        filters.addFilter(new AerialPerspectiveFilter(atmosphere));
        filters.addFilter(new AirShadowFilter(atmosphere));
        filters.addFilter(new ToneMapFilter(new Vector3f(11.2f, 11.2f, 11.2f)));
        context.getViewPort().addProcessor(filters);
    }

    @Override
    public void update(SceneContext context, float time) {
        context.getCamera().setLocation(new Vector3f(60f * time, 500f, -100f * time));
        context.getCamera().setRotation(new Quaternion().fromAngles(-0.05f, FastMath.PI - 0.1f * time, 0f));
    }
}
