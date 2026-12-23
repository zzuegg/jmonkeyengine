package monkeykart.race;

import com.jme3.math.FastMath;
import java.util.List;
import monkeykart.track.Track;
import monkeykart.track.TrackDefinition;
import monkeykart.track.TrackPosition;

/**
 * The snow on the main road. Fresh snow is slow. Each kart presses it down, which makes ruts that are fast to follow, until
 * so many have used the same ones that they are bare ice, on which karts slide. New snow slowly fills them again.
 */
public final class Snow {

    /** Metres of the road that one column of the map covers. */
    public static final float COLUMN = 0.32f;
    public static final int COLUMNS = 96;
    /** From here on the ground is slippery. */
    public static final float ICE = 0.86f;
    /** Metres along the road that one row covers, about. */
    private static final float ROW = 0.6f;
    /** How much of the snow that is left the wheels take away. */
    private static final float PRESSURE = 0.36f;
    /** What the snow loses of its depth between the wheels, compared with below them. */
    private static final float BETWEEN = 0.6f;
    /** Half of the width of a kart's trace. */
    private static final float TRACE = 0.95f;
    private static final float WHEEL = 0.35f;
    /** How fast new snow covers everything, a second. */
    private static final float SNOWFALL = 0.007f;
    /** The rows that get new snow in one step are this far apart. */
    private static final int TURNS = 60;
    private static final float SLOWEST = 0.90f;
    private static final float FASTEST = 1.07f;
    private static final float LEAST_GRIP = 0.5f;
    /** How many rows a kart remembers, which are more than it drives in two seconds. */
    private static final int OWN = 128;
    /** Metres from the ends of a side road of ice. The ground shader has the same numbers. */
    private static final float ICE_BEGINS = 9f;
    private static final float ICE_IS_BARE = 30f;
    /** Whoever is this much further on has not driven there. */
    private static final float JUMP = 12f;

    private final Track track;
    private final int rows;
    private final float row;
    /** How far it is pressed down, from 0 for fresh snow to 1 for bare ice. */
    private final float[] pressed;
    /** What the wind keeps free of snow, or null. */
    private final float[] bare;
    private float[] last = new float[0];
    /** The rows that each kart has pressed down last, and where. */
    private int[][] ownRows = new int[0][];
    private float[][] ownSides = new float[0][];
    private int[] ownCount = new int[0];
    private int turn;
    /** Steps in which no snow has fallen yet. */
    private float owed;

    Snow(Track track) {
        this.track = track;
        rows = Math.round(track.length() / ROW);
        row = track.length() / rows;
        pressed = new float[rows * COLUMNS];
        for (TrackDefinition.Range range : track.definition().ice) {
            for (int r = (int) (range.from * rows); r < range.to * rows; r++) {
                float end = Math.min(r - range.from * rows, range.to * rows - r) * row;
                for (int c = 0; c < COLUMNS; c++) {
                    // Tongues of snow reach into the ice at both ends.
                    float tongue = 6f + 3f * FastMath.sin(c * 0.37f) + 2f * FastMath.sin(c * 0.83f + range.from * 90f);
                    pressed[r % rows * COLUMNS + c] = FastMath.clamp((end - tongue) / 5f + 0.5f, 0f, 1f);
                }
            }
        }
        bare = track.definition().ice.isEmpty() ? null : pressed.clone();
    }

    public int rows() {
        return rows;
    }

    /** @return how far the snow is pressed down, from 0 to 1 */
    public float at(int row, int column) {
        return pressed[row * COLUMNS + column];
    }

    /** @return how much ice a side road shows, which begins and ends in the snow of the main road like in the ground shader */
    private float iceOf(int road, float distance) {
        float along = distance - track.at(road, 0f);
        float end = Math.min(along, track.sideRoadLength(road - 1) - along);
        float t = FastMath.clamp((end - ICE_BEGINS) / (ICE_IS_BARE - ICE_BEGINS), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private boolean isIce(int road) {
        return track.definition().sideRoads.get(road - 1).ground.equals("ice");
    }

    /**
     * @return how far the snow is pressed down below a kart, from 0 for fresh snow to 1 for bare ice. Side roads have no
     *         snow, but some are of ice
     */
    public float below(float distance, float side) {
        int road = track.roadAt(distance);
        if (road != 0) {
            return isIce(road) ? iceOf(road, distance) : 0f;
        }
        int r = rowAt(distance);
        int from = columnAt(side - TRACE);
        int to = columnAt(side + TRACE);
        float sum = 0f;
        for (int c = from; c <= to; c++) {
            sum += pressed[r * COLUMNS + c];
        }
        return sum / (to - from + 1);
    }

    /**
     * How far the snow is pressed down below a kart, apart from what this kart has just pressed itself. Otherwise it would find
     * other snow when a part of its drive is repeated, as online races do.
     */
    public float below(Kart kart) {
        float distance = kart.place.distance;
        float side = kart.place.side;
        if (track.roadAt(distance) != 0 || kart.index >= ownCount.length) {
            return below(distance, side);
        }
        int r = rowAt(distance);
        int from = columnAt(side - TRACE);
        int to = columnAt(side + TRACE);
        int[] own = ownRows[kart.index];
        float sum = 0f;
        for (int c = from; c <= to; c++) {
            float left = 1f - pressed[r * COLUMNS + c];
            for (int i = Math.min(OWN, ownCount[kart.index]) - 1; i >= 0; i--) {
                float there = ownSides[kart.index][i];
                if (own[i] == r && c >= columnAt(there - TRACE) && c <= columnAt(there + TRACE)) {
                    left = Math.min(1f, left / (1f - pressure(c, there)));
                }
            }
            sum += 1f - left;
        }
        return sum / (to - from + 1);
    }

    /** @return the part of its top speed that a kart reaches on the snow below it */
    float speed(Kart kart) {
        int road = track.roadAt(kart.place.distance);
        return road != 0 && !isIce(road) ? 1f : speed(below(kart));
    }

    /** @return the part of its grip that a kart has on the snow below it */
    float grip(Kart kart) {
        return grip(below(kart));
    }

    private static float speed(float pressed) {
        float t = FastMath.clamp(pressed / 0.6f, 0f, 1f);
        return SLOWEST + (FASTEST - SLOWEST) * t * (2f - t);
    }

    private static float grip(float pressed) {
        return 1f - (1f - LEAST_GRIP) * FastMath.clamp((pressed - ICE) / (1f - ICE), 0f, 1f);
    }

    /** @return the part of its top speed that a kart reaches there */
    float speed(float distance, float side) {
        int road = track.roadAt(distance);
        if (road != 0 && !isIce(road)) {
            return 1f;
        }
        return speed(below(distance, side));
    }

    /** @return the part of its grip that a kart has there */
    float grip(float distance, float side) {
        return grip(below(distance, side));
    }

    private int rowAt(float distance) {
        return Math.floorMod((int) FastMath.floor(distance / row), rows);
    }

    private static int columnAt(float side) {
        return Math.max(0, Math.min(COLUMNS - 1, (int) FastMath.floor(side / COLUMN + COLUMNS * 0.5f)));
    }

    /** Presses the snow down where the karts have driven since the last call, and lets new snow fall. */
    void step(List<Kart> karts, float seconds) {
        if (last.length != karts.size()) {
            last = new float[karts.size()];
            ownRows = new int[last.length][OWN];
            ownSides = new float[last.length][OWN];
            ownCount = new int[last.length];
            for (int i = 0; i < last.length; i++) {
                last[i] = karts.get(i).place.distance;
            }
        }
        for (int i = 0; i < last.length; i++) {
            Kart kart = karts.get(i);
            float distance = kart.place.distance;
            if (track.roadAt(distance) == 0 && track.roadAt(last[i]) == 0 && kart.grounded && !kart.isHovering()
                    && kart.rescueTime <= 0f) {
                float way = track.ahead(last[i], distance);
                if (way > 0f && way < JUMP) {
                    // Only the rows that it has reached since then, so each pass counts once at any speed.
                    int from = (int) FastMath.floor(last[i] / row) + 1;
                    int to = (int) FastMath.floor((last[i] + way) / row);
                    for (int r = from; r <= to; r++) {
                        int next = ownCount[i]++ % OWN;
                        ownRows[i][next] = Math.floorMod(r, rows);
                        ownSides[i][next] = kart.place.side;
                        press(Math.floorMod(r, rows), kart.place.side);
                    }
                }
            }
            last[i] = distance;
        }
        owed += seconds / Race.STEP;
        for (; owed >= 1f; owed--) {
            fall();
        }
    }

    private void press(int r, float side) {
        for (int c = columnAt(side - TRACE); c <= columnAt(side + TRACE); c++) {
            float pressure = pressure(c, side);
            float before = pressed[r * COLUMNS + c];
            pressed[r * COLUMNS + c] = before + (1f - before) * pressure;
        }
    }

    /** @return the part of the snow in a column that a kart takes away */
    private static float pressure(int column, float side) {
        float away = Math.abs(Math.abs((column + 0.5f - COLUMNS * 0.5f) * COLUMN - side) - 0.62f);
        return away < WHEEL ? PRESSURE : PRESSURE * BETWEEN;
    }

    /** A ball rolls the snow away. */
    void roll(TrackPosition place, float from, float radius) {
        float way = track.ahead(from, place.distance);
        int first = (int) FastMath.floor((way < 0f ? place.distance : from) / row) + 1;
        int count = (int) FastMath.floor(((way < 0f ? place.distance : from) + Math.abs(way)) / row) - first;
        for (int i = 0; i <= count && i < 20; i++) {
            int r = Math.floorMod(first + i, rows);
            for (int c = columnAt(place.side - radius * 0.7f); c <= columnAt(place.side + radius * 0.7f); c++) {
                float before = pressed[r * COLUMNS + c];
                pressed[r * COLUMNS + c] = Math.max(before, Math.min(0.5f, before + 0.35f));
            }
        }
    }

    private void fall() {
        turn = (turn + 1) % TURNS;
        float snow = SNOWFALL * Race.STEP * TURNS;
        for (int r = turn; r < rows; r += TURNS) {
            for (int i = r * COLUMNS; i < (r + 1) * COLUMNS; i++) {
                pressed[i] = Math.max(bare == null ? 0f : bare[i], pressed[i] - snow);
            }
        }
    }

    /** @return how far beside a wanted place the best snow is, for drivers who look for ruts */
    float bestNear(float distance, float side, float reach, float room) {
        float best = 0f;
        float most = speed(distance, side) * (0.5f + 0.5f * grip(distance, side));
        for (float away = COLUMN; away <= reach; away += COLUMN) {
            for (int k = -1; k <= 1; k += 2) {
                float there = side + k * away;
                if (Math.abs(there) > room) {
                    continue;
                }
                float value = speed(distance, there) * (0.5f + 0.5f * grip(distance, there)) - away * 0.012f;
                if (value > most + 0.005f) {
                    most = value;
                    best = k * away;
                }
            }
        }
        return best;
    }
}
