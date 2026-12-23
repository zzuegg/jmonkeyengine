package org.jmonkeyengine.games.jaime.worlds.circus;

import com.jme3.asset.AssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.jaime.worlds.maestro.Audience;
import org.jmonkeyengine.games.jaime.worlds.maestro.MaestroRules;
import org.jmonkeyengine.games.shared.world.DaylightState;

/**
 * The airship circus of Baron Mandrill, where every hat leads to another hat, and speed is kept on the way through.
 * Markers: "hat" is the middle of a hat, with its id, the id of the hat that it leads "to", and its pitch in degrees: 0
 * opens upwards, 90 to where the marker looks, and 180 downwards. With several pitches, such as "0,90", a hit turns it to
 * the next one, or it turns by itself "every" so many seconds, or once "after" so many falls through it. "baron" is the middle of the ring in which
 * the last fight takes place (radius), "podium" is where he stands in its second round, and "shaft" the middle of the
 * endless shaft of the third (radius). A "cannon" shoots balls ("every" so many seconds) that fall through hats too, a
 * "cage" opens for them (group), and a "hopper" is a small hat that hops after Jaime (radius).
 */
public final class CircusRules extends WorldRules {

    private static final String MARCH = "Sounds/AirshipCircus.ogg";
    private static final String GALOP = "Sounds/BaronsGalop.ogg";

    /** The lantern that the baron gives back. */
    private static final String LAST = "baron";
    private static final Vector3f MOONLIGHT = new Vector3f(.72f, -.42f, .50f);

    private final boolean test;
    private boolean galop;
    private Geometry moon;
    private final Vector3f moonPlace = new Vector3f();
    private boolean beaten;
    private final Map<String, Hat> hats = new HashMap<>();
    private final List<Cage> cages = new ArrayList<>();
    private Audience audience;
    private Baron baron;
    private Guest guest;

    /** @param test true for the grey level that is built in code */
    public CircusRules(boolean test) {
        this.test = test;
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? new TestLevel(assets).build() : null;
    }

    /** A clear night above the clouds. The moon shines from the side, below the balloon. */
    @Override
    public void light(DaylightState daylight) {
        daylight.setSun(MOONLIGHT, new ColorRGBA(1.05f, 1.35f, 2.2f, 1));
        daylight.setShadeColor(new ColorRGBA(.95f, .85f, 1.45f, 1));
        daylight.setSkyColors(new ColorRGBA(.016f, .022f, .115f, 1), new ColorRGBA(.22f, .15f, .36f, 1), new ColorRGBA(.10f, .08f, .20f, 1));
        daylight.setClouds(new ColorRGBA(.38f, .32f, .55f, 1), new ColorRGBA(.07f, .07f, .21f, 1), .22f);
        daylight.setExposure(.75f);
    }

    @Override
    public String music() {
        return MARCH;
    }

    @Override
    public Entity create(Session session, Level.Marker marker) {
        if (marker.kind().equals("hat")) {
            Hat hat = new Hat(session, marker);
            hats.put(hat.getId(), hat);
            return hat;
        }
        if (marker.kind().equals("baron")) {
            baron = new Baron(session, marker);
            return baron;
        }
        return switch (marker.kind()) {
            case "cannon" -> new Cannon(session, marker);
            case "cage" -> {
                Cage cage = new Cage(session, marker);
                cages.add(cage);
                yield cage;
            }
            case "hopper" -> new Hopper(session, marker);
            default -> null;
        };
    }

    Collection<Hat> getHats() {
        return hats.values();
    }

    List<Cage> getCages() {
        return cages;
    }

    @Override
    public void start(Session session) {
        if (!test) {
            session.getEffects().setDaylight(.45f);
            session.getSounds().loop("breeze", null, .10f, 0);
            audience = new Audience(session);
            moon = MaestroRules.moon(session, MOONLIGHT.normalize().mult(-340));
            moonPlace.set(moon.getLocalTranslation());
        }
        if (baron != null) {
            for (Hat hat : baron.getHats()) {
                hats.put(hat.getId(), hat);
                session.add(hat);
            }
        }
    }

    @Override
    public void step(Session session, float dt) {
        if (baron != null) {
            baron.blow(session, dt);
            if (baron.isFighting() != galop) {
                galop = !galop;
                session.getSounds().music(galop ? GALOP : MARCH);
                if (galop) {
                    session.lightNearestTorch();
                }
            }
            // his lantern is the last thing of the story, and is celebrated first
            if (session.isCelebrating()) {
                beaten = session.getLanterns().contains(LAST);
            } else if (beaten && session.isPlaying()) {
                beaten = false;
                session.win();
            }
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        if (moon != null) {                                    // as far away as the light that comes from it
            moon.setLocalTranslation(moonPlace.add(session.getCamera().getLocation()));
        }
        if (audience != null && baron != null) {
            audience.show((float) (baron.getRound() - 1) / Baron.ROUNDS);
        }
    }

    /** Script word "trick round": plays against the baron until a round is over. */
    @Override
    public boolean follow(Session session, String[] words, InputFrame in) {
        if (!words[0].equals("trick")) {
            return super.follow(session, words, in);
        }
        if (guest == null) {
            guest = new Guest(baron);
        }
        guest.play(session, in);
        return baron.getRound() > Integer.parseInt(words[1]);
    }

    @Override
    public float patience(String word) {
        return word.equals("trick") ? 90 : super.patience(word);
    }

    @Override
    public float getCameraDistance() {
        return baron != null && baron.isFighting() ? 2 : 0;
    }

    Baron getBaron() {
        return baron;
    }

    /** The hat with this name, or null. */
    Hat getHat(String id) {
        return hats.get(id);
    }
}
