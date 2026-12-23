package monkeykart.view;

import com.jme3.math.FastMath;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;

/** The way that a bridge takes down into the mist and back. */
final class Sinking {

    /** Low enough to be gone in the mist. */
    private static final float DEPTH = 24f;

    /** From 0 when it is up to 1 when it is gone. */
    private float sunk;

    /** @param tpf 0 to get there at once */
    void update(float tpf, boolean inUse) {
        // It comes back fast, because karts may drive on it at once.
        float change = inUse ? -tpf / 0.7f : tpf / 1.6f;
        sunk = tpf <= 0f ? (inUse ? 0f : 1f) : FastMath.clamp(sunk + change, 0f, 1f);
    }

    /** @return how many metres it is below its place */
    float depth() {
        return DEPTH * sunk * sunk;
    }

    boolean isGone() {
        return sunk >= 1f;
    }

    /** Hides something that has sunk completely. */
    void hide(Spatial spatial) {
        spatial.setCullHint(isGone() ? CullHint.Always : CullHint.Inherit);
    }
}
