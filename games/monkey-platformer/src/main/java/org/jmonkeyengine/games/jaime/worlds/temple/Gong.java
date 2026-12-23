package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.Arrays;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Turns the water of a hall when it is struck: by the tail, by a shell, or by the Chest Drum from further away.
 *
 * <p>Marker "gong", its middle: "pool", the sides "to" that it sends the water to, one after the other, such as
 * "north,down", the seconds after which the water comes "back" by itself, and the "delay" before it leaves, for halls
 * where Jaime should be in it.
 */
final class Gong extends Entity {

    private static final float REACH = 1.5f;
    private static final float DRUM_FACTOR = 2;

    private final Vector3f at;
    private final String poolName;
    private final Side[] sides;
    private final float back;
    private final float delay;
    private final Spatial disc;
    private final Quaternion swing = new Quaternion();
    private float struck = 9;
    private float returning = -1;
    private Side home;

    Gong(Session session, Level.Marker m) {
        at = m.position().clone();
        poolName = m.text("pool", "pool");
        sides = Arrays.stream(m.text("to", "up,down").split(",")).map(Side::of).toArray(Side[]::new);
        back = m.number("back", 0);
        delay = m.number("delay", 0);
        Node model = Looks.model(session, "Gong");
        disc = model.getChild("Disc");
        node.attachChild(model);
        node.setLocalTranslation(at);
        node.setLocalRotation(m.rotation());
    }

    @Override
    public void step(Session session, float dt) {
        struck += dt;
        PlayerBody player = session.getPlayer();
        if (player.isAttacking() && player.getPosition().add(0, .7f, 0).distance(at) < REACH) {
            strike(session);
        }
        if (returning > 0) {
            returning -= dt;
            if (returning <= 0) {
                pool(session).turn(session, home, 0);
            } else if (returning < 2 && returning % .5f < dt) {
                session.getSounds().pitch(Sounds.Id.MENU, at, 1.4f - returning * .2f);  // it warns before the water leaves
            }
        }
    }

    private Pool pool(Session session) {
        return ((TempleRules) session.getRules()).getPool(poolName);
    }

    private void strike(Session session) {
        if (struck < .6f) {
            return;
        }
        struck = 0;
        session.getSounds().pitch(Sounds.Id.CHIME, at, .25f);
        session.getSounds().pitch(Sounds.Id.CHIME, at, .375f);
        session.getEffects().sparks(at, 14, 3, new ColorRGBA(1, .8f, .35f, 1));
        Pool pool = pool(session);
        if (returning > 0) {
            return;
        }
        Side now = pool.getSide();
        int i = Arrays.asList(sides).indexOf(now);
        if (pool.turn(session, sides[(i + 1) % sides.length], delay) && back > 0) {
            home = now;
            returning = back + Math.max(Pool.WARNING, delay) + Pool.TURN;
        }
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        strike(session);
        return true;
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (from.distance(at) < radius * DRUM_FACTOR) {
            strike(session);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float angle = .5f * FastMath.sin(struck * 11) * (float) Math.exp(-1.6f * struck);
        disc.setLocalRotation(swing.fromAngleAxis(angle, Vector3f.UNIT_X));
    }
}
