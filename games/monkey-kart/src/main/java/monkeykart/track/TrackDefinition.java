package monkeykart.track;

import java.util.ArrayList;
import java.util.List;

/**
 * The contents of a .track file. Distances are in metres, angles in degrees.
 * Positions along the road are fractions of a lap, so that they survive edits to the road.
 */
public final class TrackDefinition {

    public String name;
    public int laps = 3;
    /** Height at which a kart that left the road is picked up. */
    public float rescueHeight = -5f;
    public Theme theme = new Theme();
    public List<Point> road = new ArrayList<>();
    public List<Pad> boostPads = new ArrayList<>();
    public List<Ramp> ramps = new ArrayList<>();
    public List<BoxRow> itemBoxes = new ArrayList<>();
    /** Stretches where the shoulder has no barrier. */
    public List<Range> openEdges = new ArrayList<>();
    /** Stretches without ground, to be jumped over. */
    public List<Range> gaps = new ArrayList<>();
    public List<Scenery> scenery = new ArrayList<>();

    /** A control point of the closed curve along the middle of the road. */
    public static final class Point {
        public float x;
        public float y;
        public float z;
        /** Full width of the road. */
        public float width = 14f;
        /** Positive raises the right edge. */
        public float bank;
        /** Width of the slower ground on each side of the road. */
        public float shoulder = 5f;
    }

    public static final class Pad {
        public float at;
        /** From -1 at the left edge to 1 at the right edge. */
        public float side;
        public float width = 4f;
        public float length = 6f;
    }

    public static final class Ramp {
        public float at;
        public float side;
        public float width = 6f;
        public float length = 8f;
        public float height = 1.5f;
    }

    public static final class BoxRow {
        public float at;
        public int count = 5;
    }

    public static final class Range {
        public float from;
        public float to;
    }

    /** Models scattered beside the road. */
    public static final class Scenery {
        public String model;
        public int count;
        public float minDistance = 3f;
        public float maxDistance = 40f;
        public float minScale = 0.8f;
        public float maxScale = 1.3f;
        public long seed = 1;
        public boolean castShadow = true;
    }

    public static final class Theme {
        public String roadMaterial;
        public String shoulderMaterial;
        public String terrainMaterial;
        public String barrierMaterial;
        public String music;
        public float[] sunDirection = {-0.5f, -0.75f, -0.4f};
        public float[] sunColor = {3.2f, 2.9f, 2.4f};
        public float[] skyTop = {0.10f, 0.32f, 0.75f};
        public float[] skyHorizon = {0.62f, 0.80f, 0.95f};
        public float[] skyGround = {0.25f, 0.33f, 0.18f};
        public float fogDensity = 0.0016f;
        public float waterHeight = -4f;
        public boolean water = true;
        public float hillHeight = 26f;
    }
}
