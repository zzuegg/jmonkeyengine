package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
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
        if (m.number("shown", 1) != 0) {
            Geometry surface = Shapes.of(session, "Boiling water", new Box(x, .02f, z), new ColorRGBA(.12f, .55f, .58f, .82f));
            node.attachChild(surface);
        }
        node.setLocalTranslation(at);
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
