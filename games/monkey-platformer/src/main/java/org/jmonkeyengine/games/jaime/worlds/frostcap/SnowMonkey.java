package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Sphere;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/** Two snowballs on top of each other come alive. The snow monkey throws Jaime up: the bigger he is, the higher. */
final class SnowMonkey extends Entity {

    /** The smallest ball that can be his body. */
    static final float BODY = .75f;

    private static final float FALLS_APART = .55f;
    private static final float LIFT_TIME = .55f;

    private final FrostRules rules;
    private final Snowball body;
    private final float headSize;
    private final float facing;
    private final Vector3f at;
    private final Node looks = new Node("Looks");
    private final Node armLeft = new Node("Arm");
    private final Node armRight = new Node("Arm");
    private float lifting = -1;
    private float age;
    private float arms;

    SnowMonkey(Session session, FrostRules rules, Snowball body, Snowball head) {
        this.rules = rules;
        this.body = body;
        PlayerBody player = session.getPlayer();
        at = body.getPosition().clone();
        headSize = Math.max(.38f, head.getRadius());
        Vector3f to = player.getPosition().subtract(at);
        facing = FastMath.atan2(to.x, to.z);                    // he looks at whoever made him
        body.stick(at);
        head.discard(session);
        ColorRGBA snow = new ColorRGBA(.93f, .96f, 1, 1);
        ColorRGBA dark = new ColorRGBA(.12f, .1f, .12f, 1);
        ColorRGBA face = new ColorRGBA(.72f, .80f, .90f, 1);
        looks.attachChild(part(session, headSize, snow, 0, 0, 0));
        looks.attachChild(part(session, headSize * .72f, face, 0, -.1f * headSize, headSize * .42f));
        for (int side = -1; side <= 1; side += 2) {
            looks.attachChild(part(session, headSize * .38f, snow, side * headSize * .95f, headSize * .15f, 0));
            looks.attachChild(part(session, headSize * .13f, dark, side * headSize * .33f, headSize * .18f, headSize * 1.0f));
        }
        for (Node arm : new Node[] {armLeft, armRight}) {
            for (int i = 0; i < 4; i++) {
                arm.attachChild(part(session, .17f + (i == 3 ? .08f : 0), snow, 0, .05f + i * .25f, 0));
            }
            node.attachChild(arm);
        }
        node.attachChild(looks);
        session.getSounds().play(Sounds.Id.CHECKPOINT, at);
        session.getEffects().sparks(at.add(0, body.getRadius(), 0), 30, 5, new ColorRGBA(.7f, .9f, 1, 1));
    }

    private static com.jme3.scene.Geometry part(Session session, float size, ColorRGBA color, float x, float y, float z) {
        com.jme3.scene.Geometry g = Shapes.of(session, "Snow", new Sphere(16, 20, size), color);
        g.setLocalTranslation(x, y, z);
        return g;
    }

    boolean isInReach(PlayerBody player) {
        Vector3f p = player.getPosition();
        float dx = p.x - at.x;
        float dz = p.z - at.z;
        return lifting < 0 && FastMath.sqrt(dx * dx + dz * dz) < body.getRadius() + 1.1f && Math.abs(p.y - at.y + body.getRadius()) < 1.2f;
    }

    void lift(Session session) {
        lifting = 0;
        session.setIdle(true);
        session.getSounds().pitch(Sounds.Id.SPIN, at, .7f);
    }

    /** How fast he throws. */
    float getForce() {
        return 14.5f + 6.5f * body.getRadius();
    }

    Snowball getBody() {
        return body;
    }

    @Override
    public void step(Session session, float dt) {
        age += dt;
        if (!body.isRemoved()) {
            float heat = rules.getHeat(at);
            if (heat > 0) {
                body.shrink(session, heat * dt);
                at.y -= heat * dt;
                body.moveStuck(at);
            }
        }
        if (body.isRemoved() || body.getRadius() < FALLS_APART) {
            if (!body.isRemoved()) {
                body.loosen(Vector3f.ZERO);
            }
            session.setIdle(false);
            session.getEffects().dust(at.add(0, body.getRadius(), 0), 14, 2, Snowball.POWDER);
            rules.forget(this);
            remove();
            return;
        }
        if (lifting >= 0) {
            PlayerBody player = session.getPlayer();
            Vector3f p = player.getPosition();
            Vector3f hands = at.add(0, body.getRadius() + headSize * 2 + .1f, 0);
            float before = lifting;
            lifting += dt;
            float k = Math.min(1, dt / Math.max(dt, LIFT_TIME - before));
            p.addLocal((hands.x - p.x) * k, (hands.y - p.y) * k, (hands.z - p.z) * k);
            player.getVelocity().set(0, 0, 0);
            if (lifting >= LIFT_TIME) {
                lifting = -1;
                session.setIdle(false);
                player.throwAt(new Vector3f(0, getForce(), 0));
                session.getEffects().dust(hands, 12, 3, Snowball.POWDER);
            }
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float grow = Math.min(1, age * 4);
        float pop = 1 + .25f * FastMath.sin(Math.min(age * 9, FastMath.PI)) * (1 - Math.min(1, age));
        node.setLocalTranslation(at);
        node.setLocalRotation(new Quaternion().fromAngleAxis(facing, Vector3f.UNIT_Y));
        float r = body.getRadius();
        looks.setLocalTranslation(0, r + headSize * .72f + .03f * FastMath.sin(age * 2.6f), 0);
        looks.setLocalScale(grow * pop);
        looks.setLocalRotation(new Quaternion().fromAngles(.06f * FastMath.sin(age * 1.7f), .22f * FastMath.sin(age * .9f), 0));
        arms += ((lifting >= 0 ? 1 : 0) - arms) * (1 - (float) Math.exp(-14 * tpf));
        float wave = 2.0f - 1.9f * arms + .2f * FastMath.sin(age * 5) * (1 - arms);
        armLeft.setLocalTranslation(r * .88f, r * .42f, 0);
        armRight.setLocalTranslation(-r * .88f, r * .42f, 0);
        armLeft.setLocalRotation(new Quaternion().fromAngles(0, 0, -wave));
        armRight.setLocalRotation(new Quaternion().fromAngles(0, 0, wave));
        armLeft.setLocalScale(grow);
        armRight.setLocalScale(grow);
    }
}
