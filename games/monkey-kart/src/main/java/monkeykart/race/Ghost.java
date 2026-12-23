package monkeykart.race;

import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;

/** A recording of how one kart drove, to race against later. */
public final class Ghost {

    private static final int VERSION = 1;
    /** Seconds between two samples. */
    private static final float INTERVAL = 1f / 15f;
    /** Time, position, heading, steering, tilt to the side and forward, and whether the ability was in use. */
    private static final int SIZE = 9;
    /** Half an hour. Longer drives are not worth keeping. */
    private static final int MOST_SAMPLES = 30 * 60 * 15;

    private float[] samples = new float[SIZE * 1024];
    private int count;
    private int cursor;

    /** Where the ghost is at some moment. */
    public static final class Pose {
        public final Vector3f position = new Vector3f();
        public final Vector3f up = new Vector3f(Vector3f.UNIT_Y);
        public float yaw;
        public float steering;
        public boolean usesAbility;
    }

    /** Adds what a kart does now, unless it was only just recorded. */
    public void record(float clock, Kart kart) {
        if (count == MOST_SAMPLES || count > 0 && clock < samples[(count - 1) * SIZE] + INTERVAL) {
            return;
        }
        if ((count + 1) * SIZE > samples.length) {
            samples = Arrays.copyOf(samples, samples.length * 2);
        }
        int i = count * SIZE;
        samples[i] = clock;
        samples[i + 1] = kart.position.x;
        samples[i + 2] = kart.position.y;
        samples[i + 3] = kart.position.z;
        samples[i + 4] = kart.yaw;
        samples[i + 5] = kart.steering;
        samples[i + 6] = kart.up.x;
        samples[i + 7] = kart.up.z;
        samples[i + 8] = kart.abilityTime > 0f ? 1f : 0f;
        count++;
    }

    public boolean isEmpty() {
        return count == 0;
    }

    /** @return seconds from the start signal to the last sample */
    public float duration() {
        return count == 0 ? 0f : samples[(count - 1) * SIZE];
    }

    /** Finds where the ghost is, or its first or last place outside of the recording. */
    public void poseAt(float clock, Pose store) {
        if (count == 0) {
            throw new IllegalStateException("Nothing was recorded");
        }
        cursor = Math.min(cursor, count - 1);
        while (cursor > 0 && samples[cursor * SIZE] > clock) {
            cursor--;
        }
        while (cursor < count - 1 && samples[(cursor + 1) * SIZE] <= clock) {
            cursor++;
        }
        int a = cursor * SIZE;
        int b = Math.min(cursor + 1, count - 1) * SIZE;
        float span = samples[b] - samples[a];
        float t = span > 0f ? FastMath.clamp((clock - samples[a]) / span, 0f, 1f) : 0f;
        store.position.set(mix(a + 1, b + 1, t), mix(a + 2, b + 2, t), mix(a + 3, b + 3, t));
        store.yaw = samples[a + 4]
                + FastMath.normalize(samples[b + 4] - samples[a + 4], -FastMath.PI, FastMath.PI) * t;
        store.steering = mix(a + 5, b + 5, t);
        float x = mix(a + 6, b + 6, t);
        float z = mix(a + 7, b + 7, t);
        store.up.set(x, FastMath.sqrt(Math.max(0.01f, 1f - x * x - z * z)), z);
        store.usesAbility = samples[a + 8] > 0.5f;
    }

    private float mix(int a, int b, float t) {
        return samples[a] + (samples[b] - samples[a]) * t;
    }

    public void write(DataOutput out) throws IOException {
        out.writeInt(VERSION);
        out.writeInt(count);
        for (int i = 0; i < count * SIZE; i++) {
            out.writeFloat(samples[i]);
        }
    }

    public static Ghost read(DataInput in) throws IOException {
        int version = in.readInt();
        int count = in.readInt();
        if (version != VERSION || count < 0 || count > MOST_SAMPLES) {
            throw new IOException("Not a ghost of this version of the game");
        }
        Ghost ghost = new Ghost();
        ghost.samples = new float[Math.max(1, count) * SIZE];
        ghost.count = count;
        for (int i = 0; i < count * SIZE; i++) {
            ghost.samples[i] = in.readFloat();
            if (!Float.isFinite(ghost.samples[i])) {
                throw new IOException("The ghost is damaged");
            }
        }
        return ghost;
    }
}
