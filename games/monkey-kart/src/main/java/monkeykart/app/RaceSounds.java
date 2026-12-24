package monkeykart.app;

import com.jme3.asset.AssetManager;
import com.jme3.audio.AudioData.DataType;
import com.jme3.audio.AudioNode;
import com.jme3.audio.Listener;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import monkeykart.race.Ability;
import monkeykart.race.ItemType;
import monkeykart.race.Heist;
import monkeykart.race.Kart;
import monkeykart.race.Parcel;
import monkeykart.race.Race;
import monkeykart.race.RaceEvent;
import monkeykart.race.Trick;
import monkeykart.track.Surface;

/** Plays the sounds of a race: engines, tyres, items and music. */
final class RaceSounds {

    private final AssetManager assets;
    private final Race race;
    /** The karts of those who listen. */
    private final List<Kart> players;
    /** Where the only pair of ears is. */
    private final Listener listener;
    private final Node node = new Node("Sounds");
    /** The rule each player had last, on tracks where it changes. */
    private final Trick[] tricks;
    private final Map<String, AudioNode> effects = new HashMap<>();
    private final List<AudioNode> engines = new ArrayList<>();
    private final AudioNode drift;
    private final AudioNode gravel;
    /** The clockwork below turning ground, or null. */
    private final AudioNode gears;
    /** Null on tracks without wind. */
    private final AudioNode gusts;
    private final AudioNode music;
    private float effectVolume;
    private float rollTick;
    private float parcelTick;
    private int mangoRow;
    private float lastMango = -10f;

    RaceSounds(AssetManager assets, Race race, List<Kart> players, Listener listener, float musicVolume,
            float effectVolume) {
        this.assets = assets;
        this.race = race;
        this.players = players;
        tricks = new Trick[players.size()];
        this.listener = listener;
        if (players.size() > 1) {
            // Stays here, because no camera is more important than the others.
            listener.setLocation(Vector3f.ZERO);
            listener.setRotation(Quaternion.IDENTITY);
        }
        for (Kart kart : race.karts()) {
            AudioNode engine = loop("Engine", !players.contains(kart));
            engine.setVolume(0f);
            engines.add(engine);
        }
        drift = loop("Drift", false);
        gravel = loop(race.snow() == null ? "Gravel" : "Snow", false);
        gears = race.turntables().isEmpty() ? null : loop("Gears", false);
        gusts = race.wind() == null ? null : loop("WindLoop", false);
        String song = race.track().definition().theme.music;
        music = song == null ? null : new AudioNode(assets, song, DataType.Buffer);
        if (music != null) {
            music.setPositional(false);
            music.setLooping(true);
            node.attachChild(music);
        }
        setVolumes(musicVolume, effectVolume);
    }

    void setVolumes(float musicVolume, float effectVolume) {
        this.effectVolume = effectVolume;
        if (music != null) {
            music.setVolume(0.54f * musicVolume);
        }
    }

    Node node() {
        return node;
    }

    private AudioNode loop(String name, boolean positional) {
        AudioNode sound = new AudioNode(assets, "Sounds/" + name + ".ogg", DataType.Buffer);
        sound.setPositional(positional);
        sound.setRefDistance(4f);
        sound.setMaxDistance(120f);
        sound.setLooping(true);
        sound.setVolume(0f);
        node.attachChild(sound);
        return sound;
    }

    private void play(String name, float volume, float pitch, Vector3f position) {
        AudioNode sound = effects.computeIfAbsent((position == null ? "" : "@") + name, key -> {
            AudioNode made = new AudioNode(assets, "Sounds/" + name + ".ogg", DataType.Buffer);
            made.setPositional(position != null);
            made.setRefDistance(7f);
            made.setMaxDistance(150f);
            node.attachChild(made);
            return made;
        });
        if (position != null) {
            sound.setLocalTranslation(heard(position));
            sound.updateGeometricState();
        }
        sound.setVolume(volume * effectVolume);
        sound.setPitch(FastMath.clamp(pitch, 0.5f, 2f));
        sound.playInstance();
    }

    /** Plays sounds of the player's own kart in the middle, and others from where they happen. */
    private void play(String name, float volume, RaceEvent event) {
        play(name, volume, 1f, players.contains(event.kart) ? null : event.position);
    }

    void handle(RaceEvent event) {
        boolean own = players.contains(event.kart);
        switch (event.type) {
            case COUNTDOWN:
                play("Countdown", 0.9f, 1f, null);
                break;
            case GO:
                play("Go", 1f, 1f, null);
                if (music != null) {
                    music.play();
                }
                break;
            case HOP:
                play("Hop", own ? 0.45f : 0.2f, event);
                break;
            case LAND:
                play("Land", FastMath.clamp(event.value / 12f, 0.2f, 0.9f), event);
                break;
            case DRIFT_LEVEL:
                if (own) {
                    play("DriftLevel" + (int) event.value, 0.6f, event);
                }
                break;
            case BOOST:
                play("Boost", own ? 0.75f : 0.45f, event);
                break;
            case WALL_HIT:
            case KART_HIT:
                play("Bump", FastMath.clamp(event.value / 9f, 0.15f, 0.9f), event);
                break;
            case SPIN_OUT:
                play("SpinOut", 0.8f, event);
                break;
            case SHIELD_BROKEN:
                play("ShieldBreak", 0.8f, event);
                break;
            case BOX_TAKEN:
                play("BoxBreak", own ? 0.7f : 0.4f, event);
                break;
            case ITEM_READY:
                if (own) {
                    play("ItemReady", 0.6f, event);
                }
                break;
            case ITEM_USED:
                play(soundOf(event.item), 0.8f, event);
                break;
            case MANGO_TAKEN:
                if (own) {
                    mangoRow = race.clock() - lastMango < 1f ? mangoRow + 1 : 0;
                    lastMango = race.clock();
                    // Each fruit of a row sounds a little higher.
                    play("Mango", 0.5f, FastMath.pow(2f, Math.min(mangoRow, 9) * 2f / 12f), null);
                }
                break;
            case HEIST_TAKEN:
                play("HeistTaken", own ? 0.9f : 0.5f, isOurs(event.kart) ? 1f : 0.84f, own ? null : event.position);
                break;
            case HEIST_STOLEN:
                // Everybody has to know at once who has it now.
                play(isOurs(event.kart) ? "HeistStolen" : "HeistLost", own ? 0.9f : 0.7f, 1f, null);
                break;
            case HEIST_THROWN:
                play("Throw", own ? 0.9f : 0.6f, event);
                break;
            case HEIST_DROPPED:
                play("HeistDropped", own ? 0.8f : 0.5f, event);
                break;
            case HEIST_DELIVERED:
                play(isOurs(event.kart) ? "HeistPoint" : "HeistAgainst", 0.9f, 1f, null);
                break;
            case CARDS_DEALT:
                play("CardsDealt", own ? 0.9f : 0.4f, 1f, null);
                break;
            case CARD_PLAYED:
                play("CardPlayed", 0.9f, 1f, null);
                break;
            case PARCEL_SENT:
                play("Toucan", own ? 0.8f : 0.5f, event);
                break;
            case PARCEL_TAKEN:
                play("ParcelGiven", own ? 0.9f : 0.5f, event);
                break;
            case PARCEL_BURST:
                play("ParcelBurst", own ? 1f : 0.8f, event);
                break;
            case GUM_TORN:
                play("GumTears", 0.6f, event);
                break;
            case ABILITY_READY:
                if (own) {
                    play("LanternFull", 0.75f, event);
                }
                break;
            case ABILITY_USED:
                play(soundOf(event.kart.ability), own ? 0.9f : 0.7f, event);
                break;
            case ABILITY_REFUSED:
                if (own) {
                    play("Refused", 0.4f, event);
                }
                break;
            case GADGET_USED:
                play("Spring", 0.8f, event);
                break;
            case ROBBED:
                if (own) {
                    play("HatTrick", 0.8f, event);
                }
                break;
            case CREATURE_KNOCKED:
                play(race.snow() == null ? "Clack" : "SnowBurst", 0.9f, event);
                break;
            case SNOWBALL_PUSHED:
                play("SnowPush", 0.8f, event);
                break;
            case SNAPVINE_AIMS:
                play("VineAims", 0.6f, event);
                break;
            case BITTEN:
                play("VineBites", 0.9f, event);
                break;
            case GOURD_DROPPED:
                play("Toucan", 0.7f, event);
                break;
            case GOURD_BURST:
                play("GourdBursts", 1f, event);
                break;
            case TOTEM_LANDED:
                play("Stomp", 0.8f, event);
                break;
            case DRUM_HIT:
                play(event.value > 0f ? "DrumHigh" : "DrumLow", own ? 0.9f : 0.5f, event);
                break;
            case BURNT:
                play("LavaHop", own ? 0.7f : 0.35f, event);
                break;
            case GEYSER:
                play("Geyser", own ? 0.95f : 0.5f, event);
                break;
            case TRAMPOLINE:
                play("Trampoline", own ? 0.9f : 0.45f, event);
                break;
            case HOOP:
                play("FireHoop", own ? 0.9f : 0.4f, event);
                if (own) {
                    play("Applause", 0.4f, 1f, null);
                }
                break;
            case BELLS:
                play("WindBells", 0.55f, 1f, null);
                break;
            case LANTERN_TAKEN:
                play("LanternTaken", own ? 0.8f : 0.3f, event);
                break;
            case BOMB_LANDED:
                play("BombLands", 0.8f, event);
                break;
            case STAGE:
                if (race.track().definition().lava) {
                    play("LavaRises", 0.9f, 1f, null);
                }
                break;
            case TURNED_AROUND:
                play("Crank", 0.9f, 1f, null);
                break;
            case PENDULUM_HIT:
                play("Clang", own ? 0.9f : 0.6f, event);
                break;
            case GONG:
                play("Gong", own ? 1f : 0.7f, event.value > 0f ? 0.84f : 1f, own ? null : event.position);
                play("Bridge", 0.6f, event);
                break;
            case BOUNCE:
                play("Bounce", 0.8f, event);
                break;
            case FELL:
                play("Fall", own ? 0.7f : 0.35f, event);
                break;
            case RESCUED:
                if (own) {
                    play("Rescue", 0.6f, event);
                }
                break;
            case LAP:
                if (own) {
                    boolean last = event.value == race.track().definition().laps;
                    play(last ? "FinalLap" : "Lap", 0.8f, event);
                    if (last && music != null && race.beatRate() == 0f) {
                        music.setPitch(1.09f);
                    }
                }
                break;
            case FINISH:
                if (own) {
                    play("Finish", 1f, event);
                }
                break;
            default:
                break;
        }
    }

    private boolean isOurs(Kart kart) {
        return anyone(player -> Heist.isTogether(kart, player));
    }

    private static String soundOf(Ability ability) {
        switch (ability) {
            case CHEST_DRUM:
                return "ChestDrum";
            case LANTERN_WINGS:
                return "Wings";
            case ACORN_COPTER:
                return "Copter";
            case QUICK_FIX:
                return "Spring";
            case TAIL_HOOK:
                return "Hook";
            case NOSE_BALLOON:
                return "Balloon";
            case STRIPE_RUSH:
                return "Rush";
            default:
                return "HatTrick";
        }
    }

    private static String soundOf(ItemType item) {
        switch (item) {
            case PARROT:
                return "Parrot";
            case THUNDER_DRUM:
                return "Thunder";
            case RHINO_CHARGE:
                return "Rhino";
            case LEAF_SHIELD:
                return "Shield";
            case ECHO_MASK:
                return "Echo";
            case STICKY_GUM:
                return "Gum";
            default:
                return "Throw";
        }
    }

    /** A drum roll says that a new rule is on. */
    private void announceTrick() {
        for (int i = 0; i < players.size(); i++) {
            Kart kart = players.get(i);
            Trick now = race.trick(kart);
            if (tricks[i] != null && tricks[i] != now && race.isRunning() && !kart.finished) {
                play("TrickRoll", 0.7f, 1f, null);
            }
            tricks[i] = now;
        }
    }

    void update(float tpf) {
        if (!race.tricks().isEmpty()) {
            announceTrick();
        }
        for (Kart kart : race.karts()) {
            AudioNode engine = engines.get(kart.index);
            float pace = Math.abs(kart.speed()) / Kart.TOP_SPEED;
            float load = kart.input.throttle;
            // Free revving in the air and before the start.
            float pitch = 0.55f + 0.95f * pace + 0.12f * load + (kart.grounded ? 0f : 0.12f);
            if (!race.isRunning()) {
                pitch = 0.6f + 0.35f * load;
            }
            engine.setPitch(FastMath.clamp(pitch + 0.02f * (kart.index % 4), 0.5f, 2f));
            engine.setVolume((players.contains(kart) ? (0.13f + 0.10f * load) / FastMath.sqrt(players.size()) : 0.38f) * effectVolume);
            engine.setLocalTranslation(heard(kart.position));
            engine.play();
        }
        if (music != null && race.isRunning() && race.beatRate() > 0f) {
            followBeat();
        }
        fadeTo(drift, anyone(kart -> isRolling(kart) && kart.driftDirection != 0 && kart.surface != Surface.SHOULDER)
                ? 0.28f : 0f, tpf);
        float loose = 0f;
        for (Kart kart : players) {
            if (isRolling(kart)) {
                loose = Math.max(loose, kart.surface == Surface.SHOULDER ? 1f
                        : race.snow() == null ? 0f : 1f - race.snow().below(kart));
            }
        }
        fadeTo(gravel, 0.5f * loose, tpf);
        if (gusts != null) {
            float open = 0f;
            for (Kart kart : players) {
                open = Math.max(open, race.wind().openness(kart.place.distance));
            }
            fadeTo(gusts, (0.12f + 0.5f * open) * race.wind().strength(), tpf * 0.3f);
        }
        if (gears != null) {
            fadeTo(gears, anyone(kart -> kart.turnRate != 0f) ? 0.7f : 0f, tpf);
        }
        Parcel parcel = race.parcel();
        if (parcel != null && parcel.isDelivered()) {
            parcelTick -= tpf;
            if (parcelTick <= 0f) {
                parcelTick = 1f / parcel.tickRate();
                boolean own = players.contains(parcel.holder);
                play("ParcelTick", own ? 0.8f : 0.6f, 1f, own ? null : parcel.holder.position);
            }
        }
        if (anyone(kart -> kart.item != null && kart.itemRoll > 0f)) {
            rollTick -= tpf;
            if (rollTick <= 0f) {
                rollTick = 0.09f;
                play("ItemTick", 0.4f, 1f, null);
            }
        }
    }

    private boolean anyone(Predicate<Kart> condition) {
        return players.stream().anyMatch(condition);
    }

    private static boolean isRolling(Kart kart) {
        return kart.grounded && Math.abs(kart.speed()) > 4f;
    }

    /**
     * Several players have one pair of speakers, so they hear how far away something is from whoever is closest, but not
     * the direction.
     */
    private Vector3f heard(Vector3f position) {
        if (players.size() == 1) {
            return position;
        }
        float distance = Float.MAX_VALUE;
        for (Kart kart : players) {
            distance = Math.min(distance, kart.position.distance(position));
        }
        return listener.getDirection().mult(distance).addLocal(listener.getLocation());
    }

    /** Keeps the music together with the race, which counts the beats by itself. */
    private void followBeat() {
        float length = music.getAudioData().getDuration();
        float wanted = race.beat() * 60f / race.track().definition().tempo;
        float behind = wanted - music.getPlaybackTime();
        behind -= length * Math.round(behind / length);
        // What is off by a little is caught up without anyone hearing it.
        music.setPitch(race.musicPace() * (1f + FastMath.clamp(behind * 0.4f, -0.03f, 0.03f)));
    }

    private void fadeTo(AudioNode sound, float volume, float tpf) {
        float now = sound.getVolume() + (volume * effectVolume - sound.getVolume()) * Math.min(1f, tpf * 12f);
        sound.setVolume(now);
        if (now > 0.01f) {
            sound.play();
        } else {
            sound.pause();
        }
    }

    void pause() {
        for (AudioNode engine : engines) {
            engine.pause();
        }
        drift.pause();
        gravel.pause();
        if (gears != null) {
            gears.pause();
        }
        if (gusts != null) {
            gusts.pause();
        }
        if (music != null) {
            music.pause();
        }
    }

    void resume() {
        if (music != null && race.isRunning()) {
            music.play();
        }
    }

    void stop() {
        for (AudioNode engine : engines) {
            engine.stop();
        }
        drift.stop();
        gravel.stop();
        if (gears != null) {
            gears.stop();
        }
        if (gusts != null) {
            gusts.stop();
        }
        if (music != null) {
            music.stop();
        }
    }
}
