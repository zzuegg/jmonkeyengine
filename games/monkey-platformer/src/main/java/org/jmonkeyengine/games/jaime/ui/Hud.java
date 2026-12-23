package org.jmonkeyengine.games.jaime.ui;

import com.jme3.asset.AssetManager;
import com.jme3.font.BitmapFont;
import com.jme3.font.BitmapText;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.scene.Node;
import com.jme3.ui.Picture;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/** What is shown over the picture: health, mangoes, lanterns and messages. */
public final class Hud implements Session.Messages {

    private static final int HEALTH_FRAMES = PlayerBody.MAX_HEALTH;

    private final Node node = new Node("Hud");
    private final Picture[] health = new Picture[HEALTH_FRAMES];
    private final Picture mangoIcon;
    private final Picture lanternIcon;
    private final Label mangoes;
    private final Label lanterns;
    private final Label title;
    private final Label subtitle;
    /** The screen is always 720 high here, and scaled to the window. */
    private final float height = 720;
    private final float unit = height / 100;
    private float width = 1280;
    private float messageTime = 99;
    private float messageLength;
    private final Picture[] glow = new Picture[8];
    private float shownGlow = 1;
    private float glowTime;
    private int shownMangoes = -1;
    private int shownLanterns = -1;
    private float mangoPop;
    private float healthPop;
    private int shownHealth = -1;

    /** Text with a dark edge, readable on any background. */
    private static final class Label {
        final BitmapText[] copies = new BitmapText[5];
        final Node node = new Node("Label");
        final ColorRGBA color;

        Label(BitmapFont font, float size, ColorRGBA color) {
            this.color = color;
            float d = size * .045f;
            for (int i = 0; i < 5; i++) {
                copies[i] = new BitmapText(font);
                copies[i].setSize(size);
                copies[i].setLocalTranslation(i == 0 || i == 2 ? -d : i == 4 ? 0 : d, i < 2 ? -d : i == 4 ? 0 : d, i == 4 ? 1 : 0);
                node.attachChild(copies[i]);
            }
            alpha(1);
        }

        void text(String s) {
            for (BitmapText t : copies) {
                t.setText(s);
            }
        }

        float width() {
            return copies[4].getLineWidth();
        }

        void alpha(float a) {
            for (int i = 0; i < 5; i++) {
                copies[i].setColor(i == 4 ? new ColorRGBA(color.r, color.g, color.b, a) : new ColorRGBA(.10f, .05f, .02f, a * .8f));
            }
        }
    }

    public Hud(AssetManager assets) {
        BitmapFont font = assets.loadFont("Interface/Fonts/Default.fnt");
        for (int i = 0; i < HEALTH_FRAMES; i++) {
            health[i] = picture(assets, "Interface/health" + (i + 1) + ".png", 13);
            health[i].setCullHint(com.jme3.scene.Spatial.CullHint.Always);
        }
        for (int i = 0; i < glow.length; i++) {
            glow[i] = picture(assets, "Effects/spark.png", 7);
        }
        mangoIcon = picture(assets, "Interface/mango.png", 7);
        lanternIcon = picture(assets, "Interface/lantern.png", 7);
        mangoes = label(font, 5.5f);
        lanterns = label(font, 5.5f);
        title = label(font, 7.5f);
        subtitle = label(font, 4);
        title.alpha(0);
        subtitle.alpha(0);
    }

    /** Fits it to the window. Can be called for every picture. */
    public void resize(int windowWidth, int windowHeight) {
        width = height * windowWidth / windowHeight;
        node.setLocalScale(windowHeight / height, windowHeight / height, 1);
        title.node.setLocalTranslation((width - title.width()) / 2, height * .27f, 0);
        subtitle.node.setLocalTranslation((width - subtitle.width()) / 2, height * .18f, 0);
    }

    private Picture picture(AssetManager assets, String file, float size) {
        Picture p = new Picture(file);
        p.setImage(assets, file, true);
        p.setWidth(size * unit);
        p.setHeight(size * unit);
        node.attachChild(p);
        return p;
    }

    private Label label(BitmapFont font, float size) {
        Label l = new Label(font, size * unit, new ColorRGBA(1, .96f, .86f, 1));
        node.attachChild(l.node);
        return l;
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
        title.text(big);
        subtitle.text(small);
        messageTime = 0;
        messageLength = seconds;
    }

    public void update(Session session, float tpf) {
        messageTime += tpf;
        float fade = Math.min(FastMath.clamp(messageTime / .25f, 0, 1), FastMath.clamp((messageLength - messageTime) / .4f, 0, 1));
        title.alpha(fade);
        subtitle.alpha(fade);

        if (session.getMangoes() != shownMangoes) {
            mangoPop = shownMangoes < 0 ? 0 : 1;
            shownMangoes = session.getMangoes();
            mangoes.text(Integer.toString(shownMangoes));
        }
        if (session.getLanternCount() != shownLanterns) {
            shownLanterns = session.getLanternCount();
            lanterns.text(Integer.toString(shownLanterns));
        }
        int parts = Math.max(0, session.getPlayer().getHealth());
        if (parts != shownHealth) {
            healthPop = shownHealth < 0 ? 0 : 1;
            shownHealth = parts;
            for (int i = 0; i < HEALTH_FRAMES; i++) {
                health[i].setCullHint(i == Math.max(parts, 1) - 1 ? com.jme3.scene.Spatial.CullHint.Inherit : com.jme3.scene.Spatial.CullHint.Always);
            }
        }
        mangoPop *= (float) Math.exp(-9 * tpf);
        healthPop *= (float) Math.exp(-6 * tpf);
        float top = height - 4 * unit;
        for (Picture p : health) {
            float s = 13 * unit * (1 + .25f * healthPop);
            p.setWidth(s);
            p.setHeight(s);
            p.setPosition(4 * unit, top - 6.5f * unit - s / 2);
        }
        // the fireflies of the glow; they appear while it is used and leave when it is full
        PlayerBody player = session.getPlayer();
        glowTime = player.getGlow() < 1 || player.getMove() == Move.WINGS ? 1.5f : glowTime - tpf;
        shownGlow += (player.getGlow() - shownGlow) * Math.min(1, 12 * tpf);
        for (int i = 0; i < glow.length; i++) {
            float lit = FastMath.clamp(shownGlow * glow.length - i, 0, 1);
            float seen = FastMath.clamp(glowTime * 2, 0, 1);
            glow[i].getMaterial().setColor("Color", new ColorRGBA(.35f + .65f * lit, .30f + .48f * lit, .25f, seen * (.35f + .65f * lit)));
            float angle = (-.1f - i * .2f) * FastMath.HALF_PI;
            glow[i].setPosition(10.5f * unit + FastMath.sin(angle + FastMath.PI) * 10 * unit - 3.5f * unit,
                    top - 6.5f * unit - FastMath.cos(angle) * 10 * unit - 3.5f * unit);
        }
        float right = width - 4 * unit;
        mangoes.node.setLocalTranslation(right - 12 * unit, top - .7f * unit, 0);
        lanterns.node.setLocalTranslation(right - 12 * unit, top - 9.7f * unit, 0);
        float s = 7 * unit * (1 + .3f * mangoPop);
        mangoIcon.setWidth(s);
        mangoIcon.setHeight(s);
        mangoIcon.setPosition(right - 17 * unit - s / 2, top - 3.5f * unit - s / 2);
        lanternIcon.setPosition(right - 20.5f * unit, top - 16 * unit);
    }

    public Node getNode() {
        return node;
    }
}
