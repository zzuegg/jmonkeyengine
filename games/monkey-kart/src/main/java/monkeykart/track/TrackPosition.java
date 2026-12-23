package monkeykart.track;

/** A place relative to the road. */
public final class TrackPosition {
    /** Distance along the middle of the road from the start line, in metres, less than a lap. */
    public float distance;
    /** Distance from the middle of the road, positive to the right. */
    public float side;
}
