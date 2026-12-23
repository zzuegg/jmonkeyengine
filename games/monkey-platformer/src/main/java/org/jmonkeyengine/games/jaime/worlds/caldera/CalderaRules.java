package org.jmonkeyengine.games.jaime.worlds.caldera;

import com.jme3.asset.AssetManager;
import com.jme3.audio.AudioData;
import com.jme3.audio.AudioKey;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.List;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;

/** Ember Caldera: the volcano has a heartbeat, and the Chest Drum changes it. On the fourth beat, all that is hot turns to stone. */
public final class CalderaRules extends WorldRules {

    private static final String CALM_MUSIC = "Sounds/EmberCalm.ogg";
    private static final String RACING_MUSIC = "Sounds/EmberRacing.ogg";
    private static final int MUSIC_BEATS = 64;
    private static final float GRAVITY = 32;                   // the one that Jaime feels

    private final boolean test;
    private final Heart heart = new Heart();
    private final List<Beating> beating = new ArrayList<>();
    private final List<Lava> lavas = new ArrayList<>();
    private final List<Geyser> geysers = new ArrayList<>();
    private final Vector3f safePlace = new Vector3f();
    private final Vector3f lastPlace = new Vector3f();
    private int stoodFor;
    private final List<AudioData> loadedMusic = new ArrayList<>();
    private boolean racing;

    /** @param test true for the grey test level */
    public CalderaRules(boolean test) {
        this.test = test;
    }

    @Override
    public Node scene(AssetManager assets) {
        return test ? new TestLevel(assets).build() : null;
    }

    /** The rules play their own, see {@link #playMusic}. */
    @Override
    public String music() {
        return null;
    }

    @Override
    public Entity create(Session session, Level.Marker marker) {
        Entity e = switch (marker.kind()) {
            case "piston" -> new Piston(session, marker);
            case "lava" -> new Lava(session, marker);
            case "geyser" -> new Geyser(session, marker);
            case "stop" -> new Stop(session, marker);
            case "imp" -> new Imp(session, marker);
            default -> null;
        };
        if (e instanceof Beating b) {
            beating.add(b);
        }
        if (e instanceof Lava l) {
            lavas.add(l);
        }
        if (e instanceof Geyser g) {
            geysers.add(g);
        }
        return e;
    }

    @Override
    public void start(Session session) {
        safePlace.set(session.getPlayer().getPosition());
        for (String file : List.of(CALM_MUSIC, RACING_MUSIC)) {
            loadedMusic.add(session.getAssets().loadAudio(new AudioKey(file, false)));  // kept, so that a change is instant
        }
        for (Geyser g : geysers) {
            listen(session, g.getGroup());
        }
    }

    @Override
    public void step(Session session, float dt) {
        heart.step();
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        if (player.isGrounded() && lavas.stream().noneMatch(l -> l.carries(p))) {
            // remembers where he was a moment ago, because the last step is often at the very edge
            if (stoodFor % 15 == 0) {
                safePlace.set(stoodFor == 0 ? p : lastPlace);
                lastPlace.set(p);
            }
            stoodFor++;
        } else {
            stoodFor = 0;
        }
        beating.removeIf(b -> ((Entity) b).isRemoved());
        for (Beating b : beating) {
            b.beat(session, heart);
        }
        if (heart.isBeat() && racing != heart.isRacing()) {
            racing = heart.isRacing();
            playMusic(session);
        }
    }

    /** The calm and the racing track have the same bars, so the change happens inside the tune. */
    private void playMusic(Session session) {
        session.getSounds().music(racing ? RACING_MUSIC : CALM_MUSIC, musicTime());
    }

    private float musicTime() {
        return (heart.getBeat() % MUSIC_BEATS + heart.getPhase()) * (racing ? Heart.RACING : Heart.CALM) * Session.STEP;
    }

    @Override
    public void show(Session session, float alpha, float tpf) {
        session.getSounds().keepMusicAt(musicTime());
    }

    @Override
    public void drummed(Session session, Vector3f from, float radius) {
        heart.toggle();
    }

    /** Lava touched him: hurts, and throws him back towards the last place where he stood safely. */
    void burn(Session session, float surface) {
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        boolean hurt = player.hurt(p);
        if (!session.isPlaying()) {
            return;
        }
        p.y = surface;
        if (!hurt) {
            player.bounce(true);                               // being hurt already takes him off the ground
        }
        float dx = safePlace.x - p.x;
        float dz = safePlace.z - p.z;
        float distance = FastMath.sqrt(dx * dx + dz * dz);
        float seconds = Math.max(.9f, distance / 11);
        float up = Math.min(GRAVITY / 2 * seconds + Math.max(0, safePlace.y - surface) / seconds, 26);
        float speed = distance < .1f ? 0 : 1 / seconds + 1.2f / distance;  // the air slows him down a little
        player.getVelocity().set(dx * speed, up, dz * speed);
        session.getEffects().dust(p, 14, 2, new ColorRGBA(.25f, .22f, .2f, .8f));
        session.getEffects().sparks(p, 16, 5, new ColorRGBA(1, .5f, .1f, 1));
    }

    boolean isLava(CollisionMesh mesh) {
        return lavas.stream().anyMatch(l -> l.getCollision() == mesh);
    }

    Geyser geyser(String group, int order) {
        for (Geyser g : geysers) {
            if (g.getGroup().equals(group) && g.getOrder() == order) {
                return g;
            }
        }
        throw new IllegalStateException("No geyser " + order + " in " + group);
    }

    /** Checks if the geysers of a group now play their melody. */
    void listen(Session session, String group) {
        List<Geyser> all = geysers.stream().filter(g -> g.getGroup().equals(group)).toList();
        if (session.getQuests().isComplete(group)) {
            return;
        }
        if (all.stream().allMatch(Geyser::isInTune)) {
            all.forEach(g -> session.getQuests().advance(group, g.getOrder()));
        }
    }

    public Heart getHeart() {
        return heart;
    }

    /**
     * "beat 3.5" waits for a place in the bar, counted like music from 1. "over x z 2" steers somewhere until then,
     * and "leap x z 2" also jumps first.
     */
    @Override
    public boolean follow(Session session, String[] words, InputFrame in) {
        if (List.of("beat", "over", "leap").contains(words[0])) {
            in.jumpHeld = words[0].equals("leap");
            in.jump = in.jumpHeld && session.getPlayer().isGrounded();
            if (words.length == 4) {
                Script.steer(session, in, Float.parseFloat(words[1]), Float.parseFloat(words[2]), 1);
            }
            float over = heart.getCount() - Float.parseFloat(words[words.length - 1]);
            return over >= 0 && over < 1f / Heart.RACING;
        }
        return super.follow(session, words, in);
    }
}
