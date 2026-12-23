package monkeykart.view;

/** A value that swings around zero and comes to rest. It stays stable however slowly frames arrive. */
final class Spring {

    private static final float LONGEST_STEP = 1f / 120f;
    /** After a pause of this many seconds nothing of the old motion is left anyway. */
    private static final float LONGEST_TIME = 1f;

    private final float stiffness;
    private final float damping;
    private float value;
    private float speed;

    Spring(float stiffness, float damping) {
        this.stiffness = stiffness;
        this.damping = damping;
    }

    float value() {
        return value;
    }

    /** Pushes once, for example when landing. */
    void push(float change) {
        speed += change;
    }

    /** @param force a steady acceleration during this time */
    void update(float tpf, float force) {
        float left = Math.min(tpf, LONGEST_TIME);
        while (left > 0f) {
            float step = Math.min(left, LONGEST_STEP);
            speed += (force - value * stiffness - speed * damping) * step;
            value += speed * step;
            left -= step;
        }
    }
}
