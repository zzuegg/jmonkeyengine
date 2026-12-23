package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Dome;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A drip jelly. It stings in the water and drifts towards who swims there. When the water turns, it stays behind and
 * falls; on dry ground it is only a wobbling cushion that throws him high.
 */
final class Jelly extends Drifter {

    private static final float SIZE = .55f;
    private static final float SPEED = 1.1f;
    private static final float SIGHT = 7;

    private final Vector3f home;
    private final Geometry bell;
    private float time;
    private float squash;

    Jelly(Session session, Level.Marker m) {
        super(m.position(), .4f, .8f, false);
        home = m.position().clone();
        time = home.x + home.z;
        bell = new Geometry("Jelly", new Dome(Vector3f.ZERO, 12, 20, SIZE));
        Material pink = new Material(session.getAssets(), "Common/MatDefs/Misc/Unshaded.j3md");
        pink.setColor("Color", new ColorRGBA(1, .35f, .7f, .8f));
        pink.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        bell.setMaterial(pink);
        bell.setQueueBucket(Bucket.Transparent);
        node.attachChild(bell);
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
                session.getSounds().pitch(Sounds.Id.BONK, position, 1.6f);
            }
        } else if (distance < .9f && !player.isSafe()) {
            player.hurt(position);
            session.getEffects().sparks(position, 14, 4, new ColorRGBA(1, .5f, .9f, 1));
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(shown(alpha));
        Vector3f up = pool == null ? Vector3f.UNIT_Y : pool.getOut();
        Quaternion wanted = new Quaternion().fromAngleAxis(FastMath.acos(FastMath.clamp(up.y, -1, 1)),
                Math.abs(up.y) > .9f ? Vector3f.UNIT_X : Vector3f.UNIT_Y.cross(up).normalizeLocal());
        node.getLocalRotation().slerp(wanted, Math.min(1, 6 * tpf));
        node.setLocalRotation(node.getLocalRotation());
        float pulse = pool == null ? -.35f - squash : .15f * FastMath.sin(time * 3);
        bell.setLocalTranslation(0, pool == null ? -.35f : 0, 0);
        bell.setLocalScale(1 - pulse * .5f, 1 + pulse, 1 - pulse * .5f);
    }
}
