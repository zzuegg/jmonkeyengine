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
import com.jme3.atmosphere.CloudsFilter;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.ToneMapFilter;

/**
 * Volumetric clouds, seen by a camera that flies through them and turns. It is not in the list of
 * {@link Scenes} because the released engine cannot draw it: select it by the name of its class.
 */
public class CloudsScene implements QualityScene {

    @Override
    public void init(SceneContext context) {
        context.getViewPort().setBackgroundColor(new ColorRGBA(0.6f, 1f, 2f, 1f));
        context.getCamera().setFrustumPerspective(60f,
                context.getCamera().getWidth() / (float) context.getCamera().getHeight(), 1f, 100000f);
        Atmosphere atmosphere = new Atmosphere(context.getAssetManager());
        atmosphere.setSunDirection(new Vector3f(1f, 1f, -1f).normalizeLocal());
        CloudsFilter clouds = new CloudsFilter(atmosphere);
        clouds.getParameters().setCoverage(0.6f);
        // The wind blows even while the tools hold the time still.
        clouds.getParameters().setWind(new Vector2f());
        FilterPostProcessor filters = new FilterPostProcessor(context.getAssetManager());
        filters.addFilter(clouds);
        filters.addFilter(new ToneMapFilter(new Vector3f(11.2f, 11.2f, 11.2f)));
        context.getViewPort().addProcessor(filters);
    }

    @Override
    public void update(SceneContext context, float time) {
        // At 250 meters per second, the speed of an airliner
        context.getCamera().setLocation(new Vector3f(0f, 3500f, -250f * time));
        context.getCamera().setRotation(new Quaternion().fromAngles(0.15f, 2.6f + 0.35f * time, 0f));
    }
}
