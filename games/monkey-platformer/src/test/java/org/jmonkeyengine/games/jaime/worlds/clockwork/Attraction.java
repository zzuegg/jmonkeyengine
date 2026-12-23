package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.world.Level;

/** A station of the fairground and how its puzzle is solved, in coordinates of the station. See Script for the language. */
enum Attraction {

    THEATRE("hold", 9, -5, "go 9 -1; wait 8; go 5 3; use; go 1.6 2.6; walk 0 3.6; wait 3.4; go 0 5.5; go 0 9.6; wait 4"),
    WIRE("wire", 0, 3, "go 0 1; wait .4; go 0 1.8; wait .3; jump 0 -.6; wait .2; pound; wait .2; use; go 0 1.2; go 3 1; go 3 -8; go 0 -8; go 0 -5.4;"
            + "ride 0 6; go -1.5 8; wait .4; jump -1.5 5; use; go 1.5 6; go 3.7 6; wait 11; go 8 6; go 14 6; go 19.4 6; wait 4"),
    SHOULDERS("shoulders", 0, -9, "go 0 -5; wait 12; use; go 0 -8; wait .4; jump 0 -4.7; wait 12; use; go 0 -8; wait .4;"
            + "jump 0 -4.7; wait .3; jump 0 -4.7; wait .3; back 0 0; wait 4"),
    CARILLON("chord", 0, -9, "go 0 -5.5; beat 12 4; pound; use; go -4.75 2.78; beat 12 4; pound; use; go 4.79 2.7; beat 12 4; pound;"
            + "go 2 1.5; wait 1.5; go 0 0; wait 4"),
    TICKETS("tickets", 14, 5, "go 9 1.8; go 4 -1.2; go 0 -3.2; go 8 -7.2; go 16 -7.2; go 20 -3.2; use; go 9 1.8; go 4.5 4.2; wait 7;"
            + "go 0 4.8; go 0 9.4; wait 4"),
    /** Needs the mask of Kiki, who is freed in a later world. */
    TOWER("moon", 1, 4.4f, "wait .2; swing 0 18; swing 0 27; swing 0 32.8; wait 5"),
    /** No lantern, but a chime above the highest seat. */
    WHEEL(null, 2.6f, 0, "beat 2 1; jump 3.2 0; wait 4.6; jump 0 0; wait 1");

    final String lantern;
    private final float x;
    private final float z;
    private final String plan;

    Attraction(String lantern, float x, float z, String plan) {
        this.lantern = lantern;
        this.x = x;
        this.z = z;
        this.plan = plan;
    }

    private Level.Marker marker(Level level) {
        return level.getMarkers().stream().filter(m -> m.kind().equals("station") && m.text("id", "").equalsIgnoreCase(name()))
                .findFirst().orElseThrow();
    }

    /** From coordinates of the station to those of the world. */
    Vector3f place(Level level, float x, float y, float z) {
        Level.Marker m = marker(level);
        return m.rotation().mult(new Vector3f(x, y, z)).addLocal(m.position());
    }

    Vector3f start(Level level) {
        return place(level, x, this == TOWER ? 14 : .1f, z);
    }

    String plan(Level level) {
        StringBuilder out = new StringBuilder();
        for (String step : plan.split(";")) {
            String[] w = step.trim().split("\\s+");
            if (w.length >= 3 && !w[0].equals("beat")) {
                Vector3f p = place(level, Float.parseFloat(w[1]), 0, Float.parseFloat(w[2]));
                w[1] = String.valueOf(p.x);
                w[2] = String.valueOf(p.z);
            }
            out.append(String.join(" ", w)).append(';');
        }
        return out.toString();
    }
}
