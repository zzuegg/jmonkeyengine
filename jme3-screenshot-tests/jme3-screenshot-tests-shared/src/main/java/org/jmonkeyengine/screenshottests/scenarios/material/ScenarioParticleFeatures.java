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
package org.jmonkeyengine.screenshottests.scenarios.material;

import com.jme3.app.Application;
import com.jme3.effect.ParticleEmitter;
import com.jme3.effect.ParticleMesh;
import com.jme3.effect.shapes.EmitterSphereShape;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.TranslucentBucketFilter;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import org.jmonkeyengine.screenshottests.testframework.ScreenshotTest;

/**
 * Renders particles with the GLSL shaders and with the Slang shaders. Both must
 * look the same.
 */
public class ScenarioParticleFeatures {

    private ScenarioParticleFeatures() {
    }

    public static ScreenshotTest testParticles() {
        return createTest("Default", 0);
    }

    /**
     * Shows only the parts that glow.
     */
    public static ScreenshotTest testGlowPass() {
        return createTest("Glow", 0);
    }

    /**
     * Shows particles that fade where they meet other objects.
     *
     * @param sampleCount the number of samples of each pixel
     */
    public static ScreenshotTest testSoftParticles(int sampleCount) {
        return createTest("Default", sampleCount);
    }

    private static ScreenshotTest createTest(String technique, int softSampleCount) {
        return MaterialFeatures.compareLanguages(
                useSlang -> new Particles(technique, softSampleCount, useSlang))
                .setFramesToTakeScreenshotsOn(2);
    }

    private static class Particles extends MaterialFeatures {

        private final String technique;
        private final int softSampleCount;

        /**
         * @param softSampleCount the number of samples of each pixel, or 0 for
         *     particles that are not soft
         */
        Particles(String technique, int softSampleCount, boolean useSlang) {
            super("Common/MatDefs/Misc/Particle.j3md", useSlang);
            this.technique = technique;
            this.softSampleCount = softSampleCount;
        }

        @Override
        protected void initialize(Application app) {
            // Every run must show the same.
            FastMath.rand.setSeed(1);
            super.initialize(app);
            app.getCamera().setLocation(new Vector3f(3.75f, -1.7f, 11));
            if (softSampleCount > 0) {
                FilterPostProcessor filters = new FilterPostProcessor(assetManager);
                filters.setNumSamples(softSampleCount);
                filters.addFilter(new TranslucentBucketFilter(true));
                app.getViewPort().addProcessor(filters);
            }
            if (technique.equals("Glow")) {
                app.getRenderManager().setForcedTechnique(technique);
            }
        }

        @Override
        protected void addFeatures() {
            int index = 0;
            for (ParticleMesh.Type type : ParticleMesh.Type.values()) {
                addEmitter(type, index++);
                Material map = addEmitter(type, index++);
                map.setTexture("Texture", assetManager.loadTexture("Effects/Explosion/flame.png"));
                map.setColor("GlowColor", ColorRGBA.Green);
                Material glow = addEmitter(type, index++);
                glow.setTexture("Texture", assetManager.loadTexture("Effects/Explosion/flame.png"));
                glow.setTexture("GlowMap", assetManager.loadTexture("Effects/Explosion/flame.png"));
                Material both = addEmitter(type, index++);
                both.setTexture("GlowMap", assetManager.loadTexture("Effects/Explosion/flame.png"));
                both.setColor("GlowColor", ColorRGBA.Yellow);
            }

            Geometry wall = new Geometry("Wall", new Box(6, 0.3f, 0.2f));
            Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
            material.setColor("Color", new ColorRGBA(0.1f, 0.2f, 0.4f, 1));
            wall.setMaterial(material);
            wall.setLocalTranslation(3.75f, -0.5f, -0.2f);
            root.attachChild(wall);
            Geometry secondWall = wall.clone();
            secondWall.move(0, -2.6f, 0);
            root.attachChild(secondWall);
        }

        private Material addEmitter(ParticleMesh.Type type, int index) {
            ParticleEmitter emitter = new ParticleEmitter("Emitter " + index, type, 25);
            Material material = new Material(assetManager, "Common/MatDefs/Misc/Particle.j3md");
            material.setBoolean("PointSprite", type == ParticleMesh.Type.Point);
            material.setFloat("Softness", 2);
            emitter.setMaterial(material);
            emitter.setShape(new EmitterSphereShape(Vector3f.ZERO, 0.8f));
            emitter.setImagesX(2);
            emitter.setImagesY(2);
            emitter.setSelectRandomImage(true);
            emitter.setStartSize(0.4f);
            emitter.setEndSize(0.4f);
            emitter.setStartColor(new ColorRGBA(1, 0.6f, 0.3f, 0.7f));
            emitter.setEndColor(new ColorRGBA(0.3f, 0.6f, 1, 0.7f));
            emitter.setGravity(0, 0, 0);
            emitter.setParticlesPerSec(0);
            emitter.setLocalTranslation(index % 4 * 2.5f, index / 4 * -2.6f - 0.4f, 0);
            if (softSampleCount > 0) {
                emitter.setQueueBucket(Bucket.Translucent);
            }
            root.attachChild(emitter);
            emitter.emitAllParticles();
            emitter.setEnabled(false);
            return material;
        }
    }
}
