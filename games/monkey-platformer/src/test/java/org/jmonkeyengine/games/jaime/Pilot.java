package org.jmonkeyengine.games.jaime;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/** Starts at a glow flower and flies through rings like a careful player: it aims at the next one and flaps when it is slow. */
final class Pilot {

    private static final float GLOW_PER_RING = .25f;

    private final Level level;
    private final PlayerBody body;
    private final InputFrame in = new InputFrame();
    private float sinceFlap;

    Pilot(Level level, Vector3f flower) {
        this.level = level;
        body = new PlayerBody(level.getWorld(), level.getVines(), (event, strength) -> { });
        body.setSeaLevel(level.getSeaLevel());
        body.learn(Ability.LANTERN_WINGS);
        body.place(flower, 0);
        body.launch(17);
        for (int i = 0; i < 90 && body.getMove() != Move.WINGS; i++) {
            step();
        }
    }

    /** Flies to a ring and returns whether he went through it on his wings. */
    boolean flyThrough(Level.Marker ring) {
        Vector3f axis = ring.rotation().mult(Vector3f.UNIT_Z);
        float side = 0;
        for (int i = 0; i < 900 && body.getMove() == Move.WINGS; i++) {
            Vector3f d = body.getPosition().add(0, .5f, 0).subtractLocal(ring.position());
            float now = d.dot(axis);
            if (now * side < 0 && d.lengthSquared() - now * now < FastMath.sqr(ring.number("radius", 1.8f)) && now > side) {
                body.addGlow(GLOW_PER_RING);
                return true;
            }
            side = now;
            steer(d.negateLocal());
            step();
        }
        return false;
    }

    private void steer(Vector3f to) {
        in.clear();
        float turn = FastMath.normalize(FastMath.atan2(to.x, to.z) - body.getFacing(), -FastMath.PI, FastMath.PI);
        in.moveX = FastMath.clamp(-turn * 2.5f, -1, 1);
        float climb = FastMath.atan2(to.y, FastMath.sqrt(to.x * to.x + to.z * to.z));
        in.moveY = FastMath.clamp((-.09f - climb) / .9f, -1, 1);
        sinceFlap += Session.STEP;
        if (sinceFlap > .5f && body.getGlow() > .15f && body.getVelocity().length() < 11 && climb > -.12f) {
            in.jump = true;
            sinceFlap = 0;
        }
    }

    private void step() {
        level.step(Session.STEP);
        body.step(in, 0, Session.STEP);
    }

    @Override
    public String toString() {
        return body.getMove() + " " + body.getPosition() + " glow " + body.getGlow();
    }
}
