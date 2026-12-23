package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Puppet;
import org.jmonkeyengine.games.jaime.world.Level;

/** Somebody from the harbor. Sleeps wherever the Hush came over him, and wakes up when light reaches him. */
final class Villager extends Entity {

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
        puppet = create(session, marker.text("who", "Skipper"), place);
        node.attachChild(puppet.getModel());
        node.setLocalTranslation(place);
        puppet.play("Sleep", 0);
    }

    /** Villagers of one shape differ a little in size, depending on their place. */
    static Puppet create(Session session, String who, Vector3f place) {
        Puppet puppet = new Puppet(session.getAssets(), session.getCamera(), "Villager" + who);
        puppet.getModel().setLocalScale(1.02f + .06f * FastMath.sin(place.x * 7 + place.z * 13));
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
                gesture("Cheer", 2);
                session.getSounds().pitch(Sounds.Id.CHIME, place, 1.5f);
            } else {
                puppet.play("Sleep", .4f);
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
