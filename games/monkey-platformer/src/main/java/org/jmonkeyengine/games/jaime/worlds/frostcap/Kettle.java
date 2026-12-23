package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.effect.ParticleEmitter;
import com.jme3.effect.ParticleMesh;
import com.jme3.effect.shapes.EmitterBoxShape;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendEquationAlpha;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.CenterQuad;
import com.jme3.texture.Texture;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Boiling water. It scalds Jaime, but a snowball floats on it for as long as there is something left of it.
 *
 * <p>Marker "kettle" at the surface: its size "x" and "z", "deep", and the "heat" that melts a ball. The level leaves
 * the water to the game, so that the surface always fits the rule.
 */
final class Kettle extends Entity {

    private final Vector3f at;
    private final float x;
    private final float z;
    private final float deep;
    private final float heat;
    private final boolean round;
    private float bubbles;

    Kettle(Session session, Level.Marker m) {
        at = m.position().clone();
        x = m.number("x", 10) / 2;
        z = m.number("z", 10) / 2;
        deep = m.number("deep", 3);
        heat = m.number("heat", .095f);
        round = m.number("round", 0) != 0;
        Geometry surface = new Geometry("Boiling water", new CenterQuad(2 * x, 2 * z));
        surface.rotate(-FastMath.HALF_PI, 0, 0);
        Material water = new Material(session.getAssets(), "MatDefs/Frost/Spring.j3md");
        Texture noise = session.getAssets().loadTexture("Textures/Caldera/LavaNoise.png");
        noise.setWrap(Texture.WrapMode.Repeat);
        noise.setMinFilter(Texture.MinFilter.Trilinear);
        water.setTexture("Noise", noise);
        water.setVector4("Area", new Vector4f(at.x, at.z, x, z));
        water.setBoolean("Round", round);
        water.setVector3("SunDirection", FrostRules.SUN);
        surface.setMaterial(water);
        surface.setQueueBucket(RenderQueue.Bucket.Transparent);
        surface.setShadowMode(RenderQueue.ShadowMode.Off);
        node.attachChild(surface);
        node.attachChild(steam(session));
        node.setLocalTranslation(at);
    }

    /** Slow clouds that drift over the water. */
    private ParticleEmitter steam(Session session) {
        int count = (int) FastMath.clamp(x * z * .22f, 8, 60);
        ParticleEmitter e = new ParticleEmitter("Steam", ParticleMesh.Type.Triangle, count);
        Material m = new Material(session.getAssets(), "Common/MatDefs/Misc/Particle.j3md");
        m.setTexture("Texture", session.getAssets().loadTexture("Effects/puff.png"));
        m.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        m.getAdditionalRenderState().setBlendEquationAlpha(BlendEquationAlpha.Max);
        e.setMaterial(m);
        e.setStartColor(new ColorRGBA(.80f, .88f, .96f, .20f));
        e.setEndColor(new ColorRGBA(.85f, .92f, 1, 0));
        e.setStartSize(1.1f);
        e.setEndSize(3.6f);
        e.setLowLife(3);
        e.setHighLife(6);
        e.setParticlesPerSec(count / 4.5f);
        e.setGravity(0, -.06f, 0);
        e.setRandomAngle(true);
        e.setRotateSpeed(.2f);
        e.setShape(new EmitterBoxShape(new Vector3f(-x + 1, .1f, -z + 1), new Vector3f(x - 1, .5f, z - 1)));
        e.getParticleInfluencer().setInitialVelocity(new Vector3f(.4f, .5f, .15f));
        e.getParticleInfluencer().setVelocityVariation(.3f);
        e.setShadowMode(RenderQueue.ShadowMode.Off);
        return e;
    }

    Vector3f getPlace() {
        return at;
    }

    float getSurface() {
        return at.y;
    }

    float getHeat() {
        return heat;
    }

    boolean covers(Vector3f p) {
        float dx = (p.x - at.x) / x;
        float dz = (p.z - at.z) / z;
        boolean inside = round ? dx * dx + dz * dz <= 1 : Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
        return inside && p.y > at.y - deep && p.y < at.y + 4;
    }

    @Override
    public void step(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        if (session.isPlaying() && covers(player.getPosition()) && player.getPosition().y < at.y - .1f) {
            ((FrostRules) session.getRules()).scald(session, at.y);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        bubbles += tpf * Math.min(14, x * z * .12f);
        while (bubbles > 1) {
            bubbles--;
            float px = (FastMath.nextRandomFloat() * 2 - 1) * x;
            float pz = (FastMath.nextRandomFloat() * 2 - 1) * z;
            if (!round || px * px / x / x + pz * pz / z / z < 1) {
                session.getEffects().dust(at.add(px, 0, pz), 1, .8f, new ColorRGBA(1, 1, 1, .3f));
            }
        }
    }
}
