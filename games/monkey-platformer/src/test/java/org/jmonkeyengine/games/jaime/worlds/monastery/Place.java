package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.math.Vector3f;

/**
 * The puzzles of the monastery with a plan that solves each. The plans are written in the axes of the grey level; the
 * numbers say where that part of it lies in the world, as in cloud_monastery.py.
 */
enum Place {
    BELLS("bells", 0, 0, 92, 0, 1, 180, 0, -5, """
            wait .3; rise 0 5; paint 0 6 16; paint 8 6.5 24; paint 0 7 36; paint -9 7.5 26; paint 0 5 14; paint 1 3 5; furl; land;
            go 4 0; wait 3.6
            """),
    BAMBOO("bamboo", -2, 8, -62, 2, 49, 180, 11.6f, 43.5f, """
            wait .3; rise 11.6 47; paint 11.7 2.6 56; paint 11.7 2.2 62; paint 11.7 3.6 72; paint 11.8 5 79; paint 18 8 84;
            paint 24 7 74; paint 20 5 58; paint 12 3 47; paint 6 1.5 48; furl; land; wear ACORN_COPTER; press; go 10 53;
            go 10 58; catch 10 61; surf 10 4 81 3; go 8.4 83; wait 3.6
            """),
    FERRY("ferry", 58, 3, 58, -4, 98, 180, -4, 92, """
            wait .3; rise -4 95; paint -4 3 106; paint -4 2 112; paint -4 3 124; paint -4 2 138; paint -4 1 150; furl; land; wait 5;
            go 0 149; wait 3.6
            """),
    SLEEPER("sleeper", 58, 3, 58, -4, 98, 180, -4, 150, """
            wait .3; rise -4 155; paint 4 5 174; whirl -4 186 11 6 2; wait 2; paint -4 2 186; furl; land; go -4 186; wait 3.6
            """),
    STORM("storm", -40, 8, 4, -4, 218, -90, -4, 214, """
            wait .3; rise -4 217; paint -16 7 224; paint -24 7 234; paint -22 7 244; paint -14 7 254; paint -4 7 257;
            paint 8 7 252; paint 14 7 240; paint 14 6 230; paint 4 4 222; paint -4 2 219; furl; land; wait 7; go -4 221; wait 3.6
            """),
    GATE("gate", 0, 8, 0, -4, 288, 180, -4, 272, """
            wait .3; rise -4 274; paint -12 4 282; paint -10 1.6 276; paint -4 .8 286; paint -4 .8 296; furl; land; wait 2;
            go -4 296; go -4 307; wait 3.6
            """),
    CLOUD("cloud", -40, 2, 62, -84, 107, -90, -84, 103, """
            wait .3; rise -84 108; seek 1; seek 2; paint -84 12 122; seek 3; wait 1; furl; wait 4; go -84 106; go -78 104; wait 3.6
            """);

    final String lantern;
    private final Vector3f at;
    private final float x;
    private final float z;
    private final float cos;
    private final float sin;
    private final Vector3f start;
    private final String plan;

    Place(String lantern, float wx, float wy, float wz, float x, float z, float degrees, float startX, float startZ, String plan) {
        this.lantern = lantern;
        at = new Vector3f(wx, wy, wz);
        this.x = x;
        this.z = z;
        cos = Math.round(Math.cos(Math.toRadians(degrees)));
        sin = Math.round(Math.sin(Math.toRadians(degrees)));
        start = world(startX, .02f, startZ);
        this.plan = plan;
    }

    /** Where a point of the grey level lies in the world. */
    Vector3f world(float px, float py, float pz) {
        float dx = px - x;
        float dz = pz - z;
        return new Vector3f(at.x + dx * cos + dz * sin, at.y + py, at.z - dx * sin + dz * cos);
    }

    Vector3f start() {
        return start.clone();
    }

    String plan() {
        StringBuilder out = new StringBuilder();
        for (String line : plan.split(";")) {
            String[] w = line.strip().split("\\s+");
            switch (w[0]) {
                case "rise", "go", "catch", "leap" -> {
                    Vector3f p = world(f(w[1]), 0, f(w[2]));
                    out.append(w[0]).append(' ').append(p.x).append(' ').append(p.z);
                }
                case "paint", "surf" -> {
                    Vector3f p = world(f(w[1]), f(w[2]), f(w[3]));
                    out.append(w[0]).append(' ').append(p.x).append(' ').append(p.y).append(' ').append(p.z).append(w.length > 4 ? " " + w[4] : "");
                }
                case "whirl" -> {
                    Vector3f p = world(f(w[1]), f(w[4]), f(w[2]));
                    out.append("whirl ").append(p.x).append(' ').append(p.z).append(' ').append(w[3]).append(' ').append(p.y).append(' ').append(w[5]);
                }
                default -> out.append(line.strip());
            }
            out.append("; ");
        }
        return out.toString();
    }

    private static float f(String s) {
        return Float.parseFloat(s);
    }

    /** Prints the start and the plan of the named puzzles, for the film task. */
    public static void main(String[] names) {
        for (String name : names) {
            Place p = valueOf(name);
            System.out.printf("%s|%s %s %s|%s%n", name, p.start.x, p.start.y, p.start.z, p.plan());
        }
    }
}
