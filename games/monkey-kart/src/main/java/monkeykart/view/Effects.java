package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.effect.ParticleEmitter;
import com.jme3.effect.ParticleMesh;
import com.jme3.effect.shapes.EmitterBoxShape;
import com.jme3.effect.shapes.EmitterSphereShape;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;

/** Makes the particle effects of the game. */
final class Effects {

    private final AssetManager assets;

    Effects(AssetManager assets) {
        this.assets = assets;
    }

    private ParticleEmitter emitter(String picture, int count, boolean glowing) {
        ParticleEmitter emitter = new ParticleEmitter(picture, ParticleMesh.Type.Triangle, count);
        Material material = new Material(assets, "Common/MatDefs/Misc/Particle.j3md");
        material.setTexture("Texture", assets.loadTexture("Textures/Effects/" + picture + ".png"));
        if (glowing) {
            Blending.glow(material);
        } else {
            Blending.cover(material);
        }
        emitter.setMaterial(material);
        emitter.setInWorldSpace(true);
        emitter.setParticlesPerSec(0f);
        emitter.setShadowMode(ShadowMode.Off);
        emitter.setRandomAngle(true);
        return emitter;
    }

    /** @return the brightest color of the same hue. Particles keep bytes, so more than 1 would start again at 0. */
    static ColorRGBA brightest(ColorRGBA color) {
        float most = Math.max(color.r, Math.max(color.g, color.b));
        ColorRGBA bright = color.mult(1f / Math.max(most, 0.01f));
        bright.a = color.a;
        return bright;
    }

    ParticleEmitter dust() {
        ParticleEmitter e = emitter("Smoke", 48, false);
        e.setShape(new EmitterBoxShape(new Vector3f(-0.6f, 0f, -0.2f), new Vector3f(0.6f, 0.1f, 0.2f)));
        e.setStartSize(0.18f);
        e.setEndSize(0.95f);
        e.setLowLife(0.35f);
        e.setHighLife(0.85f);
        e.setGravity(0f, -0.8f, 0f);
        e.getParticleInfluencer().setInitialVelocity(new Vector3f(0f, 1.2f, 0f));
        e.getParticleInfluencer().setVelocityVariation(0.7f);
        e.setRotateSpeed(1.1f);
        return e;
    }

    ParticleEmitter sparks() {
        ParticleEmitter e = emitter("Spark", 64, true);
        e.setShape(new EmitterBoxShape(new Vector3f(-0.62f, -0.05f, -0.1f), new Vector3f(0.62f, 0.05f, 0.1f)));
        e.setStartSize(0.11f);
        e.setEndSize(0.02f);
        e.setLowLife(0.15f);
        e.setHighLife(0.42f);
        e.setGravity(0f, 14f, 0f);
        e.getParticleInfluencer().setVelocityVariation(0.14f);
        return e;
    }

    ParticleEmitter flames() {
        ParticleEmitter e = emitter("Flame", 64, true);
        e.setShape(new EmitterBoxShape(new Vector3f(-0.3f, -0.04f, -0.04f), new Vector3f(0.3f, 0.04f, 0.04f)));
        e.setStartSize(0.17f);
        e.setEndSize(0.03f);
        e.setStartColor(new ColorRGBA(1f, 0.6f, 0.16f, 0.9f));
        e.setEndColor(new ColorRGBA(1f, 0.12f, 0.02f, 0f));
        e.setLowLife(0.12f);
        e.setHighLife(0.30f);
        e.setGravity(0f, 0f, 0f);
        e.getParticleInfluencer().setVelocityVariation(0.05f);
        return e;
    }

    ParticleEmitter stars() {
        ParticleEmitter e = emitter("Star", 14, false);
        e.setShape(new EmitterSphereShape(Vector3f.ZERO, 0.4f));
        e.setStartSize(0.24f);
        e.setEndSize(0.10f);
        e.setStartColor(new ColorRGBA(1f, 0.8f, 0.16f, 1f));
        e.setEndColor(new ColorRGBA(1f, 0.6f, 0.08f, 0f));
        e.setLowLife(0.6f);
        e.setHighLife(1.1f);
        e.setGravity(0f, 5f, 0f);
        e.getParticleInfluencer().setInitialVelocity(new Vector3f(0f, 4f, 0f));
        e.getParticleInfluencer().setVelocityVariation(0.8f);
        e.setRotateSpeed(3f);
        return e;
    }

    /** Fire and smoke behind something that falls. */
    ParticleEmitter trail() {
        ParticleEmitter e = emitter("Smoke", 60, false);
        e.setShape(new EmitterSphereShape(Vector3f.ZERO, 0.5f));
        e.setStartSize(0.7f);
        e.setEndSize(1.7f);
        e.setStartColor(new ColorRGBA(1f, 0.36f, 0.06f, 0.8f));
        e.setEndColor(new ColorRGBA(0.12f, 0.09f, 0.09f, 0f));
        e.setLowLife(0.4f);
        e.setHighLife(0.9f);
        e.setGravity(0f, -1f, 0f);
        e.getParticleInfluencer().setVelocityVariation(0.5f);
        return e;
    }

    /** One burst at a place, for things that break. */
    ParticleEmitter burst(ColorRGBA color) {
        ParticleEmitter e = emitter("Spark", 26, true);
        e.setShape(new EmitterSphereShape(Vector3f.ZERO, 0.3f));
        e.setStartSize(0.26f);
        e.setEndSize(0.03f);
        e.setStartColor(brightest(color));
        e.setEndColor(new ColorRGBA(color.r, color.g, color.b, 0f));
        e.setLowLife(0.25f);
        e.setHighLife(0.6f);
        e.setGravity(0f, 9f, 0f);
        e.getParticleInfluencer().setInitialVelocity(new Vector3f(0f, 4.5f, 0f));
        e.getParticleInfluencer().setVelocityVariation(1f);
        return e;
    }
}
