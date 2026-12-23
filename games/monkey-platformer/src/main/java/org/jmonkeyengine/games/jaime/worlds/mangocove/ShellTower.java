package org.jmonkeyengine.games.jaime.worlds.mangocove;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Shell;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.level.LevelLoader;

/** Counts the shells that stand on each other on its plinth. It is done when Jaime stands on top of enough of them. */
final class ShellTower extends Entity {

    private static final Vector3f POST = new Vector3f(0, 0, -1.25f);
    private static final float PLINTH = 1.1f;
    private static final float OVERLAP = .6f;                  // how far apart the middles of two stacked shells can be

    private final Vector3f base;
    private final String group;
    private final Spatial[] bands;
    private Shell top;
    private int count;
    private boolean done;

    ShellTower(Session session, Level.Marker marker) {
        base = marker.position().clone();
        group = marker.text("group", "tower");
        session.getQuests().add(group, false);
        LevelLoader loader = new LevelLoader(session.getAssets());
        bands = new Spatial[(int) marker.number("shells", 5)];
        for (int i = 0; i < bands.length; i++) {
            bands[i] = loader.loadModel("Models/Cove/TowerBand.gltf");
            bands[i].setLocalTranslation(POST.x, (i + 1) * Shell.HEIGHT - .02f, POST.z);
            bands[i].setCullHint(Spatial.CullHint.Always);
            node.attachChild(bands[i]);
        }
        node.setShadowMode(ShadowMode.Off);
        node.setLocalTranslation(base);
    }

    @Override
    public void step(Session session, float dt) {
        int before = count;
        top = null;
        count = 0;
        for (Shell next = above(session, null); next != null && count < bands.length; next = above(session, top)) {
            top = next;
            count++;
        }
        if (!done && count > before) {
            session.getSounds().pitch(Sounds.Id.CHIME, base, (float) Math.pow(2, (count - 1) / 6.0));
        }
        if (!done && count == bands.length && isOn(session.getPlayer(), top)) {
            done = true;
            session.getQuests().advance(group, 0);
            session.getEffects().sparks(session.getPlayer().getPosition(), 40, 5, new ColorRGBA(.4f, .9f, 1, 1));
        }
    }

    /** The highest shell of the tower, or null. */
    Shell getTop() {
        return top;
    }

    int getCount() {
        return count;
    }

    Vector3f getBase() {
        return base;
    }

    /** The shell that stands on the given one, or on the plinth itself for null. */
    private Shell above(Session session, Shell below) {
        Vector3f on = below == null ? base : below.getPosition();
        float reach = below == null ? PLINTH : OVERLAP;
        float y = below == null ? base.y : on.y + Shell.HEIGHT;
        for (Entity e : session.getEntities()) {
            if (e instanceof Shell s && !s.isRemoved() && !s.isHeld() && !s.isSliding()
                    && Math.abs(s.getPosition().y - y) < .12f && isWithin(s.getPosition(), on, reach)) {
                return s;
            }
        }
        return null;
    }

    private static boolean isOn(PlayerBody player, Shell shell) {
        Vector3f p = player.getPosition();
        return player.isGrounded() && Math.abs(p.y - shell.getPosition().y - Shell.HEIGHT) < .15f
                && isWithin(p, shell.getPosition(), OVERLAP);
    }

    private static boolean isWithin(Vector3f a, Vector3f b, float reach) {
        return FastMath.sqr(a.x - b.x) + FastMath.sqr(a.z - b.z) < reach * reach;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        for (int i = 0; i < bands.length; i++) {
            bands[i].setCullHint(i < count ? Spatial.CullHint.Inherit : Spatial.CullHint.Always);
        }
    }
}
