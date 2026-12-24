package monkeykart.app;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector4f;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.ui.Picture;
import java.util.ArrayList;
import java.util.List;
import monkeykart.online.OnlineGame;
import monkeykart.race.Ability;
import monkeykart.race.Ghost;
import monkeykart.race.Kart;
import monkeykart.race.KartInput;
import monkeykart.race.Race;
import monkeykart.race.RaceEvent;
import monkeykart.race.Trick;
import monkeykart.track.Track;
import monkeykart.view.ChaseView;
import monkeykart.view.Driver;
import monkeykart.view.GhostView;
import monkeykart.view.RaceView;
import org.jmonkeyengine.games.shared.controls.PlayerControls;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;

/** Runs and shows one race. */
public final class RaceState extends BaseAppState {

    private final RaceSetup setup;
    private final Records records;
    /** One for each player at this computer. */
    private final List<PlayerControls<KartAction>> controls;
    /** The group whose race this is, or null. */
    private final OnlineGame online;
    /** The names of the other players, or null. */
    private NameTags names;
    private TrackScene scene;
    private Race race;
    private RaceView view;
    /** What belongs to each player at this computer. */
    private final List<Seat> seats = new ArrayList<>();
    private final Node lines = new Node("Lines");
    /** The first player. */
    private Kart player;
    /** Null when the game runs without sound. */
    private RaceSounds sounds;
    private boolean paused;
    private boolean drawn;
    /** What the player does in a time trial, otherwise null. */
    private Ghost recording;
    /** The trial to beat, or null. */
    private Records.Trial best;
    private GhostView ghost;
    private boolean saved;
    private boolean newRecord;

    /** How fast the picture turns over, where 2 is all of the way, each second. */
    private static final float TURNING = 4.5f;
    /** For ears that shall hear left what comes from the right. */
    private static final Quaternion UPSIDE_DOWN = new Quaternion().fromAngles(0f, 0f, FastMath.PI);

    /** A player, with a kart and a part of the screen. */
    private static final class Seat {
        final Kart kart;
        final ChaseView chase;
        final RaceDisplay display;
        /** Null when the computer drives everyone. */
        final PlayerInput input;
        boolean isLapOffered;
        /** How far the picture has turned: 1 is as usual, -1 mirrored. */
        float turn = 1f;

        Seat(Kart kart, ChaseView chase, RaceDisplay display, PlayerInput input) {
            this.kart = kart;
            this.chase = chase;
            this.display = display;
            this.input = input;
        }
    }

    /** @param controls what each player does, and holds already when the race begins */
    public RaceState(RaceSetup setup, Records records, List<PlayerControls<KartAction>> controls) {
        this(setup, null, records, controls);
    }

    /** Shows the race that a group of players on several computers has begun. */
    RaceState(OnlineGame online, Records records, PlayerControls<KartAction> controls) {
        this(online.setup(), online, records, List.of(controls));
    }

    private RaceState(RaceSetup setup, OnlineGame online, Records records,
            List<PlayerControls<KartAction>> controls) {
        this.setup = setup;
        this.online = online;
        this.records = records;
        this.controls = controls;
        if (online != null) {
            // The group may have gone on to another race before this one is loaded.
            race = online.race();
            player = online.kart();
        }
    }

    @Override
    protected void initialize(Application app) {
        Track track = (Track) app.getAssetManager().loadAsset("Tracks/" + setup.track + ".track");
        if (online == null) {
            race = setup.createRace(track);
            setup.addComputers(race);
            player = setup.kartOf(race, 0);
        }
        List<Driver> drivers = setup.grid();

        scene = new TrackScene(app, track, records.quality(), setup.views);
        view = new RaceView(app.getAssetManager(), race, drivers);
        view.showGround(scene.view());
        scene.node().attachChild(view.node());
        for (int i = 0; i < setup.views; i++) {
            Kart kart = i == 0 ? player : setup.kartOf(race, i);
            PlayerControls<KartAction> own = controls.get(Math.min(i, controls.size() - 1));
            seats.add(new Seat(kart, new ChaseView(scene.camera(i), kart, track),
                    new RaceDisplay(app.getAssetManager(), race, kart, drivers, setup.mode, own),
                    setup.players > 0 ? new PlayerInput(own) : null));
        }
        // Under the menus, like the displays.
        lines.setLocalTranslation(0f, 0f, -15f);
        for (int i = 0; i < (setup.views == 1 ? 0 : setup.views == 2 ? 1 : 2); i++) {
            Material black = new Material(app.getAssetManager(), "Common/MatDefs/Gui/Gui.j3md");
            black.setColor("Color", ColorRGBA.Black);
            Picture line = new Picture("Line");
            line.setMaterial(black);
            lines.attachChild(line);
        }

        if (app.getAudioRenderer() != null) {
            sounds = new RaceSounds(app.getAssetManager(), race, players(), app.getListener(), records.musicVolume(),
                    records.effectVolume());
            scene.node().attachChild(sounds.node());
        }
        if (online != null) {
            names = new NameTags(app.getAssetManager());
            for (Kart kart : race.karts()) {
                if (kart != player && online.nameOf(kart) != null) {
                    names.add(kart, online.nameOf(kart));
                }
            }
            seats.get(0).display.node().attachChild(names.node());
        }
        if (setup.mode == RaceSetup.Mode.TIME_TRIAL) {
            recording = new Ghost();
            // Alone on the track there are no close calls, so the lantern starts lit.
            player.lantern = 1f;
            best = records.trial(setup.track, track);
            if (best != null) {
                ghost = new GhostView(app.getAssetManager(), best.ghost, best.driver);
                scene.node().attachChild(ghost.node());
            }
        }
    }

    /** @return the name of the track's file */
    public String trackName() {
        return setup.track;
    }

    /** @return how much work goes into the picture */
    public Quality quality() {
        return records.quality();
    }

    /** Draws the race with the quality from the options. */
    void updateQuality() {
        scene.setQuality(records.quality());
    }

    public Race race() {
        return race;
    }

    public RaceView view() {
        return view;
    }

    /** @return the kart of the first player at this computer */
    public Kart player() {
        return player;
    }

    /** @return the karts of all players at this computer */
    public List<Kart> players() {
        List<Kart> karts = new ArrayList<>();
        for (Seat seat : seats) {
            karts.add(seat.kart);
        }
        return karts;
    }

    @Override
    public void postRender() {
        drawn = true;
    }

    @Override
    public void update(float tpf) {
        if (drawn) {
            scene.light();
        }
        if (online != null && online.race() != race) {
            // The others are back in the lobby, and the menus are about to follow.
            online.update(tpf);
            return;
        }
        if (online != null) {
            if (drawn) {
                online.ready();
            }
        } else if (paused) {
            // The window may have changed its size.
            updateDisplay(0f);
            return;
        }
        for (Seat seat : seats) {
            if (seat.input != null && !seat.kart.finished) {
                KartInput controls = online == null ? seat.kart.input : online.controls();
                seat.input.apply(controls, tpf);
                if (seat.turn < 0f) {
                    controls.steer = -controls.steer;
                }
                if (paused) {
                    // Only online, where the race goes on behind the menu.
                    online.controls().clear();
                }
            }
        }
        float ahead;
        float timeAhead;
        if (online == null) {
            ahead = race.update(tpf) * Race.STEP;
            timeAhead = ahead;
        } else {
            online.update(tpf);
            if (online.race() != race) {
                return;
            }
            seats.get(0).display.setWaiting(online.isWaiting() ? "WAITING FOR THE OTHERS"
                    : online.isHostSilent() ? "WAITING FOR THE HOST" : null);
            ahead = online.ahead();
            timeAhead = online.timeAhead();
        }
        for (RaceEvent event : race.events()) {
            view.handle(event);
            if (sounds != null) {
                sounds.handle(event);
            }
            for (Seat seat : seats) {
                seat.display.handle(event);
                if (event.kart == seat.kart) {
                    shakeCamera(seat, event);
                }
            }
        }
        race.clearEvents();
        for (Seat seat : seats) {
            if (seat.kart.finished && !seat.isLapOffered) {
                seat.isLapOffered = true;
                if (race.heist() == null && race.meddler() == null) {
                    records.offerLap(setup.track, race.track(), seat.kart.bestLap);
                    records.save();
                }
            }
        }
        if (recording != null) {
            updateTrial(tpf);
        }
        scene.update(tpf, race.stage(), race.openRoads());
        scene.view().setBeat(race.beat() + timeAhead * race.beatRate());
        scene.view().updateBridges(tpf, race.openRoads(), race.usedRoads());
        view.update(tpf, ahead, timeAhead);
        for (Seat seat : seats) {
            seat.chase.update(tpf, view.position(seat.kart));
            turn(seat, tpf);
        }
        if (names != null) {
            Camera camera = getApplication().getCamera();
            names.update(camera, view::position, seats.get(0).display.scale(), records.isOn("large") ? Menus.LARGE_TEXT : 1f,
                    seats.get(0).turn);
        }
        updateDisplay(tpf);
        view.surround(tpf, scene.eyes());
        scene.view().setWet(view.wetness());
        if (sounds != null) {
            sounds.update(tpf);
            if (seats.size() == 1) {
                Camera camera = getApplication().getCamera();
                getApplication().getListener().setLocation(camera.getLocation());
                // On the mirror road what is seen on the left is heard there too.
                getApplication().getListener().setRotation(seats.get(0).turn < 0f
                        ? camera.getRotation().mult(UPSIDE_DOWN) : camera.getRotation());
            }
        }
    }

    /** Turns the picture over when the mirror road begins or ends for a player. */
    private void turn(Seat seat, float tpf) {
        float wanted = race.trick(seat.kart) == Trick.MIRROR && !seat.kart.finished ? -1f : 1f;
        if (tpf <= 0f || records.isOn("calm")) {
            seat.turn = wanted;
        } else {
            seat.turn += FastMath.clamp(wanted - seat.turn, -TURNING * tpf, TURNING * tpf);
        }
        // As wide as something that turns evenly is seen.
        scene.setTurn(seats.indexOf(seat), FastMath.sin(seat.turn * FastMath.HALF_PI));
    }

    private void updateDisplay(float tpf) {
        Camera window = getApplication().getCamera();
        for (int i = 0; i < seats.size(); i++) {
            RaceDisplay display = seats.get(i).display;
            Vector4f part = SplitScreen.part(i, seats.size());
            display.setTurn(seats.get(i).turn);
            display.setTextScale(records.isOn("large") ? Menus.LARGE_TEXT : 1f);
            display.update(tpf, part.x * window.getWidth(), part.y * window.getHeight(), part.z * window.getWidth(),
                    part.w * window.getHeight(), window.getHeight() / 720f * SplitScreen.signSize(seats.size()));
            if (race.heist() != null) {
                display.point(scene.camera(i), view::position, view.goldenMango());
            }
        }
        float thick = Math.max(2f, window.getHeight() / 180f);
        for (int i = 0; i < lines.getQuantity(); i++) {
            Picture line = (Picture) lines.getChild(i);
            boolean isUpright = i == 1;
            // Three players have the lower half for the last one.
            float up = !isUpright ? thick : setup.views == 3 ? 0.5f * window.getHeight() : window.getHeight();
            line.setWidth(isUpright ? thick : window.getWidth());
            line.setHeight(up);
            line.setPosition(isUpright ? (window.getWidth() - thick) / 2f : 0f,
                    isUpright ? window.getHeight() - up : (window.getHeight() - thick) / 2f);
        }
    }

    private void updateTrial(float tpf) {
        if (!player.finished) {
            if (race.isRunning()) {
                recording.record(race.clock(), player);
            }
        } else if (!saved) {
            saved = true;
            if (best == null || player.finishTime < best.time) {
                records.saveTrial(setup.track, race.track(),
                        new Records.Trial(view.driver(player), player.finishTime, recording));
                newRecord = true;
            }
            records.save();
        }
        if (ghost != null) {
            ghost.update(tpf, race.clock(), getApplication().getCamera().getLocation());
        }
    }

    /** @return the trial that this race had to beat, or null */
    Records.Trial best() {
        return best;
    }

    /** @return whether the player was faster than ever before on this track */
    boolean isNewRecord() {
        return newRecord;
    }

    /** Takes over what was pressed while the race was loading behind a page. */
    void takeHeld() {
        for (Seat seat : seats) {
            if (seat.input != null) {
                seat.input.resume();
            }
        }
    }

    /** @return the name of the driver, or of the player with the driver */
    String nameOf(Kart kart) {
        String name = online == null ? null : online.nameOf(kart);
        String character = view.driver(kart).label;
        if (setup.views > 1 && players().contains(kart)) {
            return character + " (player " + (players().indexOf(kart) + 1) + ")";
        }
        return name == null || name.equals(character) ? character : name + " (" + character.split(" ")[0] + ")";
    }

    RaceSetup setup() {
        return setup;
    }

    /** Runs the race without showing it until a time on its clock. */
    void skipTo(float seconds) {
        while (race.clock() < seconds) {
            race.step();
        }
        race.clearEvents();
        scene.update(0f, race.stage(), race.openRoads());
        scene.view().updateBridges(0f, race.openRoads(), race.usedRoads());
        view.update(0f, 0f, 0f);
        for (Seat seat : seats) {
            seat.chase.reset();
            turn(seat, 0f);
        }
    }

    public boolean isPaused() {
        return paused;
    }

    public void setPaused(boolean pause) {
        if (pause == paused) {
            return;
        }
        paused = pause;
        if (online != null) {
            if (!pause) {
                takeHeld();
            }
            return;
        }
        scene.setPaused(pause);
        if (!pause) {
            takeHeld();
        }
        if (sounds != null) {
            if (pause) {
                sounds.pause();
            } else {
                sounds.resume();
            }
        }
    }

    /** Takes over the volumes from the options. */
    void updateVolumes() {
        if (sounds != null) {
            sounds.setVolumes(records.musicVolume(), records.effectVolume());
        }
    }

    /** @return whether all players here have finished and it is time for the results */
    public boolean isDone() {
        return seats.stream().allMatch(seat -> seat.display.isDone());
    }

    private void shakeCamera(Seat seat, RaceEvent event) {
        if (records.isOn("calm")) {
            return;
        }
        switch (event.type) {
            case ABILITY_USED:
                seat.chase.shake(seat.kart.ability == Ability.CHEST_DRUM ? 0.8f : 0.15f);
                break;
            case SPIN_OUT:
                seat.chase.shake(1f);
                break;
            case DRUM_HIT:
                seat.chase.shake(0.25f);
                break;
            case WALL_HIT:
                seat.chase.shake(Math.min(1f, event.value / 14f));
                break;
            case LAND:
                seat.chase.shake(Math.min(0.6f, event.value / 22f));
                break;
            default:
                break;
        }
    }

    @Override
    protected void onEnable() {
        scene.show(((SimpleApplication) getApplication()).getRootNode());
        ((SimpleApplication) getApplication()).getGuiNode().attachChild(lines);
        for (Seat seat : seats) {
            ((SimpleApplication) getApplication()).getGuiNode().attachChild(seat.display.node());
        }
    }

    @Override
    protected void onDisable() {
        scene.hide();
        lines.removeFromParent();
        seats.forEach(seat -> seat.display.node().removeFromParent());
    }

    @Override
    protected void cleanup(Application app) {
        if (sounds != null) {
            sounds.stop();
        }
    }
}
