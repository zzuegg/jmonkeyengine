package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.anim.AnimComposer;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.shared.level.LevelLoader;

/** A clockwork Jaime that repeats twelve seconds of the real one, over and over. Only its head is solid, from above. */
final class WindUpDouble extends Entity implements Actor {

    /** From its feet to where somebody on its head stands. */
    static final float HEIGHT = 1.12f;
    private static final float HEAD = .42f;
    private static final float GUIDE = 1;
    private static final ColorRGBA PUFF = new ColorRGBA(1, .9f, .7f, .6f);

    private final Tape tape;
    private final CollisionMesh top = new CollisionMesh(disc(HEAD));
    private final Pose pose;
    private final Node key = new Node("Key");
    private int step = -1;
    private int rounds;
    private float size;

    /** @param color of its cloth, so that several doubles can be told apart */
    WindUpDouble(Session session, Tape tape, ColorRGBA color) {
        this.tape = tape;
        Node lean = new Node("Lean");
        Spatial model = session.getAssets().loadModel("Models/Monkey/Monkey.gltf");
        model.setShadowMode(ShadowMode.CastAndReceive);
        model.depthFirstTraversal(s -> {
            AnimComposer composer = s.getControl(AnimComposer.class);
            if (composer != null) {
                s.removeControl(composer);
            }
            if (s instanceof Geometry g) {
                g.setMaterial(clockwork(g.getMaterial(), color));
            }
        });
        lean.attachChild(model);
        node.attachChild(lean);
        pose = new Pose(node);
        key.attachChild(new LevelLoader(session.getAssets()).loadModel("Models/Carnival/Key.gltf"));
        key.setLocalTranslation(0, .50f, -.14f);
        key.setLocalScale(.8f);
        lean.attachChild(key);
        session.getLevel().getWorld().add(top);
    }

    static Material clockwork(Material like, ColorRGBA cloth) {
        Material m = like.clone();
        String name = String.valueOf(like.getName());
        switch (name) {
            case "Fur" -> metal(m, new ColorRGBA(.80f, .42f, .13f, 1), .38f);
            case "Skin" -> metal(m, new ColorRGBA(.95f, .72f, .42f, 1), .30f);
            case "Shorts", "Scarf" -> {
                m.clearParam("BaseColorMap");
                m.setColor("BaseColor", cloth);
                m.setFloat("Metallic", .2f);
                m.setFloat("Roughness", .3f);
            }
            default -> {
            }
        }
        return m;
    }

    private static void metal(Material m, ColorRGBA color, float roughness) {
        m.clearParam("BaseColorMap");
        m.setColor("BaseColor", color);
        m.setFloat("Metallic", .65f);
        m.setFloat("Roughness", roughness);
    }

    private static float[] disc(float r) {
        int sides = 8;
        float[] v = new float[sides * 9];
        for (int i = 0; i < sides; i++) {
            float a = FastMath.TWO_PI * i / sides;
            float b = FastMath.TWO_PI * (i + 1) / sides;
            v[i * 9 + 3] = FastMath.sin(a) * r;
            v[i * 9 + 5] = FastMath.cos(a) * r;
            v[i * 9 + 6] = FastMath.sin(b) * r;
            v[i * 9 + 8] = FastMath.cos(b) * r;
        }
        return v;
    }

    /** Goes on by one step. Runs before Jaime, who may stand on it. */
    void advance(Session session, float dt) {
        boolean again = step == Tape.LENGTH - 1;
        step = (step + 1) % Tape.LENGTH;
        Vector3f at = now().position().add(0, HEIGHT * now().size(), 0);
        if (step == 0) {
            top.moveTo(at, Quaternion.IDENTITY, 0);            // it jumps back to where it began and carries nobody there
        }
        if (again) {
            rounds++;
            session.getEffects().dust(now().position(), 8, 1, PUFF);
            session.getSounds().pitch(Sounds.Id.MENU, at, .7f);
        }
        top.moveTo(at, Quaternion.IDENTITY, dt);
        guide(session.getPlayer(), at, dt);
    }

    /** Heads are small. Whoever comes down on one is led to its middle. */
    private void guide(PlayerBody jaime, Vector3f at, float dt) {
        Vector3f p = jaime.getPosition();
        Vector3f v = jaime.getVelocity();
        float dx = at.x - p.x;
        float dz = at.z - p.z;
        float above = p.y - at.y;
        if (!jaime.getMove().isAirborne() || v.y > 0 || above < -.05f || above > 1.4f || dx * dx + dz * dz > GUIDE * GUIDE) {
            return;
        }
        float k = Math.min(1, 14 * dt);
        v.x += (now().velocity().x + dx * 8 - v.x) * k;
        v.z += (now().velocity().z + dz * 8 - v.z) * k;
    }

    @Override
    public void step(Session session, float dt) {
        // see advance
    }

    @Override
    public Moment now() {
        return tape.moment(Math.max(step, 0));
    }

    @Override
    public boolean isDouble() {
        return true;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        Moment a = tape.moment(Math.max(step - 1, 0));
        Moment b = now();
        node.setLocalTranslation(new Vector3f().interpolateLocal(a.position(), b.position(), alpha));
        float yaw = a.facing() + FastMath.normalize(b.facing() - a.facing(), -FastMath.PI, FastMath.PI) * alpha;
        node.setLocalRotation(new Quaternion().fromAngleAxis(yaw, Vector3f.UNIT_Y));
        float[] held = tape.pose(Math.max(step, 0));
        if (held != null) {
            pose.write(held);
        }
        // it springs up when it starts, and folds up at the end of its spring
        float time = step * Session.STEP;
        size = Math.min(1, Math.min((time + .05f) * 5, (Tape.SECONDS - time) * 5));
        node.setLocalScale(Math.max(size, .02f) * b.size());
        key.getChild(0).setLocalRotation(new Quaternion().fromAngleAxis(-time * 2.6f, Vector3f.UNIT_Z));
    }

    /** How often it has already done the same. */
    int getRounds() {
        return rounds;
    }

    void dismiss(Session session) {
        session.getLevel().getWorld().remove(top);
        session.getEffects().dust(now().position().add(0, .5f, 0), 10, 1.4f, PUFF);
        remove();
    }
}
