package monkeykart.race;

import com.jme3.math.Vector3f;
import monkeykart.track.TrackPosition;

/** What everybody has to know about a heist that runs on another computer. For {@link Heist#save} and {@link Heist#load}. */
public final class HeistState {
    /** How many karts can take part. */
    public static final int MOST_KARTS = 8;

    public final Vector3f position = new Vector3f();
    public final TrackPosition place = new TrackPosition();
    /** The index of a kart, or -1. */
    public int carrier = -1;
    public int thrower = -1;
    public int catcher = -1;
    /** The team that has won, or -1. */
    public int winner = -1;
    public boolean flying;
    /** Metres on the way to the line. */
    public float way;
    public final int[] points = new int[2];
    /** How often each kart has brought the mango over the line. */
    public final int[] deliveries = new int[MOST_KARTS];

    /** @return whether a kart has the mango, threw it, or is about to catch it */
    public boolean isAbout(Kart kart) {
        return carrier == kart.index || thrower == kart.index || catcher == kart.index;
    }
}
