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
import java.util.stream.Stream;
import org.jmonkeyengine.games.jaime.Script;
import org.jmonkeyengine.games.jaime.Session;
import org.jmonkeyengine.games.jaime.Sounds;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.world.CollisionMesh;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;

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
    private final List<Entity> made = new ArrayList<>();
    private Looks looks;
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

    /** A low evening sun behind smoke. */
    @Override
    public void light(DaylightState daylight) {
        daylight.setSun(new Vector3f(-.62f, -.50f, -.60f), new ColorRGBA(5.2f, 3.1f, 1.9f, 1));
        daylight.setSkyColors(new ColorRGBA(.10f, .09f, .27f, 1), new ColorRGBA(.88f, .40f, .24f, 1), new ColorRGBA(.20f, .12f, .18f, 1));
        daylight.setClouds(new ColorRGBA(1.15f, .62f, .46f, 1), new ColorRGBA(.20f, .13f, .25f, 1), .50f);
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
            case "plate" -> new Plate(session, marker);
            case "gate" -> new Gate(session, marker);
            case "golem" -> new Golem(session, marker);
            case "seal" -> new Seal(session, marker);
            case "cart" -> new Cart(session, marker);
            case "curtain" -> new Curtain(session, marker);
            case "draft" -> new Draft(marker);
            case "vent" -> new Vent(session, marker);
            default -> null;
        };
        if (e instanceof Beating b) {
            beating.add(b);
        }
        if (e != null) {
            made.add(e);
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
            loadedMusic.add(session.getAssets().loadAudio(new AudioKey(file, false, true)));  // kept, so that a change is instant
        }
        for (Geyser g : geysers) {
            listen(session, g.getGroup());
        }
        all(Golem.class).forEach(g -> all(Seal.class).forEach(g::add));
        looks = new Looks(session);
    }

    @Override
    public void step(Session session, float dt) {
        heart.step();
        PlayerBody player = session.getPlayer();
        Vector3f p = player.getPosition();
        if (session.getLevel().isFixed(player.getGround()) && lavas.stream().noneMatch(l -> l.carries(p))) {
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
        looks.show(heart);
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
        session.getSounds().play(Sounds.Id.SIZZLE, p, .8f, .08f);
        session.getEffects().dust(p, 14, 2, new ColorRGBA(.25f, .22f, .2f, .8f));
        session.getEffects().sparks(p, 16, 5, new ColorRGBA(1, .5f, .1f, 1));
    }

    /** Where lava throws him back to. */
    Vector3f getSafePlace() {
        return safePlace;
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

    /** Stands behind the next plate as seen from the closest imp, and keeps away from it. */
    private boolean herd(Session session, InputFrame in) {
        Vector3f p = session.getPlayer().getPosition();
        Plate plate = all(Plate.class).filter(q -> !q.isDown(heart)).findFirst().orElse(null);
        if (plate == null) {
            return true;
        }
        Imp imp = getImps().stream().filter(i -> !i.isAway())
                .min((a, b) -> Float.compare(a.getPlace().distance(p), b.getPlace().distance(p))).orElse(null);
        if (imp == null) {
            return false;
        }
        Vector3f way = plate.getPlace().subtract(imp.getPlace()).setY(0);
        float far = way.length();
        way.divideLocal(Math.max(.1f, far));
        float beyond = Math.max(1.6f, 3.2f - far * .4f);
        Script.steer(session, in, plate.getPlace().x + way.x * beyond, plate.getPlace().z + way.z * beyond, 1);
        in.jump = in.jumpHeld = imp.getPlace().distance(p) < 1.5f && heart.getBeat() % Heart.BAR != Heart.BAR - 1;
        return false;
    }

    private <T extends Entity> Stream<T> all(Class<T> type) {
        return made.stream().filter(e -> type.isInstance(e) && !e.isRemoved()).map(type::cast);
    }

    List<Imp> getImps() {
        return all(Imp.class).toList();
    }

    /** A plate went down: opens what the group guards if all of them are. */
    void press(Session session, String group) {
        List<Plate> plates = all(Plate.class).filter(p -> p.getGroup().equals(group)).toList();
        if (plates.stream().allMatch(p -> p.isDown(heart))) {
            plates.forEach(p -> session.getQuests().advance(group, 0));
        }
    }

    public Heart getHeart() {
        return heart;
    }

    /**
     * "beat 3.5" waits for a place in the bar, counted like music from 1. "over x z 2" steers somewhere until then,
     * and "leap x z 2" also jumps first. "dash x z 11" rushes somewhere, and jumps where Z is 11. "song 9" plays the notes
     * of the mine cart until beat 9, and "herd" lures imps onto the plates.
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
        if (words[0].equals("dash")) {
            in.ability = session.getPlayer().getMove() != Move.RUSH && session.getPlayer().isGrounded();
            in.abilityHeld = true;
            float edge = Float.parseFloat(words[3]);
            float z = session.getPlayer().getPosition().z;
            in.jump = z > edge && z < edge + .5f;
            in.jumpHeld = z > edge && z < edge + 4;
            return Script.steer(session, in, Float.parseFloat(words[1]), Float.parseFloat(words[2]), 1);
        }
        if (words[0].equals("herd")) {
            return herd(session, in);
        }
        if (words[0].equals("song")) {
            Cart cart = all(Cart.class).findFirst().orElseThrow();
            in.jump = in.jumpHeld = cart.isNoteDue();
            return cart.hasRolled(Float.parseFloat(words[1]));
        }
        return super.follow(session, words, in);
    }
}
