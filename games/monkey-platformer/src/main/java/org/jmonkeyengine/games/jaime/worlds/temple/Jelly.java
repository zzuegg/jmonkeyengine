package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A drip jelly. It stings in the water and drifts towards who swims there. When the water turns, it stays behind and
 * falls; on dry ground it is only a wobbling cushion that throws him high.
 */
final class Jelly extends Drifter {

    private static final float SPEED = 1.1f;
    private static final float SIGHT = 7;

    private final Vector3f home;
    private final Spatial bell;
    private final Spatial[] arms = new Spatial[8];
    private float time;
    private float squash;

    Jelly(Session session, Level.Marker m) {
        super(m.position(), .4f, .8f, false);
        home = m.position().clone();
        time = home.x + home.z;
        Node model = Looks.model(session, "Jelly");
        bell = model.getChild("Bell");
        for (int i = 0; i < arms.length; i++) {
            arms[i] = model.getChild("Arm" + i);
        }
        node.attachChild(model);
        node.setLocalTranslation(position);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition().add(0, PlayerBody.MIDDLE, 0);
        Vector3f way = p.subtract(position);
        boolean together = pool != null && player.getWater() == pool;
        if (!together || way.length() > SIGHT) {
            way.set(home).subtractLocal(position);
        }
        if (way.length() > .3f) {
            way.normalizeLocal().multLocal(SPEED * (.6f + .6f * Math.max(0, FastMath.sin(time * 3))));
        }
        drift(session, way, dt);
        squash *= 1 - 4 * dt;
        float distance = p.distance(position);
        if (!session.isPlaying() || distance > 1.3f) {
            return;
        }
        if (pool == null) {
            Vector3f feet = player.getPosition();
            if (player.getVelocity().y < -1 && feet.y > position.y - .3f && distance < 1.2f) {
                squash = .6f;
                player.throwAt(new Vector3f(player.getVelocity().x, 18.5f, player.getVelocity().z));
                session.getSounds().play(Sounds.Id.JELLY, position);
            }
        } else if (distance < .9f && !player.isSafe()) {
            player.hurt(position);
            session.getEffects().sparks(position, 14, 4, new ColorRGBA(1, .5f, .9f, 1));
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(shown(alpha));
        Vector3f up = pool == null ? Vector3f.UNIT_Y : pool.getOut(position);
        Quaternion wanted = Looks.upright(up);
        node.getLocalRotation().slerp(wanted, Math.min(1, 6 * tpf));
        node.setLocalRotation(node.getLocalRotation());
        float pulse = pool == null ? -.35f - squash : .15f * FastMath.sin(time * 3);
        bell.setLocalTranslation(0, pool == null ? -.35f : 0, 0);
        bell.setLocalScale(1 - pulse * .5f, 1 + pulse, 1 - pulse * .5f);
        for (int i = 0; i < arms.length; i++) {
            float beat = pool == null ? 1.35f : .22f + .28f * FastMath.sin(time * 3 - .9f);
            float a = i * FastMath.TWO_PI / arms.length;
            arms[i].setLocalRotation(new Quaternion().fromAngles(-FastMath.sin(a) * beat, 0, FastMath.cos(a) * beat));
        }
    }

    boolean isDry() {
        return pool == null;
    }
}
