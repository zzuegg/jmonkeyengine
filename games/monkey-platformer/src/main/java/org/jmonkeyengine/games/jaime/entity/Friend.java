package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Cylinder;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Someone to talk to. A friend with a group sleeps until everything in the group is done. A friend who teaches an
 * ability lends Jaime the mask for it at the end of the first talk.
 */
public final class Friend extends Entity {

    private static final float NEAR = 2.4f;
    /** Long enough for a player who still presses the button. */
    private static final float QUIET = 4;
    private static final float GREETS = 7;
    private static final float HOP_TIME = .35f;

    private final Puppet puppet;
    private final Vector3f place;
    private final String[] says;
    private final Ability teaches;
    private final String group;
    private final float home;
    private float facing;
    private float previousFacing;
    private float quiet;                                      // seconds until he can be talked to again, if Jaime stays
    private boolean asleep;
    private boolean greeted;
    private float snore;
    private float gesture;                                    // seconds that a wave or a cheer still takes
    private int shaken;
    private float hop = -1;

    public Friend(Session session, Level.Marker marker) {
        place = marker.position().clone();
        home = facing = previousFacing = marker.yaw();
        says = marker.text("says", "Oo-oo!").split("\\|");
        String ability = marker.text("teaches", null);
        teaches = ability == null ? null : Ability.valueOf(ability);
        group = marker.text("group", null);
        asleep = group != null && (teaches == null || !session.getPlayer().getAbilities().contains(teaches));
        puppet = new Puppet(session.getAssets(), session.getCamera(), marker.text("who", "Kiki"));
        node.attachChild(puppet.getModel());
        node.setLocalTranslation(place);
        session.getLevel().getWorld().add(body());
        if (asleep) {
            puppet.playFirst(0, "Defeat");
        }
    }

    /** Nobody walks through a friend. */
    private CollisionMesh body() {
        float radius = Math.max(.25f, puppet.getMember().getRadius());
        float height = puppet.getMember().getHeight() * .8f;
        Node shape = new Node();
        Geometry pillar = new Geometry("Body", new Cylinder(2, 10, radius, height, true));
        pillar.setLocalRotation(new Quaternion().fromAngleAxis(FastMath.HALF_PI, Vector3f.UNIT_X));
        pillar.setLocalTranslation(0, height / 2, 0);
        shape.attachChild(pillar);
        shape.updateGeometricState();
        CollisionMesh mesh = CollisionMesh.of(shape, Matrix4f.IDENTITY);
        mesh.moveTo(place, Quaternion.IDENTITY, 0);
        return mesh;
    }

    @Override
    public void step(Session session, float dt) {
        previousFacing = facing;
        gesture -= dt;
        hop = hop < 0 || hop > HOP_TIME ? -1 : hop + dt;
        if (asleep) {
            sleep(session, dt);
            return;
        }
        Vector3f to = session.getPlayer().getPosition().subtract(place);
        float distance = to.length();
        boolean talking = session.isTalkingTo(this);
        float wanted = distance < GREETS ? FastMath.atan2(to.x, to.z) : home;
        float diff = FastMath.normalize(wanted - facing, -FastMath.PI, FastMath.PI);
        facing += FastMath.clamp(diff, -4 * dt, 4 * dt);
        if (talking) {
            puppet.playFirst(.2f, "IdleScratch", "Idle");
        } else if (distance < GREETS && !greeted) {
            greeted = true;
            gesture("Wave", 1.8f);
        } else if (distance > GREETS * 1.5f) {
            greeted = false;
        }
        if (!talking && gesture <= 0) {
            puppet.play("Idle", .25f);
        }
        quiet = distance > NEAR * 1.2f ? 0 : quiet - dt;
        if (!talking && quiet <= 0 && distance < NEAR && session.isPlaying() && session.getPlayer().isGrounded()) {
            session.offer("Talk to " + puppet.getMember().getTitle(), () -> session.talk(this));
        }
    }

    private void gesture(String clip, float seconds) {
        puppet.play(clip, .2f);
        gesture = seconds;
    }

    private void sleep(Session session, float dt) {
        int done = session.getQuests().getDone(group);
        if (done != shaken) {
            shaken = done;
            hop = 0;                                           // something moved him, but he sleeps on
        }
        snore -= dt;
        if (snore < 0) {
            snore = 1.6f;
            session.getEffects().dust(place.add(0, puppet.getMember().getHeight() * .8f, 0), 1, .5f, new ColorRGBA(.8f, .85f, 1, .5f));
        }
        if (session.getQuests().isComplete(group)) {
            asleep = false;
            gesture("Victory", 2.2f);
            session.getSounds().play(Sounds.Id.CHECKPOINT, place);
            session.getEffects().sparks(place.add(0, 1, 0), 24, 4, new ColorRGBA(1, .8f, .3f, 1));
        }
    }

    /** What this friend says, one part after the other. */
    public String[] getLines() {
        return says;
    }

    /** Where he stands. */
    public Vector3f getPlace() {
        return place;
    }

    public String getName() {
        return puppet.getMember().getTitle();
    }

    /** The end of a talk. */
    public void bye(Session session) {
        quiet = QUIET;
        if (teaches != null && !session.getPlayer().getAbilities().contains(teaches)) {
            gesture("Victory", 2.2f);
            session.teach(teaches);
        } else {
            gesture("Wave", 1.8f);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        float turn = FastMath.normalize(facing - previousFacing, -FastMath.PI, FastMath.PI);
        node.setLocalRotation(new Quaternion().fromAngleAxis(previousFacing + turn * alpha, Vector3f.UNIT_Y));
        float t = hop < 0 ? 0 : Math.min(1, hop / HOP_TIME);
        node.setLocalTranslation(place.x, place.y + 4 * .35f * t * (1 - t), place.z);
    }
}
