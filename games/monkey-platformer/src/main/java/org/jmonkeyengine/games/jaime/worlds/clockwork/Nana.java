package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Spatial;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Puppet;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/** Nana Orang, who built half of this place, locked up behind the tickets. Any attack opens her cage. */
final class Nana extends Entity {

    private final Puppet puppet;
    private final Spatial cage;
    private final Vector3f at;
    private boolean free;
    private float time;

    /** @param m the mesh of the marker is the cage */
    Nana(Session session, Level.Marker m) {
        at = m.position().clone();
        cage = m.node();
        puppet = new Puppet(session.getAssets(), session.getCamera(), "NanaOrang");
        node.attachChild(puppet.getModel());
        node.setLocalTranslation(at);
        node.setLocalRotation(m.rotation());
        puppet.play("Wave", 0);
    }

    @Override
    public void step(Session session, float dt) {
        time += dt;
        if (free) {
            if (time > 2.4f) {
                puppet.play("Idle", .3f);
            }
            return;
        }
        PlayerBody jaime = session.getPlayer();
        Vector3f p = jaime.getPosition();
        float far = FastMath.sqrt(FastMath.sqr(p.x - at.x) + FastMath.sqr(p.z - at.z));
        if (jaime.isAttacking() && far < 2 && Math.abs(p.y - at.y) < 1.8f) {
            free = true;
            time = 0;
            cage.removeFromParent();
            puppet.play("Victory", .1f);
            session.getSounds().play(Sounds.Id.BONK, at);
            session.getSounds().play(Sounds.Id.CHECKPOINT, at);
            session.getEffects().sparks(at.add(0, 1, 0), 40, 5, new ColorRGBA(1, .8f, .3f, 1));
            jaime.learn(Ability.QUICK_FIX);
            jaime.wear(Ability.QUICK_FIX);                    // her mask is her thanks
        }
    }

    boolean isFree() {
        return free;
    }
}
