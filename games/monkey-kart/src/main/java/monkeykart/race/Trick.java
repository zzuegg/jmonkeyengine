package monkeykart.race;

/** A rule that Baron Mandrill changes for a lap. Each kart gets it when it begins that lap, so everybody has the same three laps. */
public enum Trick {
    NO_BRAKES("No brakes", "Always full speed. Drift around the bends!"),
    MIRROR("Mirror road", "Everything is the other way around"),
    FEATHER("Featherlight", "Jump through the high hoops!");

    /** How much faster karts without brakes are. */
    static final float RUSH = 1.07f;
    /** The share of the weight that is left of a light kart. */
    static final float WEIGHT = 0.55f;
    /** Slower than this, in metres a second, karts without brakes can still turn back. */
    static final float CRAWL = 6f;

    public final String label;
    public final String words;

    Trick(String label, String words) {
        this.label = label;
        this.words = words;
    }
}
