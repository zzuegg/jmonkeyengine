package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/**
 * All mirrors show Jaime, but one of them shows him as he was a moment ago. He has to find and hit it three times,
 * and each time it is less late. A wrong one starts the riddle again.
 */
final class HallOfMirrors {

    private static final int[] LATE = {90, 45, 24};

    private final List<Mirror> mirrors = new ArrayList<>();
    private int round;
    private int odd = -1;
    private float rest;

    void add(Mirror mirror) {
        mirrors.add(mirror);
    }

    void run(Session session, CarnivalRules rules, float dt) {
        if (mirrors.isEmpty() || round == LATE.length) {
            return;
        }
        if (odd < 0) {
            choose(session);
        }
        rest -= dt;
        PlayerBody jaime = session.getPlayer();
        if (rest > 0 || !jaime.isAttacking()) {
            return;
        }
        for (Mirror m : mirrors) {
            if (m.isWithinReach(jaime.getPosition())) {
                hit(session, rules, m);
                return;
            }
        }
    }

    private void hit(Session session, CarnivalRules rules, Mirror m) {
        rest = .7f;
        Vector3f at = m.getFoot().add(0, 1, 0);
        if (m != mirrors.get(odd)) {
            round = 0;
            session.getSounds().play(Sounds.Id.BONK, at);
            session.getPlayer().throwAt(m.getInto().mult(-6).setY(6));
        } else {
            round++;
            session.getSounds().pitch(Sounds.Id.CHIME, at, .8f + .25f * round);
            session.getEffects().sparks(at.subtract(m.getInto().mult(.2f)), 30, 4, new ColorRGBA(.7f, .9f, 1, 1));
            if (round == LATE.length) {
                m.setLate(0);
                rules.signalForGood("mirrors");
                return;
            }
        }
        choose(session);
    }

    private void choose(Session session) {
        int next = (int) (session.random() * mirrors.size()) % mirrors.size();
        odd = next == odd ? (next + 1) % mirrors.size() : next;
        for (int i = 0; i < mirrors.size(); i++) {
            mirrors.get(i).setLate(i == odd ? LATE[round] : 0);
        }
    }

    void show(Tape tape, float alpha) {
        if (tape.size() > 0) {
            for (Mirror m : mirrors) {
                m.reflect(tape, alpha);
            }
        }
    }

    List<Mirror> getMirrors() {
        return mirrors;
    }
}
