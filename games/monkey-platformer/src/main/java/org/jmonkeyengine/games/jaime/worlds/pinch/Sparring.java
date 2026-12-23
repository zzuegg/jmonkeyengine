package org.jmonkeyengine.games.jaime.worlds.pinch;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Shell;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/** Plays the fight against Big Pinch with nothing but the buttons, for tests and films. */
final class Sparring {

    private final BigPinch pinch;
    private int step;
    private int jumpedAt = -99;
    private int pressedAt = -99;

    Sparring(BigPinch pinch) {
        this.pinch = pinch;
    }

    void play(Session session, InputFrame in) {
        step++;
        PlayerBody body = session.getPlayer();
        if (session.getPartner() != null) {
            in.interact = every(20);
            return;
        }
        in.jumpHeld = step - jumpedAt < 25;
        Vector3f p = body.getPosition();
        BigPinch.Act act = pinch.getAct();
        if (act == BigPinch.Act.WAIT) {
            go(session, in, pinch.getPosition().x, pinch.getPosition().z);
            return;
        }
        switch (pinch.getRound()) {
            case 1 -> collectAndBowl(session, in, body, p, act);
            case 2 -> baitAndClimb(session, in, body, p, act);
            case 3 -> tickle(session, in, body, p, act);
            default -> bowlTheBigOne(session, in, body, p);
        }
    }

    private void collectAndBowl(Session session, InputFrame in, PlayerBody body, Vector3f p, BigPinch.Act act) {
        Shell held = session.getHeldShell();
        Vector3f claw = pinch.getTarget();
        if (held == null) {
            Shell near = null;
            for (Entity e : session.getEntities()) {
                if (e instanceof Shell s && !s.isSliding() && s.getPosition().length() < 16 && (near == null || s.getPosition().distance(p) < near.getPosition().distance(p))) {
                    near = s;
                }
            }
            if (near == null || act == BigPinch.Act.AIM || act == BigPinch.Act.SLAM) {
                dodge(session, in, p, claw, act);
            } else {
                go(session, in, near.getPosition().x, near.getPosition().z);
                in.interact = near.isInReach(body) && every(10);
                if (p.y > near.getPosition().y + .3f && near.getPosition().subtract(p).setY(0).length() < .6f) {
                    go(session, in, 0, 0);                     // he stands on it
                }
            }
            hopOverShells(session, in, p);
        } else if (act == BigPinch.Act.STUCK) {
            Vector3f d = pinch.getPosition().subtract(p).setY(0);
            float off = FastMath.normalize(FastMath.atan2(d.x, d.z) - body.getFacing(), -FastMath.PI, FastMath.PI);
            go(session, in, pinch.getPosition().x, pinch.getPosition().z);
            in.attack = Math.abs(off) < .15f && every(15);
        } else {
            dodge(session, in, p, claw, act);
            hopOverShells(session, in, p);
        }
    }

    /** Waits at some distance, and leaves the place that the claw is over. */
    private void dodge(Session session, InputFrame in, Vector3f p, Vector3f claw, BigPinch.Act act) {
        Vector3f from = pinch.getPosition();
        Vector3f d = p.subtract(from).setY(0);
        if (act == BigPinch.Act.SLAM || act == BigPinch.Act.AIM && d.length() < BigPinch.SLAM_REACH + 1.2f) {
            Vector3f away = p.subtract(claw).setY(0);
            if (away.length() < .3f) {
                away.set(d.z, 0, -d.x);
            }
            away.normalizeLocal().multLocal(4);
            go(session, in, p.x + away.x, p.z + away.z);
        } else {
            circle(session, in, p, 8);
        }
    }

    /** Walks around the middle of the beach. */
    private void circle(Session session, InputFrame in, Vector3f p, float radius) {
        float a = FastMath.atan2(p.x, p.z) + .4f;
        go(session, in, FastMath.sin(a) * radius, FastMath.cos(a) * radius);
    }

    private void hopOverShells(Session session, InputFrame in, Vector3f p) {
        for (Entity e : session.getEntities()) {
            if (e instanceof Shell s && s.isSliding()) {
                Vector3f d = p.subtract(s.getPosition()).setY(0);
                if (d.length() < 2.6f && d.dot(s.getVelocity()) > 0) {
                    jump(session, in);
                }
            }
        }
    }

    private void baitAndClimb(Session session, InputFrame in, PlayerBody body, Vector3f p, BigPinch.Act act) {
        Vector3f him = pinch.getPosition();
        if (act == BigPinch.Act.DIZZY) {
            go(session, in, him.x, him.z);
            float d = p.subtract(him).setY(0).length();
            boolean above = p.y > him.y + 2;
            if (d < 4.6f && !above) {
                climb(session, in, body);
            } else if (above && d < 1.2f) {
                if (body.isGrounded()) {
                    jump(session, in);
                } else if (step - jumpedAt > 14 && step - pressedAt > 40) {
                    in.crouch = true;
                    pressedAt = step;
                }
            }
            return;
        }
        // stands so that a rock is between him and the crab
        Level.Marker rock = null;
        float best = Float.MAX_VALUE;
        for (Level.Marker r : pinch.getRocks()) {
            float d = r.position().distance(p) + (r.position().distance(him) < 5 ? 30 : 0);
            if (d < best) {
                best = d;
                rock = r;
            }
        }
        Vector3f behind = rock.position().subtract(him).setY(0).normalizeLocal().multLocal(2.2f).addLocal(rock.position());
        go(session, in, behind.x, behind.z);
        hopOverShells(session, in, p);
    }

    /** A backflip is high enough to get onto his shell. */
    private void climb(Session session, InputFrame in, PlayerBody body) {
        if (body.isGrounded() && step - jumpedAt > 45) {
            jumpedAt = step;
        }
        int since = step - jumpedAt;
        if (since < 12) {
            in.moveX = in.moveY = 0;
            in.crouchHeld = true;
            in.jump = since == 10;
        }
        in.jumpHeld = since >= 10;
    }

    private void tickle(Session session, InputFrame in, PlayerBody body, Vector3f p, BigPinch.Act act) {
        Vector3f him = pinch.getPosition();
        Vector3f d = p.subtract(him).setY(0);
        if (body.getSize() == 1) {
            body.wear(Ability.ACORN_COPTER);
            in.ability = d.length() > 7 && every(30);
            Vector3f away = d.normalize().multLocal(9).addLocal(him);
            go(session, in, away.x, away.z);
        } else if (act == BigPinch.Act.CROUCH || act == BigPinch.Act.HOP) {
            Vector3f away = d.add(.01f, 0, 0).normalizeLocal().multLocal(6).addLocal(him);
            go(session, in, away.x, away.z);
        } else {
            go(session, in, him.x, him.z);
            in.attack = d.length() < 1.2f && every(30);
        }
    }

    private void bowlTheBigOne(Session session, InputFrame in, PlayerBody body, Vector3f p) {
        if (body.getSize() < 1) {
            in.ability = every(30);
        }
        Vector3f shell = pinch.getShell();
        Vector3f way = pinch.getPosition().subtract(shell).setY(0).normalizeLocal();
        Vector3f place = shell.subtract(way.mult(BigPinch.WIDE + .5f));
        Vector3f d = p.subtract(shell).setY(0);
        if (d.normalize().dot(way) > -.8f) {
            // around the shell, not through it
            Vector3f side = new Vector3f(way.z, 0, -way.x).multLocal(BigPinch.WIDE + 1.2f);
            if (side.dot(d) < 0) {
                side.negateLocal();
            }
            place = d.dot(way) > 0 ? shell.add(side) : place;
        } else {
            in.attack = d.length() < BigPinch.WIDE + 1 && every(30);
        }
        if (step % 300 > 270) {
            in.attack = every(20);                             // a rock may be in the way
        }
        go(session, in, place.x, place.z);
    }

    /** Runs somewhere, and around the rock that is in the way. */
    private void go(Session session, InputFrame in, float x, float z) {
        Vector3f p = session.getPlayer().getPosition();
        Vector3f way = new Vector3f(x - p.x, 0, z - p.z);
        float distance = way.length();
        way.normalizeLocal();
        for (Level.Marker rock : pinch.getRocks()) {
            Vector3f d = rock.position().subtract(p).setY(0);
            float along = d.dot(way);
            float across = d.x * way.z - d.z * way.x;
            float room = rock.number("radius", 1) + .9f;
            if (along > 0 && along < Math.min(distance, 4) && Math.abs(across) < room) {
                float side = across > 0 ? -1 : 1;
                Script.steer(session, in, rock.position().x + way.z * side * (room + .4f), rock.position().z - way.x * side * (room + .4f), 1);
                return;
            }
        }
        Script.steer(session, in, x, z, 1);
    }

    private void jump(Session session, InputFrame in) {
        if (session.getPlayer().isGrounded() && step - jumpedAt > 30) {
            in.jump = in.jumpHeld = true;
            jumpedAt = step;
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
