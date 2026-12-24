package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.asset.AssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Friend;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.World;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;
import org.jmonkeyengine.games.shared.world.FogBankFilter;

/**
 * Lantern Harbor: lanterns that came home push back the fog. Light wakes the timber of the piers, and the fog carries
 * stones that light melts. A lantern can stand or be carried, so the player decides which of the two is there.
 */
public final class HarborRules extends WorldRules {

    /** How long he can stay in the fog, in seconds. */
    static final float AWAKE = 14;
    /** How many lanterns have to be home for the first great lantern, the second and so on. */
    static final int[] GREAT = {0, 1, 2, 3, 5, 7, 10, 13, 17, 21, 26, 32, 40, 50, 60};
    private static final float WAKES_UP = 4;
    /** The fog lies low. Whoever climbs or flies above it stays awake. */
    private static final float FOG_TOP = 7;
    /** How much faster he gets sleepy when he swims in the fog. */
    private static final float COLD = 7;
    /** A friend moves in once this many lanterns of the friend's world are home. */
    private static final int MOVES_IN = 5;
    private static final Set<String> NOT_IN_A_STORY = Set.of("wickmoth", "hushling", "home", "conductor", "lantern", "mango", "ring", "chime",
            "toychest");

    private final boolean test;
    static final ColorRGBA FOG_LIGHT = new ColorRGBA(.115f, .165f, .27f, 1);
    static final ColorRGBA FOG_DARK = new ColorRGBA(.004f, .010f, .034f, 1);
    static final ColorRGBA FOG_GLOW = new ColorRGBA(.40f, .16f, .035f, 1);

    private final Story story;
    private final LightField field = new LightField();
    private final List<Stand> stands = new ArrayList<>();
    private final List<Stand> lit = new ArrayList<>();
    private final List<HarborLantern> lanterns = new ArrayList<>();
    private final List<Wickmoth> moths = new ArrayList<>();
    private final List<Mirror> mirrors = new ArrayList<>();
    private final List<Musician> band = new ArrayList<>();
    private Lighthouse lamp;
    private Conductor conductor;
    private int great;
    private boolean striking;
    private HarborLantern held;
    private Stand last;
    private FogBankFilter fog;
    private DaylightState daylight;
    private float sleepiness;
    private float yawn;

    public HarborRules(boolean test) {
        this(test, null);
    }

    /** The harbor in which a story is told. */
    public HarborRules(Story story) {
        this(false, story);
    }

    private HarborRules(boolean test, Story story) {
        this.test = test;
        this.story = story;
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? new TestLevel(assets).build() : null;
    }

    @Override
    public String music() {
        return "Sounds/LanternHarbor.ogg";
    }

    @Override
    public boolean wantsDaylight() {
        return true;
    }

    @Override
    public void light(DaylightState daylight) {
        // a blue hour that never ends, so that every flame shows
        daylight.setSun(new Vector3f(.45f, -.55f, .5f), new ColorRGBA(.26f, .36f, .62f, 1));
        daylight.setSkyColors(new ColorRGBA(.018f, .035f, .11f, 1), new ColorRGBA(.13f, .17f, .30f, 1), new ColorRGBA(.05f, .07f, .12f, 1));
        daylight.setClouds(new ColorRGBA(.20f, .25f, .40f, 1), new ColorRGBA(.06f, .08f, .16f, 1), .5f);
        daylight.setSeaColors(new ColorRGBA(.010f, .055f, .080f, 1), new ColorRGBA(.004f, .012f, .030f, 1), new ColorRGBA(.16f, .22f, .36f, 1));
        daylight.setExposure(.3f);
        fog = test ? new FogBankFilter(-70, -40, 180, 256) : new FogBankFilter(-100, -100, 200, 256);
        fog.setLayer(-6, 6, 3.5f);
        fog.setColors(FOG_LIGHT, FOG_DARK, FOG_GLOW);
        fog.setDensity(.23f, .003f);
        fog.setSteps(daylight.getQuality().compareTo(Quality.HIGH) >= 0 ? 28 : daylight.getQuality() == Quality.MEDIUM ? 20 : 12);
        fog.update(field);
        daylight.setAir(fog);
        this.daylight = daylight;
    }

    /** In a story nobody is in danger, and there is nothing to do. */
    @Override
    public boolean wants(Level.Marker marker) {
        return story == null || !NOT_IN_A_STORY.contains(marker.kind());
    }

    @Override
    public Entity create(Session session, Level.Marker marker) {
        return switch (marker.kind()) {
            case "stand" -> {
                Stand s = new Stand(marker);
                stands.add(s);
                if (marker.number("lantern", 0) > 0) {
                    lit.add(s);
                }
                yield s;
            }
            case "wickmoth" -> {
                Wickmoth m = new Wickmoth(session, marker, this);
                moths.add(m);
                yield m;
            }
            case "timber" -> new Timber(session, marker, field);
            case "fogstone", "mistray" -> new FogStone(session, marker, field);
            case "hushling" -> new Hushling(session, marker, this);
            case "beacon" -> new Beacon(session, marker, field);
            case "house" -> new Dwelling(session, marker, field);
            case "dweller" -> new Villager(session, marker, field);
            case "home" -> isHome(session, marker) ? new Friend(session, marker) : null;
            case "ship" -> new Ship(marker);
            case "toychest" -> new ToyChest(session, marker);
            case "mirror" -> {
                Mirror m = new Mirror(session, marker, this);
                mirrors.add(m);
                yield m;
            }
            case "lamp" -> lamp = new Lighthouse(session, marker, field);
            case "keeper" -> new Keeper(marker, this);
            case "musician" -> {
                Musician m = new Musician(session, marker);
                band.add(m);
                yield m;
            }
            case "conductor" -> conductor = new Conductor(session, marker, band);
            default -> null;
        };
    }

    @Override
    public void start(Session session) {
        for (Stand s : lit) {
            addLantern(session, s, -1);
        }
        for (Mirror m : mirrors) {
            m.connect(stands, lamp);
        }
        // the great lanterns stand where they were left
        Map<String, String> notes = session.getProgress().getNotes();
        while (great < earned(session) && notes.containsKey("lantern" + great)) {
            String id = notes.get("lantern" + great);
            Stand s = stands.stream().filter(x -> id.equals(x.id) && x.getLantern() == null).findFirst().orElse(null);
            if (s == null) {
                break;                                         // the stand is gone in this version of the level
            }
            addLantern(session, s, great++);
        }
        supply(session);
        field.step(0);
        if (!field.isLit(session.getLevel().getSpawn()) && !lanterns.isEmpty()) {
            last = lanterns.get(0).getStand();                 // he must not wake up in the dark
        }
        session.getEffects().setDaylight(.22f);
        if (story != null) {
            story.start(session, field, band);
        }
    }

    private void addLantern(Session session, Stand stand, int number) {
        HarborLantern l = new HarborLantern(session, field, stand, number);
        lanterns.add(l);
        session.add(l);
    }

    private static boolean isHome(Session session, Level.Marker marker) {
        return session.getGame().getWorld(marker.text("world", "")).getLanterns().size() >= MOVES_IN;
    }

    /** The lamp of the lighthouse, or null in a level without one. */
    Lighthouse getLamp() {
        return lamp;
    }

    /** How many great lanterns the lanterns of all worlds make. */
    private static int earned(Session session) {
        int home = 0;
        for (World w : World.values()) {
            home += session.getGame().getWorld(w.getLevel()).getLanterns().size();
        }
        int count = 0;
        while (count < GREAT.length && GREAT[count] <= home) {
            count++;
        }
        return count;
    }

    /** Puts the next great lantern on the rack once the last one was carried away. */
    private void supply(Session session) {
        for (Stand s : stands) {
            if (s.rack && s.getLantern() == null && held == null && great < earned(session)) {
                addLantern(session, s, great++);
                session.getEffects().sparks(s.top, 30, 4, new ColorRGBA(1, .7f, .3f, 1));
            }
        }
    }

    /** The nearest lantern on a stand that no moth sits on, or null. */
    HarborLantern nearestLantern(Vector3f from, float within) {
        HarborLantern best = null;
        for (HarborLantern l : lanterns) {
            float d = l.getPosition().distance(from);
            if (!l.isHeld() && l.getMoth() == null && d < within) {
                within = d;
                best = l;
            }
        }
        return best;
    }

    @Override
    public void step(Session session, float dt) {
        if (story != null) {
            story.step(session, dt);
            field.step(dt);
            return;
        }
        carry(session);
        supply(session);
        boolean strikes = session.getPlayer().isAttacking();
        if (strikes && !striking) {
            for (Wickmoth m : moths) {
                m.struck(session, session.getPlayer().getPosition().add(0, .8f, 0));
            }
        }
        striking = strikes;
        field.step(dt);
        if (conductor != null) {
            conductor.conduct(session, field.isLit(session.getPlayer().getPosition()));
        }
        PlayerBody player = session.getPlayer();
        boolean safe = field.isLit(player.getPosition()) || player.getPosition().y > FOG_TOP || !session.isPlaying();
        sleepiness = FastMath.clamp(sleepiness + (safe ? -WAKES_UP : player.getMove() == Move.SWIM ? COLD : 1) * dt, 0, AWAKE);
        yawn -= dt;
        if (sleepiness > AWAKE * .55f && yawn <= 0 && !safe) {
            yawn = 2.6f;
            session.getSounds().pitch(Sounds.Id.SLEEP, player.getPosition(), 1.6f);
        }
        if (sleepiness >= AWAKE) {
            sleepiness = 0;
            session.returnToCheckpoint();
        }
    }

    private void carry(Session session) {
        PlayerBody player = session.getPlayer();
        InputFrame in = session.getInput();
        if (held != null) {
            Move move = player.getMove();
            if (!session.isPlaying() || move == Move.HURT || move == Move.SWIM || move == Move.CLIMB || in.ability
                    || player.getPosition().y < session.getLevel().getKillHeight() + 1) {
                held.goHome(session);
                held = null;
                return;
            }
            in.attack = in.crouch = in.crouchHeld = false;     // his hands are full
            Stand s = nearest(player, false);
            if (s != null) {
                session.offer("Put down the lantern", () -> {
                    held.place(session, s);
                    held = null;
                    last = s;
                });
            }
        } else if (player.isGrounded() && session.isPlaying()) {
            Stand s = nearest(player, true);
            if (s != null) {
                session.offer("Take the lantern", () -> {
                    held = s.getLantern();
                    held.pickUp(session);
                    last = s;
                });
            }
        }
    }

    private Stand nearest(PlayerBody player, boolean full) {
        Stand best = null;
        for (Stand s : stands) {
            if (s.getLantern() != null == full && s.isNear(player.getPosition())
                    && (best == null || s.top.distance(player.getPosition()) < best.top.distance(player.getPosition()))) {
                best = s;
            }
        }
        return best;
    }

    /** Beside the lantern that he touched last. It is there again when he wakes, so he never wakes in the dark. */
    @Override
    public Vector3f getWakePlace() {
        return last == null ? null : last.wake;
    }

    @Override
    public boolean isCarrying() {
        return held != null;
    }

    /** The script word "conduct" points at whoever has to play next, until the band is done. */
    @Override
    public boolean follow(Session session, String[] words, InputFrame in) {
        if (!words[0].equals("conduct")) {
            return super.follow(session, words, in);
        }
        if (conductor.isListening() && !conductor.isPointing()) {
            Vector3f to = conductor.getWanted().getPosition().subtract(session.getPlayer().getPosition());
            float angle = session.getCameraYaw() - FastMath.atan2(to.x, to.z);
            in.moveX = FastMath.sin(angle);
            in.moveY = FastMath.cos(angle);
        }
        return conductor.isDone();
    }

    @Override
    public float patience(String word) {
        return word.equals("conduct") ? 60 : super.patience(word);
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        if (fog != null) {
            float s = sleepiness / AWAKE;
            fog.setClosing(s * s);
            if (field.takeChanged()) {
                fog.update(field);
            }
        }
        if (story != null && daylight != null) {
            story.show(daylight, fog);
        }
    }

    LightField getField() {
        return field;
    }

    void addSleepiness(float seconds) {
        sleepiness += seconds;
    }

    float getSleepiness() {
        return sleepiness;
    }
}
