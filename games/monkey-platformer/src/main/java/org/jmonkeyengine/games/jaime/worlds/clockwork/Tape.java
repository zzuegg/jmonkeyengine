package org.jmonkeyengine.games.jaime.worlds.clockwork;

/**
 * The last twelve seconds of Jaime's life, one entry per step: where he was, and how he held every joint.
 * Everything that moves in the carnival has a period that divides this length. That keeps a double in step
 * with the platforms and the other doubles that were there when it was recorded.
 */
final class Tape {

    static final int LENGTH = 720;
    static final float SECONDS = 12;

    private final Moment[] moments = new Moment[LENGTH];
    private final float[][] poses = new float[LENGTH][];
    private int next;
    private int count;
    private float[] pose;

    /** Adds the newest step. The oldest one is forgotten. */
    void add(Moment m) {
        moments[next] = m;
        poses[next] = pose;
        next = (next + 1) % LENGTH;
        count = Math.min(count + 1, LENGTH);
    }

    /** Sets how his joints are from now on. The array must not change afterwards. */
    void setPose(float[] pose) {
        this.pose = pose;
    }

    void clear() {
        count = 0;
    }

    int size() {
        return count;
    }

    Moment last() {
        return count == 0 ? null : moments[(next + LENGTH - 1) % LENGTH];
    }

    Moment moment(int step) {
        return moments[step];
    }

    /** Which step was so many steps ago, or the oldest one if less was recorded. */
    int ago(int steps) {
        return (next + LENGTH - 1 - Math.min(steps, count - 1)) % LENGTH;
    }

    float[] pose(int step) {
        return poses[step];
    }

    /** A copy from the oldest step to the newest. If less was recorded, he first waits where it began. */
    Tape rewound() {
        Tape t = new Tape();
        for (int i = 0; i < LENGTH; i++) {
            int age = Math.min(LENGTH - i, count);
            int from = (next - age + LENGTH) % LENGTH;
            t.moments[i] = moments[from];
            t.poses[i] = poses[from];
        }
        t.count = LENGTH;
        return t;
    }
}
