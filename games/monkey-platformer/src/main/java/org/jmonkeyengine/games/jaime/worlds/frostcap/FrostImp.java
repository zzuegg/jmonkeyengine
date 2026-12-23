package org.jmonkeyengine.games.jaime.worlds.frostcap;

import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Puppet;
import org.jmonkeyengine.games.jaime.entity.Walker;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A frost imp. It rolls a snowball of its own at Jaime. A bigger ball swallows that one, and the imp with it: then it
 * sticks out of the ball and goes round until the ball has melted or is broken. The tail whip works, too.
 *
 * <p>Marker "imp": "radius", how far it strays, "sight", how far it sees, "ball", how big its balls get, "group" for a quest that counts swallowed
 * imps, and "again" if a new one comes after a while.
 */
final class FrostImp extends Entity {

    private enum State { WAIT, SCOOP, PUSH, DIZZY, ROLLED, AWAY }

    private static final float SIGHT = 13;
    private static final float SPEED = 4.6f;
    private static final float RETURNS = 9;

    private final FrostRules rules;
    private final Vector3f home;
    private final float range;
    private final float most;
    private final float sight;
    private final String group;
    private final boolean again;
    private final Puppet puppet;
    private Walker walker;
    private State state = State.WAIT;
    private float stateTime;
    private Snowball ball;
    private Snowball prison;
    private float heading;
    private float wait;
    private boolean counted;

    FrostImp(Session session, FrostRules rules, Level.Marker m) {
        this.rules = rules;
        home = m.position().clone();
        range = m.number("radius", 9);
        most = m.number("ball", .75f);
        sight = m.number("sight", SIGHT);
        group = m.text("group", null);
        again = m.number("again", 0) != 0;
        walker = new Walker(home, .27f);
        walker.facing = m.yaw();
        puppet = new Puppet(session.getAssets(), session.getCamera(), "FrostImp");
        node.attachChild(puppet.getModel());
        node.setLocalTranslation(home);
        if (group != null) {
            session.getQuests().add(group, false);
        }
    }

    private void set(State next) {
        state = next;
        stateTime = 0;
    }

    boolean isFree() {
        return state != State.ROLLED && state != State.AWAY;
    }

    Snowball getBall() {
        return ball;
    }

    Vector3f getPlace() {
        return walker.position;
    }

    @Override
    public Vector3f getMiddle() {
        return walker.position.add(0, .45f, 0);
    }

    @Override
    public void step(Session session, float dt) {
        stateTime += dt;
        wait -= dt;
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        if (state == State.AWAY) {
            if (stateTime > RETURNS && p.distance(home) > 5) {
                walker = new Walker(home, .27f);
                set(State.WAIT);
            }
            return;
        }
        if (state == State.ROLLED) {
            walker.position.set(prison.getPosition());
            walker.previous.set(prison.getPosition());
            return;
        }
        if (ball != null && (ball.isRemoved() || ball.isRidden() || ball.getState() != Snowball.State.FREE)) {
            drop();
            set(State.DIZZY);
        }
        float x = p.x - walker.position.x;
        float z = p.z - walker.position.z;
        float distance = FastMath.sqrt(x * x + z * z);
        boolean sees = distance < sight && Math.abs(p.y - walker.position.y) < 3 && p.distance(home) < range + 6 && session.isPlaying();
        switch (state) {
            case WAIT -> {
                float hx = home.x - walker.position.x;
                float hz = home.z - walker.position.z;
                boolean back = hx * hx + hz * hz > 1 && !sees;
                walker.turn(back ? hx : sees ? x : FastMath.sin(session.getTime() * .3f), back ? hz : sees ? z : 1, 6, dt);
                walker.walk(session, back ? 2 : 0, dt);
                if (sees && wait <= 0) {
                    set(State.SCOOP);
                }
            }
            case SCOOP -> {
                walker.turn(x, z, 8, dt);
                walker.walk(session, 0, dt);
                if (stateTime > .9f) {
                    Vector3f to = walker.position.add(FastMath.sin(walker.facing) * .8f, .42f, FastMath.cos(walker.facing) * .8f);
                    ball = rules.addBall(session, to, .4f);
                    ball.setOwner(this);
                    session.add(ball);
                    session.getEffects().dust(to, 8, 1.4f, Snowball.POWDER);
                    session.getSounds().play(Sounds.Id.CRAB, walker.position, .7f, .1f);
                    heading = walker.facing;
                    set(State.PUSH);
                }
            }
            case PUSH -> push(session, sees, dt);
            default -> {
                walker.walk(session, 0, dt);
                if (stateTime > 2) {
                    set(State.WAIT);
                }
            }
        }
        fight(session, player, distance);
    }

    private void push(Session session, boolean sees, float dt) {
        Vector3f b = ball.getPosition();
        Vector3f p = session.getPlayer().getPosition();
        float bx = b.x - walker.position.x;
        float bz = b.z - walker.position.z;
        float reach = ball.getRadius() + .3f;
        float far = FastMath.sqrt(bx * bx + bz * bz);
        if (b.distance(home) > range + 3 || !sees && stateTime > 2 || stateTime > 9 || far > reach + 1.6f) {
            drop();
            wait = 1.2f;
            set(State.WAIT);
            return;
        }
        float want = FastMath.atan2(p.x - b.x, p.z - b.z);
        // heavy balls are hard to turn for it, too: that is how he can dodge them
        float most = 2.0f / (.5f + ball.getRadius()) * dt;
        heading += FastMath.clamp(FastMath.normalize(want - heading, -FastMath.PI, FastMath.PI), -most, most);
        float sin = FastMath.sin(heading);
        float cos = FastMath.cos(heading);
        Vector3f v = ball.getVelocity();
        float k = Math.min(1, 5 * dt);
        v.x += (sin * SPEED - v.x) * k;
        v.z += (cos * SPEED - v.z) * k;
        if (ball.getRadius() > this.most) {
            ball.setRadius(this.most);
        }
        // it runs behind its ball, around it if it has to
        float tx = b.x - sin * reach - walker.position.x;
        float tz = b.z - cos * reach - walker.position.z;
        float t = FastMath.sqrt(tx * tx + tz * tz);
        walker.facing = heading;
        walker.previous.set(walker.position);
        if (t > .02f) {
            walker.facing = FastMath.atan2(tx, tz);
            walker.walk(session, Math.min(7, t / dt), dt);
            walker.facing = heading;
        }
    }

    private void drop() {
        if (ball != null) {
            ball.abandon();
            ball = null;
        }
    }

    private void fight(Session session, PlayerBody player, float distance) {
        if (!session.isPlaying()) {
            return;
        }
        Vector3f p = player.getPosition();
        if (ball != null && !player.isSafe()) {
            Vector3f b = ball.getPosition();
            float gap = p.add(0, .5f, 0).distance(b) - ball.getRadius();
            if (gap < .42f && p.y < b.y + ball.getRadius() * .6f && ball.getVelocity().length() > 2) {
                player.hurt(b);
                Snowball hit = ball;
                drop();
                hit.burst(session);
                wait = 2;
                set(State.WAIT);
                return;
            }
        }
        float up = p.y - walker.position.y;
        if (distance < .95f && up > -.8f && up < 1.2f) {
            boolean above = up > .4f && player.getVelocity().y < 0;
            if (player.isAttacking() || above) {
                if (above) {
                    player.bounce(session.isJumpHeld());
                }
                beat(session);
            } else if (distance < .5f && !player.isSafe()) {
                player.hurt(walker.position);
            }
        }
    }

    /** A ball that is not its own came close. */
    void touch(Session session, Snowball other) {
        if (isRemoved() || !isFree() || other == ball || other.getState() != Snowball.State.FREE) {
            return;
        }
        float gap = getMiddle().distance(other.getPosition()) - other.getRadius();
        if (gap < .3f) {
            float speed = other.getVelocity().length();
            if (other.getRadius() > .7f && speed > 1.5f) {
                drop();
                other.rollUp(session, this);
            } else if (other.isThrown() && speed > 5) {
                other.burst(session);
                drop();
                set(State.DIZZY);
            }
        }
    }

    /** It is inside of a ball now. */
    void rolledUp(Session session, Snowball in) {
        prison = in;
        ball = null;
        set(State.ROLLED);
        session.getSounds().pitch(Sounds.Id.CRAB, in.getPosition(), 1.3f);
        if (group != null && !counted) {
            counted = true;
            session.getQuests().advance(group, 0);
        }
    }

    /** A bigger ball swallowed the one that it is in. */
    void moveInto(Snowball in) {
        prison = in;
    }

    /** The ball around it is gone. */
    void shakeOff(Session session, Vector3f at) {
        walker.position.set(at);
        prison = null;
        beat(session);
    }

    @Override
    public boolean hit(Session session, Vector3f push) {
        if (!isFree()) {
            return false;
        }
        beat(session);
        return true;
    }

    private void beat(Session session) {
        drop();
        session.getSounds().play(Sounds.Id.CRAB, walker.position);
        session.getEffects().dust(getMiddle(), 16, 2.6f, Snowball.POWDER);
        session.dropMangoes(getMiddle(), 1);
        if (again || group != null && !counted) {
            set(State.AWAY);                                   // a riddle still needs it
        } else {
            remove();
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setCullHint(state == State.AWAY ? com.jme3.scene.Spatial.CullHint.Always : com.jme3.scene.Spatial.CullHint.Inherit);
        if (state == State.ROLLED) {
            puppet.play("Dizzy", .1f);
            prison.showStowaway(this, node);
            return;
        }
        node.setLocalTranslation(new Vector3f().interpolateLocal(walker.previous, walker.position, alpha));
        node.setLocalRotation(new Quaternion().fromAngleAxis(walker.facing, Vector3f.UNIT_Y));
        switch (state) {
            case SCOOP -> puppet.play("Curl", .1f);
            case PUSH -> puppet.play("Push", .12f);
            case DIZZY -> puppet.play("Dizzy", .1f);
            default -> puppet.play("Idle", .2f);
        }
    }
}
