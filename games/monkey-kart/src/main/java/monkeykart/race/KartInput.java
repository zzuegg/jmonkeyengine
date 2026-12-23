package monkeykart.race;

/** What a driver, human or computer, does with the controls. */
public final class KartInput {
    /** From 0 to 1. */
    public float throttle;
    /** From 0 to 1. Reverses when the kart stands still. */
    public float brake;
    /** From -1 (left) to 1 (right). */
    public float steer;
    /** Held to hop and then drift. */
    public boolean drift;
    /** True for one step to use the held item. */
    public boolean useItem;
    /** True for one step to use the driver's ability. */
    public boolean useAbility;
    /** Drops or throws items backwards, and shows the view behind. */
    public boolean lookBack;

    public void clear() {
        throttle = 0f;
        brake = 0f;
        steer = 0f;
        drift = false;
        useItem = false;
        useAbility = false;
        lookBack = false;
    }
}
