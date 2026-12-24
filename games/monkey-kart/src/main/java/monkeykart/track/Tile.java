package monkeykart.track;

import com.jme3.math.FastMath;

/** A piece of the road that changes with the beat of the music. */
public final class Tile {

    public enum Kind {
        /** Carries karts over a pit while it is on. */
        FLOOR,
        /** Always carries karts over a pit, but slowly. */
        LEDGE,
        /** Speeds karts up while it is on. */
        BOOST,
        /** A drum that throws karts up, much higher on its beats. */
        DRUM,
        /** Hot steam that throws karts far along the road while it is on, and does nothing otherwise. */
        GEYSER,
        /** Throws karts along the road as well, but its picture moves with every beat. */
        TRAMPOLINE
    }

    /** How far from its beat, in beats, a drum still throws karts high. */
    public static final float DRUM_WINDOW = 0.33f;

    public final Kind kind;
    /** The distance along the road at which it begins. */
    public final float start;
    public final float length;
    /** The middle, in metres from the middle of the road. */
    public final float side;
    public final float width;
    /** How fast a geyser or trampoline throws karts up, and the least speed along the road, in metres a second. */
    public final float lift;
    public final float pace;
    private final String pattern;
    private final int shift;

    Tile(TrackDefinition.Tiles group, int number, float start, float side) {
        kind = Kind.valueOf(group.kind.toUpperCase(java.util.Locale.ROOT));
        this.start = start;
        this.length = group.length;
        this.side = side;
        this.width = group.width;
        this.lift = group.lift;
        this.pace = group.pace;
        pattern = group.pattern;
        shift = group.shift * number;
        if (pattern.isEmpty()) {
            throw new IllegalArgumentException("Tiles need a pattern");
        }
    }

    /** @return whether it throws karts far along the road while it is on */
    public boolean throwsFar() {
        return kind == Kind.GEYSER || kind == Kind.TRAMPOLINE;
    }

    private boolean isOnDuring(int beat) {
        return pattern.charAt(Math.floorMod(beat - shift, pattern.length())) == 'x';
    }

    /** @return whether it is on: floor to drive on, a lit pad, or a drum that throws high */
    public boolean isOn(float beat) {
        if (kind == Kind.DRUM) {
            int nearest = Math.round(beat);
            return Math.abs(beat - nearest) <= DRUM_WINDOW && isOnDuring(nearest);
        }
        return isOnDuring((int) FastMath.floor(beat));
    }

    /** @return whether it is on all the time from one beat to another */
    public boolean isOn(float from, float to) {
        for (int beat = (int) FastMath.floor(from); beat <= FastMath.floor(to); beat++) {
            if (!isOnDuring(beat)) {
                return false;
            }
        }
        return true;
    }

    /** @return the number of beats until it is on or off instead, or a large number if it never changes */
    public float untilChange(float beat) {
        int now = (int) FastMath.floor(beat);
        for (int i = 1; i <= pattern.length(); i++) {
            if (isOnDuring(now + i) != isOnDuring(now)) {
                return now + i - beat;
            }
        }
        return Float.MAX_VALUE;
    }

    /** @return for how many beats it has been on, or a large number if it always is */
    public float sinceStart(float beat) {
        int now = (int) FastMath.floor(beat);
        for (int i = 0; i < pattern.length(); i++) {
            if (!isOnDuring(now - i)) {
                return beat - now + i - 1f;
            }
        }
        return Float.MAX_VALUE;
    }

    /** @return the number of beats since the last beat of the pattern, at most the length of it */
    public float sinceBeat(float beat) {
        int now = (int) FastMath.floor(beat);
        for (int i = 0; i < pattern.length(); i++) {
            if (isOnDuring(now - i)) {
                return beat - now + i;
            }
        }
        return pattern.length();
    }
}
