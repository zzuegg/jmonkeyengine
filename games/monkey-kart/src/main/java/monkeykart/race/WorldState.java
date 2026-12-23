package monkeykart.race;

import java.util.Arrays;

/**
 * What everybody shares in a race besides the karts and the things that move: the laps of the leader, the switches,
 * and which boxes and mangoes are there. For {@link Race#save} and {@link Race#load}.
 */
public final class WorldState {
    public static final int MOST_LAPS = 8;
    public static final int MOST_SWITCHES = 4;
    public static final int MOST_BOXES = 64;
    public static final int MOST_MANGOES = 128;
    /** The number of a step that has not come yet. */
    public static final int NEVER = -1;

    /** The lap that the leader is in. */
    public int stage = 1;
    /** The step in which the leader began each lap. */
    public final int[] lapStarts = new int[MOST_LAPS + 1];
    /** One bit for each switch whose second road is open. */
    public int turned;
    /** The step in which each switch was turned last. */
    public final int[] turnedAt = new int[MOST_SWITCHES];
    /** One bit for each box that is gone. */
    public final int[] boxes = new int[MOST_BOXES / 32];
    /** One bit for each mango that is gone. */
    public final int[] mangoes = new int[MOST_MANGOES / 32];

    public WorldState() {
        Arrays.fill(lapStarts, NEVER);
        Arrays.fill(turnedAt, NEVER);
    }
}
