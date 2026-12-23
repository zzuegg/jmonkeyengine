package monkeykart.view;

import com.jme3.anim.AnimComposer;
import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.Spatial.CullHint;
import monkeykart.race.Ability;
import org.jmonkeyengine.games.shared.monkey.Prop;

/** What a driver takes out for the ability: wings, a copter, a hook. */
final class AbilityProp {

    private static final float FOLD_TIME = 0.25f;
    /** The copter carries a whole kart and has to be seen from behind it. */
    private static final float ROTOR_SCALE = 3.2f;
    /** Made for a running monkey, the wings would hide behind the back of the kart. */
    private static final float WING_SCALE = 2.6f;

    private final Spatial character;
    private final String name;
    private final Prop prop;
    private final Spatial model;
    /** Null for props without animations of their own. */
    private final AnimComposer animations;
    private final Spatial rotor;
    /** The hat stays on when it is not used. */
    private final boolean isHat;
    private boolean inHand;
    private String clip = "";
    private float folding;
    private float turn;

    private AbilityProp(AssetManager assets, Spatial character, String name, String kind, String place) {
        this.character = character;
        this.name = name;
        prop = Prop.load(assets).get(kind);
        isHat = kind.equals("TopHat");
        model = prop.attach(assets, character, name, place);
        animations = KartView.findComposer(model);
        rotor = ((Node) model).getChild("Rotor");
        if (rotor != null) {
            rotor.setLocalScale(ROTOR_SCALE);
        }
        if (kind.equals("LeafWings")) {
            model.scale(WING_SCALE);
        }
        if (!isHat) {
            model.setCullHint(CullHint.Always);
        }
    }

    /** @return the prop for an ability, or null if it needs none */
    static AbilityProp create(AssetManager assets, Spatial character, String name, Ability ability) {
        switch (ability) {
            case LANTERN_WINGS:
                return new AbilityProp(assets, character, name, "LeafWings", "worn");
            case ACORN_COPTER:
                return new AbilityProp(assets, character, name, "AcornRotor", "kart");
            case QUICK_FIX:
                return new AbilityProp(assets, character, name, "Wrench", "held");
            case TAIL_HOOK:
                return new AbilityProp(assets, character, name, "Hook", "kart");
            case NOSE_BALLOON:
                return new AbilityProp(assets, character, name, "NoseBalloon", "worn");
            case HAT_TRICK:
                return new AbilityProp(assets, character, name, "TopHat", "worn");
            default:
                return null;
        }
    }

    private void play(String next) {
        if (animations != null && !clip.equals(next)) {
            clip = next;
            animations.setCurrentAction(next);
        }
    }

    /**
     * @param age seconds since the ability began
     * @param active whether it is at work, or its gesture is still playing
     */
    void update(float tpf, float age, boolean active) {
        if (isHat) {
            // The hand holds the hat between these moments of the gesture.
            boolean lifted = active && age > 0.18f && age < 0.64f;
            if (lifted != inHand) {
                inHand = lifted;
                prop.move(model, character, name, lifted ? "kart" : "worn");
            }
            return;
        }
        if (active) {
            folding = FOLD_TIME;
            play(age < FOLD_TIME ? "Start" : "Loop");
        } else {
            folding -= tpf;
            play("End");
        }
        model.setCullHint(folding > 0f ? CullHint.Inherit : CullHint.Always);
        if (rotor != null) {
            turn = (turn + tpf * 28f) % FastMath.TWO_PI;
            rotor.setLocalRotation(new Quaternion().fromAngles(0f, turn, 0f));
        }
    }
}
