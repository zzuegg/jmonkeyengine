package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.bounding.BoundingBox;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Furniture that Jaime pushes along a line while he is big, and climbs while he is small. It can always be pushed
 * back, so nothing gets stuck. Extras: x and z, how far and where it goes; at, where on that way it starts, 0 to 1.
 */
final class Book extends Mover {

    private static final float SPEED = 1.7f;
    private static final float REACH = .42f;

    private final Vector3f start;
    private final Vector3f way;
    private final float length;
    private final Quaternion turn;
    private float at;
    private float speed;
    private float scrape;

    Book(Session session, Level.Marker m) {
        super(session, m.node());
        way = new Vector3f(m.number("x", 0), 0, m.number("z", 0));
        length = way.length();
        way.divideLocal(length);
        at = m.number("at", 0) * length;
        start = m.position().subtract(way.mult(at));
        turn = m.rotation().clone();
    }

    @Override
    void run(Session session, float dt) {
        float push = push(session);
        speed += FastMath.clamp(push * SPEED - speed, -14 * dt, 14 * dt);
        float before = at;
        at = FastMath.clamp(at + speed * dt, 0, length);
        boolean moved = Math.abs(at - before) > 1e-5f;
        if (!moved && speed != 0) {
            if (Math.abs(speed) > .5f) {
                session.getSounds().play(Sounds.Id.LAND, place());
            }
            speed = 0;
        }
        scrape -= dt;
        if (moved && scrape < 0) {
            scrape = .33f;
            session.getSounds().play(Sounds.Id.SKID, place(), .5f, .1f);
        }
        moveTo(start.add(way.mult(at)), turn, dt);
    }

    /** 1 if he pushes it along its way, -1 if he pushes it back. */
    private int push(Session session) {
        PlayerBody player = session.getPlayer();
        if (player.getSize() < 1 || !player.isGrounded() || player.getGround() == solid() || !session.isPlaying()) {
            return 0;
        }
        InputFrame in = session.getInput();
        float sin = FastMath.sin(session.getCameraYaw());
        float cos = FastMath.cos(session.getCameraYaw());
        float wish = (in.moveY * sin - in.moveX * cos) * way.x + (in.moveY * cos + in.moveX * sin) * way.z;
        if (Math.abs(wish) < .35f) {
            return 0;
        }
        // where he is, seen from the middle of the book
        BoundingBox box = solid().getBounds();
        Vector3f p = turn.inverse().mult(player.getPosition().subtract(place())).subtractLocal(box.getCenter());
        Vector3f half = box.getExtent(null);
        Vector3f dir = turn.inverse().mult(way);
        boolean alongX = Math.abs(dir.x) > Math.abs(dir.z);
        float along = (alongX ? p.x * Math.signum(dir.x) : p.z * Math.signum(dir.z));
        float across = Math.abs(alongX ? p.z : p.x) - (alongX ? half.z : half.x);
        float gap = Math.abs(along) - (alongX ? half.x : half.z);
        boolean behind = along * wish < 0;
        return behind && across < .1f && gap < REACH && gap > -.1f && p.y < half.y && p.y > -half.y - .3f ? (wish > 0 ? 1 : -1) : 0;
    }

    /** How far it was pushed, from 0 to 1. */
    float getWay() {
        return at / length;
    }
}
