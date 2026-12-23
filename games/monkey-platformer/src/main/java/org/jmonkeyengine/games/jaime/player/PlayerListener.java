package org.jmonkeyengine.games.jaime.player;

/** Told about the moments that sounds, particles and the level react to. */
public interface PlayerListener {
    enum Event { JUMP, BIG_JUMP, LAND, HARD_LAND, WALL_JUMP, SPIN, DIVE, POUND, POUND_HIT, SKID, SPLASH, GRAB_VINE, HURT, SLEEP,
        WINGS_OPEN, WINGS_CLOSE, FLAP, DRUM_HIT, DRUM, HOOK, SHRINK, GROW, INFLATE, JET, RUSH, FIX, CANT_SHRINK, CANT_GROW }

    void onPlayer(Event event, float strength);
}
