package monkeykart.app;

import com.jme3.asset.AssetManager;
import com.jme3.font.BitmapFont;
import com.jme3.font.BitmapText;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.ui.Picture;
import java.util.EnumMap;
import java.util.Map;
import monkeykart.race.Kart;
import monkeykart.race.Race;
import monkeykart.race.Trick;

/**
 * The card with the rule of the lap, on a track where they change. It is turned over large in the middle and then goes to its
 * place, small. Shortly before the next lap the card for that one waits beside it, face down and then open.
 */
final class TrickSign {

    private static final ColorRGBA GOLD = new ColorRGBA(1f, 0.62f, 0.05f, 1f);
    private static final ColorRGBA CREAM = new ColorRGBA(1f, 0.93f, 0.78f, 1f);
    private static final float CARD_WIDTH = 138f;
    private static final float CARD_HEIGHT = 184f;
    private static final float SMALL = 0.56f;
    /** Seconds for which the card is large. */
    private static final float SHOWN = 2.1f;
    /** Metres before the next lap at which its card comes. */
    private static final float NOTICE = 190f;

    private final Race race;
    private final Kart player;
    private final BitmapFont font;
    private final Node node = new Node("Tricks");
    private final Map<Trick, Node> cards = new EnumMap<>(Trick.class);
    private final BitmapText words;
    private final BitmapText next;
    private Trick shown;
    /** Seconds since the rule changed. */
    private float age;
    private boolean isWide;

    TrickSign(AssetManager assets, BitmapFont font, Race race, Kart player) {
        this.race = race;
        this.player = player;
        this.font = font;
        for (Trick trick : race.tricks()) {
            cards.computeIfAbsent(trick, key -> build(assets, key));
        }
        words = HeistDisplay.text(font, 30f, CREAM, node);
        next = HeistDisplay.text(font, 22f, GOLD, node);
        next.setText("NEXT LAP");
    }

    private Node build(AssetManager assets, Trick trick) {
        Node card = new Node(trick.name());
        Picture picture = new Picture("Card");
        picture.setImage(assets, "Interface/Cards/" + trick.name() + ".png", true);
        picture.setWidth(CARD_WIDTH);
        picture.setHeight(CARD_HEIGHT);
        picture.setPosition(-CARD_WIDTH / 2f, -CARD_HEIGHT / 2f);
        card.attachChild(picture);
        BitmapText name = HeistDisplay.text(font, 27f, CREAM, card);
        name.setText(trick.label);
        float size = Math.min(1f, (CARD_WIDTH - 20f) / name.getLineWidth());
        name.setLocalScale(size);
        name.setLocalTranslation(-name.getLineWidth() * size / 2f, -CARD_HEIGHT / 2f + 25f + name.getLineHeight() * size / 2f, 0.5f);
        node.attachChild(card);
        return card;
    }

    Node node() {
        return node;
    }

    /** @return whether the middle of the screen is taken */
    boolean isLarge() {
        return isWide && race.isRunning() && age < SHOWN && !player.finished;
    }

    /**
     * @param width the size of the page
     * @param isMiddleFree whether the middle at the top belongs to the cards, otherwise they are small at the right edge
     */
    void update(float tpf, float width, float height, float textScale, boolean isMiddleFree) {
        Trick now = race.trick(player);
        if (now != shown) {
            shown = now;
            age = 0f;
        }
        isWide = isMiddleFree;
        if (race.isRunning()) {
            age += tpf;
        }
        cards.values().forEach(card -> card.setCullHint(CullHint.Always));
        words.setSize(30f * textScale);
        next.setSize(22f * textScale);
        next.setCullHint(CullHint.Always);
        // Before the start there is time to read it.
        float way = !isMiddleFree ? 1f : race.isRunning() ? FastMath.clamp((age - SHOWN + 0.4f) / 0.4f, 0f, 1f) : 0f;
        way = way * way * (3f - 2f * way);
        boolean isLow = height < 600f;
        float large = isLow ? 0.8f : 1.12f;
        float small = isLow ? 0.46f : SMALL;
        float smallX = isMiddleFree ? width / 2f : width - 26f - CARD_WIDTH * small / 2f;
        float smallY = isMiddleFree ? height - 14f - CARD_HEIGHT * small / 2f
                : height - 110f - 84f * (textScale - 1f) - CARD_HEIGHT * small / 2f;
        float x = FastMath.interpolateLinear(way, width / 2f, smallX);
        float y = FastMath.interpolateLinear(way, height - 14f - CARD_HEIGHT * large / 2f, smallY);
        float size = FastMath.interpolateLinear(way, large, small);
        // It is turned over like a card on a table.
        float turned = race.isRunning() ? Math.min(1f, age / 0.3f) : 1f;
        show(now, x, y, size, FastMath.sin(turned * FastMath.HALF_PI));
        words.setCullHint(way < 0.5f && !player.finished ? CullHint.Inherit : CullHint.Always);
        words.setText(now.words);
        float fit = Math.min(1f, (width - 40f) / words.getLineWidth());
        words.setLocalScale(fit);
        words.setLocalTranslation((width - words.getLineWidth() * fit) / 2f, height - 22f - CARD_HEIGHT * large, 1f);
        words.setAlpha(1f - Math.min(1f, 2f * way));

        Trick coming = coming();
        if (coming != null && way == 1f) {
            float left = race.track().length() - Math.floorMod((int) player.progress, (int) race.track().length());
            float come = FastMath.clamp((NOTICE - left) / 25f, 0f, 1f);
            if (come > 0f) {
                float beside = (isMiddleFree ? 1f : -1f) * (CARD_WIDTH * small + 12f);
                show(coming, smallX + beside, smallY, small, FastMath.sin(come * FastMath.HALF_PI));
                next.setCullHint(CullHint.Inherit);
                next.setLocalTranslation(smallX + beside - next.getLineWidth() / 2f, smallY - CARD_HEIGHT * small / 2f - 2f, 1f);
            }
        }
        if (player.finished) {
            cards.values().forEach(card -> card.setCullHint(CullHint.Always));
            next.setCullHint(CullHint.Always);
        }
    }

    /** @return the rule of the next lap, or null if there is none or nobody counts laps */
    private Trick coming() {
        // As for the rule itself, which comes back for a kart that rolls back over the line.
        int lap = Math.max(1, (int) FastMath.floor(player.progress / race.track().length()) + 1);
        return race.heist() != null || lap >= race.tricks().size() ? null : race.tricks().get(lap);
    }

    private void show(Trick trick, float x, float y, float size, float turned) {
        Node card = cards.get(trick);
        card.setCullHint(CullHint.Inherit);
        card.setLocalTranslation(x, y, 0f);
        card.setLocalScale(size * Math.max(0.02f, turned), size, 1f);
    }
}
