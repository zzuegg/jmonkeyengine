package org.jmonkeyengine.games.jaime.player;

/** What Jaime is doing. */
public enum Move {
    GROUND, SKID, CROUCH, SLIDE, POUND_LAND, SPIN, DRUM, FIX,
    JUMP, DOUBLE_JUMP, TRIPLE_JUMP, BACKFLIP, LONG_JUMP, WALL_JUMP, DIVE, FALL, AIR_SPIN, POUND_START, POUND_FALL, WINGS, HOOKED, COPTER, BALLOON, JET, RUSH, WIND, HURT,
    WALL_SLIDE, CLIMB, SWIM, FLOAT, SLEEP, CELEBRATE;

    /** True for the moves in which he flies freely. */
    public boolean isAirborne() {
        return ordinal() >= JUMP.ordinal() && ordinal() <= HURT.ordinal();
    }
}
