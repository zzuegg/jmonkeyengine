package monkeykart.race;

import com.jme3.math.Vector3f;

/** A box on the road that gives an item to whoever drives through it. */
public final class ItemBox {
    public final Vector3f position = new Vector3f();
    /** Seconds until it comes back, 0 when it is there. */
    public float away;
}
