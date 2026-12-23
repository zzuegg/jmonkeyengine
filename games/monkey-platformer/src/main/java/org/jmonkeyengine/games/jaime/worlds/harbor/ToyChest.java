package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.World;

/**
 * A chest full of toys. Once enough lanterns are home something rattles in it, and light comes out. Jaime can jump in, and
 * lands in a world that no map shows.
 */
final class ToyChest extends Entity {

    private static final float NEAR = 2.3f;
    private static final float LEAP_TIME = .75f;
    private static final float LEAP_HEIGHT = 1.5f;
    private static final float SHUT_TIME = .45f;               // the lid falls behind him, and then he is gone
    private static final float AJAR = .28f;
    private static final float WIDE = 1.75f;
    private static final float RATTLE_EVERY = 2.8f;
    private static final float RATTLES = .7f;
    private static final Vector3f HINGE = new Vector3f(0, .72f, -.5f);
    private static final ColorRGBA GLITTER = new ColorRGBA(1, .8f, .35f, 1);

    private final World world;
    private final boolean exists;
    private final Vector3f at;
    private final Vector3f start = new Vector3f();
    private final Spatial lid;
    private final Material glow;
    private float lift;
    private float liftBefore;
    private float leap = -1;

    ToyChest(Session session, Level.Marker marker) {
        world = World.of(marker.text("world", World.TOY_BOX.getLevel()));
        exists = world.isAvailable(session.getAssets());
        at = marker.position().clone();
        lid = ((Node) marker.node()).getChild("Lid");
        glow = Dwelling.windows(marker.node());
    }

    @Override
    public void step(Session session, float dt) {
        liftBefore = lift;
        PlayerBody player = session.getPlayer();
        if (leap >= 0) {
            leap(session, dt);
            return;
        }
        boolean open = exists && session.isOpen(world);
        float distance = player.getPosition().distance(at);
        float wanted = !open ? 0 : distance < NEAR * 1.6f ? WIDE * .6f : AJAR;
        lift += (wanted - lift) * Math.min(1, 5 * dt);
        if (distance > NEAR || !session.isPlaying() || !player.isGrounded() || session.getRules().isCarrying()) {
            return;
        }
        if (open) {
            session.offer("Jump into the toy chest", () -> {
                leap = 0;
                start.set(session.getPlayer().getPosition());
                session.setIdle(true);
                session.getSounds().play(Sounds.Id.BIG_JUMP, start);
            });
        } else if (exists) {
            session.offer("The toy chest opens with " + session.getNeeded(world) + " lanterns", null);
        }
    }

    /** Carries him in a bow over the edge. He gets smaller on the way, so that he fits between the toys. */
    private void leap(Session session, float dt) {
        boolean flying = leap < LEAP_TIME;
        leap += dt;
        float share = Math.min(1, leap / LEAP_TIME);
        Vector3f p = new Vector3f().interpolateLocal(start, at.add(0, .3f, 0), share);
        p.y += LEAP_HEIGHT * 4 * share * (1 - share);
        PlayerBody player = session.getPlayer();
        player.place(p, FastMath.atan2(at.x - start.x, at.z - start.z));
        player.shrinkTo(1 - .75f * share * share);
        lift += ((flying ? WIDE : 0) - lift) * Math.min(1, (flying ? 9 : 14) * dt);
        if (flying && share == 1) {
            session.getSounds().play(Sounds.Id.BONK, at);
            session.getEffects().sparks(at.add(0, .9f, 0), 30, 4, GLITTER);
        }
        if (leap > LEAP_TIME + SHUT_TIME) {
            session.travel(world);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float t = session.getTime();
        float angle = FastMath.interpolateLinear(alpha, liftBefore, lift);
        float since = t % RATTLE_EVERY;
        if (leap < 0 && exists && session.isOpen(world) && since < RATTLES) {
            angle += .09f * Math.abs(FastMath.sin(since * 26)) * (1 - since / RATTLES);
        }
        Quaternion turn = new Quaternion().fromAngleAxis(-angle, Vector3f.UNIT_X);
        lid.setLocalRotation(turn);
        lid.setLocalTranslation(HINGE.subtract(turn.mult(HINGE)));
        Dwelling.shine(glow, Math.min(1, angle / AJAR), t);
    }
}
