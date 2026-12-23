package monkeykart.track;

/** What a kart drives on. */
public enum Surface {
    ROAD(1f, 1f),
    SHOULDER(0.55f, 0.75f),
    BOOST(1f, 1f),
    NONE(1f, 0f);

    private final float speed;
    private final float grip;

    Surface(float speed, float grip) {
        this.speed = speed;
        this.grip = grip;
    }

    /** @return the fraction of a kart's top speed that it reaches here */
    public float speed() {
        return speed;
    }

    /** @return the fraction of a kart's grip that it has here */
    public float grip() {
        return grip;
    }
}
