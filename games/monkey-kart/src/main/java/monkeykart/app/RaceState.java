package monkeykart.app;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.renderer.Camera;
import java.util.List;
import monkeykart.online.OnlineGame;
import monkeykart.race.Ability;
import monkeykart.race.Ghost;
import monkeykart.race.Kart;
import monkeykart.race.Race;
import monkeykart.race.RaceEvent;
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
    private final PlayerControls<KartAction> controls;
    /** The group whose race this is, or null. */
    private final OnlineGame online;
    /** The names of the other players, or null. */
    private NameTags names;
    private TrackScene scene;
    private Race race;
    private RaceView view;
    private ChaseView chase;
    private Kart player;
    private RaceDisplay display;
    /** Null when the game runs without sound. */
    private RaceSounds sounds;
    /** Null when the computer drives everyone. */
    private PlayerInput input;
    private boolean paused;
    private boolean drawn;
    /** What the player does in a time trial, otherwise null. */
    private Ghost recording;
    /** The trial to beat, or null. */
    private Records.Trial best;
    private GhostView ghost;
    private boolean lapOffered;
    private boolean saved;
    private boolean newRecord;

    /** @param controls what the player does, and holds already when the race begins */
    public RaceState(RaceSetup setup, Records records, PlayerControls<KartAction> controls) {
        this(setup, null, records, controls);
    }

    /** Shows the race that a group of players on several computers has begun. */
    RaceState(OnlineGame online, Records records, PlayerControls<KartAction> controls) {
        this(online.setup(), online, records, controls);
    }

    private RaceState(RaceSetup setup, OnlineGame online, Records records, PlayerControls<KartAction> controls) {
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

        scene = new TrackScene(app, track, records.quality());
        view = new RaceView(app.getAssetManager(), race, drivers);
        scene.node().attachChild(view.node());
        Camera camera = app.getCamera();
        chase = new ChaseView(camera, player, track);

        display = new RaceDisplay(app.getAssetManager(), race, player, drivers, setup.mode, controls);
        if (app.getAudioRenderer() != null) {
            sounds = new RaceSounds(app.getAssetManager(), race, player, records.musicVolume(),
                    records.effectVolume());
            scene.node().attachChild(sounds.node());
        }
        if (setup.players > 0) {
            input = new PlayerInput(controls);
        }

        if (online != null) {
            names = new NameTags(app.getAssetManager());
            for (Kart kart : race.karts()) {
                if (kart != player && online.nameOf(kart) != null) {
                    names.add(kart, online.nameOf(kart));
                }
            }
            display.node().attachChild(names.node());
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

    /** @return the kart that the camera follows */
    public Kart player() {
        return player;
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
        if (input != null && !player.finished) {
            input.apply(online == null ? player.input : online.controls(), tpf);
            if (paused) {
                // Only online, where the race goes on behind the menu.
                online.controls().clear();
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
            display.setWaiting(online.isWaiting() ? "WAITING FOR THE OTHERS"
                    : online.isHostSilent() ? "WAITING FOR THE HOST" : null);
            ahead = online.ahead();
            timeAhead = online.timeAhead();
        }
        for (RaceEvent event : race.events()) {
            view.handle(event);
            display.handle(event);
            if (sounds != null) {
                sounds.handle(event);
            }
            if (event.kart == player) {
                shakeCamera(event);
            }
        }
        race.clearEvents();
        if (player.finished && !lapOffered) {
            lapOffered = true;
            if (race.heist() == null && race.meddler() == null) {
                records.offerLap(setup.track, race.track(), player.bestLap);
                records.save();
            }
        }
        if (recording != null) {
            updateTrial(tpf);
        }
        scene.update(tpf, race.stage(), race.openRoads());
        scene.view().setBeat(race.beat() + timeAhead * race.beatRate());
        scene.view().updateBridges(tpf, race.openRoads(), race.usedRoads());
        view.update(tpf, ahead, timeAhead);
        chase.update(tpf, view.position(player));
        if (names != null) {
            Camera camera = getApplication().getCamera();
            names.update(camera, view::position, display.scale(), records.isOn("large") ? Menus.LARGE_TEXT : 1f);
        }
        updateDisplay(tpf);
        view.surround(tpf, getApplication().getCamera().getLocation());
        scene.view().setWet(view.wetness());
        if (sounds != null) {
            sounds.update(tpf);
            Camera camera = getApplication().getCamera();
            getApplication().getListener().setLocation(camera.getLocation());
            getApplication().getListener().setRotation(camera.getRotation());
        }
    }

    private void updateDisplay(float tpf) {
        display.setTextScale(records.isOn("large") ? Menus.LARGE_TEXT : 1f);
        display.update(tpf, getApplication().getCamera().getWidth(), getApplication().getCamera().getHeight());
        if (race.heist() != null) {
            display.point(getApplication().getCamera(), view::position, view.goldenMango());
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
        if (input != null) {
            input.resume();
        }
    }

    /** @return the name of the driver, or of the player with the driver */
    String nameOf(Kart kart) {
        String name = online == null ? null : online.nameOf(kart);
        String character = view.driver(kart).label;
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
        chase.reset();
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
            if (!pause && input != null) {
                input.resume();
            }
            return;
        }
        scene.setPaused(pause);
        if (input != null && !pause) {
            input.resume();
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

    /** @return whether the player has finished and it is time for the results */
    public boolean isDone() {
        return display.isDone();
    }

    private void shakeCamera(RaceEvent event) {
        if (records.isOn("calm")) {
            return;
        }
        switch (event.type) {
            case ABILITY_USED:
                chase.shake(player.ability == Ability.CHEST_DRUM ? 0.8f : 0.15f);
                break;
            case SPIN_OUT:
                chase.shake(1f);
                break;
            case DRUM_HIT:
                chase.shake(0.25f);
                break;
            case WALL_HIT:
                chase.shake(Math.min(1f, event.value / 14f));
                break;
            case LAND:
                chase.shake(Math.min(0.6f, event.value / 22f));
                break;
            default:
                break;
        }
    }

    @Override
    protected void onEnable() {
        scene.show(((SimpleApplication) getApplication()).getRootNode());
        ((SimpleApplication) getApplication()).getGuiNode().attachChild(display.node());
    }

    @Override
    protected void onDisable() {
        scene.hide();
        display.node().removeFromParent();
    }

    @Override
    protected void cleanup(Application app) {
        if (sounds != null) {
            sounds.stop();
        }
    }
}
