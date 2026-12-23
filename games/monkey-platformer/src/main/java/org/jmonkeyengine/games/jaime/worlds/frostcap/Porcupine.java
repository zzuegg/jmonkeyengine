package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.shape.Box;
import com.jme3.scene.shape.Cylinder;
import com.jme3.scene.shape.Sphere;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Walker;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A porcupine with glowing quills. It is curious and trots after Jaime and his snowballs, and melts everything made of
 * snow or ice around it. A thrown snowball freezes it into a block of ice for a while, which can be climbed.
 *
 * <p>Marker "porcupine": "radius", how far it strays from home.
 */
final class Porcupine extends Entity {

    static final float WARMTH = 2.7f;

    private static final float HEAT = .28f;
    private static final float SIGHT = 11;
    private static final float SPEED = 2.6f;
    private static final float FROZEN = 9;
    private static final float BLOCK = .62f;                    // half its size

    private final FrostRules rules;
    private final Vector3f home;
    private final float range;
    private final Walker walker;
    private final Node looks = new Node("Porcupine");
    private final Geometry block;
    private final CollisionMesh solid;
    private float frozen;
    private float bite;

    Porcupine(Session session, FrostRules rules, Level.Marker m) {
        this.rules = rules;
        home = m.position().clone();
        range = m.number("radius", 10);
        walker = new Walker(home, .4f);
        walker.facing = m.yaw();
        looks.attachChild(at(Shapes.of(session, "Body", new Sphere(16, 20, .45f), new ColorRGBA(.30f, .14f, .10f, 1)), 0, .45f, 0));
        looks.attachChild(at(Shapes.of(session, "Nose", new Sphere(12, 14, .22f), new ColorRGBA(.62f, .40f, .28f, 1)), 0, .36f, .46f));
        for (int i = 0; i < 34; i++) {
            float a = i * 2.4f;
            float up = 1 - i / 34f * 1.1f;
            Vector3f d = new Vector3f(FastMath.cos(a) * FastMath.sqrt(1 - up * up), up, FastMath.sin(a) * FastMath.sqrt(1 - up * up) - .35f);
            d.normalizeLocal();
            Geometry quill = Shapes.of(session, "Quill", new Cylinder(2, 6, .035f, .005f, .5f, true, false), new ColorRGBA(1, .42f, .08f, 1));
            quill.getMaterial().setColor("Emissive", new ColorRGBA(2.2f, .55f, .08f, 1));
            quill.setLocalTranslation(d.mult(.6f).add(0, .45f, 0));
            quill.setLocalRotation(new Quaternion().lookAt(d, Vector3f.UNIT_X));
            looks.attachChild(quill);
        }
        node.attachChild(looks);
        block = Shapes.of(session, "Ice block", new Box(BLOCK, BLOCK, BLOCK), new ColorRGBA(.55f, .85f, 1, .55f));
        block.setLocalTranslation(0, BLOCK, 0);
        node.attachChild(block);
        node.updateGeometricState();
        solid = CollisionMesh.of(block, Matrix4f.IDENTITY);
        solid.setEnabled(false);
        rules.addBuilt(solid);
        session.getLevel().getWorld().add(solid);
        node.setLocalTranslation(home);
    }

    private static Geometry at(Geometry g, float x, float y, float z) {
        g.setLocalTranslation(x, y, z);
        return g;
    }

    boolean isFrozen() {
        return frozen > 0;
    }

    Vector3f getPlace() {
        return walker.position;
    }

    @Override
    public Vector3f getMiddle() {
        return walker.position.add(0, .45f, 0);
    }

    /** How fast snow melts at a place because of it. */
    float getHeat(Vector3f p) {
        float d = p.distance(walker.position);
        return isFrozen() || d > WARMTH + .5f ? 0 : HEAT * FastMath.clamp((WARMTH + .5f - d) / 1.2f, 0, 1);
    }

    @Override
    public void step(Session session, float dt) {
        bite -= dt;
        if (isFrozen()) {
            frozen -= dt;
            walker.previous.set(walker.position);
            if (!isFrozen()) {
                solid.setEnabled(false);
                session.getSounds().pitch(Sounds.Id.POUND_HIT, walker.position, 1.9f);
                session.getEffects().dust(getMiddle(), 14, 2.4f, new ColorRGBA(.7f, .92f, 1, .9f));
            }
            return;
        }
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        Vector3f goal = null;
        float best = SIGHT;
        if (Math.abs(p.y - walker.position.y) < 3 && p.distance(home) < range + 3 && session.isPlaying()) {
            goal = p;
            best = p.distance(walker.position);
        }
        for (Snowball b : rules.getBalls()) {                  // it likes snowballs even better than Jaime
            float d = b.getPosition().distance(walker.position) * .6f;
            if (b != rules.getHeld() && b.getPosition().distance(home) < range + 2 && d < best) {
                goal = b.getPosition();
                best = d;
            }
        }
        if (goal == null || walker.position.distance(home) > range && goal.distance(home) > walker.position.distance(home)) {
            goal = home;
        }
        float gx = goal.x - walker.position.x;
        float gz = goal.z - walker.position.z;
        float near = FastMath.sqrt(gx * gx + gz * gz);
        if (near > .3f) {
            walker.turn(gx, gz, 3.4f, dt);
        }
        walker.walk(session, bite > 0 || near < .5f ? 0 : SPEED, dt);
        for (Ice ice : rules.getIces()) {
            if (!ice.isRemoved() && ice.distance(getMiddle()) < WARMTH * .75f) {
                ice.warm(session, dt);
            }
        }
        Vector3f d = p.subtract(walker.position);
        if (session.isPlaying() && !player.isSafe() && d.x * d.x + d.z * d.z < .8f * .8f && d.y > -1 && d.y < 1.05f) {
            player.hurt(walker.position);
            session.getSounds().play(Sounds.Id.SIZZLE, walker.position, .6f, .1f);
            bite = 1;
        }
    }

    void touch(Session session, Snowball ball) {
        if (!isFrozen() && ball.isThrown() && ball.getVelocity().length() > 3 && getMiddle().distance(ball.getPosition()) < ball.getRadius() + .75f) {
            ball.burst(session);
            frozen = FROZEN;
            solid.moveTo(walker.position, new Quaternion().fromAngleAxis(walker.facing, Vector3f.UNIT_Y), 0);
            solid.setEnabled(true);
            session.getSounds().pitch(Sounds.Id.CHIME, walker.position, .6f);
            session.getSounds().play(Sounds.Id.SIZZLE, walker.position);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(new Vector3f().interpolateLocal(walker.previous, walker.position, alpha));
        float shiver = isFrozen() && frozen < 2 ? .05f * FastMath.sin(session.getTime() * 60) : 0;
        node.setLocalRotation(new Quaternion().fromAngleAxis(walker.facing + shiver, Vector3f.UNIT_Y));
        block.setCullHint(isFrozen() ? CullHint.Inherit : CullHint.Always);
        looks.setLocalTranslation(0, isFrozen() ? .1f : .05f * Math.abs(FastMath.sin(session.getTime() * 9)), 0);
        if (!isFrozen() && FastMath.nextRandomFloat() < tpf * 8) {
            session.getEffects().sparks(getMiddle(), 1, 1.4f, new ColorRGBA(1, .5f, .1f, .8f));
        }
    }
}
