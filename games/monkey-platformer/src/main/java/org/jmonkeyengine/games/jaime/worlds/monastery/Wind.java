package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/**
 * The idea of this world: the air remembers Jaime's flight for a while, as a ribbon of wind that goes the same way again.
 * It carries whatever gets into it, and Jaime too, once he has folded his wings.
 */
final class Wind {

    /** What the air does at a place. */
    static final class Flow {
        final Vector3f direction = new Vector3f();
        /** The middle of the ribbon next to the place. */
        final Vector3f middle = new Vector3f();
        Stroke stroke;
        /** Where along the stroke that is. */
        float s;
        float distance;
    }

    /** How fast it carries Jaime. */
    static final float SPEED = 12;
    private static final float TAILWIND = 16;
    private static final int STROKES = 3;
    private static final float SHORTEST = 5;                    // points; anything less was no flight
    private static final float CATCH = 2.2f;
    private static final float LOST = 3.4f;
    private static final float REST = .6f;                      // he does not feel what he has just painted
    private static final float LEAN = .9f;
    private static final float ALIGNED = .75f;

    private final List<Stroke> strokes = new ArrayList<>();
    private final Flow flow = new Flow();
    private final Vector3f middle = new Vector3f();
    private final Vector3f way = new Vector3f();
    private final Vector3f before = new Vector3f();
    private Stroke painting;
    private int painted;
    private float now;
    private Stroke riding;
    private float s;
    private float slow;

    void step(Session session, float dt) {
        now += dt;
        PlayerBody player = session.getPlayer();
        middle.set(player.getPosition()).addLocal(0, PlayerBody.MIDDLE * player.getSize(), 0);
        paint(player);
        strokes.removeIf(stroke -> !stroke.age(now));
        if (riding != null && !strokes.contains(riding)) {
            riding = null;
        }
        if (player.getMove() == Move.WINGS) {
            riding = null;
            // crossing a ribbon changes nothing, flying along it helps
            if (find(middle, CATCH, 1.5f, flow) && flow.direction.dot(way.set(player.getVelocity()).normalizeLocal()) > ALIGNED) {
                player.blow(flow.direction, TAILWIND);
            }
        } else {
            ride(session, player, dt);
        }
        before.set(middle);
    }

    private void paint(PlayerBody player) {
        if (player.getMove() == Move.WINGS) {
            if (painting == null) {
                painting = new Stroke(++painted);
                strokes.add(painting);
                if (strokes.size() > STROKES) {
                    strokes.get(strokes.size() - 1 - STROKES).hurry(now);
                }
            }
            painting.paint(middle, player.getVelocity(), now);
        } else if (painting != null) {
            painting.finish();
            if (painting.getPoints().size() < SHORTEST) {
                strokes.remove(painting);
            }
            painting = null;
        }
    }

    private void ride(Session session, PlayerBody player, float dt) {
        if (!player.canBeCarried()) {
            riding = null;
            return;
        }
        if (player.getMove() != Move.WIND || riding == null) {
            riding = null;
            if (!find(middle, CATCH, REST, flow) || flow.s > flow.stroke.getLast() - 3) {
                return;
            }
            riding = flow.stroke;
            s = flow.s;
            slow = 0;
            session.getSounds().play(Sounds.Id.GUST, middle);
        }
        s = Math.max(s, riding.nearest(middle, (int) s, (int) s + 6));
        riding.place(s, flow.middle);
        // held back for too long, for example by a door that was open before
        slow = middle.distance(before) < 2.5f * dt ? slow + dt : 0;
        if (s >= riding.getLast() - .05f || (int) s < riding.getFirst() || flow.middle.distance(middle) > LOST || slow > .7f) {
            riding = null;
            return;
        }
        riding.direction(s, flow.direction);
        lean(session, flow.direction, flow.middle);
        way.set(flow.middle).subtractLocal(middle).multLocal(4);
        if (way.length() > 7) {
            way.normalizeLocal().multLocal(7);
        }
        player.carry(way.addLocal(flow.direction.x * SPEED, flow.direction.y * SPEED, flow.direction.z * SPEED));
    }

    /** The stick moves him sideways within the ribbon. */
    private void lean(Session session, Vector3f direction, Vector3f place) {
        InputFrame in = session.getInput();
        float sin = FastMath.sin(session.getCameraYaw());
        float cos = FastMath.cos(session.getCameraYaw());
        float length = Math.max(.1f, FastMath.sqrt(direction.x * direction.x + direction.z * direction.z));
        float sideX = direction.z / length;
        float sideZ = -direction.x / length;
        float wish = ((in.moveY * sin - in.moveX * cos) * sideX + (in.moveY * cos + in.moveX * sin) * sideZ) * LEAN;
        place.addLocal(sideX * wish, 0, sideZ * wish);
    }

    /**
     * Finds the wind closest to a place.
     *
     * @param reach how far away it may be
     * @param rest how many seconds ago it has to be painted at least
     * @return false if there is none; then the flow has not changed
     */
    boolean find(Vector3f p, float reach, float rest, Flow out) {
        boolean found = false;
        float best = reach;
        for (Stroke stroke : strokes) {
            int last = stroke.getLast();
            while (last > 0 && now - stroke.getPoints().get(last).born < rest) {
                last--;
            }
            if (last <= stroke.getFirst()) {
                continue;
            }
            float at = stroke.nearest(p, stroke.getFirst(), last);
            stroke.place(at, way);
            float distance = way.distance(p);
            if (distance < best) {
                best = distance;
                found = true;
                out.stroke = stroke;
                out.s = at;
                out.distance = distance;
                out.middle.set(way);
            }
        }
        if (found) {
            out.stroke.direction(out.s, out.direction);
        }
        return found;
    }

    /** How often the wind goes around an upright axis, counted for the best stroke; whole turns are 1. */
    float turns(Vector3f center, float radius, float low, float high) {
        float best = 0;
        for (Stroke stroke : strokes) {
            float sum = 0;
            List<Stroke.Point> points = stroke.getPoints();
            for (int i = stroke.getFirst(); i < stroke.getLast(); i++) {
                Vector3f a = points.get(i).at;
                Vector3f b = points.get(i + 1).at;
                float ax = a.x - center.x;
                float az = a.z - center.z;
                float bx = b.x - center.x;
                float bz = b.z - center.z;
                boolean near = ax * ax + az * az < radius * radius && bx * bx + bz * bz < radius * radius
                        && a.y > center.y + low && a.y < center.y + high;
                if (near) {
                    sum += FastMath.atan2(ax * bz - az * bx, ax * bx + az * bz);
                }
            }
            best = Math.max(best, Math.abs(sum) / FastMath.TWO_PI);
        }
        return best;
    }

    List<Stroke> getStrokes() {
        return strokes;
    }

    /** The clock that strokes are painted by. */
    float getNow() {
        return now;
    }

    /** What he is flying now, or null. */
    Stroke getPainting() {
        return painting;
    }

    /** What carries him now, or null. */
    Stroke getRiding() {
        return riding;
    }

    /** Where he is on the stroke that carries him. */
    float getRidingPlace() {
        return s;
    }
}
