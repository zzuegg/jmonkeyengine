package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/** A school of curious silver fish. It follows whoever swims in its water, and travels when the water turns. */
final class School extends Drifter {

    private static final int COUNT = 14;
    private static final float SPEED = 4.2f;

    private final Spatial[] fish = new Spatial[COUNT];
    private final Vector3f[] places = new Vector3f[COUNT];
    private float time;

    School(Session session, Level.Marker m) {
        super(m.position(), .3f, .9f, true);
        for (int i = 0; i < COUNT; i++) {
            fish[i] = Looks.model(session, "SilverFish");
            places[i] = position.clone();
            node.attachChild(fish[i]);
        }
    }

    @Override
    public void step(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        Vector3f wish = null;
        if (pool != null && player.getWater() == pool) {
            wish = player.getPosition().add(0, PlayerBody.MIDDLE, 0).subtractLocal(position);
            float d = wish.length();
            wish.multLocal(d < 1.2f ? 0 : Math.min(SPEED, d * 1.5f) / d);
        }
        drift(session, wish, dt);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        time += tpf;
        Vector3f middle = shown(alpha);
        Vector3f up = pool == null ? Vector3f.UNIT_Y : pool.getOut(position);
        Vector3f a = Math.abs(up.y) > .5f ? Vector3f.UNIT_X : Vector3f.UNIT_Y;
        Vector3f b = up.cross(a);
        for (int i = 0; i < COUNT; i++) {
            float turn = time * (1.1f + .05f * (i % 5)) + i * 2.4f;
            float r = .5f + .11f * (i % 7);
            Vector3f to = middle.add(a.mult(FastMath.cos(turn) * r)).addLocal(b.mult(FastMath.sin(turn) * r))
                    .addLocal(up.mult(.25f * FastMath.sin(i * 1.7f + time)));
            Vector3f way = to.subtract(places[i]);
            places[i].addLocal(way.mult(1 - (float) Math.exp(-6 * tpf)));
            fish[i].setLocalTranslation(places[i]);
            if (way.lengthSquared() > 1e-5f && Math.abs(way.normalize().dot(up)) < .95f) {
                fish[i].setLocalRotation(new Quaternion().lookAt(way, up));
            }
        }
    }
}
