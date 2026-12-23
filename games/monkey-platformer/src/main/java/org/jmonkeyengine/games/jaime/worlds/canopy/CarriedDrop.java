package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A drop of dew that small Jaime carries on his head. It sloshes when his speed changes, and loses water when it leans
 * too far, when he runs, and when he lands hard. A new one gathers at the spring a moment after it is gone.
 */
final class CarriedDrop extends Entity {

    private static final float REFILL = 2;
    private static final float SWING = 9;                      // radians per second
    private static final float LEAN = .11f;                    // how far it may lean, in meters
    private static final float STEADY = 1.35f;                 // how fast he may walk
    private static final float LOST = .3f;                     // with less than that, nothing is left to carry

    private final Spatial body;
    private final Vector3f home;
    private final Vector3f parentOffset;
    private final Vector3f shown = new Vector3f();
    private final Vector3f speedBefore = new Vector3f();
    private boolean carried;
    private boolean wasGrounded;
    private float amount = 1;
    private float gone;
    private float leanX;
    private float leanZ;
    private float leanSpeedX;
    private float leanSpeedZ;
    private float drip;
    private float time;

    CarriedDrop(Level.Marker m) {
        body = m.node();
        home = m.position().clone();
        parentOffset = body.getWorldTranslation().subtract(body.getLocalTranslation());
        shown.set(home);
    }

    @Override
    public Vector3f getMiddle() {
        return home;
    }

    boolean isCarried() {
        return carried;
    }

    float getAmount() {
        return amount;
    }

    private void take(Session session) {
        carried = true;
        amount = 1;
        leanX = leanZ = leanSpeedX = leanSpeedZ = 0;
        speedBefore.set(session.getPlayer().getVelocity());
        wasGrounded = true;
        session.getSounds().pitch(Sounds.Id.SPLASH, home, 1.8f);
    }

    /** The drop is used up, or spilled. */
    void leave() {
        carried = false;
        gone = REFILL;
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        gone = Math.max(0, gone - dt);
        PlayerBody player = session.getPlayer();
        if (!carried) {
            amount = 1;
            if (player.isTiny() && gone == 0 && session.isPlaying() && player.getPosition().distance(home) < .5f) {
                session.offer("Carry the drop", () -> take(session));
            }
            return;
        }
        if (!player.isTiny() || !session.isPlaying() || player.isAttacking()) {
            spill(session);
            return;
        }
        Vector3f v = player.getVelocity();
        // his speed pushes the drop back, and it swings like a pendulum
        leanSpeedX += (-SWING * SWING * leanX - .5f * SWING * leanSpeedX) * dt - (v.x - speedBefore.x);
        leanSpeedZ += (-SWING * SWING * leanZ - .5f * SWING * leanSpeedZ) * dt - (v.z - speedBefore.z);
        leanX += leanSpeedX * dt;
        leanZ += leanSpeedZ * dt;
        float lost = Math.max(0, FastMath.sqrt(leanX * leanX + leanZ * leanZ) - LEAN) * 24 * dt;
        lost += player.isGrounded() && player.horizontalSpeed() > STEADY ? .22f * dt : 0;
        if (player.isGrounded() && !wasGrounded) {
            lost += Math.max(0, -speedBefore.y - 1.6f) * .25f;
        }
        wasGrounded = player.isGrounded();
        speedBefore.set(v);
        amount -= lost;
        drip -= dt;
        if (lost > .001f && drip < 0) {
            drip = .12f;
            session.getEffects().dust(player.getPosition().add(0, .3f, 0), 2, .7f, DewDrop.WATER);
            session.getSounds().play(Sounds.Id.SPLASH, player.getPosition(), .15f, .2f);
        }
        if (amount < LOST) {
            spill(session);
        }
    }

    private void spill(Session session) {
        session.getSounds().play(Sounds.Id.SPLASH, session.getPlayer().getPosition(), .5f, .1f);
        session.getEffects().dust(session.getPlayer().getPosition().add(0, .25f, 0), 12, 1.2f, DewDrop.WATER);
        leave();
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float size = FastMath.pow(amount, 1 / 3f);
        Quaternion turn = new Quaternion();
        if (carried) {
            Vector3f p = session.getView().getNode().getLocalTranslation();
            shown.set(p.x + leanX * .6f, p.y + .235f, p.z + leanZ * .6f);
            turn.fromAngles(FastMath.clamp(leanZ * 3, -.8f, .8f), 0, FastMath.clamp(-leanX * 3, -.8f, .8f));
        } else {
            float full = 1 - gone / REFILL;
            size = Math.max(.02f, full);
            shown.set(home);
        }
        float wobble = 1 + .05f * FastMath.sin(time * 7);
        body.setLocalTranslation(shown.subtract(parentOffset));
        body.setLocalRotation(turn);
        body.setLocalScale(size / FastMath.sqrt(wobble), size * wobble, size / FastMath.sqrt(wobble));
    }
}
