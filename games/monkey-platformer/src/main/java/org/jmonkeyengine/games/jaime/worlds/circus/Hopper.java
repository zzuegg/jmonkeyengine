package org.jmonkeyengine.games.jaime.worlds.circus;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A small hat with a mind of its own: it hops after Jaime and wants to land on him. A whip or a drum turns it over. Then
 * it lies there with its spring up, and is the best place to jump from.
 */
final class Hopper extends Entity {

    private enum Mood { SIT, CROUCH, HOP, OVER }

    static final float SCALE = .34f;
    private static final float SIGHT = 8;
    private static final float CROUCH_TIME = .55f;
    private static final float HOP_TIME = .62f;
    private static final float HOP_HEIGHT = 1.7f;
    private static final float LONGEST = 3.2f;
    private static final float OVER_TIME = 7;
    private static final float SPRING = 17.5f;
    private static final ColorRGBA DUST = new ColorRGBA(.9f, .82f, .75f, .8f);
    private static final ColorRGBA STARS = new ColorRGBA(1, .8f, .5f, 1);

    private final Vector3f home;
    private final float range;
    private final Vector3f position;
    private final Vector3f previous;
    private final Vector3f start = new Vector3f();
    private final Vector3f target = new Vector3f();
    private Mood mood = Mood.SIT;
    private float time;
    private float over;                                        // 0 stands on its brim, 1 lies on its top

    Hopper(Session session, Level.Marker m) {
        home = m.position().clone();
        range = m.number("radius", 4);
        position = home.clone();
        previous = home.clone();
        node.attachChild(Hat.model(session.getAssets(), 4));
        node.setLocalTranslation(home);
    }

    private void set(Mood next) {
        mood = next;
        time = 0;
    }

    @Override
    public void step(Session session, float dt) {
        previous.set(position);
        time += dt;
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        float dx = p.x - position.x;
        float dz = p.z - position.z;
        float distance = FastMath.sqrt(dx * dx + dz * dz);
        boolean near = session.isPlaying() && distance < SIGHT && Math.abs(p.y - home.y) < 3;
        if (mood != Mood.OVER && player.isAttacking() && distance < 1.3f && Math.abs(p.y - position.y) < 1.4f) {
            turnOver(session);
        }
        switch (mood) {
            case SIT -> {
                if (near && time > .5f) {
                    set(Mood.CROUCH);
                }
            }
            case CROUCH -> {
                if (time > CROUCH_TIME) {
                    start.set(position);
                    target.set(near ? p : home).subtractLocal(position).setY(0);
                    if (target.length() > LONGEST) {
                        target.normalizeLocal().multLocal(LONGEST);
                    }
                    target.addLocal(position);
                    Vector3f out = target.subtract(home).setY(0);
                    if (out.length() > range) {                  // it never leaves its deck
                        target.set(out.normalizeLocal().multLocal(range)).addLocal(home);
                    }
                    target.y = home.y;
                    session.getSounds().pitch(Sounds.Id.SPIT, position, 1.5f);
                    set(Mood.HOP);
                }
            }
            case HOP -> {
                float t = Math.min(1, time / HOP_TIME);
                position.interpolateLocal(start, target, t);
                position.y = home.y + 4 * HOP_HEIGHT * t * (1 - t);
                if (t > .5f && distance < .8f && p.y - position.y < .4f && position.y - p.y < 1.1f && session.isPlaying()) {
                    player.hurt(position);
                }
                if (t == 1) {
                    session.getEffects().dust(position, 6, 1.5f, DUST);
                    set(Mood.SIT);
                }
            }
            case OVER -> {
                position.y = Math.max(home.y, position.y - 8 * dt);
                if (time > .2f && distance < .95f && player.getVelocity().y < -.5f && p.y - position.y < .9f && p.y > position.y - .3f && player.getMove() != Move.POUND_FALL) {
                    player.bounce(true);
                    player.getVelocity().y = SPRING;
                    session.getSounds().pitch(Sounds.Id.JELLY, position, 1.2f);
                    session.getEffects().sparks(position.add(0, .6f, 0), 10, 3, STARS);
                } else if (time > OVER_TIME) {
                    set(Mood.SIT);
                }
            }
        }
        over += FastMath.clamp((mood == Mood.OVER ? 1 : 0) - over, -5 * dt, 5 * dt);
    }

    private void turnOver(Session session) {
        set(Mood.OVER);
        session.getSounds().play(Sounds.Id.BONK, position, .7f, .1f);
        session.getEffects().sparks(position.add(0, .4f, 0), 14, 4, STARS);
        session.dropMangoes(position.add(0, .5f, 0), 1);
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (mood != Mood.OVER) {
            turnOver(session);
        }
        return true;
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        if (mood != Mood.OVER && from.distance(position) < radius) {
            turnOver(session);
        }
    }

    boolean isOver() {
        return mood == Mood.OVER;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float squash = mood == Mood.CROUCH ? .28f * FastMath.sin(FastMath.PI * Math.min(1, time / CROUCH_TIME)) : mood == Mood.SIT ? .10f * (float) Math.exp(-8 * time) : 0;
        float tall = SCALE * (1 - squash);
        node.setLocalScale(SCALE * (1 + squash * .5f), tall, SCALE * (1 + squash * .5f));
        Vector3f at = new Vector3f().interpolateLocal(previous, position, alpha);
        at.y += Hat.DEEP / 2 * tall + .3f * FastMath.sin(FastMath.PI * over);
        node.setLocalTranslation(at);
        node.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.PI * (1 - over), Vector3f.UNIT_X));
    }
}
