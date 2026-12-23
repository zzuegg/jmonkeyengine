package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.Set;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Puppet;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.monkey.Fur;

/** Somebody from the harbor. Sleeps wherever the Hush came over him, and wakes up when light reaches him. */
final class Villager extends Entity {

    /** What the friends and the bandits wear, but nobody else. */
    private static final Set<String> COSTUME = Set.of("Mask", "MaskEnds", "Sack", "SackTie", "Hat", "HatEdge", "Badge", "Sash", "SashEnds",
            "Goggles", "GoggleCups", "Lenses", "Pin", "Tools", "Handle");
    private static final ColorRGBA[] FURS = {new ColorRGBA(1.5f, 1.1f, .8f, 1), new ColorRGBA(.55f, .5f, .5f, 1), new ColorRGBA(1.2f, 1.25f, 1.35f, 1),
        new ColorRGBA(1.3f, .75f, .5f, 1)};
    private static final ColorRGBA[] CLOTHES = {new ColorRGBA(.35f, 1.1f, 1.2f, 1), new ColorRGBA(1.5f, .55f, .4f, 1), new ColorRGBA(1.4f, 1.1f, .4f, 1),
        new ColorRGBA(.6f, .7f, 1.7f, 1)};
    private static final float GREETS = 6;

    private final LightField field;
    private final Vector3f place;
    private final Puppet puppet;
    private final float late;
    private float awake;
    private boolean up;
    private boolean greeted;
    private float gesture;
    private float snore;
    private final float home;
    private float facing;

    Villager(Session session, Level.Marker marker, LightField field) {
        this.field = field;
        place = marker.position().clone();
        home = facing = marker.yaw();
        late = .6f + .5f * FastMath.sin(place.x * 3 + place.z);
        puppet = dress(session, marker.text("who", "Bandit"), place);
        node.attachChild(puppet.getModel());
        node.setLocalTranslation(place);
        puppet.play("Defeat", 0);
    }

    /** One of the cast without its costume, in colors and a size that depend on the place. */
    static Puppet dress(Session session, String who, Vector3f place) {
        Puppet puppet = new Puppet(session.getAssets(), session.getCamera(), who);
        int look = Math.abs(Math.round(place.x * 7 + place.z * 13));
        ColorRGBA fur = FURS[look % FURS.length];
        ColorRGBA cloth = CLOTHES[look / FURS.length % CLOTHES.length];
        Fur shells = puppet.getModel().getControl(Fur.class);
        if (shells != null) {
            shells.getMaterial().setColor("BaseColor", fur);
        }
        for (Spatial s : ((Node) puppet.getModel()).descendantMatches(Spatial.class)) {
            if (s.getName() != null && COSTUME.contains(s.getName())) {
                s.setCullHint(Spatial.CullHint.Always);
            } else if (s instanceof Geometry g && g.getMaterial() != null) {
                String material = g.getMaterial().getName();
                if ("Fur".equals(material) || "Cloth".equals(material)) {
                    g.setMaterial(g.getMaterial().clone());
                    g.getMaterial().setColor("BaseColor", "Fur".equals(material) ? fur : cloth);
                }
            }
        }
        puppet.getModel().setLocalScale(.86f + .05f * (look % 5));
        return puppet;
    }

    boolean isAwake() {
        return up;
    }

    @Override
    public void step(Session session, float dt) {
        awake = field.isLit(place) ? Math.min(late + 1, awake + dt) : Math.max(0, awake - dt * .5f);
        boolean now = up ? awake > 0 : awake > late;
        gesture -= dt;
        if (now != up) {
            up = now;
            if (up) {
                gesture("Victory", 2);
                session.getSounds().pitch(Sounds.Id.CHIME, place, 1.5f);
            } else {
                puppet.play("Defeat", .4f);
            }
        }
        Vector3f to = session.getPlayer().getPosition().subtract(place);
        float distance = to.length();
        if (!up) {
            snore -= dt;
            if (snore < 0) {
                snore = 2.1f;
                session.getEffects().dust(place.add(0, .8f, 0), 1, .5f, new ColorRGBA(.8f, .85f, 1, .5f));
            }
            return;
        }
        float wanted = distance < GREETS ? FastMath.atan2(to.x, to.z) : home;
        facing += FastMath.clamp(FastMath.normalize(wanted - facing, -FastMath.PI, FastMath.PI), -3 * dt, 3 * dt);
        if (distance < GREETS && !greeted && gesture <= 0) {
            greeted = true;
            gesture("Wave", 1.8f);
        } else if (distance > GREETS * 1.6f) {
            greeted = false;
        }
        if (gesture <= 0) {
            puppet.play("Idle", .25f);
        }
    }

    private void gesture(String clip, float seconds) {
        puppet.play(clip, .2f);
        gesture = seconds;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        node.setLocalRotation(new Quaternion().fromAngleAxis(facing, Vector3f.UNIT_Y));
    }
}
