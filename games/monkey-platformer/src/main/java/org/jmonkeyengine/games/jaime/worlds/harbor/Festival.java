package org.jmonkeyengine.games.jaime.worlds.harbor;

import com.jme3.light.PointLight;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Puppet;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.worlds.World;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.jmonkeyengine.games.shared.world.FogBankFilter;

/**
 * The end of the game. Light runs through the harbor, every lantern that was found rises into the sky, and the night
 * that never ended becomes a morning.
 */
public final class Festival extends Story {

    private record Guest(Puppet puppet, boolean baron) {
    }

    private static final float LIGHT_STARTS = 8.5f;
    private static final float LIGHT_SPEED = 9;
    private static final float LIGHT_REACH = 125;
    static final float LANTERNS_START = 30;
    private static final float DAWN_STARTS = 42;
    private static final float DAWN_TAKES = 20;
    /** The part of the dawn when the moon is gone and the sun starts to rise from below the horizon. */
    private static final float SUNRISE = .3f;
    /** The bow is part of the shot that shows everyone in the morning. */
    private static final float BOW = 65;
    private static final float BEAT = .5f;

    private static final Vector3f SQUARE = new Vector3f(0, 0, 6.2f);
    private static final ColorRGBA NIGHT = new ColorRGBA(.26f, .36f, .62f, 1);
    private static final ColorRGBA MORNING = new ColorRGBA(4.6f, 2.9f, 1.55f, 1);
    private static final Vector3f MOON = new Vector3f(.45f, -.55f, .5f);
    private static final ColorRGBA[] NIGHT_SKY = {new ColorRGBA(.018f, .035f, .11f, 1), new ColorRGBA(.13f, .17f, .30f, 1), new ColorRGBA(.05f, .07f, .12f, 1)};
    private static final ColorRGBA[] MORNING_SKY = {new ColorRGBA(.12f, .24f, .52f, 1), new ColorRGBA(1.05f, .52f, .26f, 1), new ColorRGBA(.30f, .20f, .20f, 1)};

    private static final ColorRGBA MORNING_FOG_LIGHT = new ColorRGBA(.80f, .46f, .34f, 1);
    private static final ColorRGBA MORNING_FOG_DARK = new ColorRGBA(.42f, .27f, .27f, 1);

    private final List<Guest> guests = new ArrayList<>();
    private List<Musician> band;
    private LightField.Light wave;
    private SkyLanterns sky;
    private int found;
    private double played;
    private float beat;
    private boolean lit;
    private boolean bowed;

    public Festival() {
        super(
            new Shot(8, new Vector3f(-3.6f, 1.5f, 12.6f), new Vector3f(-1.6f, 1.6f, 11.8f), new Vector3f(0, 1.35f, 6), new Vector3f(0, 1.25f, 6),
                    "The circus has landed. Nobody was hurt, only a few hats."),
            new Shot(13, new Vector3f(-6, 9, 22), new Vector3f(-13, 21, 34), new Vector3f(3, 2, -26), new Vector3f(0, 0, -26),
                    "The lanterns came home, and the Hush had nowhere left to hide."),
            new Shot(9, new Vector3f(24.6f, 2.6f, -32.8f), new Vector3f(26.2f, 2.1f, -32), new Vector3f(29.8f, 1.3f, -37.4f), new Vector3f(29.6f, 1.3f, -37.4f),
                    "The band remembered its song."),
            new Shot(16, new Vector3f(0, 2.2f, 21), new Vector3f(0, 4, 27), new Vector3f(0, 4, 0), new Vector3f(0, 21, -18),
                    "%d sky lanterns, one for each that Jaime found."),
            new Shot(15, new Vector3f(-4, 13, -34), new Vector3f(2, 17, -40), new Vector3f(0, 8, 30), new Vector3f(0, 11, 30),
                    "Behind the fog there was a morning. It had waited there all along."),
            new Shot(13, new Vector3f(-3.4f, 1.6f, 12.4f), new Vector3f(1.2f, 1.5f, 11.4f), new Vector3f(0, 1.25f, 6), new Vector3f(0, 1.2f, 6),
                    "Baron Mandrill lights the lanterns now, and bows after every one."),
            new Shot(18, new Vector3f(0, 5, 26), new Vector3f(0, 24, 52), new Vector3f(0, 3, -10), new Vector3f(0, 15, -30), null));
    }

    @Override
    void start(Session session, LightField field, List<Musician> band) {
        this.band = band;
        played = session.getGame().getSeconds();
        found = session.getGame().getLanternCount();
        wave = field.add(SQUARE, 0);
        PlayerBody jaime = session.getPlayer();
        jaime.place(SQUARE.add(0, 0, 1.6f), 0);
        String[] names = {"Gogo", "Pip", "Dash", "BaronMandrill", "Kiki", "Lulu", "NanaOrang"};
        for (int i = 0; i < names.length; i++) {
            float side = i - (names.length - 1) / 2f;
            Puppet puppet = new Puppet(session.getAssets(), session.getCamera(), names[i]);
            puppet.getModel().setLocalTranslation(SQUARE.add(side * 1.22f, 0, .12f * side * side - .5f));
            puppet.getModel().setLocalRotation(new Quaternion().fromAngleAxis(-side * .14f, Vector3f.UNIT_Y));
            session.getScene().attachChild(puppet.getModel());
            guests.add(new Guest(puppet, names[i].equals("BaronMandrill")));
        }
        // lamps behind the camera, so that everyone can be seen
        session.getScene().addLight(new PointLight(new Vector3f(25.6f, 3.8f, -31.4f), new ColorRGBA(20, 12, 6, 1), 13));
        session.getScene().addLight(new PointLight(SQUARE.add(1.5f, 3.6f, 7.5f), new ColorRGBA(26, 15, 7.5f, 1), 14));
        sky = new SkyLanterns(session.getAssets(), Math.max(1, found));
        session.getScene().attachChild(sky.getGeometry());
    }

    @Override
    void step(Session session, float dt) {
        time += dt;
        if (time > LIGHT_STARTS) {
            if (!lit) {
                lit = true;
                session.getSounds().play(Sounds.Id.LANTERN, SQUARE, 1, 0);
                session.getEffects().ring(SQUARE.add(0, .1f, 0), 9, 1.6f, new ColorRGBA(1, .8f, .4f, .8f));
                session.getEffects().sparks(SQUARE.add(0, 2.4f, 0), 60, 6, new ColorRGBA(1, .7f, .3f, 1));
                session.getPlayer().celebrate(0);
                guests.forEach(g -> g.puppet.playFirst(.2f, g.baron ? "TipHat" : "Victory"));
            }
            wave.reach = wave.wanted = Math.min(LIGHT_REACH, (time - LIGHT_STARTS) * LIGHT_SPEED);
        }
        if (!bowed && time > BOW) {
            bowed = true;
            for (Guest g : guests) {
                g.puppet.playFirst(.25f, g.baron ? "TipHat" : "Wave");
            }
        }
        for (Guest g : guests) {
            if (g.puppet.isFinished()) {
                g.puppet.play("Idle", .3f);
            }
        }
        beat -= dt;
        if (beat <= 0 && !band.isEmpty()) {
            beat += BEAT;
            int next = (int) (time / BEAT) * 3 % 7 % band.size();
            band.get(next).hop(session);
        }
        sky.step(time - LANTERNS_START, 0);
    }

    @Override
    void show(DaylightState daylight, FogBankFilter fog) {
        float dawn = FastMath.saturate((time - DAWN_STARTS) / DAWN_TAKES);
        float thick = (1 - dawn) * (1 - dawn);
        fog.setDensity(.23f * thick * thick, .003f);
        if (dawn == 0) {
            return;
        }
        fog.setColors(mix(dawn, HarborRules.FOG_LIGHT, MORNING_FOG_LIGHT), mix(dawn, HarborRules.FOG_DARK, MORNING_FOG_DARK),
                HarborRules.FOG_GLOW);
        if (dawn < SUNRISE) {                                  // the moon goes, and then the sun comes out of the sea
            float moon = 1 - dawn / SUNRISE;
            daylight.setSun(MOON, NIGHT.mult(moon));
            daylight.setSunGlow(NIGHT, moon);
        } else {
            float up = (dawn - SUNRISE) / (1 - SUNRISE);
            float height = .23f * up - .03f;                   // it starts below the horizon, and nothing is lit from there
            float light = Math.max(height, 0) / .20f;
            daylight.setSun(new Vector3f(-.16f, -height, -1), MORNING.mult(light * (2 - light)));
            daylight.setSunGlow(MORNING, FastMath.saturate(up * 3));
        }
        daylight.setSkyColors(mix(dawn, NIGHT_SKY[0], MORNING_SKY[0]), mix(dawn, NIGHT_SKY[1], MORNING_SKY[1]),
                mix(dawn, NIGHT_SKY[2], MORNING_SKY[2]));
    }

    private static ColorRGBA mix(float dawn, ColorRGBA night, ColorRGBA morning) {
        return new ColorRGBA().interpolateLocal(night, morning, dawn);
    }

    @Override
    String fill(String text) {
        return String.format(text, found);
    }

    /** What the player has reached. */
    @Override
    public String getResult() {
        int all = 0;
        for (World w : World.values()) {
            all += w.getHeldLanterns();
        }
        int minutes = (int) (played / 60);
        return found + " of " + all + " lanterns in " + (minutes < 60 ? minutes + " min" : minutes / 60 + " h " + minutes % 60 + " min");
    }
}
