package monkeykart.track;

import java.util.ArrayList;
import java.util.List;

/**
 * The contents of a .track file. Distances are in metres, angles in degrees.
 * Positions along the road are fractions of a lap, so that they survive edits to the road.
 */
public final class TrackDefinition {

    public String name;
    /** What is special about it, in one sentence. */
    public String idea = "";
    public int laps = 3;
    /** Beats per minute of the music that the tiles move with, or 0. It gets faster on the last lap. */
    public float tempo;
    /** Height at which a kart that left the road is picked up. */
    public float rescueHeight = -5f;
    public Theme theme = new Theme();
    public List<Point> road = new ArrayList<>();
    public List<SideRoad> sideRoads = new ArrayList<>();
    /** Pairs of side roads of which one is open at a time. */
    public List<Switch> switches = new ArrayList<>();
    public List<Pad> boostPads = new ArrayList<>();
    public List<Ramp> ramps = new ArrayList<>();
    public List<BoxRow> itemBoxes = new ArrayList<>();
    public List<MangoRow> mangoes = new ArrayList<>();
    /** Stretches where the shoulder has no barrier. */
    public List<Range> openEdges = new ArrayList<>();
    /** Stretches without ground, to be jumped over. */
    public List<Range> gaps = new ArrayList<>();
    /** Whether snow lies on the main road, which karts press down. */
    public boolean snow;
    /** Stretches where the wind blows the snow away, so that the road is ice. */
    public List<Range> ice = new ArrayList<>();
    /** Whether the water is lava, which lies over the lowest stretches of road when it has risen. Karts hop through it. */
    public boolean lava;
    /** A wind that turns with the beat, or null. */
    public Wind wind;
    /** Pieces of road that change with the beat. */
    public List<Tiles> tiles = new ArrayList<>();
    /** Round pieces of road that turn. The road has to be straight and level there. */
    public List<Turntable> turntables = new ArrayList<>();
    public List<Creatures> creatures = new ArrayList<>();
    /** The rule that counts in each lap, by the names of {@code monkeykart.race.Trick}, or nothing. */
    public List<String> tricks = new ArrayList<>();
    public List<Hoop> hoops = new ArrayList<>();
    public List<Scenery> scenery = new ArrayList<>();
    public List<Row> rows = new ArrayList<>();
    public List<Landmark> landmarks = new ArrayList<>();
    /** Where the giant Baron Mandrill stands in the ring of his circus, or null. He needs no model. */
    public Landmark ringMaster;

    /** See {@code monkeykart.race.Wind}. */
    public static final class Wind {
        /** Where it blows to, one direction after the other: 0 is z, 90 is x. */
        public float[] turns = {90f, 270f};
        /** How many beats it blows in each direction. */
        public int beats = 16;
        /** So many beats before it turns the bells begin to ring. */
        public int warning = 4;
        /** Where the main road is open to it. */
        public List<Range> open = new ArrayList<>();
    }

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

    /** A road that leaves the main road and joins it again. */
    public static final class SideRoad {
        /** Where it leaves and joins the main road, as fractions of a lap. */
        public float from;
        public float to;
        /** Where on the main road, from -1 at the left edge to 1 at the right edge. */
        public float fromSide;
        public float toSide;
        /** The width at both ends. */
        public float width = 9f;
        public float shoulder = 2f;
        /** The lap of the leader from which on it can be used. */
        public int fromLap = 1;
        /** Whether it is made of asphalt, sand, rock or ice. */
        public String ground = "asphalt";
        /** A model that stands on both sides, or null. */
        public String columns;
        /** Metres between two of them. */
        public float columnSpacing = 14f;
        /** Shown when it opens. */
        public String message = "A NEW ROAD!";
        /** How much more often than other side roads computer drivers take it, from 0 to 1. */
        public float draw;
        /** Whether it is open to the wind of the track. */
        public boolean windy;
        public List<Point> road = new ArrayList<>();
    }

    /** Gongs change which of two side roads is open. */
    public static final class Switch {
        /** The number of the side road, from 1, that is open at the start. */
        public int first;
        public int second;
        public List<Gong> gongs = new ArrayList<>();
    }

    public static final class Gong {
        public int sideRoad;
        public float at;
        /** From -1 at the left edge to 1 at the right edge. */
        public float side;
    }

    public static final class Pad {
        /** 0 for the main road, otherwise the number of the side road, from 1. */
        public int sideRoad;
        /** A fraction of the length of that road. */
        public float at;
        /** From -1 at the left edge to 1 at the right edge. */
        public float side;
        public float width = 4f;
        public float length = 6f;
    }

    public static final class Ramp {
        public int sideRoad;
        public float at;
        public float side;
        public float width = 6f;
        public float length = 8f;
        public float height = 1.5f;
    }

    public static final class BoxRow {
        public int sideRoad;
        public float at;
        public int count = 5;
    }

    /** A line of mangoes, which may lead from one side of the road to the other. */
    public static final class MangoRow {
        public int sideRoad;
        public float at;
        public int count = 5;
        /** Metres between two mangoes. */
        public float spacing = 4f;
        /** From -1 at the left edge to 1 at the right edge, at the first mango. */
        public float from;
        /** The same at the last mango. */
        public float to;
        /** How high the middle of the line rises above the ground, for lines over jumps. */
        public float arc;
    }

    /** A row of equal tiles one after the other, see {@link Tile}. Floors and ledges have a pit below them. */
    public static final class Tiles {
        /** floor, ledge, boost, drum, geyser or trampoline. */
        public String kind;
        public int sideRoad;
        public float at;
        public int count = 1;
        /** Metres from the start of one tile to the start of the next. */
        public float spacing;
        /** Moves the first tile, in metres. */
        public float offset;
        /** From the middle of the road at 0 to its edges at -1 and 1. */
        public float side;
        public float width = 5f;
        public float length = 8f;
        /** One letter for each beat, x for on. It repeats without an end. */
        public String pattern = "x";
        /** How many beats later than the tile before it each tile follows the pattern. */
        public int shift;
        /** How fast a geyser or trampoline throws karts up, and the least speed along the road, in metres a second. */
        public float lift = 17f;
        public float pace = 32f;
    }

    /** Its direction changes with every lap of the leader. */
    public static final class Turntable {
        /** The place of its middle on the main road. */
        public float at;
        /** Metres that move the middle along the road. */
        public float offset;
        public float radius = 20f;
        /** The radius of what stands in its middle, or 0. */
        public float hub;
        /** Metres a second at the edge on the first lap. Positive is to the left for whoever arrives. */
        public float speed = 9f;
        /** How many teeth a gear has, or 0 for a carousel. Below gears there is no ground. */
        public int teeth;
        /** Turns the picture, so that the teeth of two gears fit between each other. */
        public float phase;
    }

    /** Animals or plants that get in the way. */
    public static final class Creatures {
        /** crab, snapvine, toucan, totem, pendulum, snowball, bomb or skylantern. */
        public String kind;
        public int sideRoad;
        public float at;
        public int count = 1;
        /** Metres between two of them. */
        public float spacing = 14f;
        /** Where snapvines grow, from -1 at the left edge to 1 at the right edge. More is beside the road. */
        public float side = 1.2f;
        /** How far crabs, totems, pendulums and the targets of bombs move to each side, as a share of the road, and how far from the middle snowballs start. For a toucan, how many metres it follows karts. */
        public float range = 0.9f;
        /** The lap of the leader from which on they are there. */
        public int fromLap = 1;
    }

    /** A burning hoop to jump through. */
    public static final class Hoop {
        public int sideRoad;
        public float at;
        /** From -1 at the left edge to 1 at the right edge. */
        public float side;
        /** Metres from the road to its middle. */
        public float height = 3f;
        public float radius = 2.2f;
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
        /** Metres from the camera beyond which it is not drawn. */
        public float visibleDistance = 1000f;
    }

    /** Equal models at equal distances along the main road. */
    public static final class Row {
        public String model;
        public float from;
        public float to;
        /** Metres between two of them. */
        public float spacing = 10f;
        /** Metres from the barrier outwards. */
        public float beside = 1.5f;
        /** 1 for the right side of the road, -1 for the left side, 0 for both. */
        public int side;
        public float scale = 1f;
        /** The height at which strings of bulbs hang between two of them, or 0. */
        public float lights;
        /** The light that each of them gives, or null. */
        public Lamp lamp;
    }

    /** Light all around a point. The low picture quality leaves it out. */
    public static final class Lamp {
        /** Metres above the foot of the model. */
        public float height = 3f;
        public float[] color = {1f, 0.45f, 0.14f};
        public float brightness = 30f;
        /** Metres after which nothing of it is left. */
        public float radius = 16f;
        /** How much brighter it gets with each beat of the music, as a part of its brightness. */
        public float beat;
        /** How high the fire is that burns there, in metres, or 0. It takes the place of the model's part "Flames". */
        public float flame;
        /** Metres above the foot of the model at which the fire begins. */
        public float flameFoot;
    }

    /** One large model. */
    public static final class Landmark {
        public String model;
        public float x;
        public float y;
        public float z;
        public float angle;
        public float scale = 1f;
    }

    public static final class Lake {
        public float x;
        public float z;
        public float radius = 50f;
    }

    /** A round mountain, whose top is a crater. */
    public static final class Peak {
        public float x;
        public float z;
        public float radius = 50f;
        public float height = 50f;
    }

    public static final class Theme {
        /** Blends asphalt, sand, grass and rock by the vertex colour. */
        public String groundMaterial = "Materials/JungleGround.j3m";
        public String skyMaterial = "Materials/LagoonSky.j3m";
        /** Null for a track without water. */
        public String waterMaterial = "Materials/LagoonWater.j3m";
        public String music;
        /** The direction the sunlight travels in. */
        public float[] sunDirection = {-0.5f, -0.75f, -0.4f};
        public float[] sunColor = {1f, 0.92f, 0.78f};
        public float sunBrightness = 3.4f;
        public float[] fogColor = {0.62f, 0.76f, 0.90f};
        public float fogDensity = 0.0021f;
        public float waterHeight = -1.4f;
        /** How far the water falls with every lap of the leader. It rises if this is negative. */
        public float tide;
        /** Round places where the land lies below the water. */
        public List<Lake> lakes = new ArrayList<>();
        public List<Peak> peaks = new ArrayList<>();
        public float hillHeight = 26f;
        /** The height of the mountains around the land, or 0 for an island in the sea. */
        public float rimHeight;
        /** Metres from the road at which the land begins to fall into the water. */
        public float landReach = 80f;
        /** Whether the roads are bridges high above the land instead of lying on it. */
        public boolean raised;
        /** How many layers of mist hide the land, the highest one at mistHeight. */
        public int mistLayers;
        public float mistHeight;
        /** How far the low land at a gap reaches to both sides of the road. */
        public float gapReach = 60f;
        public long terrainSeed = 1;
    }
}
