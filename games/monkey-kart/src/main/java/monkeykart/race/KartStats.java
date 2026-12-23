package monkeykart.race;

/** How a kart handles. Factors are relative to an average kart. */
public final class KartStats {
    public static final KartStats BALANCED = new KartStats(1f, 1f, 1f, 1f);
    public static final KartStats LIGHT = new KartStats(0.975f, 1.18f, 1.08f, 0.75f);
    public static final KartStats HEAVY = new KartStats(1.025f, 0.85f, 0.93f, 1.4f);

    public final float speed;
    public final float acceleration;
    public final float handling;
    public final float weight;

    public KartStats(float speed, float acceleration, float handling, float weight) {
        this.speed = speed;
        this.acceleration = acceleration;
        this.handling = handling;
        this.weight = weight;
    }
}
