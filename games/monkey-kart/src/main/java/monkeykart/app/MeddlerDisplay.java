package monkeykart.app;

import com.jme3.asset.AssetManager;
import com.jme3.font.BitmapFont;
import com.jme3.font.BitmapText;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.ui.Picture;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import monkeykart.race.Kart;
import monkeykart.race.Meddler;
import monkeykart.race.Meddler.Card;
import monkeykart.view.Driver;
import org.jmonkeyengine.games.shared.controls.PlayerControls;

/** What a race with cards adds to the display: the cards to choose from, and the one that counts now. */
final class MeddlerDisplay {

    private static final ColorRGBA GOLD = new ColorRGBA(1f, 0.62f, 0.05f, 1f);
    private static final ColorRGBA CREAM = new ColorRGBA(1f, 0.93f, 0.78f, 1f);
    private static final float CARD_WIDTH = 138f;
    private static final float CARD_HEIGHT = 184f;
    private static final float SPACING = 158f;
    /** The size of the card that counts, compared to those to choose from. */
    private static final float SMALL = 0.7f;
    private static final float TIME_WIDTH = 440f;

    private final AssetManager assets;
    private final Meddler meddler;
    private final Kart player;
    private final List<Driver> drivers;
    private final PlayerControls<KartAction> controls;
    private final BitmapFont font;
    private final Node node = new Node("Meddler");
    private final Map<Card, Node> cards = new EnumMap<>(Card.class);
    private final BitmapText words;
    private final BitmapText hint;
    private final Picture time = new Picture("Time");
    private final float[] sizes = {1f, 1f, 1f};
    /** From 0, when a card was just played, to 1, when it has moved to its corner. */
    private float settled = 1f;
    /** From 0 to 1 while the cards come. */
    private float dealt;
    private float textScale = 1f;
    /** Whether this is only a part of the screen. */
    private boolean isPart;

    MeddlerDisplay(AssetManager assets, Meddler meddler, Kart player, List<Driver> drivers,
            PlayerControls<KartAction> controls) {
        this.assets = assets;
        this.meddler = meddler;
        this.player = player;
        this.drivers = drivers;
        this.controls = controls;
        font = assets.loadFont("Interface/Fonts/Lilita48.fnt");
        for (Card card : Card.values()) {
            cards.put(card, build(card));
        }
        words = HeistDisplay.text(font, 28f, CREAM, node);
        hint = HeistDisplay.text(font, 26f, GOLD, node);
        Material bar = new Material(assets, "Common/MatDefs/Gui/Gui.j3md");
        bar.setColor("Color", GOLD);
        time.setMaterial(bar);
        node.attachChild(time);
    }

    /** @return a card whose middle is at the origin */
    private Node build(Card card) {
        Node built = new Node(card.name());
        Picture picture = new Picture("Card");
        picture.setImage(assets, "Interface/Cards/" + card.name() + ".png", true);
        picture.setWidth(CARD_WIDTH);
        picture.setHeight(CARD_HEIGHT);
        picture.setPosition(-CARD_WIDTH / 2f, -CARD_HEIGHT / 2f);
        built.attachChild(picture);
        BitmapText name = HeistDisplay.text(font, 27f, CREAM, built);
        name.setText(card.label);
        float size = Math.min(1f, (CARD_WIDTH - 22f) / name.getLineWidth());
        name.setLocalScale(size);
        name.setLocalTranslation(-name.getLineWidth() * size / 2f,
                -CARD_HEIGHT / 2f + 25f + name.getLineHeight() * size / 2f, 0.5f);
        node.attachChild(built);
        return built;
    }

    Node node() {
        return node;
    }

    /** The cards are there. */
    void dealt() {
        dealt = 0f;
    }

    /** A card counts from now on. */
    void played() {
        settled = 0f;
    }

    /** @return whether the player has cards to choose from */
    boolean isChoosing() {
        return meddler.chooser() == player;
    }

    void setTextScale(float scale) {
        if (scale != textScale) {
            textScale = scale;
            words.setSize(28f * scale);
            hint.setSize(26f * scale);
        }
    }

    /** @param width the size of the page */
    void update(float tpf, float width, float height) {
        // The cards must not hide the road on a low part of the screen.
        isPart = height < 700f;
        float size = height < 600f ? 0.82f : 1f;
        node.setLocalScale(size, size, 1f);
        show(tpf, width / size, height / size);
    }

    private void show(float tpf, float width, float height) {
        float middle = width / 2f;
        // Leaves room for the lantern on narrow screens.
        float room = width < 1100f ? 0.84f : 1f;
        dealt = Math.min(1f, dealt + tpf * 3.5f);
        settled = Math.min(1f, settled + tpf / 2.4f);
        cards.values().forEach(card -> card.setCullHint(CullHint.Always));
        boolean isChoosing = isChoosing();
        time.setCullHint(isChoosing ? CullHint.Never : CullHint.Always);
        String line = "";
        String below = "";
        if (isChoosing) {
            for (int i = 0; i < Meddler.HAND; i++) {
                boolean isLit = i == meddler.pointer();
                sizes[i] += ((isLit ? 1.14f : 0.88f) - sizes[i]) * (1f - FastMath.exp(-18f * tpf));
                float come = FastMath.clamp(dealt * 2f - i * 0.4f, 0f, 1f);
                // They fall in from the top, or grow where that belongs to another player.
                float away = (1f - come) * (1f - come);
                float drop = isPart ? 0f : away * 260f;
                show(meddler.hand().get(i), middle + (i - 1) * SPACING * room, height - 124f + drop, sizes[i] * room * (isPart ? 1f - away : 1f),
                        isLit ? 1f : 0.55f, isLit ? 2f : 0f);
            }
            line = meddler.hand().get(meddler.pointer()).words;
            below = controls.nameOf(KartAction.ITEM, "Item button") + ": play this card for everybody";
            float left = TIME_WIDTH * meddler.timeLeft() / Meddler.PATIENCE;
            time.setWidth(Math.max(1f, left));
            time.setHeight(6f);
            time.setPosition(middle - left / 2f, height - 238f);
        } else if (meddler.chooser() != null) {
            line = drivers.get(meddler.chooser().index).label.split(" ")[0] + " chooses a card ...";
        }
        if (meddler.active() != null && !isChoosing) {
            // At first in the middle, where nobody misses it.
            float way = FastMath.clamp((settled - 0.72f) / 0.28f, 0f, 1f);
            way = way * way * (3f - 2f * way);
            float pop = 1f + 0.35f * Math.max(0f, 1f - settled * 9f);
            show(meddler.active(), FastMath.interpolateLinear(way, middle, width - (40f + 140f * textScale) / node.getLocalScale().x - CARD_WIDTH * SMALL / 2f),
                    height - FastMath.interpolateLinear(way, 124f, 22f + CARD_HEIGHT * SMALL / 2f),
                    FastMath.interpolateLinear(way, 1.14f, SMALL) * pop, 1f, 1f);
            if (way == 0f) {
                line = meddler.active().words;
            }
        }
        boolean isUnderCards = isChoosing || meddler.active() != null && settled < 0.72f;
        // Who else chooses is news, and there are no cards beside it to look at.
        words.setColor(isUnderCards ? CREAM : GOLD);
        words.setSize((isUnderCards ? 28f : 40f) * textScale);
        words.setText(line);
        words.setLocalTranslation(middle - words.getLineWidth() / 2f, height - (isUnderCards ? 246f : 24f), 2f);
        hint.setText(below);
        hint.setLocalTranslation(middle - hint.getLineWidth() / 2f, height - 246f - words.getLineHeight(), 2f);
    }

    private void show(Card card, float x, float y, float size, float light, float layer) {
        Node shown = cards.get(card);
        shown.setCullHint(CullHint.Never);
        shown.setLocalTranslation(x, y, layer);
        shown.setLocalScale(size);
        ((Picture) shown.getChild("Card")).getMaterial().setColor("Color", new ColorRGBA(light, light, light, 1f));
    }
}
