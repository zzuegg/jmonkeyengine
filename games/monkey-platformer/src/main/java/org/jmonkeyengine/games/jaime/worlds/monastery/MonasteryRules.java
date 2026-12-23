package org.jmonkeyengine.games.jaime.worlds.monastery;

import com.jme3.asset.AssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;

/** Cloud Monastery: the air remembers how Jaime flew, and carries everything the same way. */
public final class MonasteryRules extends WorldRules {

    private final boolean test;
    private final Wind wind = new Wind();
    private final List<Bell> bells = new ArrayList<>();
    private final List<KiteRider> kites = new ArrayList<>();
    private final List<Gate> gates = new ArrayList<>();
    private final ScriptWords words = new ScriptWords(this);
    private WindView view;
    private Petals petals;

    /** @param test true for the grey test level */
    public MonasteryRules(boolean test) {
        this.test = test;
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? new TestLevel(assets).build() : null;
    }

    @Override
    public Entity create(Session session, Level.Marker marker) {
        return switch (marker.kind()) {
            case "windbell" -> new Bell(session, this, marker);
            case "boat" -> new Boat(session, this, marker);
            case "sleeper" -> new Sleeper(session, this, marker);
            case "storm" -> new Storm(session, this, marker);
            case "cloudchild" -> new CloudChild(session, this, marker);
            case "pinwheel" -> new Pinwheel(session, this, marker);
            case "hint" -> new Hint(marker);
            case "goat" -> new Goat(session, this, marker);
            case "kite" -> {
                KiteRider kite = new KiteRider(session, this, marker);
                kites.add(kite);
                yield kite;
            }
            case "oldgate" -> {
                Gate gate = new Gate(session, marker);
                gates.add(gate);
                yield gate;
            }
            default -> null;
        };
    }

    @Override
    public String music() {
        return "Sounds/CloudMonastery.ogg";
    }

    /** An early morning: the sun has just come over the clouds. */
    @Override
    public void light(DaylightState daylight) {
        daylight.setSun(new Vector3f(-.62f, -.46f, -.50f), new ColorRGBA(5.2f, 3.9f, 2.7f, 1));
        daylight.setSkyColors(new ColorRGBA(.10f, .24f, .52f, 1), new ColorRGBA(1.00f, .70f, .56f, 1), new ColorRGBA(.86f, .70f, .70f, 1));
        daylight.setClouds(new ColorRGBA(1.30f, 1.02f, .86f, 1), new ColorRGBA(.46f, .42f, .62f, 1), .36f);
    }

    @Override
    public void start(Session session) {
        view = new WindView(session.getAssets());
        session.getScene().attachChild(view.getNode());
        session.getSounds().loop("breeze", null, .14f, 0);
        if (!test) {
            petals = new Petals(session.getAssets());
            session.getScene().attachChild(petals.getGeometry());
        }
    }

    @Override
    public void step(Session session, float dt) {
        wind.step(session, dt);
        if (petals != null) {
            petals.step(session, dt);
        }
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        view.show(wind, wind.getNow() - (1 - alpha) * Session.STEP);
    }

    @Override
    public boolean follow(Session session, String[] line, InputFrame in) {
        return words.follow(session, line, in);
    }

    @Override
    public float patience(String word) {
        return words.patience(word);
    }

    Wind getWind() {
        return wind;
    }

    List<KiteRider> getKites() {
        return kites;
    }

    void addBell(Bell bell) {
        bells.add(bell);
    }

    boolean hasBells(String group) {
        return countBells(group) > 0;
    }

    int countBells(String group) {
        return (int) bells.stream().filter(b -> b.getGroup().equals(group)).count();
    }

    /** How many bells of a group ring because of one stroke. */
    int countRinging(String group, Stroke stroke) {
        return (int) bells.stream().filter(b -> b.getGroup().equals(group) && b.getStroke() == stroke).count();
    }

    void ringAll(Session session, String group) {
        bells.stream().filter(b -> b.getGroup().equals(group)).forEach(b -> b.rejoice(session));
    }

    /** The gate that something touches, or null. */
    Gate findGate(Vector3f at, float reach) {
        return gates.stream().filter(g -> !g.isRemoved() && g.isTouched(at, reach)).findFirst().orElse(null);
    }
}
