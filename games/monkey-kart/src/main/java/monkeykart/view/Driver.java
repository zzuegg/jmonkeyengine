package monkeykart.view;

import com.jme3.math.ColorRGBA;
import monkeykart.race.KartStats;

/** The cast. All share one skeleton, so the same animations fit them. */
public enum Driver {
    JAIME("Jaime", KartStats.BALANCED, 1f, 0xd8231c, 0xf5a623, 0x6b3a1e, 0xe0a47c, 0x2456b8),
    GOGO("Gogo", KartStats.HEAVY, 1.18f, 0x2f8f3a, 0xe8d44d, 0x26262c, 0x4a4548, 0x8c2f1b),
    PIP("Pip", KartStats.LIGHT, 0.80f, 0xf2c230, 0x3aa6a0, 0xc98a3c, 0xf0cfa0, 0xe2574c),
    NANA("Nana Orang", KartStats.HEAVY, 1.10f, 0xe07018, 0x5b3a86, 0xc2521a, 0xa8785a, 0x4d7d3a),
    BARON("Baron Mandrill", KartStats.HEAVY, 1.08f, 0x5a1f7a, 0xd4af37, 0x4b4a33, 0x3f6fb8, 0x1c1c24),
    LULU("Lulu", KartStats.BALANCED, 1.04f, 0x2aa7c9, 0xf4f1e6, 0xb5713a, 0xe8b08a, 0x1f5f8b),
    KIKI("Kiki", KartStats.LIGHT, 0.92f, 0x1b1b22, 0xc8102e, 0x33241c, 0xf2dcc0, 0xb01e2e),
    DASH("Dash", KartStats.LIGHT, 0.90f, 0xf0f0f4, 0x1a66d9, 0x8b8e98, 0xeeeeee, 0x18181c);

    public final String label;
    public final KartStats stats;
    final float size;
    final ColorRGBA paint;
    final ColorRGBA trim;
    final ColorRGBA fur;
    final ColorRGBA skin;
    final ColorRGBA cloth;

    Driver(String label, KartStats stats, float size, int paint, int trim, int fur, int skin, int cloth) {
        this.label = label;
        this.stats = stats;
        this.size = size;
        this.paint = linear(paint);
        this.trim = linear(trim);
        this.fur = linear(fur);
        this.skin = linear(skin);
        this.cloth = linear(cloth);
    }

    private static ColorRGBA linear(int rgb) {
        return new ColorRGBA().setAsSrgb((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f,
                (rgb & 255) / 255f, 1f);
    }

    public ColorRGBA paint() {
        return paint;
    }
}
