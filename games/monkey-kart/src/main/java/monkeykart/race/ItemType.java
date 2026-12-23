package monkeykart.race;

/** Power-ups. The weights say how often a box holds one for the leader and for the last kart. */
public enum ItemType {
    /** Lies on the road and spins out whoever drives over it. */
    BANANA_PEEL(10f, 1f),
    /** Rolls straight ahead and bounces off barriers. */
    COCONUT(7f, 4f),
    /** Flies along the road to the next kart. */
    PARROT(1f, 6f),
    /** A burst of speed. */
    CHILI(2f, 7f),
    /** Takes one hit. */
    LEAF_SHIELD(6f, 2f),
    /** Slows everyone who is ahead. */
    THUNDER_DRUM(0f, 1.5f),
    /** Runs over others and ignores the slow ground. */
    RHINO_CHARGE(0f, 4f),
    /** Drives the line of its owner backwards, towards everyone who follows. */
    ECHO_MASK(5f, 1f),
    /** Ties two karts together, which then share every boost and every spin. */
    STICKY_GUM(0f, 4f),
    /** Goes to the leader by air, and bursts at whoever has it in the end. */
    TICKING_PARCEL(0f, 3.5f);

    private final float leaderWeight;
    private final float lastWeight;

    ItemType(float leaderWeight, float lastWeight) {
        this.leaderWeight = leaderWeight;
        this.lastWeight = lastWeight;
    }

    /**
     * Picks an item.
     *
     * @param standing from 0 for the leader to 1 for the last kart
     * @param roll a random number from 0 (inclusive) to 1 (exclusive)
     */
    public static ItemType pick(float standing, float roll) {
        float total = 0f;
        for (ItemType type : values()) {
            total += type.weight(standing);
        }
        float rest = roll * total;
        for (ItemType type : values()) {
            rest -= type.weight(standing);
            if (rest < 0f) {
                return type;
            }
        }
        return BANANA_PEEL;
    }

    private float weight(float standing) {
        return leaderWeight + (lastWeight - leaderWeight) * standing;
    }
}
