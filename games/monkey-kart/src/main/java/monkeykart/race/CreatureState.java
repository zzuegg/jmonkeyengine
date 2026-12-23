package monkeykart.race;

import com.jme3.math.Vector3f;

/** How a creature looks at a moment, for showing it on another computer. Each kind uses the numbers in its own way. */
public final class CreatureState {
    public final Vector3f position = new Vector3f();
    public final Vector3f velocity = new Vector3f();
    /** Where something that belongs to it is. */
    public final Vector3f other = new Vector3f();
    public float yaw;
    public int mood;
    public float a;
    public float b;
    public float c;
    public float d;
}
