package monkeykart.app;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.audio.AudioData.DataType;
import com.jme3.audio.AudioNode;
import com.jme3.renderer.Camera;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiState;
import com.jme3.ui.event.EventType;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.ProgressBar;
import com.jme3.ui.widget.RadioGroup;
import com.jme3.ui.widget.Slider;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import monkeykart.race.Ability;
import monkeykart.race.Kart;
import monkeykart.race.KartStats;
import monkeykart.track.Track;
import monkeykart.view.Driver;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;

/** The menus, and the way through the game: title, choices, race and results. */
public final class Menus extends BaseAppState {

    private static final float PAGE_HEIGHT = 720f;
    /** A button that was held to drive must not press one in the results. */
    private static final float SAFE_TIME = 0.6f;
    private static final String[] LEVELS = {"Easy", "Medium", "Hard"};
    private static final float[] SKILLS = {0.25f, 0.6f, 0.95f};

    private final UiState ui;
    private final Records records;
    private final List<String> tracks;
    private final RaceSetup first;
    private UiElement page;
    private float pageAge;
    private Backdrop backdrop;
    private RaceState race;
    private Runnable work;
    private int workDelay;

    private RaceSetup.Mode mode = RaceSetup.Mode.RACE;
    private Driver driver;
    private String track;
    private int level;
    /** What the results show, which is only rebuilt when this changes. */
    private String shownResults;
    private UiElement resultLines;

    private AudioNode move;
    private AudioNode select;
    private AudioNode music;

    /**
     * @param tracks the asset names of the tracks
     * @param first a race to begin with, or null for the title
     */
    public Menus(UiState ui, Records records, List<String> tracks, RaceSetup first) {
        this.ui = ui;
        this.records = records;
        this.tracks = tracks;
        this.first = first;
    }

    @Override
    protected void initialize(Application app) {
        ui.getContext().addStyleSheet("Interface/Styles/Kart.jss");
        driver = records.driver();
        track = tracks.get(0);
        level = (int) records.number("level", 0f, 2f, 1f);
        if (app.getAudioRenderer() != null) {
            move = sound("Sounds/MenuMove.ogg");
            select = sound("Sounds/MenuSelect.ogg");
            music = sound("Sounds/Music/LagoonLoop.ogg");
            music.setLooping(true);
            setVolumes();
        }
        fitWindow();
        if (first != null) {
            start(first);
        } else {
            showTitleSoon();
        }
    }

    private AudioNode sound(String name) {
        AudioNode sound = new AudioNode(getApplication().getAssetManager(), name, DataType.Buffer);
        sound.setPositional(false);
        return sound;
    }

    private void setVolumes() {
        if (move != null) {
            float effects = records.effectVolume();
            move.setVolume(0.5f * effects);
            select.setVolume(0.7f * effects);
            music.setVolume(0.4f * records.musicVolume());
        }
        if (race != null && race.isInitialized()) {
            race.updateVolumes();
        }
    }

    private void play(AudioNode sound) {
        if (sound != null) {
            sound.playInstance();
        }
    }

    @Override
    protected void cleanup(Application app) {
        close();
        if (music != null) {
            music.stop();
        }
        if (backdrop != null) {
            backdrop.dispose();
        }
    }

    @Override
    protected void onEnable() {
        // Pages are opened by initialize and by the player.
    }

    @Override
    protected void onDisable() {
        // This state always runs.
    }

    private void fitWindow() {
        Camera camera = getApplication().getGuiViewPort().getCamera();
        float scale = Math.max(0.5f, camera.getHeight() / PAGE_HEIGHT);
        if (Math.abs(ui.getScale() - scale) > 1e-4f) {
            ui.setScale(scale);
        }
    }

    @Override
    public void update(float tpf) {
        fitWindow();
        pageAge += tpf;
        if (work != null) {
            // The words that something is loading have to be drawn first.
            workDelay--;
            if (workDelay <= 0) {
                Runnable next = work;
                work = null;
                next.run();
            }
            return;
        }
        if (backdrop != null) {
            backdrop.update(tpf);
        }
        if (race != null && race.isInitialized()) {
            if (race.isDone() && resultLines == null) {
                showResults();
            } else if (resultLines != null) {
                fillResults();
            }
        }
    }

    @Override
    public void postRender() {
        if (backdrop != null) {
            backdrop.drawn();
        }
    }

    /** Pauses the race or continues it. */
    public void togglePause() {
        if (race == null || !race.isInitialized() || work != null || race.isDone()) {
            return;
        }
        if (race.isPaused()) {
            resume();
        } else if (page == null) {
            race.setPaused(true);
            showPause();
        }
    }

    private void resume() {
        close();
        // The options may have been open.
        records.save();
        getApplication().getInputManager().setCursorVisible(false);
        race.setPaused(false);
    }

    // ------------------------------------------------------------------ pages

    private void close() {
        if (page != null) {
            ui.getInput().removeModal(page);
            ui.getInput().setFocus(null, false);
            page.removeFromParent();
            page = null;
        }
    }

    /**
     * Replaces the page that is shown.
     *
     * @param back what the escape key and the cancel button do, or null for nothing
     * @param chosen what the arrow keys start from
     */
    private void open(UiElement next, Runnable back, UiElement chosen) {
        close();
        page = next;
        pageAge = 0f;
        ui.getScreen().add(next);
        ui.getInput().addModal(next, back);
        if (chosen != null) {
            ui.getInput().setFocus(chosen, true);
        }
        getApplication().getInputManager().setCursorVisible(true);
    }

    private static UiElement page(String style) {
        return new UiElement().addClass("page", style);
    }

    private static UiElement panel() {
        return new UiElement().addClass("panel");
    }

    private static UiElement row(UiElement... parts) {
        return new UiElement().addClass("row").add(parts);
    }

    private static Label label(String text, String... styles) {
        Label label = new Label(text);
        label.addClass(styles);
        return label;
    }

    private Button button(String text, Runnable action) {
        Button button = new Button(text);
        button.onClick(event -> {
            if (pageAge > SAFE_TIME || race == null) {
                play(select);
                action.run();
            }
        });
        button.on(EventType.FOCUS, event -> play(move));
        return button;
    }

    /** Shows what a choice means before the click, as moving there with the keys does. */
    private void focusWhenPointedAt(Button button) {
        button.on(EventType.POINTER_ENTER, event -> {
            // Not for a pointer that only lies there while the keys are used.
            if (pageAge > 0.2f) {
                ui.getInput().setFocus(button, false);
            }
        });
    }

    private void loading(Runnable next) {
        UiElement loading = page("loading").add(label("Loading...", "heading"));
        open(loading, null, null);
        work = next;
        workDelay = 3;
    }

    // ------------------------------------------------------------------ title

    private void showTitleSoon() {
        loading(() -> {
            leaveRace();
            // The old race is only gone in the next frame.
            work = () -> {
                backdrop = new Backdrop(getApplication(), load(tracks.get(0)), records.quality());
                if (music != null) {
                    music.play();
                }
                showTitle();
            };
            workDelay = 2;
        });
    }

    private Track load(String name) {
        return (Track) getApplication().getAssetManager().loadAsset("Tracks/" + name + ".track");
    }

    private void showTitle() {
        backdrop.showRace();
        Button go = button("Race", () -> chooseDriver(RaceSetup.Mode.RACE));
        go.addClass("primary");
        UiElement choices = new UiElement().addClass("choices").add(go,
                button("Time trial", () -> chooseDriver(RaceSetup.Mode.TIME_TRIAL)),
                button("Options", () -> showOptions(this::showTitle)),
                button("Quit", () -> getApplication().stop()));
        UiElement logo = new UiElement().add(label("Canopy", "logo"), label("Kart", "logo", "second"));
        open(page("title-page").add(logo, choices), null, go);
    }

    private void showOptions(Runnable back) {
        Slider musicVolume = new Slider(0f, 1f, 0.05f, records.musicVolume());
        musicVolume.onChange(value -> {
            records.setNumber("music", value);
            setVolumes();
        });
        Slider effectVolume = new Slider(0f, 1f, 0.05f, records.effectVolume());
        effectVolume.onChange(value -> {
            records.setNumber("effects", value);
            setVolumes();
            play(move);
        });
        RadioGroup<Quality> picture = new RadioGroup<>(records.quality());
        picture.option(Quality.LOW, "Fast").option(Quality.MEDIUM, "Good").option(Quality.HIGH, "Best");
        picture.onChange(value -> {
            records.setQuality(value);
            if (race != null) {
                race.updateQuality();
            }
            if (backdrop != null) {
                backdrop.setQuality(value);
            }
        });
        picture.addClass("segmented");
        Runnable done = () -> {
            records.save();
            back.run();
        };
        UiElement content = panel().add(label("Options", "heading"),
                new UiElement().addClass("setting").add(label("Music"), musicVolume),
                new UiElement().addClass("setting").add(label("Sounds"), effectVolume),
                new UiElement().addClass("setting").add(label("Picture"), picture),
                button("Back", done));
        open(page("shade").add(content), done, musicVolume);
    }

    // ---------------------------------------------------------------- choices

    private void chooseDriver(RaceSetup.Mode wanted) {
        mode = wanted;
        UiElement grid = new UiElement().addClass("drivers").css("display: grid");
        Label name = label("", "heading");
        Label ability = label("", "ability");
        Label words = label("", "wrap");
        words.css("width: 340px; height: 74px");
        ProgressBar speed = new ProgressBar(0f);
        ProgressBar acceleration = new ProgressBar(0f);
        ProgressBar handling = new ProgressBar(0f);
        ProgressBar weight = new ProgressBar(0f);
        List<Button> buttons = new ArrayList<>();
        Consumer<Driver> look = chosen -> {
            driver = chosen;
            for (int i = 0; i < buttons.size(); i++) {
                buttons.get(i).setState("checked", i == chosen.ordinal());
            }
            name.setText(chosen.label);
            ability.setText(chosen.ability.label);
            words.setText(explain(chosen.ability));
            KartStats stats = chosen.stats;
            speed.setValue(0.5f + (stats.speed - 1f) * 35f);
            acceleration.setValue(0.5f + (stats.acceleration - 1f) * 2f);
            handling.setValue(0.5f + (stats.handling - 1f) * 4f);
            weight.setValue(0.5f + (stats.weight - 1f) * 0.9f);
            backdrop.showDriver(chosen);
        };
        Runnable next = () -> {
            records.setDriver(driver);
            chooseTrack();
        };
        for (Driver each : Driver.values()) {
            UiElement portrait = new UiElement().addClass("portrait");
            portrait.css("background-image: \"Interface/Drivers/" + each.name() + ".jpg\"");
            Button button = new Button();
            button.addClass("driver").add(portrait, new Label(each.label.split(" ")[0]));
            button.on(EventType.FOCUS, event -> {
                play(move);
                look.accept(each);
            });
            focusWhenPointedAt(button);
            button.onClick(event -> {
                play(select);
                look.accept(each);
                next.run();
            });
            buttons.add(button);
            grid.add(button);
        }
        UiElement facts = panel().add(name, stat("Speed", speed), stat("Acceleration", acceleration),
                stat("Handling", handling), stat("Weight", weight), ability, words,
                row(button("Back", this::showTitle), button("Next", next).addClass("primary")));
        UiElement content = page("choice").add(label("Choose your driver", "heading"), row(grid, facts).css(
                "gap: 22px; align-items: start; margin: 14px 0 0 0"));
        open(content, this::showTitle, null);
        look.accept(driver);
        ui.getInput().setFocus(buttons.get(driver.ordinal()), true);
    }

    private static UiElement stat(String name, ProgressBar bar) {
        return new UiElement().addClass("stat").add(new Label(name), bar);
    }

    private static String explain(Ability ability) {
        switch (ability) {
            case LANTERN_WINGS:
                return "Glide over gaps, sand and everything that lies on the road.";
            case CHEST_DRUM:
                return "A drum roll on the chest throws everyone nearby aside.";
            case ACORN_COPTER:
                return "Hover for a while, so that sand and peels do not matter.";
            case QUICK_FIX:
                return "Puts up a ramp in no time. Rivals can use it too.";
            case TAIL_HOOK:
                return "Hooks the kart ahead with a rope and slings past it.";
            case NOSE_BALLOON:
                return "Big, bouncy and safe: whatever hits the balloon flies back.";
            case STRIPE_RUSH:
                return "A sprint that runs along the barriers without losing speed.";
            case HAT_TRICK:
                return "A wave of the hat, and you are where your rival was.";
            case SNATCH:
                return "Takes the item right out of a rival's hands.";
            default:
                throw new IllegalArgumentException(ability.label);
        }
    }

    private void chooseTrack() {
        backdrop.showDriver(driver);
        Label idea = label("", "wrap");
        idea.css("width: 380px; height: 54px");
        Label name = label("", "heading");
        Label trial = new Label("");
        Label lap = new Label("");
        TrackMap map = new TrackMap();
        UiElement list = new UiElement().addClass("tracks");
        List<Button> buttons = new ArrayList<>();
        Consumer<String> look = chosen -> {
            track = chosen;
            for (int i = 0; i < buttons.size(); i++) {
                buttons.get(i).setState("checked", tracks.get(i).equals(chosen));
            }
            Track loaded = load(chosen);
            map.setTrack(loaded);
            name.setText(loaded.definition().name);
            idea.setText(loaded.definition().idea);
            Records.Trial best = records.trial(chosen, loaded);
            trial.setText(best == null ? "no time yet"
                    : RaceDisplay.formatTime(best.time) + " by " + best.driver.label);
            float bestLap = records.bestLap(chosen, loaded);
            lap.setText(bestLap > 0f ? RaceDisplay.formatTime(bestLap) : "no time yet");
        };
        for (String each : tracks) {
            Button button = new Button(load(each).definition().name);
            button.on(EventType.FOCUS, event -> {
                play(move);
                look.accept(each);
            });
            focusWhenPointedAt(button);
            button.onClick(event -> {
                play(select);
                look.accept(each);
                begin();
            });
            buttons.add(button);
            list.add(button);
        }
        UiElement facts = panel().add(name, idea, map.css("align-self: center"),
                new UiElement().addClass("record").add(label("Best trial", "small"), trial),
                new UiElement().addClass("record").add(label("Best lap", "small"), lap));
        if (mode == RaceSetup.Mode.RACE) {
            UiElement levels = new UiElement().addClass("segments");
            List<Button> levelButtons = new ArrayList<>();
            for (int i = 0; i < LEVELS.length; i++) {
                int number = i;
                Button button = button(LEVELS[i], () -> {
                    level = number;
                    records.setNumber("level", level);
                    for (int k = 0; k < LEVELS.length; k++) {
                        levelButtons.get(k).setState("checked", k == level);
                    }
                });
                button.setState("checked", i == level);
                levelButtons.add(button);
                levels.add(button);
            }
            facts.add(levels);
        }
        Runnable back = () -> chooseDriver(mode);
        facts.add(row(button("Back", back), button("Go!", this::begin).addClass("primary")));
        UiElement content = page("choice").add(
                label(mode == RaceSetup.Mode.RACE ? "Choose a track" : "Time trial", "heading"),
                row(list, facts).css("gap: 22px; align-items: start; margin: 14px 0 0 0"));
        open(content, back, null);
        look.accept(track);
        ui.getInput().setFocus(buttons.get(tracks.indexOf(track)), true);
    }

    // ------------------------------------------------------------------- race

    private void begin() {
        records.save();
        start(mode == RaceSetup.Mode.TIME_TRIAL ? RaceSetup.timeTrial(track, driver)
                : RaceSetup.forPlayer(track, driver, SKILLS[level], System.nanoTime()));
    }

    private void start(RaceSetup setup) {
        loading(() -> {
            if (music != null) {
                music.stop();
            }
            if (backdrop != null) {
                backdrop.dispose();
                backdrop = null;
            }
            leaveRace();
            race = new RaceState(setup, records);
            getStateManager().attach(race);
            // The race takes its time to load during the next frame, behind this page.
            work = () -> {
                close();
                getApplication().getInputManager().setCursorVisible(false);
            };
            workDelay = 2;
        });
    }

    private void leaveRace() {
        resultLines = null;
        shownResults = null;
        if (race != null) {
            getStateManager().detach(race);
            race = null;
        }
    }

    private void again() {
        RaceSetup setup = race.setup();
        start(setup.mode == RaceSetup.Mode.TIME_TRIAL ? setup
                : RaceSetup.forPlayer(setup.track, setup.drivers.get(0), setup.difficulty, System.nanoTime()));
    }

    private void showPause() {
        Button go = button("Continue", this::resume);
        go.addClass("primary");
        UiElement content = panel().add(label("Pause", "heading"), go, button("Start again", this::again),
                button("Options", () -> showOptions(this::showPause)), button("Leave", this::showTitleSoon));
        open(page("shade").add(content), this::resume, go);
    }

    private void showResults() {
        resultLines = new UiElement().css("gap: 3px");
        Button again = button("Once more", this::again);
        again.addClass("primary");
        String title = "Results";
        if (race.setup().mode == RaceSetup.Mode.TIME_TRIAL) {
            title = race.isNewRecord() ? "New record!" : "Time trial";
        } else if (race.player().finishPlace == 1) {
            title = "You won!";
        }
        UiElement content = panel().add(label(title, "heading"), resultLines,
                row(again, button("Menu", this::showTitleSoon)).css("margin: 10px 0 0 0"));
        open(page("shade").add(content), null, again);
        fillResults();
    }

    private void fillResults() {
        StringBuilder state = new StringBuilder();
        for (Kart kart : race.race().standings()) {
            state.append(kart.index).append(':').append(kart.finishPlace).append(' ');
        }
        if (state.toString().equals(shownResults)) {
            return;
        }
        shownResults = state.toString();
        resultLines.detachAllChildren();
        Kart player = race.player();
        if (race.setup().mode == RaceSetup.Mode.TIME_TRIAL) {
            line("", "Your time", RaceDisplay.formatTime(player.finishTime), true);
            line("", "Best lap", RaceDisplay.formatTime(player.bestLap), false);
            Records.Trial best = race.best();
            if (best != null) {
                line("", "Ghost of " + best.driver.label, RaceDisplay.formatTime(best.time), false);
            }
            return;
        }
        for (Kart kart : race.race().standings()) {
            line(kart.rank + ".", race.view().driver(kart).label,
                    kart.finished ? RaceDisplay.formatTime(kart.finishTime) : "...", kart == player);
        }
    }

    private void line(String rank, String name, String time, boolean highlighted) {
        UiElement line = new UiElement().addClass("line").add(label(rank, "rank"), label(name, "name"), label(time));
        if (highlighted) {
            line.addClass("player");
        }
        resultLines.add(line);
    }

    /** @return the race that is running, or null in the menus */
    public RaceState race() {
        return race;
    }

    /** Opens a page by name, for pictures of the menus. */
    void showForCapture(String name) {
        switch (name) {
            case "driver":
                chooseDriver(RaceSetup.Mode.RACE);
                break;
            case "track":
                mode = RaceSetup.Mode.RACE;
                chooseTrack();
                break;
            case "options":
                showOptions(this::showTitle);
                break;
            case "pause":
                togglePause();
                break;
            default:
                break;
        }
    }

    /** @return whether nothing is loading */
    boolean isReady() {
        return isInitialized() && work == null;
    }
}
