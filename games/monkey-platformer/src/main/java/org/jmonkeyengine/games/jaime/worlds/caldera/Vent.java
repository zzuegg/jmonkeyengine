package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Hot air over the lava that carries wings, as long as the lava is hot. Marker "vent": "radius", "y" (how high it
 * reaches), "speed", "pattern" (default "1110", because the lava cools on the fourth beat).
 */
final class Vent extends Entity implements Beating {

    private final Vector3f at;
    private final float radius;
    private final float height;
    private final float speed;
    private final Pattern pattern;
    private final Jet air;
    private boolean blows;
    private float shown;

    Vent(Session session, Level.Marker marker) {
        at = marker.position().clone();
        radius = marker.number("radius", 4);
        height = marker.number("y", 20);
        speed = marker.number("speed", 13);
        pattern = new Pattern(marker.text("pattern", "1110"));
        air = new Jet(session.getAssets(), radius * .75f, radius, 5 / height, new ColorRGBA(.55f, .16f, .04f, 1),
                new ColorRGBA(1, .30f, .04f, 1)).glowing();
        node.attachChild(air.getNode());
        node.setLocalTranslation(at);
    }

    @Override
    public void beat(Session session, Heart heart) {
        blows = pattern.at(heart.getBeat()) > 0;
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        float dx = p.x - at.x;
        float dz = p.z - at.z;
        if (blows && dx * dx + dz * dz < radius * radius && p.y > at.y && p.y < at.y + height && !player.isGrounded()) {
            player.blow(Vector3f.UNIT_Y, speed);
        }
    }

    @Override
    public void step(Session session, float dt) {
        if (blows && session.random() < .35f && session.getPlayer().getPosition().distanceSquared(at) < 3600) {
            float a = session.random() * 6.283f;
            float r = radius * (float) Math.sqrt(session.random());
            Vector3f p = at.add(r * (float) Math.sin(a), session.random() * height * .8f, r * (float) Math.cos(a));
            session.getEffects().sparks(p, 1, 6, new ColorRGBA(1, .55f, .15f, 1));
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        shown += ((blows ? 1 : 0) - shown) * (1 - (float) Math.exp(-7 * tpf));
        air.show(height, 1, .22f * shown);
    }
}
