package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A plate that only stone can press: an imp that stands on it when the fourth beat comes. It stays down for a few
 * bars. Once all plates of a group are down together, what they guard opens.
 *
 * <p>Marker "plate": "group", "order" (gives its note).
 */
final class Plate extends Entity implements Beating {

    private static final int HOLDS = 6 * Heart.BAR;
    private static final float RADIUS = 1.9f;
    private static final int[] SCALE = {0, 4, 7};

    private final Vector3f at;
    private final String group;
    private final int order;
    private final Glow glow;
    private int until;
    private float shown;

    Plate(Session session, Level.Marker marker) {
        at = marker.position().clone();
        group = marker.text("group", "plates");
        order = (int) marker.number("order", 1);
        session.getQuests().add(group, false);
        glow = new Glow(session.getAssets(), 1.75f);
        glow.geometry().setLocalTranslation(at.add(0, .03f, 0));
        node.attachChild(glow.geometry());
    }

    boolean isDown(Heart heart) {
        return heart.getBeat() < until;
    }

    @Override
    public void beat(Session session, Heart heart) {
        CalderaRules rules = (CalderaRules) session.getRules();
        if (!heart.isBeat() || heart.getBeat() % Heart.BAR != Heart.BAR - 1 || session.getQuests().isComplete(group)) {
            return;
        }
        for (Imp imp : rules.getImps()) {
            Vector3f p = imp.getPlace();
            if (!imp.isAway() && Math.abs(p.y - at.y) < .8f && FastMath.sqr(p.x - at.x) + FastMath.sqr(p.z - at.z) < RADIUS * RADIUS) {
                until = heart.getBeat() + HOLDS;
                session.getSounds().pitch(Sounds.Id.CHIME, at, .5f * (float) Math.pow(2, SCALE[(order - 1) % SCALE.length] / 12.0));
                session.getEffects().ring(at, 2, new ColorRGBA(1, .6f, .2f, .8f));
                rules.press(session, group);
                return;
            }
        }
    }

    Vector3f getPlace() {
        return at;
    }

    String getGroup() {
        return group;
    }

    @Override
    public void step(Session session, float dt) {
        // works with the heart
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        Heart heart = ((CalderaRules) session.getRules()).getHeart();
        boolean done = session.getQuests().isComplete(group);
        float left = (until - heart.getBeat()) / (float) HOLDS;
        float wanted = done ? 1 : Math.max(0, left);            // fades, so that one sees how long it lasts
        shown += (wanted - shown) * (1 - (float) Math.exp(-10 * tpf));
        glow.show(done ? Glow.RIGHT : Glow.EMBER, .15f + 2.2f * shown + .5f * heart.getSwell());
    }
}
