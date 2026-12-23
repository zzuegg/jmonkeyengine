package org.jmonkeyengine.games.jaime;

import com.jme3.asset.AssetManager;
import com.jme3.audio.AudioData.DataType;
import com.jme3.audio.AudioNode;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.EnumMap;
import java.util.Map;

/** Plays sound effects and music. Without an audio device everything is silent but keeps working. */
public final class Sounds {

    /** The effects, with their files and loudness. */
    public enum Id {
        JUMP("jump", .35f), BIG_JUMP("bigjump", .45f), LAND("land", .5f), STEP("step0", .25f), STEP_2("step1", .25f), STEP_3("step2", .25f),
        MANGO("mango", .5f), LANTERN("lantern", .9f), CHECKPOINT("checkpoint", .7f), SPIN("spin", .5f), POUND("pound", .5f),
        POUND_HIT("poundhit", 1), HURT("hurt", .7f), SLEEP("sleep", .7f), BONK("bonk", .8f), CRAB("crab", .7f), SPLASH("splash", .8f),
        SKID("skid", .4f), VINE("vine", .6f), MENU("menu", .5f), CHIME("chime", .6f);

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
    private AudioNode music;
    private float volume = 1;
    private float musicVolume = .5f;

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
        n.setPitch(FastMath.clamp(1 + (FastMath.nextRandomFloat() * 2 - 1) * vary, .5f, 2));
        n.playInstance();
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

    public void music(String file) {
        stopMusic();
        if (!silent) {
            music = new AudioNode(assets, file, DataType.Stream);
            music.setPositional(false);
            music.setLooping(true);
            music.setVolume(musicVolume);
            music.play();
        }
    }

    public void stopMusic() {
        if (music != null) {
            music.stop();
            music = null;
        }
    }

    public Node getNode() {
        return node;
    }
}
