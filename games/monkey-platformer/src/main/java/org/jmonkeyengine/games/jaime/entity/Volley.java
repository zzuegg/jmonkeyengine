package org.jmonkeyengine.games.jaime.entity;

import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/** A shell that someone has bowled at Jaime. It hurts him, unless he jumps over it or whips it back. */
public final class Volley {

    private static final ColorRGBA SPARKS = new ColorRGBA(1, .9f, .5f, 1);

    private final Shell shell;
    private boolean returning;

    /**
     * @param shell lies where it starts
     * @param way where to, flat and of length one
     */
    public Volley(Shell shell, Vector3f way, float speed) {
        this.shell = shell;
        shell.push(way, speed);
    }

    /**
     * Looks after the shell for one step.
     *
     * @param back where it goes when Jaime whips it back
     * @param faster how much speed the whip adds
     * @return false when it is over: the shell has hit him, or has stopped
     */
    public boolean step(Session session, Vector3f back, float faster) {
        if (shell.isRemoved() || !shell.isSliding()) {
            return false;
        }
        if (returning || !session.isPlaying()) {
            return true;
        }
        PlayerBody player = session.getPlayer();
        Vector3f d = player.getPosition().subtract(shell.getPosition());
        float distance = FastMath.sqrt(d.x * d.x + d.z * d.z);
        if (player.isAttacking() && distance < 1.7f && Math.abs(d.y) < 1.2f) {
            Vector3f v = shell.getVelocity();
            float speed = FastMath.sqrt(v.x * v.x + v.z * v.z) + faster;
            shell.push(back.subtract(shell.getPosition()).setY(0).normalizeLocal(), speed);
            returning = true;
            session.getSounds().pitch(Sounds.Id.BONK, shell.getPosition(), 1.2f);
            session.getEffects().sparks(shell.getPosition().add(0, .3f, 0), 12, 4, SPARKS);
        } else if (distance < .7f && d.y > -1 && d.y < Shell.HEIGHT * .7f) {
            return !player.hurt(shell.getPosition());
        }
        return true;
    }

    public Shell getShell() {
        return shell;
    }

    /** True once Jaime has whipped it back. */
    public boolean isReturning() {
        return returning;
    }
}
