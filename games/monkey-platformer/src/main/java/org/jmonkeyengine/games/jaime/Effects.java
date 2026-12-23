package org.jmonkeyengine.games.jaime;

import com.jme3.asset.AssetManager;
import com.jme3.effect.ParticleEmitter;
import com.jme3.effect.ParticleMesh;
import com.jme3.effect.shapes.EmitterBoxShape;
import com.jme3.effect.shapes.EmitterSphereShape;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.material.RenderState.BlendFunc;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Quad;
import java.util.ArrayList;
import java.util.List;

/** Dust, sparks, splashes and flames. */
public final class Effects {

    private static final class Ring {
        final Node pivot = new Node("Ring");
        Geometry geometry;
        float age;
        float size;
        float life;
        ColorRGBA color;
    }

    private final AssetManager assets;
    private final Node node = new Node("Effects");
    private final ParticleEmitter dust;
    private final ParticleEmitter sparks;
    private final List<Ring> rings = new ArrayList<>();
    private float daylight = 1;
    private float scale = 1;

    public Effects(AssetManager assets) {
        this.assets = assets;
        dust = emitter("Effects/puff.png", false, 120);
        dust.setStartSize(.09f);
        dust.setEndSize(.30f);
        dust.setLowLife(.30f);
        dust.setHighLife(.60f);
        dust.setGravity(0, -.6f, 0);
        sparks = emitter("Effects/spark.png", true, 160);
        sparks.setStartSize(.20f);
        sparks.setEndSize(.02f);
        sparks.setLowLife(.35f);
        sparks.setHighLife(.75f);
        sparks.setGravity(0, 4, 0);
        node.attachChild(dust);
        node.attachChild(sparks);
    }

    /**
     * Lets a material add its light to the picture. Other than AlphaAdditive, this leaves the alpha channel of the picture as
     * it is, because the shadows read it and would leave dark spots.
     */
    public static void addLight(Material material) {
        RenderState state = material.getAdditionalRenderState();
        state.setBlendMode(BlendMode.Custom);
        state.setBlendEquation(RenderState.BlendEquation.Add);
        state.setBlendEquationAlpha(RenderState.BlendEquationAlpha.InheritColor);
        state.setCustomBlendFactors(BlendFunc.Src_Alpha, BlendFunc.One, BlendFunc.Zero, BlendFunc.One);
    }

    private ParticleEmitter emitter(String texture, boolean glows, int count) {
        ParticleEmitter e = new ParticleEmitter(texture, ParticleMesh.Type.Triangle, count);
        Material m = new Material(assets, "Common/MatDefs/Misc/Particle.j3md");
        m.setTexture("Texture", assets.loadTexture(texture));
        m.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        m.getAdditionalRenderState().setDepthWrite(false);
        if (glows) {
            addLight(m);
        }
        e.setMaterial(m);
        e.setParticlesPerSec(0);
        e.setRotateSpeed(1.2f);
        e.setInWorldSpace(true);
        e.setRandomAngle(true);
        e.setQueueBucket(RenderQueue.Bucket.Translucent);
        e.setShadowMode(RenderQueue.ShadowMode.Off);
        return e;
    }

    /**
     * Darkens dust for worlds at night. Sparks and flames shine by themselves.
     *
     * @param daylight 1 for day
     */
    public void setDaylight(float daylight) {
        this.daylight = daylight;
    }

    /** Makes dust, sparks and rings smaller, for things that are seen from close by. */
    public void setScale(float scale) {
        if (scale != this.scale) {
            this.scale = scale;
            dust.setStartSize(.09f * scale);
            dust.setEndSize(.30f * scale);
            sparks.setStartSize(.20f * scale);
            sparks.setEndSize(.02f * scale);
        }
    }

    public void dust(Vector3f at, int count, float speed, ColorRGBA color) {
        color = new ColorRGBA(color.r * daylight, color.g * daylight, color.b * daylight, color.a);
        // the pictures face the camera, so they need some room above the ground
        burst(dust, at.add(0, .16f * scale, 0), count, speed, .10f, color, new ColorRGBA(color.r, color.g, color.b, 0));
    }

    public void sparks(Vector3f at, int count, float speed, ColorRGBA color) {
        burst(sparks, at, count, speed, .15f, color, new ColorRGBA(color.r, color.g * .6f, color.b * .3f, 0));
    }

    private void burst(ParticleEmitter e, Vector3f at, int count, float speed, float radius, ColorRGBA from, ColorRGBA to) {
        // the emitter stays where it is, because its place in the world is only updated once per picture
        e.setShape(new EmitterSphereShape(at, radius * scale));
        e.setStartColor(from);
        e.setEndColor(to);
        e.getParticleInfluencer().setInitialVelocity(new Vector3f(0, speed * scale, 0));
        e.getParticleInfluencer().setVelocityVariation(.9f);
        e.emitParticles(count);
    }

    /** A flat ring that spreads quickly on the ground. */
    public void ring(Vector3f at, float size, ColorRGBA color) {
        ring(at, size, .45f, color);
    }

    /** @param life how many seconds it takes to spread and fade */
    public void ring(Vector3f at, float size, float life, ColorRGBA color) {
        Ring r = new Ring();
        r.geometry = new Geometry("Ring", new Quad(2, 2));
        r.geometry.setShadowMode(RenderQueue.ShadowMode.Off);              // or the whole square would throw one
        Material m = new Material(assets, "Common/MatDefs/Misc/Unshaded.j3md");
        m.setTexture("ColorMap", assets.loadTexture("Effects/ring.png"));
        m.setColor("Color", color.clone());
        m.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        m.getAdditionalRenderState().setDepthWrite(false);
        r.geometry.setMaterial(m);
        r.geometry.setQueueBucket(RenderQueue.Bucket.Translucent);
        r.geometry.setLocalTranslation(-1, -1, 0);
        r.pivot.attachChild(r.geometry);
        r.pivot.rotate(-FastMath.HALF_PI, 0, 0);
        r.pivot.setLocalTranslation(at.x, at.y + .05f * Math.max(.6f, scale), at.z);
        r.size = size * scale;
        r.life = life;
        r.color = color.clone();
        rings.add(r);
        node.attachChild(r.pivot);
    }

    /** A small fire that burns until it is removed. */
    public ParticleEmitter flame(Vector3f at, float size) {
        ParticleEmitter e = emitter("Effects/flame.png", true, 28);
        e.setParticlesPerSec(26);
        e.setStartSize(.17f * size);
        e.setEndSize(.05f * size);
        e.setLowLife(.45f);
        e.setHighLife(.8f);
        e.setStartColor(new ColorRGBA(1, .55f, .14f, .75f));
        e.setEndColor(new ColorRGBA(.9f, .12f, .02f, 0));
        e.setGravity(0, -1.2f, 0);
        e.setRandomAngle(false);
        e.setShape(new EmitterSphereShape(Vector3f.ZERO, .07f * size));
        e.getParticleInfluencer().setInitialVelocity(new Vector3f(0, .8f * size, 0));
        e.getParticleInfluencer().setVelocityVariation(.25f);
        e.setLocalTranslation(at);
        node.attachChild(e);
        return e;
    }

    /** Fine spray that hangs in the air where water falls into water. */
    public void mist(Vector3f at, float radius) {
        ParticleEmitter fog = emitter("Effects/puff.png", false, 80);
        fog.setParticlesPerSec(24);
        fog.setStartSize(.5f);
        fog.setEndSize(1.7f);
        fog.setLowLife(1.6f);
        fog.setHighLife(3.2f);
        fog.setRotateSpeed(.25f);
        fog.setStartColor(new ColorRGBA(.86f, .95f, 1, .42f));
        fog.setEndColor(new ColorRGBA(.85f, .95f, 1, 0));
        fog.setGravity(0, -.05f, 0);
        fog.setShape(new EmitterBoxShape(new Vector3f(-radius, 0, -radius * .5f), new Vector3f(radius, .3f, radius * .5f)));
        fog.getParticleInfluencer().setInitialVelocity(new Vector3f(0, .8f, 0));
        fog.getParticleInfluencer().setVelocityVariation(.45f);
        ParticleEmitter drops = emitter("Effects/puff.png", false, 90);
        drops.setParticlesPerSec(75);
        drops.setStartSize(.13f);
        drops.setEndSize(.05f);
        drops.setLowLife(.45f);
        drops.setHighLife(.95f);
        drops.setStartColor(new ColorRGBA(.92f, .98f, 1, .9f));
        drops.setEndColor(new ColorRGBA(.92f, .98f, 1, .3f));
        drops.setGravity(0, 8, 0);
        drops.setShape(new EmitterBoxShape(new Vector3f(-radius * .9f, 0, -.3f), new Vector3f(radius * .9f, .1f, .3f)));
        drops.getParticleInfluencer().setInitialVelocity(new Vector3f(0, 3.6f, 0));
        drops.getParticleInfluencer().setVelocityVariation(.4f);
        for (ParticleEmitter e : new ParticleEmitter[] {fog, drops}) {
            e.setLocalTranslation(at);
            node.attachChild(e);
        }
    }

    public void update(float tpf) {
        for (int i = rings.size() - 1; i >= 0; i--) {
            Ring r = rings.get(i);
            r.age += tpf;
            float t = r.age / r.life;
            if (t >= 1) {
                r.pivot.removeFromParent();
                rings.remove(i);
                continue;
            }
            r.pivot.setLocalScale(r.size * (1 - (1 - t) * (1 - t)));
            ColorRGBA color = r.color.clone();
            color.a *= 1 - t;
            r.geometry.getMaterial().setColor("Color", color);
        }
    }

    public Node getNode() {
        return node;
    }
}
