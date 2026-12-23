package org.jmonkeyengine.games.jaime.worlds.maestro;

import com.jme3.anim.AnimComposer;
import com.jme3.anim.crowd.CrowdNode;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.shared.monkey.Villagers;

/**
 * The villagers on the steps around the stage. The maestro has bored them for years, so half of them sleep. Every right
 * note wins some of them over, and they cheer on the beat.
 */
public final class Audience {

    private static final Villagers.Dress[] DRESSES = Villagers.Dress.values();

    private final CrowdNode crowd = new CrowdNode("Audience");
    /** In the order in which Jaime wins them. */
    private final List<Guest> guests = new ArrayList<>();
    private int fans = -1;

    private static final class Guest {
        final AnimComposer animation;
        final String bored;
        String clip = "";

        Guest(Spatial model, String bored) {
            AnimComposer[] found = new AnimComposer[1];         // it sits somewhere below the root of the model
            model.depthFirstTraversal(s -> found[0] = s.getControl(AnimComposer.class) != null ? s.getControl(AnimComposer.class) : found[0]);
            animation = found[0];
            this.bored = bored;
        }

        void play(String next) {
            if (!clip.equals(next)) {
                clip = next;
                animation.setCurrentAction(next);
            }
        }
    }

    public Audience(Session session) {
        Villagers villagers = new Villagers(session.getAssets());
        Random random = new Random(4);
        for (Level.Marker seat : session.getLevel().getMarkers()) {
            if (!seat.kind().equals("seat")) {
                continue;
            }
            String name = Villagers.NAMES.get(random.nextInt(Villagers.NAMES.size()));
            Spatial model = villagers.create(name, DRESSES[random.nextInt(DRESSES.length)]);
            model.setLocalTranslation(seat.position());
            model.setLocalRotation(new Quaternion().fromAngleAxis(seat.yaw() + random.nextFloat(-.25f, .25f), Vector3f.UNIT_Y));
            model.setLocalScale(random.nextFloat(.92f, 1.08f));
            model.setShadowMode(ShadowMode.CastAndReceive);
            crowd.addCharacter(model);
            crowd.setBakedClips(model, villagers.getBakedClips(name));
            guests.add(new Guest(model, random.nextBoolean() ? "Sleep" : "Idle"));
        }
        Collections.shuffle(guests, random);
        session.getScene().attachChild(crowd);
        show(0);
    }

    /** @param share how many of them are on Jaime's side, from 0 to 1 */
    public void show(float share) {
        int now = (int) FastMath.ceil(guests.size() * share);
        if (now == fans) {
            return;
        }
        fans = now;
        for (int i = 0; i < guests.size(); i++) {
            Guest guest = guests.get(i);
            guest.play(i < fans ? "Cheer" : guest.bored);
        }
    }
}
