package monkeykart.race;

import com.jme3.math.Vector3f;

/** Something that happened in a race, for sounds and effects. */
public final class RaceEvent {
    public enum Type {
        COUNTDOWN, GO, HOP, LAND, DRIFT_LEVEL, BOOST, WALL_HIT, KART_HIT, SPIN_OUT, SHIELD_BROKEN,
        BOX_TAKEN, ITEM_READY, ITEM_USED, BOUNCE, FELL, RESCUED, LAP, FINISH, SLOWED,
        MANGO_TAKEN, CLOSE_CALL, ABILITY_READY, ABILITY_USED, ABILITY_ENDED, ABILITY_REFUSED, GADGET_USED, ROBBED,
        /** A crab flies off, or another creature is stunned. */
        CREATURE_KNOCKED,
        SNAPVINE_AIMS,
        /** By a snapvine, which ate the item if there is one. */
        BITTEN,
        GOURD_DROPPED, GOURD_BURST,
        TOTEM_LANDED,
        /** A drum threw a kart up, with a value of 1 on its beat and 0 otherwise. */
        DRUM_HIT,
        /** Another bridge is open now. */
        GONG,
        /** The leader began a lap, which changes some tracks. */
        STAGE,
        /** The value is 1 when carousels and gears turn in their first direction again, otherwise -1. */
        TURNED_AROUND,
        /** The weight of a giant clock has hit a kart. */
        PENDULUM_HIT,
        /** A bird is on its way to this kart. */
        PARCEL_SENT,
        /** With a value of 1 from another kart, and 0 from the bird. */
        PARCEL_TAKEN,
        PARCEL_GIVEN, PARCEL_BURST,
        /** Another kart is tied to this one. */
        GUMMED,
        GUM_TORN;

        /** @return whether it comes from driving alone, so that {@link Race#drive} also tells about it */
        public boolean isOfDriving() {
            switch (this) {
                case HOP:
                case LAND:
                case DRIFT_LEVEL:
                case BOOST:
                case WALL_HIT:
                case FELL:
                case RESCUED:
                case ABILITY_READY:
                case ABILITY_ENDED:
                case DRUM_HIT:
                case GUM_TORN:
                    return true;
                default:
                    return false;
            }
        }
    }

    public final Type type;
    /** The kart concerned, or null. */
    public final Kart kart;
    /** The item concerned, or null. */
    public final ItemType item;
    public final Vector3f position = new Vector3f();
    /** Depends on the type: a strength, a level or a count. */
    public final float value;

    public RaceEvent(Type type, Kart kart, ItemType item, Vector3f position, float value) {
        this.type = type;
        this.kart = kart;
        this.item = item;
        this.position.set(position);
        this.value = value;
    }
}
