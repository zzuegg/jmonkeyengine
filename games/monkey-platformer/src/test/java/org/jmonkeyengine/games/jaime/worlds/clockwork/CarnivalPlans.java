package org.jmonkeyengine.games.jaime.worlds.clockwork;

/** Solutions of the puzzles, for the automated tests and for films. See Script for the language. */
final class CarnivalPlans {

    /** Waits on the plate, then lets the double wait there while he goes in. */
    static final String HOLD = "go -5 5; wait 8; go -9 8; use; go -15 8.6; walk -13 7.6; wait 3.4; go -14 10.4; go -14 14.5; wait 4";
    /** Pounds the high end, then stands on the low end when the double does the same. */
    static final String THROW = "go 14 12; wait .4; go 14 11.2; wait .3; jump 14 8.8; wait .2; pound; wait .2; use; go 14 10.5; go 17 10; go 17 1; go 14 1; go 14 3.9; ride 14 16; go 14 16; wait 4";
    /** Two doubles on top of each other, and a backflip from the upper one. */
    static final String TOWER = "go 0 16; wait 12; use; go 0 12.6; wait .4; jump 0 16; wait 12; use; go 0 12.6; wait .4;"
            + "jump 0 16; wait .3; jump 0 16; wait .3; back 0 21; wait 4";
    static final String GUARD = "go -5 -21; go -10 -24; go -14 -26; go -6 -30; go 2 -30; go 6 -26; use; go -5 -21; go -9.5 -18.6; wait 7; go -14 -18; go -14 -14; wait 4";
    static final String CHORD = "go 9 -9; go 15 -10.5; beat 12 4; pound; use; go 19.7 -18.8; beat 12 4; pound; use;"
            + "go 10.3 -18.7; beat 12 4; pound; go 15 -13; go 15 -16; wait 4";

    /** The double jumps to the side on firm ground when the acrobat is out on the beam. */
    static final String ACROBAT = "go -20 30; wait .4; jump -14 30; use; go -20 32; go -20 38; wait 11; go -20 44; go -20 49; go -20 52.6; wait 4";

    private CarnivalPlans() {
    }
}
