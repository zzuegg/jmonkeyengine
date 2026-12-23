package monkeykart.view;

import com.jme3.asset.AssetManager;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.shape.Cylinder;
import monkeykart.race.Ability;
import monkeykart.race.Kart;

/** The lantern of one kart, and what its driver's ability looks like. */
final class AbilityView {

    private static final float WAVE_TIME = 0.7f;
    private static final float WAVE_REACH = 14f;

    private final Kart kart;
    private final Node lantern = new Node("Lantern");
    private final Material paper;
    private final Vector3f swing = new Vector3f();
    private final Vector3f swingSpeed = new Vector3f();
    private final Vector3f lastVelocity = new Vector3f();
    private Spatial rope;
    private Trail[] trails = {};
    private Spatial wave;
    private Material waveMaterial;
    private float waveAge = 10f;
    private float glow;
    private float time;

    /** @param chassis what the lantern hangs from */
    AbilityView(AssetManager assets, Models models, Kart kart, Node chassis, Node world) {
        this.kart = kart;
        Spatial model = models.load("Models/Items/Lantern.glb");
        paper = Models.own(model, "LanternPaper");
        lantern.attachChild(model);
        model.setLocalScale(0.85f);
        lantern.setLocalTranslation(0f, 0.94f, -1.34f);
        lantern.setShadowMode(ShadowMode.CastAndReceive);
        chassis.attachChild(lantern);

        if (kart.ability == Ability.TAIL_HOOK) {
            Mesh mesh = new Cylinder(2, 8, 0.06f, 1f, false);
            rope = new Geometry("Rope", mesh);
            rope.setMaterial(assets.loadMaterial("Materials/Rope.j3m"));
            rope.setShadowMode(ShadowMode.Cast);
            rope.setCullHint(CullHint.Always);
            world.attachChild(rope);
        }
        if (kart.ability == Ability.STRIPE_RUSH) {
            trails = new Trail[] {new Trail(assets.loadMaterial("Materials/Stripes.j3m"))};
        } else if (kart.ability == Ability.LANTERN_WINGS) {
            trails = new Trail[] {new Trail(assets.loadMaterial("Materials/WingTrail.j3m")),
                new Trail(assets.loadMaterial("Materials/WingTrail.j3m"))};
        }
        for (Trail trail : trails) {
            world.attachChild(trail.geometry());
        }
        if (kart.ability == Ability.CHEST_DRUM) {
            wave = models.load("Models/Items/Ring.glb");
            waveMaterial = Models.own(wave, "Wave");
            wave.setQueueBucket(Bucket.Transparent);
            wave.setShadowMode(ShadowMode.Off);
            wave.setCullHint(CullHint.Always);
            world.attachChild(wave);
        }
    }

    void start(Vector3f position) {
        if (wave != null) {
            waveAge = 0f;
            wave.setLocalTranslation(position.x, position.y + 0.15f, position.z);
        }
    }

    /**
     * @param position where the kart is drawn
     * @param rotation how it is turned
     * @param target where the kart at the other end of the rope is drawn, or null
     */
    void update(float tpf, Vector3f position, Quaternion rotation, Vector3f target) {
        time += tpf;
        updateLantern(tpf, rotation);
        if (rope != null) {
            boolean tied = kart.hooked != null && target != null;
            rope.setCullHint(tied ? CullHint.Inherit : CullHint.Always);
            if (tied) {
                Vector3f from = rotation.mult(new Vector3f(0f, 1.1f, 0.5f)).addLocal(position);
                Vector3f to = target.add(0f, 0.7f, 0f);
                Vector3f along = to.subtract(from);
                float length = along.length();
                rope.setLocalTranslation(from.add(to).multLocal(0.5f));
                rope.setLocalScale(1f, 1f, length);
                rope.setLocalRotation(new Quaternion().fromAxes(axes(along.divide(length))));
            }
        }
        boolean active = kart.abilityTime > 0f;
        if (trails.length == 1) {
            trails[0].update(rotation.mult(new Vector3f(0f, 0.12f, -0.9f)).addLocal(position),
                    rotation.mult(new Vector3f(0.75f, 0f, 0f)), active);
        } else if (trails.length == 2) {
            for (int i = 0; i < 2; i++) {
                float side = i == 0 ? 1.25f : -1.25f;
                trails[i].update(rotation.mult(new Vector3f(side, 1.1f, -0.5f)).addLocal(position),
                        rotation.mult(new Vector3f(0.07f, 0.03f, 0f)), active);
            }
        }
        if (wave != null && waveAge < WAVE_TIME) {
            waveAge += tpf;
            float t = Math.min(1f, waveAge / WAVE_TIME);
            float size = WAVE_REACH * (1f - (1f - t) * (1f - t));
            wave.setCullHint(t < 1f ? CullHint.Inherit : CullHint.Always);
            wave.setLocalScale(size, 1.5f + 5f * t, size);
            waveMaterial.setFloat("Strength", 1f - t);
        }
    }

    private static Vector3f[] axes(Vector3f forward) {
        Vector3f left = Vector3f.UNIT_Y.cross(forward).normalizeLocal();
        return new Vector3f[] {left, forward.cross(left), forward};
    }

    private void updateLantern(float tpf, Quaternion rotation) {
        // Hangs like a pendulum that the kart's acceleration pushes around.
        if (tpf > 0f) {
            Vector3f push = kart.velocity.subtract(lastVelocity).divideLocal(tpf);
            lastVelocity.set(kart.velocity);
            push.set(FastMath.clamp(push.x, -30f, 30f), 0f, FastMath.clamp(push.z, -30f, 30f));
            rotation.inverse().multLocal(push);
            swingSpeed.x += (push.z * 1.1f - swing.x * 90f - swingSpeed.x * 5f) * tpf;
            swingSpeed.z += (-push.x * 1.1f - swing.z * 90f - swingSpeed.z * 5f) * tpf;
            swing.addLocal(swingSpeed.x * tpf, 0f, swingSpeed.z * tpf);
            swing.x = FastMath.clamp(swing.x, -0.7f, 0.4f);
            swing.z = FastMath.clamp(swing.z, -0.8f, 0.8f);
        }
        lantern.setLocalRotation(new Quaternion().fromAngles(swing.x, 0f, swing.z));
        float wanted = kart.abilityTime > 0f ? 1.3f * kart.abilityTime / Math.max(0.1f, kart.ability.seconds)
                : kart.lantern >= 1f ? 1.05f + 0.25f * FastMath.sin(time * 7f) : 0.35f * kart.lantern;
        glow += (wanted - glow) * Math.min(1f, tpf * 8f);
        paper.setFloat("EmissiveIntensity", glow);
    }

    /** @return the colour of the smoke or light when the ability starts */
    static ColorRGBA color(Ability ability) {
        switch (ability) {
            case HAT_TRICK:
                return new ColorRGBA(0.55f, 0.12f, 0.9f, 1f);
            case SNATCH:
                return new ColorRGBA(0.55f, 0.9f, 0.15f, 1f);
            case NOSE_BALLOON:
                return new ColorRGBA(1f, 0.45f, 0.4f, 1f);
            case ACORN_COPTER:
                return new ColorRGBA(0.9f, 0.75f, 0.3f, 1f);
            default:
                return new ColorRGBA(1f, 0.6f, 0.15f, 1f);
        }
    }
}
