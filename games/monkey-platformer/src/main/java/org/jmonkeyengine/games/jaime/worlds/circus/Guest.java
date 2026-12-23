package org.jmonkeyengine.games.jaime.worlds.circus;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/** Goes along with the baron's tricks with nothing but the buttons, for tests and films. */
final class Guest {

    private final Baron baron;
    private final Vector3f before = new Vector3f();
    private int step;
    private int pressedAt = -99;
    private int jumpedAt = -99;

    Guest(Baron baron) {
        this.baron = baron;
    }

    void play(Session session, InputFrame in) {
        step++;
        PlayerBody body = session.getPlayer();
        Vector3f p = body.getPosition();
        Vector3f him = baron.getMiddle();
        in.jumpHeld = step - jumpedAt < 20;
        Vector3f front = baron.getHome().add(0, 0, baron.getRadius() * .45f);
        switch (baron.getAct()) {
            case GUESS -> {
                Vector3f hat = baron.getHiding();
                go(session, in, hat);
                in.attack = flat(p, hat) < Hat.WIDE + .9f && every(30);
            }
            case DIZZY -> {
                go(session, in, him);
                in.attack = flat(p, him) < 1.4f && every(30);
            }
            case THROW, FLEE -> {
                Hat way = baron.getWay();
                if (p.y > baron.getHome().y + 4) {              // out of the hat, above him
                    go(session, in, him);
                } else if (way != null && way.isThere() && (body.isGrounded() || step - jumpedAt < 90)) {
                    jumpInto(session, in, body, way);
                } else {
                    // around the middle, so that no hat hits
                    Vector3f out = p.subtract(baron.getHome()).setY(0);
                    go(session, in, p.add(new Vector3f(out.z, 0, -out.x).normalizeLocal().multLocal(3)).subtractLocal(out.mult(.15f)));
                }
            }
            case FALL, REEL -> {
                Vector3f moved = him.subtract(before).multLocal(33);          // where he will be when the pound arrives
                him = him.add(moved.setY(0));
                Vector3f to = him.clone();
                for (Vector3f ball : baron.getDangers()) {
                    Vector3f d = p.add(0, .6f, 0).subtractLocal(ball);
                    if (d.length() < 2.6f) {
                        to.addLocal(d.setY(0).addLocal(.05f, 0, 0).normalizeLocal().multLocal(5));
                    }
                }
                go(session, in, to);
                in.jumpHeld = p.y < him.y + 4;
                in.crouch = baron.getAct() == Baron.Act.FALL && flat(p, him) < .9f && p.y > him.y + 2.5f && every(40);
            }
            default -> go(session, in, front);
        }
        before.set(baron.getMiddle());
    }

    private void jumpInto(Session session, InputFrame in, PlayerBody body, Hat hat) {
        Vector3f p = body.getPosition();
        float far = flat(p, hat.getMiddle());
        if (body.isGrounded() && far > 3.2f && far < 4.2f && step - jumpedAt > 30) {
            in.jump = in.jumpHeld = true;
            jumpedAt = step;
        }
        if (body.isGrounded() && far < 3 && step - jumpedAt > 30) {
            go(session, in, p.add(p.subtract(hat.getMiddle()).setY(0)));   // takes a run
        } else {
            go(session, in, hat.getMiddle());
        }
    }

    private static float flat(Vector3f a, Vector3f b) {
        return a.subtract(b).setY(0).length();
    }

    private static void go(Session session, InputFrame in, Vector3f to) {
        Script.steer(session, in, to.x, to.z, 1);
    }

    private boolean every(int steps) {
        if (step - pressedAt < steps) {
            return false;
        }
        pressedAt = step;
        return true;
    }
}
