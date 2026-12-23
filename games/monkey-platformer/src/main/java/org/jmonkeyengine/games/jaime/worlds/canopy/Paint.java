package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;

/** A flower full of colored pollen, where bees fetch their color. Extra: color, yellow or blue. */
final class Paint extends Entity {

    /** What bees can carry. */
    enum Hue {
        YELLOW(new ColorRGBA(1, .62f, .03f, 1)), BLUE(new ColorRGBA(.05f, .22f, .95f, 1)), GREEN(new ColorRGBA(.08f, .62f, .10f, 1));

        final ColorRGBA color;

        Hue(ColorRGBA color) {
            this.color = color;
        }

        /** What bees of this color carry after a visit to a flower of another color. */
        Hue with(Hue next) {
            return this == YELLOW && next == BLUE || this == BLUE && next == YELLOW ? GREEN : next;
        }
    }

    private final Vector3f at;
    private final Hue hue;

    Paint(Level.Marker m) {
        at = m.position();
        hue = Hue.valueOf(m.text("color", "yellow").toUpperCase(java.util.Locale.ROOT));
    }

    Hue getHue() {
        return hue;
    }

    @Override
    public Vector3f getMiddle() {
        return at;
    }

    @Override
    public void step(Session session, float dt) {
        // it only grows there
    }
}
