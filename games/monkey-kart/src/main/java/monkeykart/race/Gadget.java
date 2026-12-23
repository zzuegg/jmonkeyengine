package monkeykart.race;

import com.jme3.math.Vector3f;

/** A ramp that a driver put on the road. */
public final class Gadget {
    public static final float LIFE = 15f;

    public final Kart owner;
    public final Vector3f position = new Vector3f();
    /** The direction of the road. */
    public float yaw;
    /** The number of the side road that it stands on, or 0. */
    public int road;
    public float age;
    public boolean gone;

    Gadget(Kart owner) {
        this.owner = owner;
    }
}
