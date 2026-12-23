package monkeykart.view;

import com.jme3.math.ColorRGBA;
import monkeykart.race.Ability;
import monkeykart.race.KartStats;

/** Who can drive, with which kart. The characters themselves come from the shared cast. */
public enum Driver {
    JAIME("Jaime", "Jaime", KartStats.BALANCED, Ability.LANTERN_WINGS, 0xd8231c, 0xf5a623),
    GOGO("Gogo", "Gogo", KartStats.HEAVY, Ability.CHEST_DRUM, 0x2f8f3a, 0xe8d44d),
    PIP("Pip", "Pip", KartStats.LIGHT, Ability.ACORN_COPTER, 0xf2c230, 0x3aa6a0),
    NANA("Nana Orang", "NanaOrang", KartStats.HEAVY, Ability.QUICK_FIX, 0x1f8f88, 0xe07018),
    BARON("Baron Mandrill", "BaronMandrill", KartStats.HEAVY, Ability.HAT_TRICK, 0x5a1f7a, 0xd4af37),
    LULU("Lulu", "Lulu", KartStats.BALANCED, Ability.NOSE_BALLOON, 0x2aa7c9, 0xf4f1e6),
    KIKI("Kiki", "Kiki", KartStats.LIGHT, Ability.TAIL_HOOK, 0x1b1b22, 0xc8102e),
    DASH("Dash", "Dash", KartStats.LIGHT, Ability.STRIPE_RUSH, 0xf0f0f4, 0xff6a2a),
    BANDIT("Bandit", "Bandit", KartStats.BALANCED, Ability.SNATCH, 0x6e6a78, 0xb5e048);

    public final String label;
    /** The name in the shared cast. */
    public final String character;
    public final KartStats stats;
    public final Ability ability;
    final ColorRGBA paint;
    final ColorRGBA trim;

    Driver(String label, String character, KartStats stats, Ability ability, int paint, int trim) {
        this.label = label;
        this.character = character;
        this.stats = stats;
        this.ability = ability;
        this.paint = linear(paint);
        this.trim = linear(trim);
    }

    private static ColorRGBA linear(int rgb) {
        return new ColorRGBA().setAsSrgb((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f,
                (rgb & 255) / 255f, 1f);
    }

    public ColorRGBA paint() {
        return paint;
    }
}
