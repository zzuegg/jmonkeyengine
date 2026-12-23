package monkeykart.race;

import com.jme3.math.Vector3f;

/** A fruit on the road that fills the lantern a little. */
public final class Mango {
    public final Vector3f position = new Vector3f();
    /** Seconds until it comes back, 0 when it is there. */
    public float away;
    /** The number of the side road that it lies on, or 0. */
    public int road;
}
