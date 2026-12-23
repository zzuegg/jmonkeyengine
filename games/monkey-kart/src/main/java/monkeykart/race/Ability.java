package monkeykart.race;

/** What only one driver can do. It takes a full lantern, which good driving fills. */
public enum Ability {
    /** Flight over hazards, gaps and slow ground. */
    LANTERN_WINGS("Lantern Wings", 3.5f, 2.6f),
    /** A shockwave that pushes karts away and clears the road. */
    CHEST_DRUM("Chest Drum", 0f, 0f),
    /** Hovering, so that the ground does not matter. */
    ACORN_COPTER("Acorn Copter", 4f, 0.75f),
    /** A ramp on the road, most useful for its owner. */
    QUICK_FIX("Quick Fix", 0f, 0f),
    /** A rope to the kart ahead, for slinging past it. */
    TAIL_HOOK("Tail Hook", 3.5f, 0f),
    /** Big and bouncy: throws back what hits it. */
    NOSE_BALLOON("Nose Balloon", 4f, 0.4f),
    /** A sprint that also runs along the barriers and pulls others along. */
    STRIPE_RUSH("Stripe Rush", 3f, 0f),
    /** Trades places with the kart ahead. */
    HAT_TRICK("Hat Trick", 0f, 0f),
    /** Takes the item of a kart nearby. */
    SNATCH("Snatch", 0f, 0f);

    public final String label;
    /** How long it lasts in seconds, 0 for those that happen at once. */
    public final float seconds;
    /** How high above the ground the kart floats meanwhile. */
    final float height;

    Ability(String label, float seconds, float height) {
        this.label = label;
        this.seconds = seconds;
        this.height = height;
    }

    /** @return how high above the ground the kart floats meanwhile, or 0 */
    public float height() {
        return height;
    }
}
