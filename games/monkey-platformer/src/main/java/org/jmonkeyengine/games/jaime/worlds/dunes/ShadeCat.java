package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A cat made of shadow. It rises out of a shadow that falls on its place, hunts Jaime for as far as the shade reaches,
 * and waits at the edge of the light. Take its shadow away, and it dissolves. A cushion puts it to sleep for good.
 */
final class ShadeCat extends Entity {

    private enum Mood { HIDDEN, PROWL, HUNT, CROUCH, LEAP, REST, STRANDED, SQUASHED, ASLEEP }

    private static final float SIGHT = 9;
    private static final float[] TURNS = {0, .5f, -.5f, 1.1f, -1.1f, 1.7f, -1.7f};

    private final DunesRules rules;
    private final Vector3f home;
    private final Vector3f cushion;
    private final String group;
    private final Vector3f position;
    private final Vector3f previous = new Vector3f();
    private final Vector3f goal = new Vector3f();
    private ShadowScreen screen;
    private Mood mood = Mood.HIDDEN;
    private float time;
    private float facing;
    private float hop;
    private float lit;
    private float speed;
    private boolean paid;
    private final CatView view;

    ShadeCat(DunesRules rules, Session session, Level.Marker m) {
        this.rules = rules;
        home = m.position();
        position = home.clone();
        previous.set(home);
        facing = m.yaw();
        group = m.text("group", null);
        cushion = group == null ? null : new Vector3f(m.number("x", 0), m.number("y", 0), m.number("z", 0)).addLocal(home);
        if (group != null) {
            session.getQuests().add(group, false);
        }
        view = new CatView(rules.getProps());
        node.attachChild(view.getNode());
        if (cushion != null) {
            Node bed = rules.getProps().load("Cushion");
            bed.setLocalTranslation(cushion);
            session.getScene().attachChild(bed);
        }
        node.setCullHint(Spatial.CullHint.Always);
    }

    private void set(Mood next) {
        mood = next;
        time = 0;
    }

    private boolean shaded(float x, float z) {
        Vector3f p = new Vector3f(x, position.y, z);
        return screen.isShaded(screen.x(p), screen.y(p));
    }

    @Override
    public void step(Session session, float dt) {
        if (screen == null) {
            for (ShadowScreen s : rules.getScreens()) {
                if (s.getNormal().y > .9f && s.isInFrame(home) && Math.abs(s.height(home)) < 1) {
                    screen = s;
                }
            }
            if (screen == null) {
                throw new IllegalStateException("No lake or floor for the shade cat at " + home);
            }
        }
        previous.set(position);
        time += dt;
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        float dx = p.x - position.x;
        float dz = p.z - position.z;
        float distance = FastMath.sqrt(dx * dx + dz * dz);
        speed = 0;
        switch (mood) {
            case HIDDEN -> {
                if (!shaded(home.x, home.z)) {
                    time = 0;
                } else if (time > .7f && p.distance(home) > 3) {
                    position.set(home);
                    previous.set(home);
                    goal.set(home);
                    set(Mood.PROWL);
                    session.getSounds().pitch(Sounds.Id.CRAB, position, .6f);
                }
                return;
            }
            case STRANDED -> {
                if (time > 1.1f) {
                    vanish(session);
                }
                return;
            }
            case SQUASHED -> {
                if (time > .35f) {
                    vanish(session);
                }
                return;
            }
            case ASLEEP -> {
                return;
            }
            default -> {
            }
        }
        if (shaded(position.x, position.z)) {
            lit = 0;
        } else {
            lit += dt;
            scramble(dt);
            if (lit > .55f) {
                set(Mood.STRANDED);
                session.getSounds().pitch(Sounds.Id.HURT, position, 1.6f);
            }
            hop = 0;
            return;
        }
        if (cushion != null && position.distance(cushion) < .9f && shaded(cushion.x, cushion.z)) {
            position.set(cushion);
            set(Mood.ASLEEP);
            session.getQuests().advance(group, 0);
            rules.open(session, group, cushion);
            return;
        }
        // it only cares about what is in its own shade or close to it
        boolean sees = distance < SIGHT && Math.abs(p.y - position.y) < 3 && session.isPlaying();
        switch (mood) {
            case PROWL -> {
                if (sees) {
                    set(Mood.HUNT);
                    session.getSounds().pitch(Sounds.Id.CRAB, position, .8f);
                } else {
                    walk(goal.x, goal.z, 1.5f, dt);
                    if (time > 3) {
                        float a = session.random() * FastMath.TWO_PI;
                        goal.set(position.x + FastMath.sin(a) * 3, position.y, position.z + FastMath.cos(a) * 3);
                        time = 0;
                    }
                }
            }
            case HUNT -> {
                walk(p.x, p.z, 4.6f, dt);
                if (!sees) {
                    set(Mood.PROWL);
                } else if (distance < 2.9f && p.y - position.y < 1.4f) {
                    set(Mood.CROUCH);
                }
            }
            case CROUCH -> {
                turn(dx, dz, 9, dt);
                if (time > .38f) {
                    set(Mood.LEAP);
                }
            }
            case LEAP -> {
                float reach = 7.2f * dt;
                float x = position.x + FastMath.sin(facing) * reach;
                float z = position.z + FastMath.cos(facing) * reach;
                if (shaded(x, z)) {                            // it never leaps into the light
                    position.x = x;
                    position.z = z;
                }
                if (time > .42f) {
                    set(Mood.REST);
                }
            }
            case REST -> {
                if (time > .9f) {
                    set(Mood.HUNT);
                }
            }
            default -> {
            }
        }
        hop = mood == Mood.LEAP ? FastMath.sin(time / .42f * FastMath.PI) * .55f : 0;
        touch(session, player, p, distance);
    }

    private void touch(Session session, PlayerBody player, Vector3f p, float distance) {
        float up = p.y - position.y - hop;
        if (distance > .95f || up < -1.2f || up > .85f || !session.isPlaying()) {
            return;
        }
        if (player.isAttacking() || player.getVelocity().y < -1 && up > .3f) {
            if (player.getVelocity().y < -1) {
                player.bounce(session.isJumpHeld());
            }
            set(Mood.SQUASHED);
            session.getSounds().play(Sounds.Id.BONK, position);
        } else if (mood == Mood.LEAP || distance < .6f) {
            if (player.hurt(position)) {
                set(Mood.REST);
            }
        }
    }

    /** Runs back into a shadow that is moving away. It has no hold on it, so a quick turn of the sun leaves it behind. */
    private void scramble(float dt) {
        for (float r = .1f; r < 1.6f; r += .15f) {
            for (int i = 0; i < 12; i++) {
                float sin = FastMath.sin(i * FastMath.TWO_PI / 12);
                float cos = FastMath.cos(i * FastMath.TWO_PI / 12);
                if (shaded(position.x + sin * r, position.z + cos * r)) {
                    turn(sin, cos, 12, dt);
                    speed = Math.min(3.4f, r / dt);
                    position.x += sin * speed * dt;
                    position.z += cos * speed * dt;
                    return;
                }
            }
        }
    }

    /** Goes towards a place, around the light if there is a way. */
    private void walk(float x, float z, float pace, float dt) {
        float dx = x - position.x;
        float dz = z - position.z;
        if (dx * dx + dz * dz < .04f) {
            return;
        }
        float straight = FastMath.atan2(dx, dz);
        for (float t : TURNS) {
            float sin = FastMath.sin(straight + t);
            float cos = FastMath.cos(straight + t);
            if (shaded(position.x + sin * .45f, position.z + cos * .45f)) {
                turn(sin, cos, 8, dt);
                float step = pace * dt * (t == 0 ? 1 : .6f);
                if (shaded(position.x + sin * step, position.z + cos * step)) {
                    position.x += sin * step;
                    position.z += cos * step;
                    speed = pace;
                }
                return;
            }
        }
        turn(dx, dz, 8, dt);
    }

    private void turn(float x, float z, float rate, float dt) {
        float diff = FastMath.normalize(FastMath.atan2(x, z) - facing, -FastMath.PI, FastMath.PI);
        facing += FastMath.clamp(diff, -rate * dt, rate * dt);
    }

    private void vanish(Session session) {
        session.getEffects().dust(position.add(0, .3f, 0), 16, 1.6f, Props.DUSK);
        if (!paid) {
            paid = true;
            session.dropMangoes(position.add(0, .5f, 0), 3);
        }
        hop = 0;
        if (cushion == null) {
            remove();
        } else {
            set(Mood.HIDDEN);                                  // the riddle needs it, so it comes back
            time = -3;
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setCullHint(mood == Mood.HIDDEN ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
        node.setLocalTranslation(new Vector3f().interpolateLocal(previous, position, alpha).addLocal(0, hop, 0));
        node.setLocalRotation(new Quaternion().fromAngleAxis(facing, Vector3f.UNIT_Y));
        float melt = switch (mood) {
            case STRANDED -> FastMath.clamp(time / 1.1f, 0, 1);
            case SQUASHED -> FastMath.clamp(time / .15f, 0, .9f);
            default -> 0;
        };
        view.show(speed, mood == Mood.CROUCH, mood == Mood.LEAP, mood == Mood.ASLEEP, melt, tpf);
    }
}
