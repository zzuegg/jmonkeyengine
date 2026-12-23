package org.jmonkeyengine.games.jaime.worlds.maestro;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/** Plays the duel with nothing but the buttons, for tests and films. */
final class Duet {

    /** A jump that ends in a pound starts so many steps earlier. */
    private static final int BEFORE_POUND = 16;

    private final Maestro maestro;
    private int step;
    private int jumpedAt = -99;
    private int pressedAt = -99;
    private boolean high;

    Duet(Maestro maestro) {
        this.maestro = maestro;
    }

    void play(Session session, InputFrame in) {
        step++;
        PlayerBody body = session.getPlayer();
        Vector3f p = body.getPosition();
        in.jumpHeld = step - jumpedAt < (high ? 24 : 3);
        int now = maestro.getMetronome().getStep() + 1;          // the maestro counts on before he listens
        switch (maestro.getAct()) {
            case WAIT, BOW, NOD -> go(session, in, maestro.getStage());
            case CALL, ANSWER -> answer(session, in, body, now);
            case INHALE -> {
                body.wear(Ability.CHEST_DRUM);
                in.ability = body.isGrounded() && every(40);
            }
            case RAGE, LEAP -> {
                Vector3f away = p.subtract(maestro.getPosition()).setY(0);
                Vector3f side = p.subtract(maestro.getStage()).setY(0);
                // runs around the middle, so that he never lands on him, and jumps over the ring
                Vector3f to = new Vector3f(side.z, 0, -side.x).addLocal(away.normalizeLocal().multLocal(2)).normalizeLocal().multLocal(3).addLocal(p);
                if (side.length() > maestro.getRadius() * .6f) {
                    to.subtractLocal(side.normalize().multLocal(3));
                }
                go(session, in, to);
                hopOverRing(in, body);
            }
            case OFF_BEAT -> {
                go(session, in, maestro.getPosition());
                hopOverRing(in, body);
                in.attack = p.distance(maestro.getPosition()) < 1.6f && every(20);
            }
            default -> { }
        }
    }

    private void answer(Session session, InputFrame in, PlayerBody body, int now) {
        Note note = maestro.getNotes().stream().filter(n -> n.result == Note.Result.OPEN).findFirst().orElse(null);
        if (note == null) {
            return;
        }
        go(session, in, note.place);
        int left = note.due - now;
        switch (note.kind) {
            case JUMP -> {
                if (left <= 0) {
                    jump(in, body, false);
                }
            }
            case POUND -> {
                if (left <= 0 && !body.isGrounded()) {
                    in.crouch = every(20);
                } else if (left <= BEFORE_POUND && left > 4) {
                    jump(in, body, true);
                }
            }
            case DRUM -> {
                body.wear(Ability.CHEST_DRUM);
                in.ability = left <= 0 && body.isGrounded() && every(20);
            }
        }
    }

    private void hopOverRing(InputFrame in, PlayerBody body) {
        float wave = maestro.getWave();
        float distance = body.getPosition().subtract(maestro.getWaveCenter()).setY(0).length();
        if (wave > 0 && distance > wave && distance - wave < 2.6f) {
            jump(in, body, true);
        }
    }

    private static void go(Session session, InputFrame in, Vector3f to) {
        Script.steer(session, in, to.x, to.z, 1);
    }

    private void jump(InputFrame in, PlayerBody body, boolean high) {
        if (body.isGrounded() && step - jumpedAt > 20) {
            in.jump = in.jumpHeld = true;
            jumpedAt = step;
            this.high = high;
        }
    }

    private boolean every(int steps) {
        if (step - pressedAt < steps) {
            return false;
        }
        pressedAt = step;
        return true;
    }
}
