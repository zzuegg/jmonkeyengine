package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Mango;
import org.jmonkeyengine.games.jaime.entity.WindChime;

/**
 * Keeps small things cheap. The desert is so open that nearly all of them are in the picture at any time, each drawn
 * several times for the shadows, although nobody can make them out. The player sees no difference: things shrink to
 * nothing where they are only a few pixels tall, and lose shadows that are smaller than that.
 */
final class FarThings {

    private static final float SHADOWS = 30;
    private static final float GONE = 62;
    private static final float SHRINKS = 50;

    private static final class Thing {
        final Map<Geometry, ShadowMode> modes = new HashMap<>();
        boolean shadow = true;
    }

    private final Map<Entity, Thing> things = new HashMap<>();

    /** @param eye where the camera is */
    void update(Session session, Vector3f eye) {
        for (Iterator<Entity> i = things.keySet().iterator(); i.hasNext();) {
            if (i.next().isRemoved()) {
                i.remove();
            }
        }
        for (Entity e : session.getEntities()) {
            Node node = e.getNode();
            float distance = node.getLocalTranslation().distance(eye);
            if (e instanceof Mango || e instanceof WindChime) {
                node.setCullHint(distance > GONE ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
                node.setLocalScale(Math.min(1, Math.max(.01f, (GONE - distance) / (GONE - SHRINKS))));
            }
            Thing thing = things.computeIfAbsent(e, k -> new Thing());
            boolean shadow = distance < SHADOWS;
            if (shadow != thing.shadow) {
                thing.shadow = shadow;
                setShadow(node, thing, shadow);
            }
        }
    }

    private static void setShadow(Node node, Thing thing, boolean on) {
        if (on) {
            thing.modes.forEach(Spatial::setShadowMode);
            return;
        }
        thing.modes.clear();
        node.depthFirstTraversal(s -> {
            if (s instanceof Geometry g) {
                thing.modes.put(g, g.getLocalShadowMode());
                // what others throw on it stays
                boolean receives = g.getShadowMode() == ShadowMode.CastAndReceive || g.getShadowMode() == ShadowMode.Receive;
                g.setShadowMode(receives ? ShadowMode.Receive : ShadowMode.Off);
            }
        });
    }
}
