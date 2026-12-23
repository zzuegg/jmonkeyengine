package org.jmonkeyengine.games.jaime;

import com.jme3.asset.AssetManager;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.jmonkeyengine.games.jaime.entity.Bandit;
import org.jmonkeyengine.games.jaime.entity.Checkpoint;
import org.jmonkeyengine.games.jaime.entity.Crab;
import org.jmonkeyengine.games.jaime.entity.Entity;
import org.jmonkeyengine.games.jaime.entity.Friend;
import org.jmonkeyengine.games.jaime.entity.GlowFlower;
import org.jmonkeyengine.games.jaime.entity.HookView;
import org.jmonkeyengine.games.jaime.entity.Lantern;
import org.jmonkeyengine.games.jaime.entity.Mango;
import org.jmonkeyengine.games.jaime.entity.MetalCrate;
import org.jmonkeyengine.games.jaime.entity.Scrap;
import org.jmonkeyengine.games.jaime.entity.Shell;
import org.jmonkeyengine.games.jaime.entity.SkyRing;
import org.jmonkeyengine.games.jaime.entity.Snapvine;
import org.jmonkeyengine.games.jaime.entity.Totem;
import org.jmonkeyengine.games.jaime.entity.Toucan;
import org.jmonkeyengine.games.jaime.entity.TravelLantern;
import org.jmonkeyengine.games.jaime.entity.VineView;
import org.jmonkeyengine.games.jaime.entity.WindChime;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.player.Ability;
import org.jmonkeyengine.games.jaime.player.Move;
import org.jmonkeyengine.games.jaime.player.PlayerBody;
import org.jmonkeyengine.games.jaime.player.PlayerListener;
import org.jmonkeyengine.games.jaime.player.PlayerView;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.world.CollisionWorld;
import org.jmonkeyengine.games.jaime.world.Hook;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.world.Vine;
import org.jmonkeyengine.games.jaime.worlds.World;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;

/**
 * One visit to a level: Jaime, everything that lives there, and what was collected. The simulation runs in
 * fixed steps and all chance comes from one seed, so the same input always plays the same way.
 */
public final class Session implements PlayerListener {

    public static final float STEP = 1 / 60f;
    private static final ColorRGBA DUST = new ColorRGBA(.86f, .80f, .68f, .55f);
    private static final ColorRGBA FOAM = new ColorRGBA(.85f, .95f, 1, .8f);

    private static final ColorRGBA FIREFLIES = new ColorRGBA(1, .8f, .3f, 1);
    private static final float DRUM_RADIUS = 7;
    /** The group of the lantern that appears for many mangoes. */
    private static final String MANY_MANGOES = "mangoes";
    private static final int MANGOES_FOR_LANTERN = 100;
    /** How far he can go beyond the last piece of land before the wind blows him back. */
    private static final float FREE_SEA = 40;
    private static final float STRONGEST_WIND = 30;
    private static final ColorRGBA SPRAY = new ColorRGBA(.9f, .96f, 1, .6f);

    /** What the screen should tell the player. */
    public interface Messages {
        void lantern(String title);

        /**
         * Shows a few words. Buttons are written as {move}, {look}, {jump}, {whip}, {pound}, {use} and {ability}, and
         * shown with the name that they have on the device of the player.
         */
        void hint(String text);

        /** A friend has taught him something. */
        default void ability(Ability ability) {
            // not everyone wants to know
        }
    }

    private final AssetManager assets;
    private final Level level;
    private final WorldRules rules;
    private final Camera camera;
    private final Node scene;
    private final Effects effects;
    private final Sounds sounds;
    private final Messages messages;
    private final boolean inGame;                             // not in a level for tests
    private final PlayerBody player;
    private final PlayerView view;
    private final List<Entity> entities = new ArrayList<>();
    private final List<Entity> arriving = new ArrayList<>();
    private final CollisionWorld.Hit hit = new CollisionWorld.Hit();
    private final Random random = new Random(20261223);
    private final InputFrame input = new InputFrame();
    private final Quests quests = new Quests();
    private final Set<String> lanterns = new LinkedHashSet<>();

    private final Vector3f previous = new Vector3f();
    private float previousFacing;
    private float accumulator;
    private float time;
    private final Progress game;
    private List<World> worlds;                                 // those that exist, once somebody asks
    private final Progress.World progress;
    private int mangoes;
    private int lanternsInLevel;
    private boolean manyMangoes;
    private int mangoChain;
    private float mangoChainTime;
    private Checkpoint checkpoint;
    private Lantern found;
    private float told = -99;                                 // when the last words were shown
    private float warned;                                     // seconds until he is told again that he is too far out
    private Shell held;
    private Friend partner;
    private int line;
    private String offerText;
    private Runnable offer;
    private World travel;
    private boolean won;
    private boolean toldHooks;
    private boolean idle;
    private float cameraYaw;
    private float pause;
    private boolean cameraReset = true;
    private final Vector3f cameraShift = new Vector3f();
    private Vector3f sight;

    /** Visits a level for the first time with all abilities, and does not remember anything. */
    public Session(AssetManager assets, Level level, WorldRules rules, Camera camera, Sounds sounds, Messages messages) {
        this(assets, level, rules, camera, sounds, messages, Progress.withAllAbilities(), "");
    }

    /**
     * @param game what the player has reached; new lanterns and abilities are added to it
     * @param levelName the name of the level in the saved game
     */
    public Session(AssetManager assets, Level level, WorldRules rules, Camera camera, Sounds sounds, Messages messages,
            Progress game, String levelName) {
        this.game = game;
        progress = game.getWorld(levelName);
        inGame = World.of(levelName) != null;
        this.assets = assets;
        this.level = level;
        this.rules = rules;
        this.camera = camera;
        this.sounds = sounds;
        this.messages = messages;
        scene = level.getScene();
        effects = new Effects(assets);
        scene.attachChild(effects.getNode());
        scene.attachChild(sounds.getNode());
        player = new PlayerBody(level.getWorld(), level.getVines(), this);
        player.setSeaLevel(level.getSeaLevel());
        player.setHooks(level.getHooks());
        player.setWaters(level.getWaters());
        List<Vector3f> scraps = new ArrayList<>();
        player.setScraps(scraps);
        game.getAbilities().forEach(player::learn);
        player.place(level.getSpawn(), level.getSpawnYaw());
        previous.set(player.getPosition());
        view = new PlayerView(assets, camera);
        view.setOnStep(this::footstep);
        scene.attachChild(view.getNode());
        for (Vine vine : level.getVines()) {
            add(new VineView(this, vine));
        }
        for (Hook hook : level.getHooks()) {
            add(new HookView(this, hook));
        }
        quests.add(MANY_MANGOES, false);
        int number = 0;
        for (Level.Marker m : level.getMarkers()) {
            if (!rules.wants(m)) {
                lanternsInLevel += m.kind().equals("lantern") ? 1 : 0;
                continue;
            }
            switch (m.kind()) {
                case "mango" -> add(new Mango(this, m.position()));
                case "lantern" -> {
                    lanternsInLevel++;
                    add(new Lantern(this, m.text("id", "lantern" + number++), m.text("name", "A lost lantern"),
                        m.text("group", null), m.position()));
                }
                case "friend" -> add(new Friend(this, m));
                case "travel" -> add(new TravelLantern(this, m));
                case "glowflower" -> add(new GlowFlower(this, m.position()));
                case "bandit" -> add(new Bandit(this, m.position(), m.yaw(), m.number("radius", 14)));
                case "ring" -> add(new SkyRing(this, m));
                case "totem" -> add(new Totem(this, m));
                case "chime" -> add(new WindChime(this, m));
                case "scrap" -> {
                    scraps.add(m.position());
                    add(new Scrap(this, m));
                }
                case "shell" -> add(new Shell(this, m.position(), true));
                case "toucan" -> add(new Toucan(this, m));
                case "snapvine" -> add(new Snapvine(this, m));
                case "metal" -> add(new MetalCrate(this, m));
                case "crab" -> add(new Crab(this, m.position(), m.number("radius", 3)));
                case "checkpoint" -> add(new Checkpoint(this, m.position(), m.yaw()));
                default -> {
                    Entity special = rules.create(this, m);
                    if (special != null) {
                        add(special);
                    }
                }
            }
        }
        rules.start(this);
        progress.setLanternsInWorld(lanternsInLevel);
    }

    /** Adds something to the level from the next step on. */
    public void add(Entity e) {
        arriving.add(e);
        scene.attachChild(e.getNode());
    }

    /** Runs as many steps as the time needs, and then shows the moment in between. */
    public void update(float tpf, java.util.function.Consumer<InputFrame> source, float cameraYaw) {
        accumulator = Math.min(accumulator + tpf, .1f);
        this.cameraYaw = cameraYaw;
        while (accumulator >= STEP) {
            accumulator -= STEP;
            source.accept(input);
            step(cameraYaw);
        }
        float alpha = accumulator / STEP;
        for (Level.MovingPlatform p : level.getPlatforms()) {
            p.show(alpha);
        }
        view.setCarrying(held != null || rules.isCarrying());
        view.setRiding(isRiding());
        view.update(player, previous, previousFacing, alpha, tpf);
        for (Entity e : entities) {
            e.show(this, alpha, tpf);
        }
        rules.show(this, alpha, tpf);
        sounds.update(tpf);
        effects.update(tpf);
    }

    private void step(float yaw) {
        sight = null;
        cameraYaw = yaw;
        time += STEP;
        mangoChainTime -= STEP;
        entities.addAll(arriving);
        arriving.clear();
        previous.set(player.getPosition());
        previousFacing = player.getFacing();
        if (input.nextMask != 0 && player.getAbility() != null) {
            changeMask(input.nextMask);
        }
        if (player.getMove() == Move.RUSH && random(STEP * 30)) {
            effects.sparks(player.getPosition().add(0, .3f, 0), 1, 1, FIREFLIES);
        }
        act();
        level.step(STEP);
        held = Shell.handle(this, held, input);
        rules.step(this, STEP);
        player.step(input, cameraYaw, STEP);
        stayNear();
        for (Entity e : entities) {
            if (!e.isRemoved()) {
                e.step(this, STEP);
            }
        }
        entities.removeIf(Entity::isRemoved);
        if (pause > 0) {
            pause -= STEP;
            if (pause <= 0) {
                resume();
            }
        } else if (player.getPosition().y < level.getKillHeight()) {
            wakeUp(false);
        }
    }

    /** Far outside of the level a wind blows him back, the stronger the farther he is, so that nobody gets lost at sea. */
    private void stayNear() {
        Vector3f back = level.wayBack(player.getPosition(), FREE_SEA);
        float beyond = back.length();
        warned -= STEP;
        if (beyond == 0 || !isPlaying() || idle) {
            return;
        }
        player.getPosition().addLocal(back.multLocal(Math.min(1, STRONGEST_WIND / beyond) * STEP));
        if (random(STEP * 12)) {
            effects.dust(player.getPosition().add(0, .6f, 0), 2, 2, SPRAY);
        }
        if (warned <= 0) {
            warned = 12;
            hint("Nothing but the horizon out here. A strong wind blows you back.");
        }
    }

    /** Says once per visit what the rings are for, as long as he can't use them. */
    public void tellAboutHooks() {
        if (!toldHooks) {
            toldHooks = true;
            boolean here = level.getMarkers().stream().anyMatch(m -> m.kind().equals("captive"));
            hint("This ring is for a hook. " + (here ? "Someone in a cage here has one."
                    : "A friend in a later world will lend you one, so come back then."));
        }
    }

    /** Presses that belong to a talk, or to something that he can use here. */
    private void act() {
        player.setSpared(partner != null);
        if (partner != null) {
            boolean next = input.interact || input.jump || input.attack;
            input.clear();
            player.turnTo(partner.getPlace(), STEP);
            if (next) {
                line++;
                if (line < partner.getLines().length) {
                    sounds.play(Sounds.Id.MENU, player.getPosition());
                } else {
                    Friend friend = partner;
                    partner = null;
                    friend.bye(this);
                }
            }
        } else if (offer != null && input.interact && held == null) {
            input.interact = false;
            offer.run();
        }
        if (idle) {
            input.clear();
        }
        offer = null;
        offerText = null;
    }

    /** While true, he does nothing that the player wants. */
    public void setIdle(boolean idle) {
        this.idle = idle;
    }

    /**
     * Offers something for the interact button. Has to be repeated in every step in which it is possible.
     *
     * @param what a few words for the screen, such as "Talk to Gogo"
     * @param action what happens on the button, or null to show the words only
     */
    public void offer(String what, Runnable action) {
        boolean better = action != null || offer == null;      // words alone never hide something to do
        if (partner == null && held == null && better) {
            offerText = what;
            offer = action;
        }
    }

    /** What the interact button would do, or null. */
    public String getOffer() {
        return partner == null ? offerText : null;
    }

    /** False if the offer is only information. */
    public boolean canTakeOffer() {
        return offer != null;
    }

    public void talk(Friend friend) {
        partner = friend;
        line = 0;
        offerText = null;
        sounds.play(Sounds.Id.MENU, player.getPosition());
    }

    public boolean isTalkingTo(Friend friend) {
        return partner == friend;
    }

    /** Everything the player has reached in all worlds. */
    public Progress getGame() {
        return game;
    }

    /** What the player has reached in this world. */
    public Progress.World getProgress() {
        return progress;
    }

    /** The friend he talks to, or null. */
    public Friend getPartner() {
        return partner;
    }

    /** For how many seconds nothing new was written on the screen. */
    public float getSilence() {
        return time - told;
    }

    /** Shows some words to the player. */
    public void hint(String text) {
        told = time;
        messages.hint(text);
    }

    /** What the friend says now. */
    public String getLine() {
        return partner.getLines()[line].trim();
    }

    /** Jaime gets a new mask, and puts it on. */
    public void teach(Ability ability) {
        player.learn(ability);
        player.wear(ability);
        game.getAbilities().add(ability);
        sounds.play(Sounds.Id.LANTERN, player.getPosition(), 1, 0);
        effects.sparks(player.getPosition().add(0, 1.2f, 0), 40, 5, FIREFLIES);
        told = time;
        messages.ability(ability);
    }

    /** True if he has found enough lanterns for a world. */
    public boolean isOpen(World world) {
        return game.getLanternCount() >= getNeeded(world);
    }

    /** How many lanterns a world needs to open. */
    public int getNeeded(World world) {
        if (worlds == null) {
            worlds = World.available(assets);
        }
        return world.getLanterns(worlds);
    }

    public boolean wasVisited(World world) {
        return world.wasVisited(game);
    }

    /** Leaves for another world. */
    public void travel(World world) {
        travel = world;
    }

    /** The world he left for, or null. */
    public World getTravel() {
        return travel;
    }

    /** The last enemy is beaten, and the end of the game can be shown. */
    public void win() {
        won = true;
    }

    public boolean isWon() {
        return won;
    }

    /** After a lantern: which world opens next, and how many lanterns it still needs. */
    private void tellGoal() {
        if (!inGame) {
            return;
        }
        int count = game.getLanternCount();
        if (World.LANTERN_HARBOR.isAvailable(assets) && !wasVisited(World.LANTERN_HARBOR)) {
            hint("Bring it home! The great paper lantern by the path flies to Lantern Harbor, where all ways meet.");
            return;
        }
        for (World world : World.available(assets)) {
            int missing = getNeeded(world) - count;
            if (missing == 0 && world == World.TOY_BOX) {
                hint("Something rattles in the toy chest by the great light of the harbor!");
                return;
            } else if (world.isSecret()) {
                continue;
            } else if (missing == 0) {
                hint(world.getTitle() + " is open! " + (world == World.BIG_PINCH ? "The boat" : "Its great lantern")
                        + " waits in the harbor, or pause and choose \"Other worlds\".");
                return;
            } else if (missing > 0) {
                hint(missing + (missing == 1 ? " more lantern opens " : " more lanterns open ") + world.getTitle() + ".");
                return;
            }
        }
    }

    private void changeMask(int by) {
        List<Ability> known = new ArrayList<>(player.getAbilities());
        player.wear(known.get(Math.floorMod(known.indexOf(player.getAbility()) + by, known.size())));
        sounds.play(Sounds.Id.MENU, player.getPosition());
    }

    private void resume() {
        if (found != null) {
            found.remove();
            scene.removeLight(found.getLight());
            found = null;
            player.release();
            tellGoal();
        } else {
            wakeUp(true);
        }
    }

    /** Takes him back to the last torch he lit, for a player who is stuck. */
    public void returnToCheckpoint() {
        if (isPlaying() && !idle) {
            partner = null;
            wakeUp(true);
        }
    }

    private void wakeUp(boolean rested) {
        if (rested) {
            player.restore();
        }
        if (rules.getWakePlace() != null) {
            player.place(rules.getWakePlace(), player.getFacing());
        } else if (checkpoint != null) {
            player.place(checkpoint.getWakePlace(), checkpoint.getYaw());
        } else {
            player.place(level.getSpawn(), level.getSpawnYaw());
        }
        previous.set(player.getPosition());
        cameraReset = true;
    }

    public void addMango(Vector3f at) {
        mangoes++;
        progress.setMangoes(mangoes);
        if (mangoes >= MANGOES_FOR_LANTERN && !manyMangoes) {
            manyMangoes = true;
            quests.advance(MANY_MANGOES, 1);
            hint(MANGOES_FOR_LANTERN + " mangoes! A lantern shines where you arrived.");
        }
        player.addGlow(.12f);
        player.heal(mangoes % 10 == 0 ? 1 : 0);
        mangoChain = mangoChainTime > 0 ? mangoChain + 1 : 0;
        mangoChainTime = .8f;
        sounds.pitch(Sounds.Id.MANGO, at, (float) Math.pow(2, Math.min(mangoChain, 12) / 12.0));
        effects.sparks(at, 6, 2, Mango.glow());
    }

    public void dropMangoes(Vector3f at, int count) {
        for (int i = 0; i < count; i++) {
            float a = FastMath.TWO_PI * (i + random.nextFloat() * .5f) / count;
            add(Mango.loose(this, at, new Vector3f(FastMath.sin(a) * 2.6f, 7, FastMath.cos(a) * 2.6f)));
        }
    }

    /** Takes mangoes away from him. Returns how many he really had. */
    public int stealMangoes(int most) {
        int stolen = Math.min(most, mangoes);
        mangoes -= stolen;
        return stolen;
    }

    public void collectLantern(Lantern lantern) {
        found = lantern;
        lanterns.add(lantern.getId());
        progress.getLanterns().add(lantern.getId());
        pause = 3.2f;
        player.celebrate(cameraYaw + FastMath.PI);
        sounds.play(Sounds.Id.LANTERN, player.getPosition(), 1, 0);
        effects.sparks(player.getPosition().add(0, 1.6f, 0), 40, 5, new ColorRGBA(1, .7f, .3f, 1));
        told = time;
        messages.lantern(lantern.getTitle());
    }

    private void footstep() {
        Sounds.Id[] all = {Sounds.Id.STEP, Sounds.Id.STEP_2, Sounds.Id.STEP_3};
        float effort = Math.min(1, player.horizontalSpeed() / PlayerBody.RUN_SPEED);
        sounds.play(all[random.nextInt(3)], player.getPosition(), .4f + .6f * effort, .08f);
        if (effort > .8f) {
            effects.dust(player.getPosition().add(0, .06f, 0), 1, .35f, DUST);
        }
    }

    @Override
    public void onPlayer(Event event, float strength) {
        Vector3f at = player.getPosition();
        float scale = player.isTiny() ? player.getSize() : 1;
        Vector3f foot = at.add(0, .1f * scale, 0);
        // when he is tiny, everything is seen from close by
        effects.setScale(event == Event.SHRINK || event == Event.GROW ? 1 : Math.min(1, scale * 1.6f));
        switch (event) {
            case JUMP -> sounds.play(Sounds.Id.JUMP, at);
            case BIG_JUMP -> {
                sounds.play(Sounds.Id.BIG_JUMP, at);
                effects.dust(foot, 6, 1, DUST);
            }
            case WALL_JUMP -> {
                sounds.play(Sounds.Id.JUMP, at, 1, .1f);
                effects.dust(at.add(0, .5f * scale, 0), 6, 1, DUST);
            }
            case LAND -> {
                sounds.play(Sounds.Id.LAND, at, .4f + .6f * strength, .08f);
                effects.dust(foot, 3 + (int) (5 * strength), .7f, DUST);
            }
            case HARD_LAND -> {
                sounds.play(Sounds.Id.LAND, at, 1.4f, .05f);
                effects.dust(foot, 12, 1.3f, DUST);
            }
            case SPIN -> sounds.play(Sounds.Id.SPIN, at);
            case DIVE -> sounds.play(Sounds.Id.SPIN, at, .8f, .1f);
            case POUND -> sounds.play(Sounds.Id.POUND, at);
            case POUND_HIT -> {
                sounds.play(Sounds.Id.POUND_HIT, at);
                effects.dust(foot, 18, 1.8f, DUST);
                effects.ring(at, 2.6f, new ColorRGBA(1, .95f, .8f, .7f));
            }
            case SKID -> {
                sounds.play(Sounds.Id.SKID, at);
                effects.dust(foot, 6, .6f, DUST);
            }
            case SPLASH -> {
                sounds.play(Sounds.Id.SPLASH, at, .5f + .5f * strength, .06f);
                Vector3f surface = player.getWater() != null ? at.add(0, .5f, 0) : new Vector3f(at.x, level.getSeaLevel() + .05f, at.z);
                effects.dust(surface, 8 + (int) (14 * strength), 2.6f, FOAM);
                effects.ring(surface, 1.8f, FOAM);
            }
            case GRAB_VINE -> sounds.play(Sounds.Id.VINE, at);
            case HURT -> {
                sounds.play(Sounds.Id.HURT, at);
                effects.sparks(at.add(0, .7f * scale, 0), 10, 3, new ColorRGBA(1, .5f, .3f, 1));
            }
            case WINGS_OPEN -> {
                sounds.play(Sounds.Id.CHECKPOINT, at, .6f, .05f);
                effects.sparks(at.add(0, .7f * scale, 0), 16, 3, FIREFLIES);
            }
            case FLAP -> {
                view.flap();
                sounds.play(Sounds.Id.SPIN, at, .8f, .1f);
                effects.sparks(at.add(0, .6f * scale, 0), 6, 1.5f, FIREFLIES);
            }
            case WINGS_CLOSE -> effects.sparks(at.add(0, .7f * scale, 0), 12, 3, FIREFLIES);
            case HOOK -> sounds.play(Sounds.Id.VINE, at, 1, .1f);
            case SHRINK, GROW -> {
                sounds.pitch(Sounds.Id.JUMP, at, event == Event.SHRINK ? 1.7f : .75f);
                effects.sparks(at.add(0, .5f * scale, 0), 14, 3, FIREFLIES);
            }
            case CANT_SHRINK, CANT_GROW -> {
                sounds.pitch(Sounds.Id.BONK, at, event == Event.CANT_GROW ? .8f : 1.4f);
                effects.ring(at.add(0, .3f * player.getSize(), 0), 1.1f, new ColorRGBA(1, .35f, .25f, .9f));
                view.wobble();
            }
            case INFLATE -> sounds.pitch(Sounds.Id.JUMP, at, .55f);
            case JET -> {
                sounds.pitch(Sounds.Id.SPIN, at, .6f);
                effects.dust(at.add(FastMath.sin(player.getFacing()) * .5f, .9f, FastMath.cos(player.getFacing()) * .5f), 14, 2, FOAM);
            }
            case RUSH -> {
                sounds.play(Sounds.Id.SPIN, at, 1, .05f);
                effects.dust(foot, 10, 1.2f, DUST);
            }
            case FIX -> {
                Scrap nearest = null;
                for (Entity e : entities) {
                    if (e instanceof Scrap s && (nearest == null || s.getPosition().distance(at) < nearest.getPosition().distance(at))) {
                        nearest = s;
                    }
                }
                if (nearest != null) {
                    nearest.fix(this);
                }
            }
            case DRUM_HIT -> sounds.play(Sounds.Id.BONK, at, .6f, .02f);
            case DRUM -> {
                sounds.play(Sounds.Id.POUND_HIT, at, 1.2f, .02f);
                effects.dust(foot, 24, 2.4f, DUST);
                effects.ring(at, DRUM_RADIUS, new ColorRGBA(1, .8f, .4f, .9f));
                effects.ring(at, DRUM_RADIUS * .6f, new ColorRGBA(1, .95f, .8f, .7f));
                for (Entity e : entities) {
                    e.drummed(this, at, DRUM_RADIUS);
                }
                rules.drummed(this, at, DRUM_RADIUS);
            }
            case SLEEP -> {
                sounds.play(Sounds.Id.SLEEP, at);
                pause = 3;
            }
        }
    }

    /** True once after Jaime was moved to another place, so that the camera follows without a swing. */
    public boolean takeCameraReset() {
        boolean r = cameraReset;
        cameraReset = false;
        return r;
    }

    /**
     * Takes Jaime out of one place and throws him out of another in the same moment, as the hats of the circus do.
     *
     * @param to where his feet are then
     * @param speed how he flies from there
     * @param behind true if the camera should look where he flies, false to keep its direction
     */
    public void passThrough(Vector3f to, Vector3f speed, boolean behind) {
        cameraShift.addLocal(to).subtractLocal(player.getPosition());
        player.launch(speed);
        player.getPosition().set(to);
        previous.set(to);
        cameraReset |= behind;
    }

    /** How far the camera has to jump because Jaime did, once. */
    public Vector3f takeCameraShift() {
        Vector3f shift = cameraShift.clone();
        cameraShift.set(0, 0, 0);
        return shift;
    }

    /** Asks the camera to show a place next to Jaime. Has to be repeated in every step in which it matters. */
    public void keepInView(Vector3f place) {
        sight = place;
    }

    /** The place that should be in the picture, or null. */
    public Vector3f getSight() {
        return sight;
    }

    /** The camera that shows the level, for things that look different from afar. */
    public Camera getCamera() {
        return camera;
    }

    public WorldRules getRules() {
        return rules;
    }

    private boolean isRiding() {
        if (rules.isRiding(this)) {
            return true;
        }
        for (Entity e : entities) {
            if (e instanceof Shell s && s.isSliding() && s.isRidden(player)) {
                return true;
            }
        }
        return false;
    }

    public Quests getQuests() {
        return quests;
    }

    /** The shell he carries, or null. */
    public Shell getHeldShell() {
        return held;
    }

    /** What the player wants in the current step. */
    public InputFrame getInput() {
        return input;
    }

    /** Where the camera looks; 0 is +Z. */
    public float getCameraYaw() {
        return cameraYaw;
    }

    public boolean isJumpHeld() {
        return input.jumpHeld;
    }

    public float random() {
        return random.nextFloat();
    }

    /** True with the given chance. */
    public boolean random(float chance) {
        return random.nextFloat() < chance;
    }

    public float getTime() {
        return time;
    }

    /** Scratch space for collision queries. */
    public CollisionWorld.Hit getHit() {
        return hit;
    }

    public AssetManager getAssets() {
        return assets;
    }

    public Level getLevel() {
        return level;
    }

    public Node getScene() {
        return scene;
    }

    public Effects getEffects() {
        return effects;
    }

    public Sounds getSounds() {
        return sounds;
    }

    public PlayerBody getPlayer() {
        return player;
    }

    public PlayerView getView() {
        return view;
    }

    /** Lights the torch nearest to him, for a fight that he should not have to walk to again. */
    public void lightNearestTorch() {
        entities.stream().filter(Checkpoint.class::isInstance).map(Checkpoint.class::cast)
                .min(Comparator.comparingDouble(c -> c.getPosition().distanceSquared(player.getPosition())))
                .filter(c -> c != checkpoint).ifPresent(c -> c.light(this));
    }

    public Checkpoint getCheckpoint() {
        return checkpoint;
    }

    public void setCheckpoint(Checkpoint checkpoint) {
        this.checkpoint = checkpoint;
    }

    public int getMangoes() {
        return mangoes;
    }

    /** How many different lanterns were found here, on earlier visits too. */
    public int getLanternCount() {
        return progress.getLanterns().size();
    }

    /** How many lanterns there are. */
    public int getLanternsInLevel() {
        return lanternsInLevel;
    }

    /** True if a lantern was found, now or on an earlier visit. */
    public boolean isFound(String lantern) {
        return progress.getLanterns().contains(lantern);
    }

    /** The lanterns of this visit. */
    public Set<String> getLanterns() {
        return lanterns;
    }

    /** True while he can touch things: not asleep and not holding up a lantern. */
    public boolean isPlaying() {
        return player.getHealth() > 0 && player.getMove() != Move.CELEBRATE;
    }

    public boolean isCelebrating() {
        return player.getMove() == Move.CELEBRATE;
    }

    public List<Entity> getEntities() {
        return entities;
    }
}
