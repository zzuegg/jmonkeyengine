package org.jmonkeyengine.games.jaime.worlds.temple;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Sphere;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * An archerfish. It aims at the ground under Jaime's feet, and a moment later a column of water shoots up there. The
 * burst hurts, but the column stands for a while and carries whoever steps in to its top. Without water the fish lies
 * on its side and can be sent away with the tail.
 *
 * <p>Marker "archerfish": "radius" of its sight and the "height" of its columns.
 */
final class Archerfish extends Drifter {

    private static final float AIM = 1;
    private static final float REST = 1.6f;
    private static final float STANDS = 3.4f;
    private static final float SPEED = 2.4f;

    private final Vector3f home;
    private final float sight;
    private final float height;
    private final Vector3f mark = new Vector3f();
    private float aim = -REST;
    private float facing;
    private float time;

    Archerfish(Session session, Level.Marker m) {
        super(m.position(), .35f, .45f, false);
        home = m.position().clone();
        sight = m.number("radius", 13);
        height = m.number("height", 7);
        Geometry body = new Geometry("Archerfish", new Sphere(12, 16, .5f));
        body.setLocalScale(.45f, .75f, 1.2f);
        Material m2 = new Material(session.getAssets(), "Common/MatDefs/Light/PBRLighting.j3md");
        m2.setColor("BaseColor", new ColorRGBA(.95f, .8f, .1f, 1));
        m2.setFloat("Metallic", 0);
        m2.setFloat("Roughness", .4f);
        body.setMaterial(m2);
        body.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(body);
        node.setLocalTranslation(position);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        Vector3f way = home.subtract(position).addLocal(FastMath.sin(time * .7f) * 2, 0, FastMath.cos(time * .9f));
        if (way.length() > SPEED) {
            way.multLocal(SPEED / way.length());
        }
        drift(session, way, dt);
        if (pool == null) {
            aim = -REST;
            if (player.isAttacking() && p.add(0, .5f, 0).distance(position) < 1.5f) {
                session.getSounds().play(Sounds.Id.CRAB, position);
                session.getEffects().dust(position, 12, 2, new ColorRGBA(.85f, .95f, 1, .8f));
                session.dropMangoes(position, 3);
                remove();
            }
            return;
        }
        facing = FastMath.atan2(p.x - position.x, p.z - position.z);
        boolean seen = session.isPlaying() && p.distance(position) < sight && sees(session, p.add(0, .8f, 0));
        if (aim < 0) {
            aim = Math.min(0, aim + dt);
            if (aim == 0 && (!seen || !player.isGrounded())) {
                aim = -.01f;                                   // waits for him to stand still for a moment
            } else if (aim == 0) {
                mark.set(p);
                session.getSounds().pitch(Sounds.Id.SPIN, position, 1.5f);
            }
            return;
        }
        float old = aim;
        aim += dt;
        if ((int) (old * 6) != (int) (aim * 6)) {
            session.getEffects().ring(mark, 1.4f, new ColorRGBA(.6f, .9f, 1, 1));
            Vector3f spit = new Vector3f().interpolateLocal(position, mark, Math.min(1, aim / AIM));
            spit.y += 2.5f * FastMath.sin(Math.min(1, aim / AIM) * FastMath.PI);
            session.getEffects().dust(spit, 5, 1, new ColorRGBA(.7f, .9f, 1, .9f));
        }
        if (aim >= AIM) {
            session.add(new Column(session, mark, height, STANDS));
            session.getSounds().play(Sounds.Id.SPLASH, mark);
            aim = -REST - STANDS;
        }
    }

    private boolean sees(Session session, Vector3f there) {
        Vector3f way = there.subtract(position);
        float distance = way.length();
        return !session.getLevel().getWorld().ray(position, way.divideLocal(distance), distance - .3f, session.getHit());
    }

    boolean isAiming() {
        return aim > 0;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalTranslation(shown(alpha));
        float roll = pool == null ? FastMath.HALF_PI + .25f * FastMath.sin(time * 14) : 0;
        node.setLocalRotation(new Quaternion().fromAngles(0, facing, 0).multLocal(new Quaternion().fromAngles(0, 0, roll)));
    }
}
