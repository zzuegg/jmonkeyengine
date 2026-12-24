package monkeykart.race;

import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;

/** A burning hoop over the road. Whoever jumps through it gets faster. */
public final class Hoop {

    /** Seconds of the boost. */
    static final float BOOST = 1.3f;
    static final float LIGHT = 0.25f;

    /** Its place along the road. */
    public final float distance;
    /** The middle, in metres from the middle of the road and above it. */
    public final float side;
    public final float height;
    public final float radius;
    private final Track track;

    Hoop(TrackDefinition.Hoop definition, Track track) {
        this.track = track;
        distance = track.at(definition.sideRoad, definition.at);
        side = definition.side * track.halfWidth(distance);
        height = definition.height;
        radius = definition.radius;
    }

    /**
     * @param before where the kart was a step ago
     * @return whether a kart in the air goes through it in this step
     */
    boolean isEntered(Kart kart, float before) {
        if (kart.grounded || track.roadAt(kart.place.distance) != track.roadAt(distance)) {
            return false;
        }
        float moved = track.ahead(before, kart.place.distance);
        float gap = track.ahead(before, distance);
        if (gap <= 0f || gap > moved) {
            return false;
        }
        // The middle of the driver is a little above the wheels.
        float up = kart.position.y + 0.6f - track.roadHeight(distance, side) - height;
        float across = kart.place.side - side;
        return up * up + across * across <= radius * radius;
    }
}
