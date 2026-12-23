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
package org.jmonkeyengine.screenshottests.scenarios.effects;

import static org.jmonkeyengine.screenshottests.testframework.ScreenshotTestBase.screenshotTest;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.effect.gpu.GpuParticleEmitter;
import com.jme3.effect.gpu.ParticleCurve;
import com.jme3.effect.gpu.ParticleGradient;
import com.jme3.effect.shapes.EmitterSphereShape;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.TranslucentBucketFilter;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Box;
import com.jme3.texture.Image;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * Sparks that collide with the scene, and lit smoke, from GPU emitters.
 */
public class ScenarioGpuParticles {

    private ScenarioGpuParticles() {
    }

    public static ScreenshotTest testGpuParticles() {
        return screenshotTest(new BaseAppState() {
            @Override
            protected void initialize(Application app) {
                FastMath.rand.setSeed(1); // points of the emitter shapes
                AssetManager assets = app.getAssetManager();
                Node root = ((SimpleApplication) app).getRootNode();
                app.getCamera().setLocation(new Vector3f(0f, 2.6f, 9f));
                app.getCamera().lookAt(new Vector3f(0f, 1.7f, 0f), Vector3f.UNIT_Y);

                addBox(root, assets, new Vector3f(0f, -0.5f, 0f), new Vector3f(12f, 0.5f, 12f));
                addBox(root, assets, new Vector3f(-0.6f, 0.4f, 0.8f), new Vector3f(0.5f, 0.4f, 0.5f));
                root.addLight(new AmbientLight(new ColorRGBA(0.12f, 0.14f, 0.2f, 1f)));
                root.addLight(new DirectionalLight(new Vector3f(-1f, -1f, -0.6f).normalizeLocal(),
                        new ColorRGBA(0.6f, 0.55f, 0.5f, 1f)));
                root.addLight(new PointLight(new Vector3f(0.9f, 1f, 1f), new ColorRGBA(2f, 0.9f, 0.3f, 1f), 5f));

                FilterPostProcessor processor = new FilterPostProcessor(assets);
                // the default packed format shifts the hue of many faint layers
                processor.setFrameBufferFormat(Image.Format.RGBA16F);
                processor.addFilter(new TranslucentBucketFilter(true));
                app.getViewPort().addProcessor(processor);

                root.attachChild(createSparks(assets));
                root.attachChild(createSmoke(assets));
            }

            private void addBox(Node root, AssetManager assets, Vector3f center, Vector3f extent) {
                Geometry box = new Geometry("box", new Box(extent.x, extent.y, extent.z));
                Material material = new Material(assets, "Common/MatDefs/Light/Lighting.j3md");
                box.setMaterial(material);
                box.setLocalTranslation(center);
                root.attachChild(box);
            }

            private GpuParticleEmitter createSparks(AssetManager assets) {
                GpuParticleEmitter sparks = new GpuParticleEmitter("sparks", assets, 20000);
                sparks.setLocalTranslation(-1.8f, 0.3f, 0f);
                sparks.setLifetime(1.5f, 2.5f);
                sparks.setParticlesPerSec(7000f);
                sparks.setInitialVelocity(new Vector3f(0f, 7f, 0f));
                sparks.setVelocityVariation(0.25f);
                sparks.setGravity(new Vector3f(0f, 9.81f, 0f));
                sparks.setSizeOverLife(ParticleCurve.constant(0.02f));
                sparks.setColorOverLife(ParticleGradient.of(new ColorRGBA(1f, 0.7f, 0.3f, 1f),
                        new ColorRGBA(0.8f, 0.2f, 0.05f, 1f), new ColorRGBA(0.3f, 0.02f, 0f, 0f)));
                sparks.setFacingVelocity(true, 0.015f);
                sparks.setCollisionEnabled(true);
                sparks.setCollisionResponse(0.02f, 0.45f, 0.3f, 0.05f);
                return sparks;
            }

            private GpuParticleEmitter createSmoke(AssetManager assets) {
                GpuParticleEmitter smoke = new GpuParticleEmitter("smoke", assets, 800);
                smoke.setLocalTranslation(1.8f, 0.1f, 0f);
                smoke.setShape(new EmitterSphereShape(new Vector3f(), 0.3f));
                smoke.setTexture(assets.loadTexture("Effects/Smoke/Smoke.png"));
                smoke.setFlipbook(15, 1, 0f, 0f);
                smoke.setFlipbookRandomStart(true);
                smoke.setRandomAngle(true);
                smoke.setLifetime(2f, 3f);
                smoke.setParticlesPerSec(250f);
                smoke.setInitialVelocity(new Vector3f(0f, 1.6f, 0f));
                smoke.setDrag(0.6f);
                smoke.setTurbulence(2f, 0.7f, 0.3f);
                smoke.setColorOverLife(new ParticleGradient(new float[]{0f, 0.1f, 1f},
                        new ColorRGBA(0.8f, 0.8f, 0.8f, 0f), new ColorRGBA(0.8f, 0.8f, 0.8f, 0.4f),
                        new ColorRGBA(0.7f, 0.7f, 0.7f, 0f)));
                smoke.setSizeOverLife(ParticleCurve.linear(0.25f, 1f));
                smoke.setAdditive(0f);
                smoke.setLit(true);
                smoke.setPbrLighting(false); // the scene uses Lighting.j3md
                return smoke;
            }

            @Override
            protected void cleanup(Application app) {
            }

            @Override
            protected void onEnable() {
            }

            @Override
            protected void onDisable() {
            }
        }).setFramesToTakeScreenshotsOn(60, 120, 121);
    }
}
