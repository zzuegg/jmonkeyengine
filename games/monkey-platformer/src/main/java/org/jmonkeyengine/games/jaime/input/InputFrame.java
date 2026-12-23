package org.jmonkeyengine.games.jaime.input;

/** What the player wants during one simulation step. A script can fill it in as well as a gamepad. */
public final class InputFrame {
    /** Stick position as seen by the player: x to the right, y up (away from the camera). Length at most 1. */
    public float moveX;
    public float moveY;
    /** True in the first step of a press. */
    public boolean jump;
    public boolean attack;
    public boolean crouch;
    public boolean interact;
    public boolean ability;
    /** Changes the mask: 1 for the next one, -1 for the previous one. */
    public int nextMask;
    /** True for as long as the button is down. */
    public boolean jumpHeld;
    public boolean crouchHeld;
    public boolean abilityHeld;

    public InputFrame clear() {
        moveX = moveY = 0;
        nextMask = 0;
        jump = attack = crouch = interact = ability = jumpHeld = crouchHeld = abilityHeld = false;
        return this;
    }
}
