package org.jmonkeyengine.games.jaime.worlds.pinch;

import com.jme3.asset.AssetManager;
import com.jme3.audio.AudioData;
import com.jme3.audio.AudioKey;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;

/**
 * The beach of the first boss. Markers: "bigpinch" is where he waits and the middle of his arena (radius), and "rock" is
 * something that he can run into (radius).
 */
public final class PinchRules extends WorldRules {

    private static final String FIGHT_MUSIC = "Sounds/BigPinch.ogg";
    private static final String BARE_MUSIC = "Sounds/BigPinchBare.ogg";
    private static final float MUSIC_LENGTH = 24 * 4 * 60 / 126f;

    private final boolean test;
    private final List<AudioData> loadedMusic = new ArrayList<>();
    private float musicTime;
    private String playing;
    private BigPinch pinch;
    private Sparring sparring;

    /** @param test true for the grey level that is built in code */
    public PinchRules(boolean test) {
        this.test = test;
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? new TestArena(assets).build() : null;
    }

    /** The sun is low, over the wreck. */
    @Override
    public void light(DaylightState daylight) {
        daylight.setSun(new Vector3f(-.80f, -.42f, .30f), new ColorRGBA(5.2f, 3.95f, 2.75f, 1));
        daylight.setSkyColors(new ColorRGBA(.13f, .22f, .52f, 1), new ColorRGBA(.98f, .62f, .40f, 1), new ColorRGBA(.14f, .22f, .30f, 1));
        daylight.setClouds(new ColorRGBA(1.25f, .86f, .66f, 1), new ColorRGBA(.44f, .36f, .50f, 1), .48f);
    }

    @Override
    public void start(Session session) {
        if (!test) {
            session.getSounds().loop("shore", null, .10f, 0);
        }
        for (String file : List.of(FIGHT_MUSIC, BARE_MUSIC)) {
            loadedMusic.add(session.getAssets().loadAudio(new AudioKey(file, false, true)));  // kept, so that a change is instant
        }
    }

    /** The rules play their own: only the sea before the fight, then a tango that loses its instruments with his shell. */
    @Override
    public String music() {
        return null;
    }

    @Override
    public void step(Session session, float dt) {
        musicTime = (musicTime + dt) % MUSIC_LENGTH;
        String wanted = pinch == null ? null : switch (pinch.getAct()) {
            case WAIT -> null;
            case BEATEN -> super.music();
            default -> pinch.isBare() ? BARE_MUSIC : FIGHT_MUSIC;
        };
        if (Objects.equals(wanted, playing)) {
            return;
        }
        if (wanted == null) {
            session.getSounds().stopMusic();
        } else if (pinch.getAct() == BigPinch.Act.BEATEN) {
            session.getSounds().music(wanted);
        } else {
            if (playing == null) {
                musicTime = 0;
            }
            session.getSounds().music(wanted, musicTime);
        }
        playing = wanted;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        if (FIGHT_MUSIC.equals(playing) || BARE_MUSIC.equals(playing)) {
            session.getSounds().keepMusicAt(musicTime);
        }
    }

    /** The file of the music that plays now, or null while only the sea is heard. */
    String getPlaying() {
        return playing;
    }

    @Override
    public Entity create(Session session, Level.Marker marker) {
        if (marker.kind().equals("bigpinch")) {
            pinch = new BigPinch(session, marker);
            return pinch;
        }
        return null;
    }

    /** Script word "fight round": plays against Big Pinch until a round is over. */
    @Override
    public boolean follow(Session session, String[] words, InputFrame in) {
        if (!words[0].equals("fight")) {
            return super.follow(session, words, in);
        }
        if (sparring == null) {
            sparring = new Sparring(pinch);
        }
        sparring.play(session, in);
        return pinch.getRound() > Integer.parseInt(words[1]);
    }

    @Override
    public float patience(String word) {
        return word.equals("fight") ? 90 : super.patience(word);
    }

    public BigPinch getPinch() {
        return pinch;
    }
}
