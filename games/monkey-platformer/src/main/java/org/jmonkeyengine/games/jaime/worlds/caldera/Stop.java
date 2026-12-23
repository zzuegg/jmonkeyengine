package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.shape.Box;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * A stone key that belongs to a geyser. Pounding it moves the geyser to the next beat. Its row of four lights shows
 * the bar: the lit one is the geyser's beat, and it flashes with it.
 *
 * <p>Marker "stop": "group" and "order" of its geyser.
 */
final class Stop extends Entity implements Beating {

    private static final ColorRGBA DARK = new ColorRGBA(.05f, .05f, .06f, 1);
    private static final ColorRGBA LIT = new ColorRGBA(.9f, .35f, .05f, 1);
    private static final ColorRGBA FLASH = new ColorRGBA(1, .95f, .7f, 1);
    private static final ColorRGBA RIGHT = new ColorRGBA(.15f, .8f, .35f, 1);

    private final Vector3f at;
    private final String group;
    private final int order;
    private final Geometry[] lights = new Geometry[Heart.BAR];
    private boolean pressed;
    private float flash;

    Stop(Session session, Level.Marker marker) {
        at = marker.position().clone();
        group = marker.text("group", "geysers");
        order = (int) marker.number("order", 1);
        for (int i = 0; i < lights.length; i++) {
            lights[i] = new Geometry("Light", new Box(.16f, .16f, .05f));
            // read from left to right by someone who looks along +Z
            lights[i].setLocalTranslation((1.5f - i) * .42f, 1.1f, .95f);
            lights[i].setMaterial(new Material(session.getAssets(), "Common/MatDefs/Misc/Unshaded.j3md"));
            node.attachChild(lights[i]);
        }
        node.setLocalTranslation(at);
        node.setLocalRotation(marker.rotation());
    }

    @Override
    public void beat(Session session, Heart heart) {
        Geyser g = ((CalderaRules) session.getRules()).geyser(group, order);
        if (heart.isBeat() && heart.getBeat() % Heart.BAR + 1 == g.getBeat()) {
            flash = 1;
        }
    }

    @Override
    public void step(Session session, float dt) {
        Vector3f p = session.getPlayer().getPosition();
        boolean now = session.getPlayer().getMove() == Move.POUND_LAND && Math.abs(p.x - at.x) < 1 && Math.abs(p.z - at.z) < 1
                && Math.abs(p.y - at.y) < 1;
        if (now && !pressed) {
            CalderaRules rules = (CalderaRules) session.getRules();
            Geyser g = rules.geyser(group, order);
            g.shift();
            session.getSounds().pitch(Sounds.Id.CHIME, at, g.getPitch());
            rules.listen(session, group);
        }
        pressed = now;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        flash *= (float) Math.exp(-6 * tpf);
        CalderaRules rules = (CalderaRules) session.getRules();
        int beat = rules.geyser(group, order).getBeat();
        boolean solved = session.getQuests().isComplete(group);
        for (int i = 0; i < lights.length; i++) {
            ColorRGBA c = i + 1 == beat ? new ColorRGBA().interpolateLocal(solved ? RIGHT : LIT, FLASH, flash) : DARK;
            lights[i].getMaterial().setColor("Color", c);
        }
    }
}
