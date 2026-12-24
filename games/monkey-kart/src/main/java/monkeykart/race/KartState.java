package monkeykart.race;

import com.jme3.math.Vector3f;
import monkeykart.track.Surface;

/**
 * Everything about a kart that decides how it goes on. It is kept to repeat the last moments with
 * {@link Race#drive}, or sent to another computer.
 */
public final class KartState {
    public final Vector3f position = new Vector3f();
    public final Vector3f velocity = new Vector3f();
    public final Vector3f up = new Vector3f();
    public final Vector3f carried = new Vector3f();
    public float distance;
    public float side;
    public float driftTime;
    public float steering;
    public float boostTime;
    public float spinTime;
    public float slowTime;
    public float chargeTime;
    public float safeTime;
    public float rescueTime;
    public float fellAt;
    public float pitEnd;
    public float rescuePlace;
    public float lowerTime;
    public float itemRoll;
    public float lantern;
    public float abilityTime;
    public float draftTime;
    public float closeCallTime;
    public float gumTime;
    public float progress;
    public float drumPause;
    public float airTime;
    public float pace = 1f;
    public float lastSafeDistance;
    public float turnRate;
    public float yaw;
    public int driftDirection;
    public int driftLevel;
    public int falls;
    public int lap;
    public boolean grounded;
    public boolean shield;
    public boolean rescued;
    public boolean driftHeld;
    public boolean finished;
    public Surface surface = Surface.ROAD;
    /** The held item, or null. */
    public ItemType item;
    /** The index of a kart, or -1. */
    public int hooked = -1;
    public int gummed = -1;
    /** The number of the carousel or gear that the kart stands on, or -1. */
    public int ground = -1;
}
