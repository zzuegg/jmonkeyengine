package org.jmonkeyengine.games.jaime.worlds.circus;

import com.jme3.asset.AssetManager;
import com.jme3.scene.Node;
import java.util.HashMap;
import java.util.Map;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;

/**
 * The airship circus of Baron Mandrill, where every hat leads to another hat, and speed is kept on the way through.
 * Markers: "hat" is the middle of a hat, with its id, the id of the hat that it leads "to", and its pitch in degrees: 0
 * opens upwards, 90 to where the marker looks, and 180 downwards. With several pitches, such as "0,90", a hit turns it to
 * the next one, or it turns by itself "every" so many seconds, or once "after" so many falls through it.
 */
public final class CircusRules extends WorldRules {

    private final boolean test;
    private final Map<String, Hat> hats = new HashMap<>();

    /** @param test true for the grey level that is built in code */
    public CircusRules(boolean test) {
        this.test = test;
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? new TestLevel(assets).build() : null;
    }

    @Override
    public Entity create(Session session, Level.Marker marker) {
        if (marker.kind().equals("hat")) {
            Hat hat = new Hat(session, marker);
            hats.put(hat.getId(), hat);
            return hat;
        }
        return null;
    }

    /** The hat with this name, or null. */
    Hat getHat(String id) {
        return hats.get(id);
    }
}
