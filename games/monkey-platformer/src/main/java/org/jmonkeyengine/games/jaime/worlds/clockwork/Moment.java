package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;

/** What somebody did in one step of the simulation. */
record Moment(Vector3f position, Vector3f velocity, float facing, Move move, boolean grounded, boolean pounds) {

    /** @param before the moment one step earlier, or null */
    static Moment of(PlayerBody body, Moment before) {
        boolean pounds = body.getMove() == Move.POUND_LAND && (before == null || before.move != Move.POUND_LAND);
        return new Moment(body.getPosition().clone(), body.getVelocity().clone(), body.getFacing(), body.getMove(), body.isGrounded(), pounds);
    }
}
