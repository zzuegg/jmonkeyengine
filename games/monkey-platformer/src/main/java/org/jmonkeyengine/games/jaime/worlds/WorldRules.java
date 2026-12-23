package org.jmonkeyengine.games.jaime.worlds;

import com.jme3.asset.AssetManager;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.caldera.CalderaRules;
import org.jmonkeyengine.games.jaime.worlds.dunes.DunesRules;
import org.jmonkeyengine.games.jaime.worlds.harbor.HarborRules;
import org.jmonkeyengine.games.jaime.worlds.canopy.CanopyRules;
import org.jmonkeyengine.games.jaime.worlds.maestro.MaestroRules;
import org.jmonkeyengine.games.jaime.worlds.mangocove.MangoCoveRules;
import org.jmonkeyengine.games.jaime.worlds.circus.CircusRules;
import org.jmonkeyengine.games.jaime.worlds.clockwork.CarnivalRules;
import org.jmonkeyengine.games.jaime.worlds.monastery.MonasteryRules;
import org.jmonkeyengine.games.jaime.worlds.frostcap.FrostRules;
import org.jmonkeyengine.games.jaime.worlds.pinch.PinchRules;
import org.jmonkeyengine.games.jaime.worlds.temple.TempleRules;
import org.jmonkeyengine.games.jaime.worlds.toybox.ToyBoxRules;
import org.jmonkeyengine.games.shared.world.DaylightState;

/**
 * What is special about one world. Every world has its own package below this one, so that worlds can be
 * built at the same time without editing each other's files.
 */
public class WorldRules {

    /** For levels without anything special. */
    public static final WorldRules NONE = new WorldRules();

    /** Finds the rules of a level by its name. */
    public static WorldRules of(String level) {
        return switch (level) {
            case "CanopyCity", "CanopyTest" -> new CanopyRules();
            case "ClockworkCarnival", "ClockworkTest" -> new CarnivalRules();
            case "EmberCaldera" -> new CalderaRules(false);
            case "ember-test" -> new CalderaRules(true);
            case "LanternHarbor" -> new HarborRules(false);
            case "harbor-test" -> new HarborRules(true);
            case "BigPinch" -> new PinchRules(false);
            case "pinch-test" -> new PinchRules(true);
            case "AirshipCircus" -> new CircusRules(false);
            case "circus-test" -> new CircusRules(true);
            case "MoonStage" -> new MaestroRules(false);
            case "maestro-test" -> new MaestroRules(true);
            case "SunkenTemple" -> new TempleRules(false);
            case "temple-test" -> new TempleRules(true);
            case "CloudMonastery" -> new MonasteryRules(false);
            case "monastery-test" -> new MonasteryRules(true);
            case "FrostcapSprings" -> new FrostRules(false);
            case "frost-test" -> new FrostRules(true);
            case "MangoCove" -> new MangoCoveRules();
            case "ShiftingDunes" -> new DunesRules(false);
            case "dunes" -> new DunesRules(true);
            case "ToyBox", "toy-box" -> new ToyBoxRules();
            default -> NONE;
        };
    }

    /**
     * Builds the level in code, for test levels.
     *
     * @param assets may be null, then the level has no materials and can only be simulated
     * @return the scene, or null for a level that is a file
     */
    public Node scene(AssetManager assets) {
        return null;
    }

    /** The music that plays when the level starts, or null if the rules play their own. */
    public String music() {
        return "Sounds/MangoCove.ogg";
    }

    /**
     * Changes the time of day. Levels that are built in code have a light of their own.
     *
     * @param daylight looks like a late morning if nothing is changed
     */
    public void light(DaylightState daylight) {
        // nothing special
    }

    /** True if a level that is built in code wants the light, the sky and the filters of the real worlds. */
    public boolean wantsDaylight() {
        return false;
    }

    /** Where Jaime wakes up, or null for the last torch that he lit. */
    public Vector3f getWakePlace() {
        return null;
    }

    /** True while Jaime holds something of this world above his head. */
    public boolean isCarrying() {
        return false;
    }

    /**
     * One simulation step of a word in a script that {@link org.jmonkeyengine.games.jaime.Script} does not know.
     *
     * @return true when it is done
     */
    public boolean follow(Session session, String[] words, InputFrame in) {
        throw new IllegalArgumentException(String.join(" ", words));
    }

    /** How many seconds a word in a script may take before the script gives it up. */
    public float patience(String word) {
        return 12;
    }

    /** False for a marker that should be left out. */
    public boolean wants(Level.Marker marker) {
        return true;
    }

    /**
     * Makes the entity for a kind of marker that the game itself does not know.
     *
     * @return the entity, or null if this world does not know it either
     */
    public Entity create(Session session, Level.Marker marker) {
        return null;
    }

    /** Called once, after everything in the level was made. */
    public void start(Session session) {
        // nothing special
    }

    /** One simulation step, before Jaime and the entities move. */
    public void step(Session session, float dt) {
        // nothing special
    }

    /** True while Jaime rides something of this world and should stand firm on it. */
    public boolean isRiding(Session session) {
        return false;
    }

    /** The Chest Drum was played. */
    public void drummed(Session session, Vector3f from, float radius) {
        // nothing special
    }

    /** How much further away than usual the camera should be, in metres, because something big is in front of him. */
    public float getCameraDistance() {
        return 0;
    }

    /** Called once per picture. */
    public void show(Session session, float alpha, float tpf) {
        // nothing special
    }
}
