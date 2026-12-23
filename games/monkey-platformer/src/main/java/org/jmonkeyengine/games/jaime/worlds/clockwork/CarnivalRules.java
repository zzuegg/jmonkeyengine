package org.jmonkeyengine.games.jaime.worlds.clockwork;

import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;

/**
 * Clockwork Carnival: Jaime's own past helps him. Interact winds up a double that repeats his last twelve seconds.
 * Up to three run at a time; a fourth replaces the oldest. Interact while crouching sends all of them away.
 */
public final class CarnivalRules extends WorldRules {

    static final int MOST_DOUBLES = 3;
    /** The group of the lantern for a hundred mangoes. */
    static final String HUNDRED = "mangoes";
    private static final ColorRGBA[] CLOTH = {
        new ColorRGBA(.70f, .03f, .04f, 1), new ColorRGBA(.02f, .16f, .62f, 1), new ColorRGBA(.02f, .40f, .14f, 1)};

    /** Jaime himself, seen like his doubles. */
    private final class Himself implements Actor {
        @Override
        public Moment now() {
            return tape.last();
        }

        @Override
        public boolean isDouble() {
            return false;
        }
    }

    private final Tape tape = new Tape();
    private final Himself himself = new Himself();
    private final List<WindUpDouble> doubles = new ArrayList<>();
    private final List<Actor> actors = new ArrayList<>();
    private final List<Machine> machines = new ArrayList<>();
    private final List<Guard> guards = new ArrayList<>();
    private final List<Acrobat> acrobats = new ArrayList<>();
    private final Set<String> given = new HashSet<>();
    private final Set<String> givenBefore = new HashSet<>();
    private final Set<String> forGood = new HashSet<>();
    private final ScriptWords script = new ScriptWords();
    private final HallOfMirrors hall = new HallOfMirrors();
    private Dial dial;
    private Pose pose;
    private int wound;

    @Override
    public Entity create(Session session, Level.Marker m) {
        Machine machine = switch (m.kind()) {
            case "plate" -> new Plate(session, m);
            case "door" -> new Door(session, m);
            case "seesaw" -> new Seesaw(session, m);
            case "striker" -> new Striker(session, m);
            case "gondola" -> new Gondola(session, m);
            default -> null;
        };
        if (machine != null) {
            machines.add(machine);
            return machine;
        }
        return switch (m.kind()) {
            case "acrobat" -> {
                Acrobat a = new Acrobat(session, m);
                acrobats.add(a);
                yield a;
            }
            case "guard" -> {
                Guard g = new Guard(m);
                guards.add(g);
                yield g;
            }
            case "mirror" -> {
                Mirror mirror = new Mirror(session, m);
                hall.add(mirror);
                yield mirror;
            }
            case "spinner" -> new Turning(m, Vector3f.UNIT_Z);
            case "clockhand" -> dial = new Dial(session, m);
            case "nana" -> new Nana(session, m);
            default -> null;
        };
    }

    /** The sun has just gone down behind the big wheel, and the lamps are on. */
    @Override
    public void light(DaylightState d) {
        d.setSun(new Vector3f(-.80f, -.30f, -.50f), new ColorRGBA(2.9f, 1.15f, .48f, 1));
        d.setSkyColors(new ColorRGBA(.020f, .045f, .21f, 1), new ColorRGBA(.52f, .20f, .10f, 1), new ColorRGBA(.03f, .05f, .11f, 1));
        d.setClouds(new ColorRGBA(.90f, .36f, .20f, 1), new ColorRGBA(.10f, .08f, .20f, 1), .42f);
        d.setSeaColors(new ColorRGBA(.015f, .08f, .14f, 1), new ColorRGBA(.003f, .014f, .05f, 1), new ColorRGBA(1, .55f, .35f, 1));
        d.setExposure(.35f);
    }

    @Override
    public String music() {
        return "Sounds/ClockworkCarnival.ogg";
    }

    @Override
    public void start(Session session) {
        pose = new Pose(session.getView().getNode());
        session.getQuests().add(HUNDRED, false);
    }

    @Override
    public void step(Session session, float dt) {
        record(session);
        InputFrame in = session.getInput();
        if (in.interact && session.isPlaying()) {
            if (in.crouchHeld) {
                dismissAll(session);
            } else {
                wind(session);
            }
        }
        actors.clear();
        actors.add(himself);
        for (WindUpDouble d : doubles) {
            d.advance(session, dt);
            actors.add(d);
        }
        givenBefore.clear();
        givenBefore.addAll(given);
        given.clear();
        for (Machine m : machines) {
            m.beginStep();
            m.run(session, this, dt);
        }
        for (Guard g : guards) {
            g.run(session, this, dt);
        }
        for (Acrobat a : acrobats) {
            a.run(session, this, dt);
        }
        hall.run(session, this, dt);
        if (session.getMangoes() >= 100 && !session.getQuests().isComplete(HUNDRED)) {
            session.getQuests().advance(HUNDRED, 0);
        }
    }

    private void record(Session session) {
        Moment before = tape.last();
        Moment now = Moment.of(session.getPlayer(), before);
        if (before != null && before.position().distanceSquared(now.position()) > 4) {
            tape.clear();                                      // he woke up somewhere else
            for (Acrobat a : acrobats) {
                a.repair();
            }
        }
        tape.add(now);
    }

    private void wind(Session session) {
        session.getSounds().play(Sounds.Id.SKID, session.getPlayer().getPosition());
        session.getEffects().sparks(session.getPlayer().getPosition().add(0, .7f, 0), 12, 2, new ColorRGBA(1, .8f, .3f, 1));
        if (doubles.size() == MOST_DOUBLES) {
            doubles.remove(0).dismiss(session);
        }
        WindUpDouble d = new WindUpDouble(session, tape.rewound(), CLOTH[wound++ % CLOTH.length]);
        doubles.add(d);
        session.add(d);
    }

    /** Somebody saw through a double. */
    void windDown(Session session, WindUpDouble d) {
        if (doubles.remove(d)) {
            d.dismiss(session);
        }
    }

    private void dismissAll(Session session) {
        for (WindUpDouble d : doubles) {
            d.dismiss(session);
        }
        doubles.clear();
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        tape.setPose(pose.read());
        hall.show(tape, alpha);
        if (dial != null) {
            dial.show(doubles);
        }
    }

    /** Everybody who can work machines in this step. */
    List<Actor> getActors() {
        return actors;
    }

    /** Gives a signal for this step. */
    void signal(String name) {
        given.add(name);
    }

    /** One pad was struck. If the others with its signal still ring, the signal is given for good. */
    void struck(String signal) {
        for (Machine m : machines) {
            if (m instanceof Striker s && s.getSignal().equals(signal) && !s.isRinging()) {
                return;
            }
        }
        signalForGood(signal);
    }

    void signalForGood(String signal) {
        forGood.add(signal);
    }

    /** Machines don't run in a certain order, so a signal counts for the step after it as well. */
    boolean isGiven(String signal) {
        return given.contains(signal) || givenBefore.contains(signal) || forGood.contains(signal);
    }

    @Override
    public boolean follow(Session session, String[] words, InputFrame in) {
        return script.follow(session, words, in);
    }

    List<Acrobat> getAcrobats() {
        return acrobats;
    }

    List<WindUpDouble> getDoubles() {
        return doubles;
    }

    HallOfMirrors getHall() {
        return hall;
    }

    List<Guard> getGuards() {
        return guards;
    }
}
