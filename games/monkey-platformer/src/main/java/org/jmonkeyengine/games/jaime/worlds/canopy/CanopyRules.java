package org.jmonkeyengine.games.jaime.worlds.canopy;

import com.jme3.audio.AudioData;
import com.jme3.audio.AudioKey;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;

/**
 * Canopy City: every place is played at two sizes. Inside the rings of mushrooms the acorns are so fresh that Jaime
 * shrinks to a fifth of his size, and the room around him becomes a landscape. He grows wherever there is room.
 */
public final class CanopyRules extends WorldRules {

    static final float TINY = .2f;
    private static final float GRAVITY = 32;                   // his own, see PlayerBody

    private static final String BIG_MUSIC = "Sounds/CanopyBig.ogg";
    private static final String SMALL_MUSIC = "Sounds/CanopySmall.ogg";
    private static final float MUSIC_LENGTH = 32 * 3 * 60 / 126f;

    private final List<Mover> movers = new ArrayList<>();
    private final List<AntTrail> trails = new ArrayList<>();
    private final List<MushroomRing> rings = new ArrayList<>();
    private final List<Soldier> soldiers = new ArrayList<>();
    private final List<DewDrop> dew = new ArrayList<>();
    private final List<Honey> honeys = new ArrayList<>();
    private final List<Lid> lids = new ArrayList<>();
    private final List<Owl> owls = new ArrayList<>();
    private final List<BeeSwarm> swarms = new ArrayList<>();
    private final List<Paint> paints = new ArrayList<>();
    private final List<Blossom> blossoms = new ArrayList<>();
    private final List<CarriedDrop> drops = new ArrayList<>();
    private DaylightState daylight;
    private MistFilter mist;
    private float smallness;                                   // how much the picture has followed him, 0 to 1
    private final CanopyWords words = new CanopyWords(this);
    private final List<AudioData> loadedMusic = new ArrayList<>();
    private float musicTime;
    private boolean wasTiny;
    private boolean shrink;

    @Override
    public Entity create(Session session, Level.Marker m) {
        return switch (m.kind()) {
            case "mushrooms" -> add(rings, new MushroomRing(m));
            case "book" -> add(movers, new Book(session, m));
            case "lid" -> {
                Lid lid = new Lid(session, m);
                movers.add(lid);
                yield add(lids, lid);
            }
            case "ants" -> add(trails, new AntTrail(session, m));
            case "soldier" -> add(soldiers, new Soldier(session, m));
            case "dew" -> add(dew, new DewDrop(m));
            case "honey" -> add(honeys, new Honey(m));
            case "bees" -> add(swarms, new BeeSwarm(session, this, m));
            case "paint" -> add(paints, new Paint(m));
            case "blossom" -> add(blossoms, new Blossom(m));
            case "drop" -> add(drops, new CarriedDrop(m));
            case "thirsty" -> new ThirstyFlower(session, this, m);
            case "owl" -> add(owls, new Owl(session, this, m));
            default -> null;
        };
    }

    private static <T extends Entity> T add(List<? super T> list, T entity) {
        list.add(entity);
        return entity;
    }

    @Override
    public void start(Session session) {
        session.getPlayer().setSmallSize(1);
        for (String file : List.of(BIG_MUSIC, SMALL_MUSIC)) {
            loadedMusic.add(session.getAssets().loadAudio(new AudioKey(file, false, true)));  // kept, so that a change is instant
        }
        session.getSounds().music(BIG_MUSIC, 0);
    }

    @Override
    public void step(Session session, float dt) {
        PlayerBody player = session.getPlayer();
        if (shrink) {
            shrink = false;
            session.getInput().ability = true;
        }
        boolean inRing = false;
        for (MushroomRing ring : rings) {
            inRing |= ring.isInside(player.getPosition());
        }
        player.setSmallSize(inRing ? TINY : 1);
        if (inRing && !player.isTiny() && player.getAbilities().contains(Ability.ACORN_COPTER) && session.isPlaying()) {
            session.offer("Shrink", () -> {
                player.wear(Ability.ACORN_COPTER);
                shrink = true;
            });
        }
        for (AntTrail trail : trails) {
            trail.run(session, dt);
        }
        for (Mover mover : movers) {
            mover.run(session, dt);
        }
        for (Honey honey : honeys) {
            honey.run(session, dt);
        }
        boolean tiny = player.isTiny();
        if (wasTiny && !tiny && session.isPlaying()) {
            for (Soldier s : soldiers) {
                s.grown(session, player.getPosition());
            }
        }
        musicTime = (musicTime + dt) % MUSIC_LENGTH;
        if (wasTiny != tiny) {
            session.getSounds().music(tiny ? SMALL_MUSIC : BIG_MUSIC, musicTime);
        }
        wasTiny = tiny;
        session.getSounds().setVoice(tiny ? 1.4f : 1);
    }

    /** The rules play their own: the same waltz in two arrangements, one for each size. */
    @Override
    public String music() {
        return null;
    }

    /** A late afternoon above a sea of fog. */
    @Override
    public void light(DaylightState daylight) {
        Vector3f sun = new Vector3f(.60f, -.50f, .52f);
        daylight.setSun(sun, new ColorRGBA(5.6f, 3.9f, 2.2f, 1));
        daylight.setSkyColors(new ColorRGBA(.16f, .29f, .58f, 1), new ColorRGBA(.95f, .66f, .42f, 1), new ColorRGBA(.42f, .40f, .50f, 1));
        daylight.setClouds(new ColorRGBA(1.25f, .92f, .66f, 1), new ColorRGBA(.45f, .40f, .55f, 1), .42f);
        mist = new MistFilter(sun);
        daylight.setAir(mist);
        this.daylight = daylight;
        smallness = -1;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        session.getSounds().keepMusicAt(musicTime);
        if (daylight == null) {
            return;
        }
        float wanted = session.getPlayer().isTiny() ? 1 : 0;
        if (smallness != wanted) {
            smallness = smallness < 0 ? wanted : smallness + FastMath.clamp(wanted - smallness, -tpf * 3, tpf * 3);
            daylight.setViewScale(1 - .75f * smallness);
            mist.setCloseness(smallness);
        }
    }

    List<Paint> getPaints() {
        return paints;
    }

    List<Blossom> getBlossoms() {
        return blossoms;
    }

    List<BeeSwarm> getSwarms() {
        return swarms;
    }

    List<CarriedDrop> getDrops() {
        return drops;
    }

    List<Lid> getLids() {
        return lids;
    }

    List<AntTrail> getTrails() {
        return trails;
    }

    List<DewDrop> getDew() {
        return dew;
    }

    List<Owl> getOwls() {
        return owls;
    }

    List<Soldier> getSoldiers() {
        return soldiers;
    }

    /** Throws small Jaime up to a height in meters, and lets him keep the way he was going. */
    static void toss(PlayerBody player, float height) {
        float size = player.isTiny() ? player.getSize() : 1;
        float up = FastMath.sqrt(2 * GRAVITY * height / size) / player.toOwnSpeed(1);
        Vector3f v = player.getVelocity();
        player.throwAt(new Vector3f(v.x, up, v.z));
    }

    @Override
    public boolean follow(Session session, String[] w, InputFrame in) {
        return words.follow(session, w, in);
    }

    /** Tells the player that something happened to the world. */
    static void celebrate(Session session, Vector3f at) {
        session.getSounds().play(Sounds.Id.CHECKPOINT, at);
        session.getEffects().sparks(at, 20, 3, new ColorRGBA(1, .8f, .3f, 1));
    }
}
