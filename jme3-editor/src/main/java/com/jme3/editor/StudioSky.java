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
package com.jme3.editor;

import com.jme3.asset.AssetManager;
import com.jme3.environment.FastLightProbeFactory;
import com.jme3.light.LightProbe;
import com.jme3.material.Material;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.VertexBuffer.Type;
import com.jme3.scene.shape.Sphere;
import java.nio.FloatBuffer;

/**
 * Soft light from all around for scenes without lights. Metal is black without
 * something that it can reflect.
 */
final class StudioSky {

    private static final int SIZE = 32;
    private static final float RADIUS = 100;

    private StudioSky() {
    }

    static LightProbe createProbe(RenderManager renderManager, AssetManager assetManager) {
        Sphere sphere = new Sphere(32, 64, RADIUS);
        FloatBuffer places = sphere.getFloatBuffer(Type.Position);
        float[] colors = new float[sphere.getVertexCount() * 4];
        for (int i = 0; i < sphere.getVertexCount(); i++) {
            Vector3f direction = new Vector3f(places.get(i * 3), places.get(i * 3 + 1), places.get(i * 3 + 2))
                    .divideLocal(RADIUS);
            // A dim floor, a bright ceiling, and one large soft lamp.
            float height = direction.y * 0.5f + 0.5f;
            float lamp = Math.max(0, direction.dot(new Vector3f(-0.6f, 0.6f, 0.5f).normalizeLocal()));
            float brightness = 0.10f + 0.35f * height * height + 1.2f * (float) Math.pow(lamp, 12);
            colors[i * 4] = brightness * 0.95f;
            colors[i * 4 + 1] = brightness * 0.98f;
            colors[i * 4 + 2] = brightness * 1.05f;
            colors[i * 4 + 3] = 1;
        }
        sphere.setBuffer(Type.Color, 4, colors);
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setBoolean("VertexColor", true);
        material.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
        Geometry sky = new Geometry("Sky", sphere);
        sky.setMaterial(material);
        sky.setQueueBucket(Bucket.Sky);
        sky.setCullHint(CullHint.Never);
        Node world = new Node("World");
        world.attachChild(sky);
        LightProbe probe = see(world, renderManager, assetManager);
        probe.setName("Studio sky");
        return probe;
    }

    /** Creates a light probe that lights everything with what can be seen of a sky. */
    static LightProbe see(Spatial sky, RenderManager renderManager, AssetManager assetManager) {
        LightProbe probe = FastLightProbeFactory.makeProbe(renderManager, assetManager, SIZE, new Vector3f(), 1,
                RADIUS * 2, sky);
        probe.getArea().setRadius(1e5f);
        return probe;
    }
}
