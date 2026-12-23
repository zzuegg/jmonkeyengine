package monkeykart.race;

/**
 * A parcel with a clock inside. A bird brings it to the leader, whoever has it passes it on by touching
 * another kart, and at the end it bursts.
 */
public final class Parcel {

    /** Seconds until the bird arrives. */
    public static final float FLIGHT = 1.8f;
    /** Seconds between the delivery and the end. */
    public static final float FUSE = 12f;
    /** Who is this close at the end is hit as well. */
    public static final float REACH = 6f;
    /** Two karts that touch only pass it on once. */
    private static final float PAUSE = 0.8f;

    /** Whoever has it, or gets it when the bird arrives. */
    public Kart holder;
    /** The kart that the bird comes from. */
    public final Kart sender;
    /** While positive, it is still in the air. */
    public float flight = FLIGHT;
    public float fuse = FUSE;
    private float pause;

    Parcel(Kart sender, Kart holder) {
        this.holder = holder;
        this.sender = sender;
    }

    public boolean isDelivered() {
        return flight <= 0f;
    }

    /** @return how many times it ticks in a second, more and more to the end */
    public float tickRate() {
        return fuse > 6f ? 1.5f : fuse > 3f ? 3f : 6f;
    }

    /** @return whether it is over */
    boolean step(Race race, float dt) {
        if (holder.finished) {
            return true;
        }
        if (flight > 0f) {
            flight -= dt;
            if (flight <= 0f) {
                race.emit(RaceEvent.Type.PARCEL_TAKEN, holder, ItemType.TICKING_PARCEL, holder.position, 0f);
            }
            return false;
        }
        pause = Math.max(0f, pause - dt);
        if (holder.rescueTime > 0f) {
            // Nobody can be reached from there.
            return false;
        }
        fuse -= dt;
        if (fuse > 0f) {
            return false;
        }
        race.emit(RaceEvent.Type.PARCEL_BURST, holder, ItemType.TICKING_PARCEL, holder.position, 1f);
        for (Kart kart : race.karts()) {
            if (kart.position.distanceSquared(holder.position) < REACH * REACH) {
                kart.hit(race);
            }
        }
        return true;
    }

    /** Two karts touch each other. */
    void touch(Race race, Kart a, Kart b) {
        Kart other = holder == a ? b : holder == b ? a : null;
        if (other == null || !isDelivered() || pause > 0f || other.finished) {
            return;
        }
        race.emit(RaceEvent.Type.PARCEL_GIVEN, holder, ItemType.TICKING_PARCEL, holder.position, 1f);
        holder = other;
        pause = PAUSE;
        race.emit(RaceEvent.Type.PARCEL_TAKEN, holder, ItemType.TICKING_PARCEL, holder.position, 1f);
    }
}
