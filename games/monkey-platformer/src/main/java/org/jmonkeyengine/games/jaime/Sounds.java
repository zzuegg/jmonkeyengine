package org.jmonkeyengine.games.jaime;

import com.jme3.asset.AssetManager;
import com.jme3.audio.AudioData.DataType;
import com.jme3.audio.AudioNode;
import com.jme3.audio.AudioSource;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Plays sound effects and music. Without an audio device everything is silent but keeps working. */
public final class Sounds {

    /** The effects, with their files and loudness. */
    public enum Id {
        JUMP("jump", .35f), BIG_JUMP("bigjump", .45f), LAND("land", .5f), STEP("step0", .25f), STEP_2("step1", .25f), STEP_3("step2", .25f),
        MANGO("mango", .5f), LANTERN("lantern", .9f), CHECKPOINT("checkpoint", .7f), SPIN("spin", .5f), POUND("pound", .5f),
        POUND_HIT("poundhit", 1), HURT("hurt", .7f), SLEEP("sleep", .7f), BONK("bonk", .8f), CRAB("crab", .7f), SPLASH("splash", .8f),
        SKID("skid", .4f), VINE("vine", .6f), MENU("menu", .5f), CHIME("chime", .6f),
        GEYSER("geyser", .7f), SIZZLE("sizzle", .7f), WIND("wind", .6f),
        GONG("gong", 1), RUSH("rush", .9f), SPIT("spit", .7f), JELLY("jelly", .7f),
        GONG("gong", 1), RUSH("rush", .9f), SPIT("spit", .7f), JELLY("jelly", .7f),
        HOOT("hoot", .8f), HOWL("howl", 1), CHEER("cheer", .7f), GUST("gust", .7f), BLEAT("bleat", .6f);

        final String file;
        final float volume;

        Id(String file, float volume) {
            this.file = file;
            this.volume = volume;
        }
    }

    private final Map<Id, AudioNode> nodes = new EnumMap<>(Id.class);
    private final Node node = new Node("Sounds");
    private final AssetManager assets;
    private final boolean silent;
    /** The sounds without end, with how loud each is. */
    private final Map<AudioNode, Float> loops = new LinkedHashMap<>();
    private AudioNode music;
    private float musicTime;
    private float volume = 1;
    private float musicVolume = .5f;
    private float musicFade = 1;
    private float voice = 1;

    public Sounds(AssetManager assets, boolean silent) {
        this.assets = assets;
        this.silent = silent;
        if (!silent) {
            for (Id id : Id.values()) {
                AudioNode n = new AudioNode(assets, "Sounds/" + id.file + ".ogg", DataType.Buffer);
                n.setPositional(true);
                n.setRefDistance(7);
                n.setMaxDistance(80);
                n.setReverbEnabled(false);
                nodes.put(id, n);
                node.attachChild(n);
            }
        }
    }

    public void play(Id id, Vector3f at) {
        play(id, at, 1, .06f);
    }

    /** @param vary how much the pitch may change, so that repeated sounds do not tire */
    public void play(Id id, Vector3f at, float strength, float vary) {
        if (silent) {
            return;
        }
        AudioNode n = nodes.get(id);
        n.setLocalTranslation(at);
        n.updateGeometricState();
        n.setVolume(id.volume * strength * volume);
        n.setPitch(FastMath.clamp(voice * (1 + (FastMath.nextRandomFloat() * 2 - 1) * vary), .5f, 2));
        n.playInstance();
    }

    /** Makes all effects without a pitch of their own higher or lower, for example while Jaime is tiny. 1 is usual. */
    public void setVoice(float voice) {
        this.voice = voice;
    }

    public void pitch(Id id, Vector3f at, float pitch) {
        if (silent) {
            return;
        }
        AudioNode n = nodes.get(id);
        n.setLocalTranslation(at);
        n.updateGeometricState();
        n.setVolume(id.volume * volume);
        n.setPitch(FastMath.clamp(pitch, .5f, 2));
        n.playInstance();
    }

    /**
     * Plays a sound without end, such as falling water. It stops with the level.
     *
     * @param at where it comes from, or null if it is everywhere
     * @param reach how far away it has half its loudness
     */
    public void loop(String file, Vector3f at, float loudness, float reach) {
        if (silent) {
            return;
        }
        AudioNode n = new AudioNode(assets, "Sounds/" + file + ".ogg", DataType.Buffer);
        n.setPositional(at != null);
        if (at != null) {
            n.setLocalTranslation(at);
            n.setRefDistance(reach);
            n.setMaxDistance(reach * 12);
        }
        n.setReverbEnabled(false);
        n.setLooping(true);
        n.setVolume(loudness * volume * musicFade);
        node.attachChild(n);
        node.updateGeometricState();
        loops.put(n, loudness);
        n.play();
    }

    public void stopLoops() {
        for (AudioNode n : loops.keySet()) {
            n.stop();
            n.removeFromParent();
        }
        loops.clear();
    }

    public void music(String file) {
        music(file, DataType.Stream, 0);
    }

    /**
     * Plays music that starts, or goes on, at an exact place. Rules that move with the music change between tracks
     * this way. The whole track is loaded, so call this once for each track before it matters.
     */
    public void music(String file, float second) {
        music(file, DataType.Buffer, second);
    }

    private void music(String file, DataType type, float second) {
        stopMusic();
        musicTime = second;
        if (!silent) {
            music = new AudioNode(assets, file, type);
            music.setTimeOffset(second);
            music.setPositional(false);
            music.setLooping(true);
            music.setVolume(musicVolume * musicFade);
            music.play();
        }
    }

    /** Sets how loud everything is, from 0 to 1. */
    public void setVolumes(float effects, float music) {
        volume = effects;
        musicVolume = music;
        fadeMusic(musicFade);
    }

    /** Makes music and surroundings quieter for a while, for example behind a menu. 1 is as loud as the player wants. */
    public void fadeMusic(float share) {
        musicFade = share;
        loops.forEach((loop, loudness) -> loop.setVolume(loudness * volume * share));
        if (music != null) {
            music.setVolume(musicVolume * share);
        }
    }

    public void stopMusic() {
        if (music != null) {
            music.stop();
            music = null;
        }
    }

    /** Where the music is, in seconds. Follows the time of the game when there is no audio device. */
    public float getMusicTime() {
        return musicTime;
    }

    /**
     * Keeps the music at the time of the game: a small difference is caught up with a pitch that nobody hears, a
     * large one with a jump. Call it once per picture for music that was started at a second.
     *
     * @param second where the music should be
     */
    public void keepMusicAt(float second) {
        if (music == null) {
            musicTime = second;
            return;
        }
        float length = music.getAudioData().getDuration();
        float late = second - musicTime;
        late -= length * Math.round(late / length);
        if (Math.abs(late) > .12f) {
            music.stop();
            music.setTimeOffset(FastMath.clamp(second % length, 0, length - .01f));
            music.setPitch(1);
            music.play();
            musicTime = second;
        } else {
            music.setPitch(Math.abs(late) < .012f ? 1 : 1 + FastMath.clamp(late * .2f, -.012f, .012f));
        }
    }

    /** Called once per picture. */
    void update(float tpf) {
        musicTime = music != null && music.getStatus() == AudioSource.Status.Playing ? music.getPlaybackTime() : musicTime + tpf;
    }

    public Node getNode() {
        return node;
    }
}
