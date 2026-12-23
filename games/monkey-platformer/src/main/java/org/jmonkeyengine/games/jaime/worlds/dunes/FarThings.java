package org.jmonkeyengine.games.jaime.worlds.dunes;

import com.jme3.material.Material;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import com.jme3.scene.instancing.InstancedNode;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Mango;

/**
 * Keeps small things cheap that are far away. The desert is so open that nearly all of them are in the picture at any
 * time, each drawn once more for every shadow map. Beyond some distance all mangoes are drawn together, and the other
 * things throw no shadow.
 */
final class FarThings {

    private static final float FAR = 30;
    /** Nearer than this, a mango is an object of its own, which lamps can light. */
    private static final float FAR_MANGO = 12;
    /** How much nearer a far thing has to come to count as near, so that it does not change back and forth. */
    private static final float SLACK = 2;

    private static final class Thing {
        final Map<Geometry, ShadowMode> modes = new HashMap<>();
        Spatial twin;
        boolean far;
    }

    private final Map<Entity, Thing> things = new HashMap<>();
    private final Map<String, Material> instanced = new HashMap<>();
    /** It hangs beside the level and not in it, because the lamps of the whole level would reach it as one object. */
    private final InstancedNode mangoes = new InstancedNode("Far mangoes");

    FarThings() {
        mangoes.setShadowMode(ShadowMode.Cast);
    }

    void update(Session session) {
        Node world = session.getScene().getParent();
        if (world == null) {
            return;                                            // nobody looks
        }
        if (mangoes.getParent() != world) {
            world.attachChild(mangoes);
            mangoes.addControl(new LeavesWith(session.getScene()));
        }
        for (Iterator<Map.Entry<Entity, Thing>> i = things.entrySet().iterator(); i.hasNext();) {
            Map.Entry<Entity, Thing> next = i.next();
            if (next.getKey().isRemoved()) {
                if (next.getValue().twin != null) {
                    next.getValue().twin.removeFromParent();
                }
                i.remove();
            }
        }
        boolean more = false;
        for (Entity entity : session.getEntities()) {
            Node node = entity.getNode();
            Thing thing = things.computeIfAbsent(entity, k -> new Thing());
            float distance = node.getLocalTranslation().distance(session.getCamera().getLocation());
            float reach = entity instanceof Mango ? FAR_MANGO : FAR;
            boolean far = distance > (thing.far ? reach - SLACK : reach);
            boolean changed = far != thing.far;
            thing.far = far;
            if (!(entity instanceof Mango)) {
                if (changed) {
                    setShadow(node, thing, !far);
                }
                continue;
            }
            if (changed) {
                node.setCullHint(far ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
                if (far) {
                    thing.twin = twin(node);
                    mangoes.attachChild(thing.twin);
                    more = true;
                } else {
                    thing.twin.removeFromParent();
                    thing.twin = null;
                }
            }
            if (far) {
                thing.twin.setLocalTransform(node.getWorldTransform());
            }
        }
        if (more) {
            mangoes.instance();
        }
    }

    private Spatial twin(Node node) {
        Node twin = node.clone(false);
        twin.setCullHint(Spatial.CullHint.Inherit);
        for (Geometry g : twin.descendantMatches(Geometry.class)) {
            Material plain = g.getMaterial();                  // every mango has its own copy
            g.setMaterial(instanced.computeIfAbsent(plain.getName(), k -> {
                Material material = plain.clone();
                material.setBoolean("UseInstancing", true);
                return material;
            }));
        }
        return twin;
    }

    private static void setShadow(Node node, Thing thing, boolean on) {
        if (on) {
            thing.modes.forEach(Spatial::setShadowMode);
            return;
        }
        thing.modes.clear();
        for (Geometry g : node.descendantMatches(Geometry.class)) {
            thing.modes.put(g, g.getLocalShadowMode());
            // what others throw on it stays
            boolean receives = g.getShadowMode() == ShadowMode.CastAndReceive || g.getShadowMode() == ShadowMode.Receive;
            g.setShadowMode(receives ? ShadowMode.Receive : ShadowMode.Off);
        }
    }

    /** Takes its node out of the world together with the level. */
    private static final class LeavesWith extends AbstractControl {

        private final Node level;

        private LeavesWith(Node level) {
            this.level = level;
        }

        @Override
        protected void controlUpdate(float tpf) {
            if (level.getParent() == null) {
                Spatial node = spatial;
                node.removeControl(this);
                node.removeFromParent();
            }
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
        }
    }
}
