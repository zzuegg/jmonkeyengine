package monkeykart.race;

import java.util.Arrays;

/** The cards of a race that runs on another computer. For {@link Meddler#save} and {@link Meddler#load}. */
public final class MeddlerState {
    /** Stands for no card, and no kart. */
    public static final int NONE = -1;

    /** The index of the kart that chooses. */
    public int chooser = NONE;
    public final int[] hand = new int[Meddler.HAND];
    /** The step in which the cards were dealt. */
    public int dealtAt;
    /** The card that counts, and the one before it. */
    public int active = NONE;
    public int before = NONE;
    /** The step in which the card was played. It counts from the next one on. */
    public int playedAt;

    public MeddlerState() {
        Arrays.fill(hand, NONE);
    }
}
