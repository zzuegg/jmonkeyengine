package monkeykart.race;

import com.jme3.math.Vector3f;
import monkeykart.track.TrackPosition;

/** An item on the loose: a peel, a coconut, a parrot or an echo of a kart. */
public final class Projectile {
    public final ItemType type;
    /** Whoever threw it last. */
    public Kart owner;
    /** The kart a parrot flies to, or null. */
    public Kart target;
    public final Vector3f position = new Vector3f();
    public final Vector3f velocity = new Vector3f();
    public final TrackPosition place = new TrackPosition();
    public float age;
    public int bounces;
    public boolean gone;
    /** The direction in which an echo looks, which is where it drives to. */
    public float yaw;
    /** The way of an echo, see {@link RecentPath#backwards()}, otherwise null. */
    float[] path;
    /** Whether it has settled on the road. */
    public boolean resting;
    /** Whether it fell from the sky, and stays only as long as its card counts. */
    boolean dropped;

    Projectile(ItemType type, Kart owner, Kart target) {
        this.type = type;
        this.owner = owner;
        this.target = target;
    }
}
