package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.Locale;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A heap of scrap that Quick Fix turns into a gadget; fixing it again makes the next one. A gadget works along
 * the marker's own up direction, so a tilted marker gives a tilted spring or a fan that blows sideways.
 */
public final class Scrap extends Entity {

    public enum Gadget { PILE, SPRING, FAN, MAGNET }

    /** How far a fan blows. */
    public static final float WIND = 8;
    /** How far a magnet pulls. */
    public static final float PULL = 12;
    private static final float SPRING_SPEED = 24.2f;           // about 9 m straight up
    private static final float WIDTH = .95f;

    private final Vector3f at;
    private final Vector3f up;
    private final Spatial[] models = new Spatial[Gadget.values().length];
    private final Spatial blades;
    private Gadget gadget;
    private float squash;                                       // of the spring, and of any new gadget
    private float built = 9;
    private float time;

    public Scrap(Session session, Level.Marker marker) {
        at = marker.position();
        up = marker.rotation().mult(Vector3f.UNIT_Y);
        gadget = Gadget.valueOf(marker.text("gadget", "pile").toUpperCase(Locale.ROOT));
        Node model = (Node) session.getAssets().loadModel("Models/Gadgets/Gadgets.gltf");
        for (Gadget g : Gadget.values()) {
            String name = g.name().charAt(0) + g.name().substring(1).toLowerCase(Locale.ROOT);
            models[g.ordinal()] = model.getChild(name);
        }
        blades = model.getChild("Blades");
        model.setShadowMode(ShadowMode.CastAndReceive);
        node.attachChild(model);
        node.setLocalTranslation(at);
        node.setLocalRotation(marker.rotation());
    }

    /** Builds the next gadget. */
    public void fix(Session session) {
        gadget = gadget == Gadget.MAGNET ? Gadget.SPRING : Gadget.values()[gadget.ordinal() + 1];
        built = 0;
        session.getSounds().pitch(Sounds.Id.CHECKPOINT, at, .9f + .2f * gadget.ordinal());
        session.getEffects().sparks(at.add(up.mult(.5f)), 18, 4, new ColorRGBA(1, .75f, .3f, 1));
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        built += dt;
        PlayerBody player = session.getPlayer();
        Vector3f d = player.getPosition().subtract(at);
        float along = d.dot(up);
        float across = d.subtractLocal(up.mult(along)).length();
        if (gadget == Gadget.SPRING && built > .3f && session.isPlaying()) {
            if (across < WIDTH && along > -.3f && along < .75f && player.getVelocity().dot(up) < 1) {
                player.throwAt(up.mult(SPRING_SPEED));
                squash = 1;
                session.getSounds().play(Sounds.Id.BONK, at, 1.2f, .05f);
            }
        } else if (gadget == Gadget.FAN && along > -.5f && along < WIND && across < WIDTH + .15f) {
            // weaker further away: he hovers half way up, and only a balloon or a copter reaches the end
            player.blow(up, 15 * FastMath.sqrt(1 - Math.max(0, along) / WIND));
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        squash *= (float) Math.exp(-5 * tpf);
        for (Gadget g : Gadget.values()) {
            models[g.ordinal()].setCullHint(g == gadget ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        }
        float pop = built > .8f ? 0 : FastMath.sin(built * 22) * (float) Math.exp(-6 * built) * .45f;
        float stretch = 1 + pop + squash * FastMath.sin(time * 40) * .5f;
        models[gadget.ordinal()].setLocalScale(1 / FastMath.sqrt(stretch), stretch, 1 / FastMath.sqrt(stretch));
        if (gadget == Gadget.FAN) {
            blades.setLocalRotation(new Quaternion().fromAngleAxis(time * 17 % FastMath.TWO_PI, Vector3f.UNIT_Y));
            if (FastMath.nextRandomFloat() < tpf * 12) {
                session.getEffects().dust(at.add(up.mult(1 + 4 * FastMath.nextRandomFloat())), 1, .3f, new ColorRGBA(1, 1, 1, .25f));
            }
        }
    }

    public Gadget getGadget() {
        return gadget;
    }

    public Vector3f getPosition() {
        return at;
    }

    /** The direction in which the gadget works. */
    public Vector3f getUp() {
        return up;
    }
}
