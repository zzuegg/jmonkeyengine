package org.jmonkeyengine.games.jaime.worlds.maestro;

import com.jme3.asset.AssetManager;
import com.jme3.audio.AudioData;
import com.jme3.audio.AudioKey;
import com.jme3.light.PointLight;
import com.jme3.material.Material;
import com.jme3.material.RenderState.BlendMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.shape.Quad;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;

/**
 * The stage of the second boss. Markers: "maestro" is his desk, turned towards the stage, and "stage" is the middle of
 * the floor on which Jaime answers him (radius). A "seat" is a place for somebody who listens.
 */
public final class MaestroRules extends WorldRules {

    private static final String MUSIC = "Sounds/MaestroHowl.ogg";
    private static final ColorRGBA WARM = new ColorRGBA(1, .62f, .30f, 1);
    /** The light of the arch before any of its lanterns burns. */
    private static final float DIM = 14;
    private static final float MOON_SIZE = 46;

    private final boolean test;
    private final Metronome metronome = new Metronome();
    private Maestro maestro;
    private Duet duet;
    private Audience audience;
    private PointLight lamps;                                  // from the lanterns on the arch
    private float brightness = DIM;
    private AudioData loadedMusic;                             // kept, so that it is not loaded again

    /** @param test true for the grey level that is built in code */
    public MaestroRules(boolean test) {
        this.test = test;
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? new TestStage(assets).build() : null;
    }

    /** A clear night. The moon stands low behind the maestro, and its light falls from the side. */
    @Override
    public void light(DaylightState daylight) {
        daylight.setSun(new Vector3f(.80f, -.62f, .22f), new ColorRGBA(.95f, 1.25f, 1.95f, 1));
        daylight.setShadeColor(new ColorRGBA(.80f, .86f, 1.35f, 1));
        daylight.setSkyColors(new ColorRGBA(.018f, .040f, .155f, 1), new ColorRGBA(.17f, .16f, .36f, 1), new ColorRGBA(.05f, .07f, .16f, 1));
        daylight.setClouds(new ColorRGBA(.34f, .34f, .52f, 1), new ColorRGBA(.07f, .09f, .22f, 1), .34f);
        daylight.setSeaColors(new ColorRGBA(.02f, .09f, .15f, 1), new ColorRGBA(.004f, .016f, .05f, 1), new ColorRGBA(.5f, .6f, .9f, 1));
        daylight.setExposure(.75f);
        daylight.setSimple(true);
    }

    @Override
    public String music() {
        return null;
    }

    @Override
    public Entity create(Session session, Level.Marker marker) {
        if (marker.kind().equals("maestro")) {
            maestro = new Maestro(session, marker, metronome);
            return maestro;
        }
        return null;
    }

    @Override
    public void start(Session session) {
        loadedMusic = session.getAssets().loadAudio(new AudioKey(MUSIC, false, true));
        session.getSounds().music(MUSIC, 0);
        audience = new Audience(session);
        if (!test) {
            session.getEffects().setDaylight(.45f);
            session.getSounds().loop("shore", null, .06f, 0);
            moon(session, new Vector3f(0, 48, -320));
            Vector3f middle = maestro.getStage();
            for (int side = -1; side <= 1; side += 2) {
                session.getScene().addLight(new PointLight(middle.add(side * 7, 5.5f, 1), WARM.mult(18), 13));
                session.getScene().addLight(new PointLight(middle.add(side * 19, 6, -5), WARM.mult(24), 9.5f));
            }
            lamps = new PointLight(maestro.getHome().add(0, 3.2f, 1.6f), WARM.mult(DIM), 13);
            session.getScene().addLight(lamps);
        }
    }

    @Override
    public void step(Session session, float dt) {
        metronome.step();
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        session.getSounds().keepMusicAt(metronome.getMusicTime());
        float won = (float) maestro.getLamps() / Maestro.LAMPS;
        audience.show(won);
        if (lamps != null) {
            brightness += (DIM + won * 34 - brightness) * Math.min(1, 4 * tpf);
            lamps.setColor(WARM.mult(brightness));
        }
    }

    /** Hangs up the moon, which is much too big, as it should be. @param middle has to be far away */
    public static Geometry moon(Session session, Vector3f middle) {
        Geometry moon = new Geometry("Moon", new Quad(2 * MOON_SIZE, 2 * MOON_SIZE));
        Material m = new Material(session.getAssets(), "Common/MatDefs/Misc/Unshaded.j3md");
        m.setTexture("ColorMap", session.getAssets().loadTexture("Textures/Maestro/Moon.png"));
        m.setColor("Color", new ColorRGBA(1.9f, 1.75f, 1.6f, 1));
        m.getAdditionalRenderState().setBlendMode(BlendMode.Alpha);
        m.getAdditionalRenderState().setDepthWrite(false);
        moon.setMaterial(m);
        moon.setQueueBucket(Bucket.Transparent);
        moon.setShadowMode(ShadowMode.Off);
        moon.setLocalTranslation(middle);
        moon.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        moon.move(moon.getLocalRotation().mult(new Vector3f(-MOON_SIZE, -MOON_SIZE, 0)));
        session.getScene().attachChild(moon);
        return moon;
    }

    /** The whole stage has to be seen, because the notes lie everywhere. */
    @Override
    public float getCameraDistance() {
        return maestro != null && maestro.isFighting() ? 2 : 0;
    }

    /** Script word "duel round": plays against the maestro until a round is over. */
    @Override
    public boolean follow(Session session, String[] words, InputFrame in) {
        if (!words[0].equals("duel")) {
            return super.follow(session, words, in);
        }
        if (duet == null) {
            duet = new Duet(maestro);
        }
        duet.play(session, in);
        return maestro.getRound() > Integer.parseInt(words[1]);
    }

    @Override
    public float patience(String word) {
        return word.equals("duel") ? 120 : super.patience(word);
    }

    Maestro getMaestro() {
        return maestro;
    }
}
