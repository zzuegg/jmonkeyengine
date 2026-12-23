package org.jmonkeyengine.games.jaime.worlds.caldera;

/** What something does on each beat, written as one digit per beat: "0001" is off for three beats and then on. */
final class Pattern {

    private final float[] values;

    /** The largest digit counts as 1. */
    Pattern(String digits) {
        values = new float[digits.length()];
        int max = 1;
        for (int i = 0; i < values.length; i++) {
            int digit = Character.digit(digits.charAt(i), 10);
            if (digit < 0) {
                throw new IllegalArgumentException("Not a beat pattern: " + digits);
            }
            values[i] = digit;
            max = Math.max(max, digit);
        }
        for (int i = 0; i < values.length; i++) {
            values[i] /= max;
        }
    }

    float at(int beat) {
        return values[Math.floorMod(beat, values.length)];
    }

    /** True if anything changes from this beat to the next. */
    boolean changesAfter(int beat) {
        return at(beat) != at(beat + 1);
    }
}
