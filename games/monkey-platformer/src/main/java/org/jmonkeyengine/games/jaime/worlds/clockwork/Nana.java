package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Friend;
import org.jmonkeyengine.games.jaime.entity.Puppet;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;

/**
 * Nana Orang, who built half of this place, locked up behind the tickets. Any attack opens her cage, and then she is a
 * friend like the others. The mesh of the marker is the cage; its extras are those of a friend.
 */
final class Nana extends Entity {

    private final Level.Marker marker;
    private final Puppet puppet;
    private final Vector3f at;

    Nana(Session session, Level.Marker m) {
        marker = m;
        at = m.position().clone();
        puppet = new Puppet(session.getAssets(), session.getCamera(), m.text("who", "NanaOrang"));
        node.attachChild(puppet.getModel());
        node.setLocalTranslation(at);
        node.setLocalRotation(m.rotation());
        puppet.play("Wave", 0);
    }

    /** True if Jaime was here before and has her mask already. */
    static boolean isFree(Session session, Level.Marker m) {
        return session.getPlayer().getAbilities().contains(Ability.valueOf(m.text("teaches", "QUICK_FIX")));
    }

    /** Opens the cage. */
    static Friend free(Session session, Level.Marker m) {
        m.node().removeFromParent();
        return new Friend(session, m);
    }

    @Override
    public void step(Session session, float dt) {
        PlayerBody jaime = session.getPlayer();
        Vector3f p = jaime.getPosition();
        float far = FastMath.sqrt(FastMath.sqr(p.x - at.x) + FastMath.sqr(p.z - at.z));
        if (jaime.isAttacking() && far < 2 && Math.abs(p.y - at.y) < 1.8f) {
            session.getSounds().play(Sounds.Id.BONK, at);
            session.getSounds().play(Sounds.Id.CHECKPOINT, at);
            session.getEffects().sparks(at.add(0, 1, 0), 40, 5, new ColorRGBA(1, .8f, .3f, 1));
            session.add(free(session, marker));
            remove();
        }
    }
}
