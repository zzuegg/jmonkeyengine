package monkeykart.race;

/** Where a kart was during the last seconds. */
final class RecentPath {

    /** Samples in a second. */
    static final float RATE = 15f;
    /** Position and heading. */
    static final int SIZE = 4;
    private static final int LENGTH = (int) (6f * RATE);

    private final float[] samples = new float[LENGTH * SIZE];
    private int count;
    private int next;
    private float wait;

    void record(Kart kart, float dt) {
        wait -= dt;
        if (wait > 0f) {
            return;
        }
        wait += 1f / RATE;
        int i = next * SIZE;
        samples[i] = kart.position.x;
        samples[i + 1] = kart.position.y;
        samples[i + 2] = kart.position.z;
        samples[i + 3] = kart.yaw;
        next = (next + 1) % LENGTH;
        count = Math.min(LENGTH, count + 1);
    }

    /** Forgets everything, because the kart has jumped to another place. */
    void clear() {
        count = 0;
        wait = 0f;
    }

    /** @return seconds that are known */
    float seconds() {
        return count / RATE;
    }

    /** @return positions and headings, the latest first */
    float[] backwards() {
        float[] result = new float[count * SIZE];
        for (int i = 0; i < count; i++) {
            int from = Math.floorMod(next - 1 - i, LENGTH);
            System.arraycopy(samples, from * SIZE, result, i * SIZE, SIZE);
        }
        return result;
    }
}
