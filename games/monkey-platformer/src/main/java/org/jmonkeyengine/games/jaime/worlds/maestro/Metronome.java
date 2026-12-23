package org.jmonkeyengine.games.jaime.worlds.maestro;

/** Counts the beats of the concert in simulation steps, never in seconds of music, so the same input always meets the same beat. */
final class Metronome {

    /** Steps of one beat, for 120 beats a minute. */
    static final int BEAT = 30;
    /** Beats after which the music starts again. */
    private static final int MUSIC_BEATS = 64;

    private int step;

    void step() {
        step++;
    }

    int getStep() {
        return step;
    }

    /** The first step after now that starts a group of so many beats, at least so many beats away. */
    int next(int group, int atLeast) {
        int length = group * BEAT;
        return (step + atLeast * BEAT + length - 1) / length * length;
    }

    /** Where the music has to be, in seconds. */
    float getMusicTime() {
        return step % (MUSIC_BEATS * BEAT) / 60f;
    }
}
