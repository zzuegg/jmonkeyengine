package org.jmonkeyengine.games.jaime.worlds.caldera;

/**
 * The heart of the volcano, which everything in the caldera follows. It counts simulation steps, never seconds of
 * music, so the same input always meets the same beat. A calm beat takes as long as one full jump.
 */
public final class Heart {

    /** Steps of one beat: 75 beats per minute, and twice that. */
    public static final int CALM = 48;
    public static final int RACING = 24;
    /** Beats in a bar. On the last one, everything hot turns to stone. */
    public static final int BAR = 4;

    private int beat;
    private int step;
    private boolean racing;
    private boolean wanted;

    void step() {
        if (step >= length()) {
            step = 0;
            beat++;
            racing = wanted;                                   // the tempo only changes between two beats
        }
        step++;
    }

    /** Changes between calm and racing, from the next beat on. */
    public void toggle() {
        wanted = !wanted;
    }

    private int length() {
        return racing ? RACING : CALM;
    }

    /** The number of this beat since the start, from 0. */
    public int getBeat() {
        return beat;
    }

    /** How much of the beat is over: above 0 in its first step, and 1 in its last. */
    public float getPhase() {
        return (float) step / length();
    }

    /** How long this beat lasts. */
    public float getSeconds() {
        return length() / 60f;
    }

    /** The place in the bar, as musicians count: 1 to just under 5. */
    public float getCount() {
        return beat % BAR + 1 + (float) (step - 1) / length();
    }

    /** True in the first step of a beat. */
    public boolean isBeat() {
        return step == 1;
    }

    public boolean isRacing() {
        return racing;
    }

    /** The next beat's tempo, which is what the drum asked for. */
    public boolean willRace() {
        return wanted;
    }

    /**
     * How bright the glow of the volcano is, from 0 to 1. It jumps on every beat, higher each time, and is out while
     * everything is stone, so the bar can be read without sound.
     */
    public float getSwell() {
        int inBar = beat % BAR;
        float phase = getPhase();
        if (inBar == BAR - 1) {
            return 0;
        }
        float rest = .12f + .16f * inBar;
        float peak = .45f + .27f * inBar;
        return rest + (peak - rest) * (float) Math.exp(-3.2 * phase);
    }

    /** Seconds until the start of the given beat, at the tempo of now. */
    public float until(int otherBeat) {
        return ((otherBeat - beat) * length() - step + 1) / 60f;
    }
}
