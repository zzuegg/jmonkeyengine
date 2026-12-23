package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.asset.AssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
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

    private final boolean test;
    private final LightField field = new LightField();
    private final List<Stand> stands = new ArrayList<>();
    private final List<Stand> lit = new ArrayList<>();
    private final List<HarborLantern> lanterns = new ArrayList<>();
    private final List<Wickmoth> moths = new ArrayList<>();
    private int great;
    private boolean striking;
    private HarborLantern held;
    private Stand last;
    private FogBankFilter fog;
    private float sleepiness;
    private float yawn;

    public HarborRules(boolean test) {
        this.test = test;
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? new TestLevel(assets).build() : null;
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
        daylight.setExposure(.3f);
        fog = new FogBankFilter(-70, -40, 180, 256);
        fog.setLayer(-6, 6, 3.5f);
        fog.setColors(new ColorRGBA(.115f, .165f, .27f, 1), new ColorRGBA(.004f, .010f, .034f, 1), new ColorRGBA(.40f, .16f, .035f, 1));
        fog.setDensity(.23f, .003f);
        fog.setSteps(daylight.getQuality() == Quality.HIGH ? 28 : daylight.getQuality() == Quality.MEDIUM ? 20 : 12);
        fog.update(field);
        daylight.setAir(fog);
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
            default -> null;
        };
    }

    @Override
    public void start(Session session) {
        for (Stand s : lit) {
            addLantern(session, s, -1);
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
        last = lanterns.isEmpty() ? null : lanterns.get(0).getStand();
        session.getEffects().setDaylight(.22f);
        field.step(0);
    }

    private void addLantern(Session session, Stand stand, int number) {
        HarborLantern l = new HarborLantern(session, field, stand, number);
        lanterns.add(l);
        session.add(l);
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
        PlayerBody player = session.getPlayer();
        boolean safe = field.isLit(player.getPosition()) || !session.isPlaying();
        sleepiness = FastMath.clamp(sleepiness + (safe ? -WAKES_UP : 1) * dt, 0, AWAKE);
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

    @Override
    public void show(Session session, float alpha, float tpf) {
        if (fog != null) {
            float s = sleepiness / AWAKE;
            fog.setClosing(s * s);
            if (field.takeChanged()) {
                fog.update(field);
            }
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
