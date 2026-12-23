package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import monkeykart.track.TrackPosition;

/** Hangs over the road. Whoever drives or throws something through it changes which bridge is open. */
public final class Gong {

    /** How far to its sides a kart still touches it. */
    static final float REACH = 1.7f;
    private static final float HEIGHT = 2.6f;
    private static final float REST = 1.2f;

    /** On the road below it. */
    public final Vector3f position = new Vector3f();
    /** The number of the switch that it belongs to. */
    public final int number;
    /** Whether something was in it before, so that whoever stands there rings it only once. */
    private boolean touched;
    /** Seconds since it was hit, or a large number. */
    public float ringing = 1000f;
    final TrackPosition place = new TrackPosition();

    Gong(TrackDefinition.Gong definition, int number, Track track) {
        this.number = number;
        place.distance = track.wrap(track.at(definition.sideRoad, definition.at));
        place.side = definition.side * track.halfWidth(place.distance);
        track.point(place.distance, place.side, position);
    }

    public float distance() {
        return place.distance;
    }

    public float side() {
        return place.side;
    }

    private boolean isAt(Track track, Vector3f point, TrackPosition other) {
        return track.roadAt(other.distance) == track.roadAt(place.distance)
                && Math.abs(track.ahead(place.distance, other.distance)) < 0.8f
                && Math.abs(other.side - place.side) < REACH
                && FastMath.abs(point.y + 1f - position.y - HEIGHT / 2f) < HEIGHT;
    }

    void step(Race race, float dt) {
        ringing += dt;
        boolean before = touched;
        touched = false;
        for (Kart kart : race.karts()) {
            if (kart.rescueTime <= 0f && isAt(race.track(), kart.position, kart.place)) {
                touch(race, kart, before);
                return;
            }
        }
        // An echo would undo what its owner did there.
        for (Projectile projectile : race.projectiles()) {
            if (!projectile.resting && projectile.type != ItemType.ECHO_MASK
                    && isAt(race.track(), projectile.position, projectile.place)) {
                touch(race, projectile.owner, before);
                return;
            }
        }
    }

    private void touch(Race race, Kart kart, boolean before) {
        touched = true;
        if (before || ringing < REST) {
            return;
        }
        ringing = 0f;
        race.turn(number);
        race.emit(RaceEvent.Type.GONG, kart, null, position, number);
    }
}
