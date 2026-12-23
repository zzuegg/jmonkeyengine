package org.jmonkeyengine.games.jaime.ui;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.ui.UiElement;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Label;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/** What is shown over the picture: health, mangoes, lanterns and messages. Its look is in jaime.jss. */
public final class Hud implements Session.Messages {

    private static final int FIREFLIES = 8;
    private static final float GLOW_RADIUS = 72;

    private final UiElement root = new UiElement().id("hud");
    private final UiElement health = new UiElement().addClass("health");
    private final UiElement[] glow = new UiElement[FIREFLIES];
    private final UiElement mask = new UiElement().addClass("mask");
    private final Label maskName = new Label("");
    private final UiElement mangoIcon = new UiElement().addClass("icon", "mango");
    private final Label mangoes = new Label("0");
    private final Label lanterns = new Label("0");
    private final UiElement message = new UiElement().addClass("message");
    private final Label title = new Label("");
    private final Label subtitle = new Label("");
    private float messageTime = 99;
    private float messageLength;
    private float shownGlow = 1;
    private float glowTime;
    private float maskTime;
    private Ability shownMask;
    private int shownMangoes = -1;
    private int shownLanterns = -1;
    private int shownHealth = -1;
    private float mangoPop;
    private float healthPop;

    public Hud() {
        UiElement face = new UiElement().addClass("face").add(health);
        for (int i = 0; i < FIREFLIES; i++) {
            float angle = (-.1f - i * .2f) * FastMath.HALF_PI;
            glow[i] = new UiElement().addClass("firefly");
            glow[i].set(Styles.TRANSLATE_X, -FastMath.sin(angle + FastMath.PI) * -GLOW_RADIUS);
            glow[i].set(Styles.TRANSLATE_Y, FastMath.cos(angle) * GLOW_RADIUS);
            glow[i].set(Styles.OPACITY, 0f);
            face.add(glow[i]);
        }
        mask.add(maskName);
        UiElement counters = new UiElement().addClass("counters").add(
                new UiElement().addClass("counter").add(mangoIcon, mangoes),
                new UiElement().addClass("counter").add(new UiElement().addClass("icon", "lantern"), lanterns));
        title.addClass("big");
        subtitle.addClass("small");
        message.add(title, subtitle);
        message.set(Styles.OPACITY, 0f);
        mask.set(Styles.OPACITY, 0f);
        root.add(face, mask, counters, message);
    }

    @Override
    public void lantern(String name) {
        message("Lantern found!", name, 3.2f);
    }

    @Override
    public void hint(String text) {
        message("", text, 4);
    }

    public void message(String big, String small, float seconds) {
        title.setText(big);
        title.setShown(!big.isEmpty());
        subtitle.setText(small);
        messageTime = 0;
        messageLength = seconds;
    }

    /** The name of an ability as it is written on the screen. */
    static String nameOf(Ability ability) {
        StringBuilder name = new StringBuilder();
        for (String word : ability.name().split("_")) {
            name.append(name.isEmpty() ? "" : " ").append(word.charAt(0)).append(word.substring(1).toLowerCase(java.util.Locale.ROOT));
        }
        return name.toString();
    }

    public void update(Session session, float tpf) {
        messageTime += tpf;
        float fade = Math.min(FastMath.clamp(messageTime / .25f, 0, 1), FastMath.clamp((messageLength - messageTime) / .4f, 0, 1));
        show(message, fade);

        if (session.getMangoes() != shownMangoes) {
            mangoPop = shownMangoes < 0 ? 0 : 1;
            shownMangoes = session.getMangoes();
            mangoes.setText(Integer.toString(shownMangoes));
        }
        if (session.getLanternCount() != shownLanterns) {
            shownLanterns = session.getLanternCount();
            lanterns.setText(shownLanterns + "/" + session.getLanternsInLevel());
        }
        PlayerBody player = session.getPlayer();
        int parts = Math.max(1, player.getHealth());
        if (parts != shownHealth) {
            healthPop = shownHealth < 0 ? 0 : 1;
            shownHealth = parts;
            health.set(Styles.BACKGROUND_IMAGE, "Interface/health" + parts + ".png");
        }
        mangoPop = settle(mangoIcon, mangoPop, .3f, 9 * tpf);
        healthPop = settle(health, healthPop, .25f, 6 * tpf);

        // the fireflies of the glow; they appear while it is used and leave when it is full
        glowTime = player.getGlow() < 1 || player.getMove() == Move.WINGS ? 1.5f : glowTime - tpf;
        shownGlow += (player.getGlow() - shownGlow) * Math.min(1, 12 * tpf);
        float seen = FastMath.clamp(glowTime * 2, 0, 1);
        for (int i = 0; i < FIREFLIES; i++) {
            float lit = FastMath.clamp(shownGlow * FIREFLIES - i, 0, 1);
            show(glow[i], seen * (.35f + .65f * lit));
            if (seen > 0) {
                glow[i].set(Styles.IMAGE_TINT, new ColorRGBA(.6f + .4f * lit, .58f + .3f * lit, .53f, 1));
            }
        }

        if (player.getAbility() != shownMask) {
            maskTime = shownMask == null ? 0 : 2.2f;
            shownMask = player.getAbility();
            maskName.setText(shownMask == null ? "" : nameOf(shownMask));
        }
        maskTime -= tpf;
        show(mask, FastMath.clamp(maskTime * 3, 0, 1));
    }

    private static float settle(UiElement element, float pop, float size, float by) {
        float next = pop < .002f ? 0 : pop * (float) Math.exp(-by);
        if (pop != 0) {
            element.set(Styles.SCALE, 1 + size * next);
        }
        return next;
    }

    private static void show(UiElement element, float opacity) {
        if (element.getStyle(Styles.OPACITY) != opacity) {
            element.set(Styles.OPACITY, opacity);
        }
    }

    public UiElement getRoot() {
        return root;
    }
}
