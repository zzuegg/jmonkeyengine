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
package jme3test.effect;

import com.jme3.app.SimpleApplication;
import com.jme3.effect.gpu.GpuParticleEmitter;
import com.jme3.effect.gpu.ParticleCurve;
import com.jme3.effect.gpu.ParticleForce;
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
import com.jme3.post.filters.BloomFilter;
import com.jme3.post.filters.TranslucentBucketFilter;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import com.jme3.texture.Image;

/**
 * Shows 100,000 sparks that collide with the scene, fire that turns into
 * smoke, lit smoke, and trails, all simulated by the graphics card.
 */
public class TestGpuParticles extends SimpleApplication {

    private GpuParticleEmitter sparks;

    public static void main(String[] args) {
        new TestGpuParticles().start();
    }

    @Override
    public void simpleInitApp() {
        cam.setLocation(new Vector3f(0f, 3f, 13f));
        flyCam.setMoveSpeed(5f);
        viewPort.setBackgroundColor(new ColorRGBA(0.02f, 0.025f, 0.035f, 1f));

        addBox(new Vector3f(0f, -0.5f, 0f), new Vector3f(12f, 0.5f, 12f));
        addBox(new Vector3f(1.5f, 0.5f, 1f), new Vector3f(0.5f, 0.5f, 0.5f));
        addBox(new Vector3f(-1.5f, 0.3f, 1.5f), new Vector3f(0.8f, 0.3f, 0.4f));
        rootNode.addLight(new AmbientLight(new ColorRGBA(0.12f, 0.14f, 0.2f, 1f)));
        rootNode.addLight(new DirectionalLight(new Vector3f(-1f, -1f, -0.6f).normalizeLocal(),
                new ColorRGBA(0.5f, 0.45f, 0.4f, 1f)));
        rootNode.addLight(new PointLight(new Vector3f(3.3f, 1.2f, 1f), new ColorRGBA(2f, 0.8f, 0.2f, 1f), 6f));

        // The first filter gives emitters the depth of the scene, for soft
        // edges and collisions.
        FilterPostProcessor processor = new FilterPostProcessor(assetManager);
        // the default packed format shifts the hue of many faint layers
        processor.setFrameBufferFormat(Image.Format.RGBA16F);
        processor.addFilter(new TranslucentBucketFilter(true));
        processor.addFilter(new BloomFilter());
        viewPort.addProcessor(processor);

        sparks = createSparks();
        rootNode.attachChild(sparks);
        rootNode.attachChild(createFire());
        rootNode.attachChild(createSmoke());
        rootNode.attachChild(createTrails());
    }

    private void addBox(Vector3f center, Vector3f extent) {
        Geometry box = new Geometry("box", new Box(extent.x, extent.y, extent.z));
        box.setMaterial(new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md"));
        box.setLocalTranslation(center);
        rootNode.attachChild(box);
    }

    private GpuParticleEmitter createSparks() {
        GpuParticleEmitter emitter = new GpuParticleEmitter("sparks", assetManager, 100_000);
        emitter.setLifetime(2.5f, 4f);
        emitter.setParticlesPerSec(24_000f);
        emitter.setInitialVelocity(new Vector3f(0f, 9f, 0f));
        emitter.setVelocityVariation(0.3f);
        emitter.setGravity(new Vector3f(0f, 9.81f, 0f));
        emitter.setDrag(0.1f);
        emitter.setSizeOverLife(ParticleCurve.linear(0.018f, 0.01f));
        emitter.setColorOverLife(ParticleGradient.of(new ColorRGBA(1.1f, 0.7f, 0.35f, 0.8f),
                new ColorRGBA(0.9f, 0.3f, 0.06f, 0.8f), new ColorRGBA(0.2f, 0.02f, 0.01f, 0f)));
        emitter.setFacingVelocity(true, 0.012f);
        emitter.setCollisionEnabled(true);
        emitter.setCollisionResponse(0.02f, 0.45f, 0.3f, 0.05f);
        emitter.addForce(ParticleForce.vortex(new Vector3f(0f, 3f, 0f), Vector3f.UNIT_Y, 15f, 3f));
        return emitter;
    }

    private GpuParticleEmitter createFire() {
        GpuParticleEmitter emitter = new GpuParticleEmitter("fire", assetManager, 1500);
        emitter.setLocalTranslation(-4f, 0.3f, 0f);
        emitter.setShape(new EmitterSphereShape(new Vector3f(), 0.4f));
        emitter.setTexture(assetManager.loadTexture("Effects/Explosion/flame.png"));
        emitter.setFlipbook(2, 2, 0f, 1.5f);
        emitter.setFlipbookRandomStart(true);
        emitter.setRandomAngle(true);
        emitter.setRotateSpeed(1f);
        emitter.setLifetime(1.2f, 2.6f);
        emitter.setParticlesPerSec(500f);
        emitter.setInitialVelocity(new Vector3f(0f, 1.5f, 0f));
        emitter.setGravity(new Vector3f(0f, -1.6f, 0f)); // hot air rises
        emitter.setDrag(0.7f);
        emitter.setTurbulence(3f, 0.9f, 0.6f);
        emitter.setSizeOverLife(ParticleCurve.linear(0.25f, 0.9f));
        emitter.setColorOverLife(new ParticleGradient(new float[]{0f, 0.1f, 0.35f, 0.55f, 1f},
                new ColorRGBA(1.5f, 0.8f, 0.3f, 0f), new ColorRGBA(1.2f, 0.5f, 0.12f, 0.35f),
                new ColorRGBA(0.6f, 0.15f, 0.03f, 0.3f), new ColorRGBA(0.1f, 0.09f, 0.09f, 0.16f),
                new ColorRGBA(0.16f, 0.16f, 0.17f, 0f)));
        // flames add light, the smoke they turn into covers what is behind
        emitter.setAdditiveOverLife(ParticleCurve.of(0.35f, 1f, 0.6f, 0f));
        return emitter;
    }

    private GpuParticleEmitter createSmoke() {
        GpuParticleEmitter emitter = new GpuParticleEmitter("smoke", assetManager, 2000);
        emitter.setLocalTranslation(4f, 0.2f, 0f);
        emitter.setShape(new EmitterSphereShape(new Vector3f(), 0.35f));
        emitter.setTexture(assetManager.loadTexture("Effects/Smoke/Smoke.png"));
        emitter.setFlipbook(15, 1, 0f, 0f);
        emitter.setFlipbookRandomStart(true);
        emitter.setRandomAngle(true);
        emitter.setRotateSpeed(0.6f);
        emitter.setSizeVariation(0.3f);
        emitter.setLifetime(4f, 6f);
        emitter.setParticlesPerSec(300f);
        emitter.setInitialVelocity(new Vector3f(0f, 1.6f, 0f));
        emitter.setGravity(new Vector3f(0f, -0.4f, 0f));
        emitter.setDrag(0.6f);
        emitter.setWind(new Vector3f(0.5f, 0f, 0f));
        emitter.setTurbulence(2.2f, 0.7f, 0.3f);
        emitter.setSizeOverLife(ParticleCurve.linear(0.25f, 1.3f));
        emitter.setColorOverLife(new ParticleGradient(new float[]{0f, 0.12f, 0.5f, 1f},
                new ColorRGBA(0.8f, 0.8f, 0.8f, 0f), new ColorRGBA(0.75f, 0.75f, 0.78f, 0.35f),
                new ColorRGBA(0.7f, 0.7f, 0.72f, 0.2f), new ColorRGBA(0.7f, 0.7f, 0.7f, 0f)));
        emitter.setAdditive(0f);
        emitter.setLit(true);
        emitter.setPbrLighting(false); // the scene uses Lighting.j3md
        return emitter;
    }

    private GpuParticleEmitter createTrails() {
        GpuParticleEmitter emitter = new GpuParticleEmitter("trails", assetManager, 300);
        emitter.setLocalTranslation(0f, 0.3f, -5f);
        emitter.setShape(new EmitterSphereShape(new Vector3f(), 0.15f));
        emitter.setLifetime(3f, 4.5f);
        emitter.setParticlesPerSec(60f);
        emitter.setInitialVelocity(new Vector3f(0f, 8f, 0f));
        emitter.setVelocityVariation(0.45f);
        emitter.setGravity(new Vector3f(0f, 5f, 0f));
        emitter.setTurbulence(5f, 0.6f, 0.2f);
        emitter.setCollisionEnabled(true);
        emitter.setCollisionResponse(0.05f, 0.6f, 0.1f, 0f);
        emitter.setSizeOverLife(ParticleCurve.constant(0.045f));
        emitter.setColorOverLife(ParticleGradient.of(new ColorRGBA(0.5f, 1.3f, 2.2f, 0.9f),
                new ColorRGBA(1.2f, 0.4f, 1.8f, 0.9f)));
        emitter.setTrail(0.7f, 24);
        return emitter;
    }

    @Override
    public void simpleUpdate(float tpf) {
        float time = timer.getTimeInSeconds();
        sparks.setLocalTranslation(FastMath.sin(time) * 0.7f, 0.1f, 0f);
    }
}
