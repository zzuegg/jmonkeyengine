package org.jmonkeyengine.games.jaime.ui;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.ui.UiElement;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Label;
import java.util.EnumMap;
import java.util.Map;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.input.Action;
import org.jmonkeyengine.games.jaime.input.Controls;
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
    private final UiElement belt = new UiElement().addClass("belt");
    private final Map<Ability, UiElement> masks = new EnumMap<>(Ability.class);
    private final UiElement worn = new UiElement().addClass("worn");
    private final UiElement mangoIcon = new UiElement().addClass("icon", "mango");
    private final Label mangoes = new Label("0");
    private final Label lanterns = new Label("0");
    private final UiElement lanternCounter = new UiElement();
    private final UiElement message = new UiElement().addClass("message");
    private final Label title = new Label("");
    private final Label subtitle = new Label("");
    private final UiElement prompt = new UiElement().addClass("prompt");
    private final Label promptKey = new Label("");
    private final Label promptText = new Label("");
    private final UiElement talk = new UiElement().addClass("talk");
    private final Label talkName = new Label("");
    private final Label talkText = new Label("");
    private final Label talkKey = new Label("");
    private final Controls controls;
    private boolean reducedMotion;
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

    /** @param controls knows the names of the keys and buttons that the player uses */
    public Hud(Controls controls) {
        this.controls = controls;
        UiElement face = new UiElement().addClass("face").add(health);
        for (int i = 0; i < FIREFLIES; i++) {
            float angle = (-.1f - i * .2f) * FastMath.HALF_PI;
            glow[i] = new UiElement().addClass("firefly");
            glow[i].set(Styles.TRANSLATE_X, -FastMath.sin(angle + FastMath.PI) * -GLOW_RADIUS);
            glow[i].set(Styles.TRANSLATE_Y, FastMath.cos(angle) * GLOW_RADIUS);
            glow[i].set(Styles.OPACITY, 0f);
            face.add(glow[i]);
        }
        for (Ability a : Ability.values()) {
            UiElement icon = new UiElement().addClass("choice");
            icon.set(Styles.BACKGROUND_IMAGE, pictureOf(a));
            masks.put(a, icon);
            belt.add(icon);
        }
        mask.add(belt, maskName);
        worn.setShown(false);
        face.add(worn);
        UiElement counters = new UiElement().addClass("counters").add(
                new UiElement().addClass("counter").add(mangoIcon, mangoes),
                lanternCounter.addClass("counter").add(new UiElement().addClass("icon", "lantern"), lanterns));
        title.addClass("big");
        subtitle.addClass("small");
        message.add(title, subtitle);
        message.set(Styles.OPACITY, 0f);
        mask.set(Styles.OPACITY, 0f);
        prompt.add(promptKey.addClass("key"), promptText);
        prompt.setShown(false);
        talk.add(talkName.addClass("name"), talkText.addClass("words"), talkKey.addClass("key"));
        talk.setShown(false);
        root.add(face, mask, counters, message, prompt, talk);
    }

    @Override
    public void lantern(String name) {
        message("Lantern found!", name, 3.2f);
    }

    @Override
    public void hint(String text) {
        message("", controls.explain(text), Math.max(4, 1.5f + text.length() * .06f));
    }

    @Override
    public void ability(Ability ability) {
        message(nameOf(ability), controls.explain(switch (ability) {
            case LANTERN_WINGS -> "Jump three times in a row, then hold {ability} to fly";
            case CHEST_DRUM -> "Press {ability} to drum. It wakes, breaks and shakes things";
            case ACORN_COPTER -> "Press {ability} to become tiny, and hold it in the air to hover";
            case NOSE_BALLOON -> "Hold {ability} to float up. Let go to shoot away";
            case STRIPE_RUSH -> "Hold {ability} to rush, even along walls and over water";
            case QUICK_FIX -> "Press {ability} at a heap of scrap to build something";
            case TAIL_HOOK -> "Press {ability} in the air near a ring to swing";
        }), 7);
    }

    /** @param reduced true if everything should appear at once, without moving */
    public void setReducedMotion(boolean reduced) {
        reducedMotion = reduced;
    }

    public void message(String big, String small, float seconds) {
        title.setText(big);
        title.setShown(!big.isEmpty());
        subtitle.setText(small);
        messageTime = 0;
        messageLength = seconds;
    }

    private static String pictureOf(Ability ability) {
        return "Interface/Masks/" + ability + ".png";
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
        speak(session);
        float fade = Math.min(FastMath.clamp(messageTime / .25f, 0, 1), FastMath.clamp((messageLength - messageTime) / .4f, 0, 1));
        show(message, reducedMotion ? (float) Math.ceil(fade) : fade);

        if (session.getMangoes() != shownMangoes) {
            mangoPop = shownMangoes < 0 ? 0 : 1;
            shownMangoes = session.getMangoes();
            mangoes.setText(Integer.toString(shownMangoes));
        }
        if (session.getLanternCount() != shownLanterns) {
            shownLanterns = session.getLanternCount();
            lanterns.setText(shownLanterns + "/" + session.getLanternsInLevel());
            lanternCounter.setShown(session.getLanternsInLevel() > 0);
        }
        PlayerBody player = session.getPlayer();
        int parts = Math.max(1, player.getHealth());
        if (parts != shownHealth) {
            healthPop = shownHealth < 0 ? 0 : 1;
            shownHealth = parts;
            health.set(Styles.BACKGROUND_IMAGE, "Interface/health" + parts + ".png");
        }
        if (reducedMotion) {
            mangoPop = healthPop = Math.min(.001f, mangoPop + healthPop);     // the icons go back to their size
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
            worn.setShown(shownMask != null);
            if (shownMask != null) {
                worn.set(Styles.BACKGROUND_IMAGE, pictureOf(shownMask));
            }
            masks.forEach((a, icon) -> {
                icon.setShown(player.getAbilities().contains(a));
                icon.removeClass("chosen");
                if (a == shownMask) {
                    icon.addClass("chosen");
                }
            });
        }
        maskTime -= tpf;
        show(mask, reducedMotion ? maskTime > 0 ? 1 : 0 : FastMath.clamp(maskTime * 3, 0, 1));
    }

    private void speak(Session session) {
        boolean talking = session.getPartner() != null;
        talk.setShown(talking);
        if (talking) {
            talkName.setText(session.getPartner().getName());
            talkText.setText(session.getLine());
            talkKey.setText(controls.nameOf(Action.INTERACT));
        }
        String offer = session.getOffer();
        prompt.setShown(offer != null);
        if (offer != null) {
            promptKey.setText(controls.nameOf(Action.INTERACT));
            promptKey.setShown(session.canTakeOffer());
            promptText.setText(offer);
        }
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
