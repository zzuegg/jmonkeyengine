package monkeykart.app;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.audio.AudioData.DataType;
import com.jme3.audio.AudioNode;
import com.jme3.input.InputManager;
import com.jme3.renderer.Camera;
import com.jme3.scene.Spatial;
import com.jme3.ui.UiElement;
import com.jme3.ui.UiState;
import com.jme3.ui.event.EventType;
import com.jme3.ui.widget.Button;
import com.jme3.ui.widget.Label;
import com.jme3.ui.widget.ProgressBar;
import com.jme3.ui.widget.RadioGroup;
import com.jme3.ui.widget.Slider;
import com.jme3.ui.widget.Switch;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import monkeykart.MonkeyKart;
import monkeykart.race.Ability;
import monkeykart.race.Heist;
import monkeykart.race.Kart;
import monkeykart.race.KartStats;
import monkeykart.track.Track;
import monkeykart.view.Driver;
import org.jmonkeyengine.games.shared.controls.ControlsTable;
import org.jmonkeyengine.games.shared.controls.PlayerControls;
import org.jmonkeyengine.games.shared.picture.PictureTable;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;
import org.jmonkeyengine.games.shared.world.PictureSettings;
import org.jmonkeyengine.games.shared.world.WorldGraph;

/** The menus, and the way through the game: title, choices, race and results. */
public final class Menus extends BaseAppState {

    private static final float PAGE_HEIGHT = 720f;
    /** A button that was held to drive must not press one in the results. */
    private static final float SAFE_TIME = 0.6f;
    static final float LARGE_TEXT = 1.25f;
    /** The names of the cups. Each has as many tracks, one cup after the other. */
    private static final List<String> CUPS = List.of("Mango Cup", "Mandrill Cup");
    private static final int CUP_TRACKS = 4;
    private static final String[] LEVELS = {"Easy", "Medium", "Hard"};
    private static final float[] SKILLS = {0.25f, 0.6f, 0.95f};

    private final UiState ui;
    private final Records records;
    private final List<String> tracks;
    private final RaceSetup first;
    private UiElement page;
    private float pageAge;
    private boolean isPageNew;
    private boolean isStickInUse;
    /** Whether the page came by itself, so that a press can still be meant for what was there before. */
    private boolean isCareful;
    /** Whether the mouse was used last, and not the keyboard or a gamepad. */
    private boolean pointing = true;
    private Backdrop backdrop;
    private RaceState race;
    private Runnable work;
    private int workDelay;

    private RaceSetup.Mode mode = RaceSetup.Mode.RACE;
    /** Whether the driver is for races online, which have a mode of their own. */
    private boolean goesOnline;
    private Driver driver;
    private String track;
    private int level;
    /** Whether online races are with friends, and not with whoever is there. */
    private boolean withFriends;
    /** Whether this race takes the place of one online, because nobody was there. */
    private boolean instead;
    /** The cup that is being driven, or null. */
    private Cup cup;
    private int cupLevel;
    /** The cup that was chosen last, by its number. */
    private int chosenCup;
    /** What the results show, which is only rebuilt when this changes. */
    private String shownResults;
    private UiElement resultLines;
    /** Whether the points of the cup have taken the place of the results. */
    private boolean inStandings;

    /** The players at this computer, or null for one alone. */
    private Party party;
    /** Fills the places of the players again, while they join, or null. */
    private Runnable joining;
    /** What the free places say. */
    private String shownKeys;
    /** The players without a gamepad for whom the others do not wait. */
    private final Set<Party.Member> given = new HashSet<>();
    /** Whose gamepads are gone according to the pause menu, or null while that is not shown. */
    private List<Party.Member> shownMissing;

    private final OnlineMenus online;
    private final PlayerControls<KartAction> controls;

    /** Whether several players are partners in a heist. */
    private boolean together;

    private AudioNode move;
    private AudioNode select;
    /** The podium has a crowd and a fanfare. */
    private AudioNode fanfare;
    private AudioNode applause;
    private AudioNode music;

    /**
     * @param tracks the asset names of the tracks
     * @param first a race to begin with, or null for the title
     * @param controls what the player does, and holds already when a race begins
     */
    public Menus(UiState ui, Records records, List<String> tracks, RaceSetup first, PlayerControls<KartAction> controls) {
        this.ui = ui;
        this.records = records;
        this.tracks = tracks;
        this.first = first;
        this.controls = controls;
        online = new OnlineMenus(this, records, tracks);
    }

    @Override
    protected void initialize(Application app) {
        ui.getContext().addStyleSheet("Interface/Styles/Kart.jss");
        driver = records.driver();
        track = tracks.get(0);
        applyHelp();
        level = (int) records.number("level", 0f, 2f, 1f);
        if (app.getAudioRenderer() != null) {
            move = sound("Sounds/MenuMove.ogg");
            select = sound("Sounds/MenuSelect.ogg");
            fanfare = sound("Sounds/Finish.ogg");
            applause = sound("Sounds/Applause.ogg");
            music = sound("Sounds/Music/LagoonLoop.ogg");
            music.setLooping(true);
            setVolumes();
        }
        fitWindow();
        if (first != null) {
            if (first.views > 1) {
                party = new Party(app.getInputManager(), controls.bindings());
                for (int i = 0; i < Math.min(first.views, party.all().size()); i++) {
                    party.join(party.all().get(i), first.drivers.get(i));
                }
            }
            start(first);
        } else {
            showTitleSoon();
        }
    }

    /** Takes over the settings that help people who see or react differently. */
    private void applyHelp() {
        ui.getContext().setHighContrast(records.isOn("contrast"));
        ui.getContext().setTextScale(records.isOn("large") ? LARGE_TEXT : 1f);
        ui.getContext().setReducedMotion(records.isOn("calm"));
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
            fanfare.setVolume(0.7f * effects);
            applause.setVolume(0.6f * effects);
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
        // Also when the window was closed while a page with settings was open.
        records.save();
        online.dispose();
        endParty();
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
        if (isPageNew) {
            // This frame can be very long, because it holds everything that was loaded before the page came.
            isPageNew = false;
        } else {
            pageAge += tpf;
        }
        if (work == null) {
            online.update(tpf, race != null && race.isInitialized());
        } else if (online.game() != null) {
            // The others do not wait while this computer loads.
            online.game().update(tpf);
        }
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
        if (joining != null) {
            updateJoining();
        }
        if (party != null) {
            List<Party.Member> missing = party.missing();
            given.retainAll(missing);
            if (shownMissing != null && !shownMissing.equals(missing)) {
                showPause();
            } else if (!given.containsAll(missing) && race != null && race.isInitialized() && !race.isPaused()) {
                togglePause();
            }
        }
        if (race != null && race.isInitialized()) {
            if (race.isDone() && resultLines == null && !inStandings) {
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
        if (joining != null) {
            finishJoining();
            return;
        }
        if (race == null || !race.isInitialized() || work != null || race.isDone()) {
            return;
        }
        if (race.isPaused()) {
            resume();
        } else if (page == null) {
            race.setPaused(true);
            if (online.game() != null) {
                online.showPause(this::resume);
            } else {
                showPause();
            }
        }
    }

    /** Does what the escape key is for. */
    public void escape() {
        if (joining != null) {
            showFriends();
        } else {
            togglePause();
        }
    }

    /** Lets go of everything that several players hold. */
    public void releaseAll() {
        if (party != null) {
            party.clear();
        }
    }

    /** @return whether every player has the own keys and buttons now, so that they must not move in the menu */
    public boolean isJoining() {
        return joining != null;
    }

    /** Opens the menu with the player's own button, and closes it unless the menu uses that for a choice. */
    public void pause() {
        // With several players the key may be one that somebody drives with.
        boolean isTaken = party != null && party.needsKeyOf(KartAction.PAUSE);
        if (race != null && !isTaken && (!race.isPaused() || KartAction.canEndPause(controls.bindings()))) {
            togglePause();
        }
    }

    private void resume() {
        if (party != null) {
            given.addAll(party.missing());
        }
        close();
        // The options may have been open.
        records.save();
        getApplication().getInputManager().setCursorVisible(false);
        race.setPaused(false);
    }

    // ------------------------------------------------------------------ pages

    private void close() {
        joining = null;
        shownMissing = null;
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
    void open(UiElement next, Runnable back, UiElement chosen) {
        InputManager input = getApplication().getInputManager();
        if (page == null && input.isNavigationEventsEnabled()) {
            // A stick or button that is held to drive would keep moving the choice.
            input.setNavigationEventsEnabled(false);
            input.setNavigationEventsEnabled(true);
            isStickInUse = race != null;
        }
        close();
        page = next;
        pageAge = 0f;
        isPageNew = true;
        isCareful = race != null;
        ui.getScreen().add(next);
        ui.getInput().addModal(next, back);
        if (chosen != null) {
            ui.getInput().setFocus(chosen, true);
        }
        input.setCursorVisible(pointing);
    }

    /**
     * A stick that still steers when a menu opens must come back to the middle before it moves the choice.
     *
     * @param isFree whether the stick is in the middle now
     * @return whether the menu should not listen to it
     */
    public boolean isSteering(boolean isFree) {
        isStickInUse &= !isFree;
        return isStickInUse;
    }

    /**
     * Shows the mouse pointer in the menus only to those who use it.
     *
     * @param pointing true after the mouse moved, false after a key or a button of a gamepad
     */
    public void setPointing(boolean pointing) {
        this.pointing = pointing;
        if (page != null && isInitialized()) {
            getApplication().getInputManager().setCursorVisible(pointing);
        }
    }

    static UiElement page(String style) {
        return new UiElement().addClass("page", style);
    }

    static UiElement panel() {
        return new UiElement().addClass("panel");
    }

    static UiElement row(UiElement... parts) {
        return new UiElement().addClass("row").add(parts);
    }

    static Label label(String text, String... styles) {
        Label label = new Label(text);
        label.addClass(styles);
        return label;
    }

    Button button(String text, Runnable action) {
        Button button = new Button(text);
        button.onClick(event -> {
            if (pageAge > SAFE_TIME || !isCareful) {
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
        instead = false;
        cup = null;
        backToMenu(party == null ? this::showTitle : this::showKinds);
    }

    /** Leaves the race and brings back the scene behind the menus. */
    void backToMenu(Runnable next) {
        loading(() -> {
            leaveRace();
            // The old race is only gone in the next frame.
            work = () -> {
                backdrop = new Backdrop(getApplication(), load(tracks.get(0)), records.picture());
                if (music != null) {
                    music.play();
                }
                next.run();
                isCareful = true;
            };
            workDelay = 2;
        });
    }

    PlayerControls<KartAction> controls() {
        return controls;
    }

    Driver driver() {
        return driver;
    }

    String track() {
        return track;
    }

    void setTrack(String chosen) {
        track = chosen;
    }

    /** @return how good the rivals are */
    float skill() {
        return SKILLS[level];
    }

    static String levelName(float skill) {
        int best = 0;
        for (int i = 1; i < SKILLS.length; i++) {
            best = Math.abs(SKILLS[i] - skill) < Math.abs(SKILLS[best] - skill) ? i : best;
        }
        return LEVELS[best];
    }

    /** Shows a driver behind the page. */
    void showDriver(Driver shown) {
        backdrop.showDriver(shown);
    }

    void focus(UiElement element) {
        ui.getInput().setFocus(element, !pointing);
    }

    Track load(String name) {
        return (Track) getApplication().getAssetManager().loadAsset("Tracks/" + name + ".track");
    }

    void showTitle() {
        endParty();
        backdrop.showRace();
        Button go = button("Cups", () -> chooseDriver(RaceSetup.Mode.CUP));
        go.addClass("primary");
        UiElement choices = new UiElement().addClass("choices").add(go,
                button("Single race", () -> chooseDriver(RaceSetup.Mode.RACE)),
                button("Special races", this::showSpecial),
                button("Time trial", () -> chooseDriver(RaceSetup.Mode.TIME_TRIAL)),
                button("Play online", () -> playOnline(false)),
                button("Play with friends", this::showFriends),
                row(button("Controls", () -> showControls(this::showTitle)),
                        button("Options", () -> showOptions(this::showTitle)),
                        button("Quit", () -> getApplication().stop())).addClass("less"));
        UiElement logo = new UiElement().add(label("Canopy", "logo"), label("Kart", "logo", "second"));
        UiElement page = page("title-page").add(logo, choices);
        if (records.isOn("large")) {
            // The name of the game needs no help, but the choices need its place.
            page.addClass("large");
        }
        open(page, null, go);
    }

    /** Races with rules of their own. */
    private void showSpecial() {
        backdrop.showRace();
        Button heist = special("Mango Heist", RaceSetup.Mode.HEIST);
        UiElement list = new UiElement().addClass("special").add(heist,
                label("Two teams and one golden mango. Bring it over the line, or steal it by touching whoever has it.",
                        "wrap"),
                special("Meddler", RaceSetup.Mode.MEDDLER),
                label("In each lap the last driver gets three cards, and the one they play changes the race for everybody.",
                        "wrap"));
        open(page("choice").add(label("Special races", "heading"), panel().add(list, row(button("Back", this::showTitle)))
                .css("margin: 14px 0 0 0; align-self: start")), this::showTitle, heist);
    }

    private void endParty() {
        if (party != null) {
            party.dispose();
            party = null;
        }
    }

    // ------------------------------------------------------------------ several players at this computer

    /** Friends sit here, or somewhere else. */
    private void showFriends() {
        endParty();
        backdrop.showRace();
        Button here = button("Split screen", this::showJoin);
        here.addClass("primary");
        Button away = button("Online", () -> playOnline(true));
        away.addClass("primary");
        UiElement list = new UiElement().addClass("special").add(here,
                label("Two to four players at this computer. Each has a gamepad, or a half of the keyboard.", "wrap"),
                away, label("One of you hosts, and the others join from a list or with a code.", "wrap"));
        open(page("choice").add(label("Play with friends", "heading"), panel().add(list, row(button("Back", this::showTitle)))
                .css("margin: 14px 0 0 0; align-self: start")), this::showTitle, here);
    }

    /** Everybody joins with the gas and looks for a driver, all at the same time. */
    private void showJoin() {
        if (party == null) {
            party = new Party(getApplication().getInputManager(), controls.bindings());
        }
        party.settle();
        backdrop.showRace();
        UiElement seats = new UiElement().addClass("seats");
        Button next = button("Next", this::finishJoining);
        next.addClass("primary");
        Label problem = label("", "small");
        UiElement content = page("choice").add(label("Who plays?", "heading"), seats.css("margin: 14px 0 0 0"),
                panel().css("margin: 14px 0 0 0; align-self: start").add(
                        label("Steer to choose, brake to leave, Start or Enter to go on.", "small"),
                        row(button("Back", this::showFriends), next, problem)));
        open(content, this::showFriends, null);
        Runnable fill = () -> {
            seats.detachAllChildren();
            shownKeys = joinKeys();
            for (int i = 0; i < SplitScreen.MOST; i++) {
                seats.add(seat(i));
            }
            boolean isEnough = party.members().size() > 1;
            next.setEnabled(isEnough);
            problem.setText(isEnough ? "" : "At least two players");
        };
        fill.run();
        joining = fill;
    }

    private UiElement seat(int number) {
        UiElement seat = panel().addClass("seat");
        if (number >= party.members().size()) {
            return seat.addClass("free").add(label("Player " + (number + 1), "ability"), label(joinKeys()));
        }
        Party.Member member = party.members().get(number);
        UiElement portrait = new UiElement().addClass("portrait");
        portrait.css("background-image: \"Interface/Drivers/" + member.driver.name() + ".jpg\"");
        return seat.add(label("Player " + (number + 1), "ability"), portrait, label(member.driver.label.split(" ")[0]),
                label(member.driver.ability.label, "small"), label(member.device), keysOf(member));
    }

    /** @return what somebody presses who wants to play, too */
    private String joinKeys() {
        Set<String> keys = new LinkedHashSet<>();
        for (Party.Member member : party.all()) {
            if (member.driver == null) {
                keys.add(member.controls.nameOf(KartAction.ACCELERATE, "gas"));
            }
        }
        return keys.isEmpty() ? "Plug in a gamepad" : "Press " + String.join(" or ", keys);
    }

    /** What nobody can guess who only knows how to steer. */
    private UiElement keysOf(Party.Member member) {
        UiElement keys = new UiElement().addClass("keys");
        for (KartAction action : List.of(KartAction.DRIFT, KartAction.ITEM, KartAction.ABILITY, KartAction.LOOK_BACK)) {
            String name = action == KartAction.DRIFT ? "Drift" : action == KartAction.ITEM ? "Item"
                    : action == KartAction.ABILITY ? "Ability" : "Look back";
            keys.add(new UiElement().addClass("key").add(label(name, "small"), label(member.controls.nameOf(action, "–"))));
        }
        return keys;
    }

    /** What each player at this computer presses. */
    private void showKeys(Runnable back) {
        UiElement seats = new UiElement().addClass("seats");
        for (int i = 0; i < party.members().size(); i++) {
            seats.add(seat(i));
        }
        Button done = button("Back", back);
        done.addClass("primary");
        open(page("shade").add(panel().add(label("Controls", "heading"), seats,
                label("Hold drift in a bend: the sparks turn green, gold and pink, and letting go gives a boost.", "small"),
                row(done, button("Change the buttons of gamepads", () -> showControls(() -> showKeys(back)))))), back, done);
    }

    private void updateJoining() {
        boolean isChanged = party.dropMissing();
        boolean isLeaving = false;
        for (Party.Member member : List.copyOf(party.all())) {
            boolean gas = member.controls.take(KartAction.ACCELERATE);
            boolean brake = member.controls.take(KartAction.BRAKE);
            boolean left = member.controls.take(KartAction.STEER_LEFT);
            boolean right = member.controls.take(KartAction.STEER_RIGHT);
            if (member.driver == null) {
                if (gas) {
                    party.join(member, party.members().isEmpty() ? driver : Driver.values()[0]);
                    isChanged = true;
                } else if (brake && member.isGamepad() && party.members().isEmpty()) {
                    isLeaving = true;
                }
            } else if (brake) {
                party.leave(member);
                isChanged = true;
            } else if (left != right) {
                party.change(member, left ? -1 : 1);
                isChanged = true;
            }
        }
        if (isChanged) {
            play(move);
        }
        // Somebody may also have plugged in a gamepad.
        if (isChanged || !joinKeys().equals(shownKeys)) {
            joining.run();
        }
        if (isLeaving) {
            showFriends();
        } else if (party.takeEnter()) {
            finishJoining();
        }
    }

    private void finishJoining() {
        if (party.members().size() > 1) {
            play(select);
            showKinds();
        }
    }

    /** What several players want to race for. */
    private void showKinds() {
        backdrop.showRace();
        Button cupButton = kind("Cups", RaceSetup.Mode.CUP);
        cupButton.addClass("primary");
        UiElement choices = new UiElement().addClass("choices").add(cupButton, kind("Single race", RaceSetup.Mode.RACE),
                kind("Mango Heist", RaceSetup.Mode.HEIST), kind("Meddler", RaceSetup.Mode.MEDDLER),
                row(button("Back", this::showJoin)));
        StringBuilder names = new StringBuilder();
        for (Driver each : party.drivers()) {
            names.append(names.length() == 0 ? "" : ", ").append(firstName(each));
        }
        open(page("choice").add(label("What will it be?", "heading"),
                panel().add(label(names.toString(), "small"), choices).css("margin: 14px 0 0 0; align-self: start")), this::showJoin, cupButton);
    }

    private Button kind(String name, RaceSetup.Mode kind) {
        return button(name, () -> {
            mode = kind;
            driver = party.drivers().get(0);
            if (kind == RaceSetup.Mode.CUP) {
                chooseLevel();
            } else {
                chooseTrack();
            }
        });
    }

    private static String firstName(Driver driver) {
        return driver.label.split(" ")[0];
    }

    /** @return the drivers of all players at this computer */
    private List<Driver> drivers() {
        return party == null ? List.of(driver) : party.drivers();
    }

    /** @return the page before the one for the track */
    private Runnable beforeTrack() {
        return party == null ? () -> chooseDriver(mode) : this::showKinds;
    }

    private Button special(String name, RaceSetup.Mode kind) {
        Button button = button(name, () -> chooseDriver(kind));
        button.addClass("primary");
        return button;
    }

    void showOptions(Runnable back) {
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
        picture.option(Quality.LOW, "Fast").option(Quality.MEDIUM, "Good").option(Quality.HIGH, "Best")
                .option(Quality.ULTRA, "Ultra");
        // Another level starts without the changes to the one before.
        picture.onChange(value -> setPicture(new PictureSettings(value)));
        picture.addClass("segmented");
        Runnable done = () -> {
            records.save();
            back.run();
        };
        UiElement content = panel().add(label("Options", "heading"),
                new UiElement().addClass("setting").add(label("Music"), musicVolume),
                new UiElement().addClass("setting").add(label("Sounds"), effectVolume),
                new UiElement().addClass("setting").add(label("Picture"), picture),
                help("High contrast", "contrast"), help("Large texts", "large"), help("Less motion", "calm"));
        if (getApplication() instanceof MonkeyKart) {
            Switch whole = new Switch("Full screen", records.isOn("full"));
            whole.onChange(on -> {
                records.setOn("full", on);
                play(select);
                ((MonkeyKart) getApplication()).setFullScreen(on);
            });
            whole.on(EventType.FOCUS, event -> play(move));
            content.add(whole);
        }
        UiElement buttons = row(button("Back", done));
        if (WorldGraph.isSupported(getApplication().getRenderer())) {
            buttons.add(button("Picture in detail", () -> showPicture(back)));
        }
        content.add(buttons);
        open(page("shade").add(content), done, musicVolume);
    }

    private void setPicture(PictureSettings picture) {
        records.setPicture(picture);
        if (race != null) {
            race.updatePicture();
        }
        if (backdrop != null) {
            backdrop.setPicture(picture);
        }
    }

    /** Every step on the way to the picture. @param back what to do after the options */
    private void showPicture(Runnable back) {
        PictureTable table = new PictureTable(getApplication().getRenderer(), records.picture(), this::setPicture);
        table.onMove(() -> play(move));
        Runnable done = () -> {
            records.save();
            showOptions(back);
        };
        Button close = button("Back", done);
        close.addClass("primary");
        UiElement content = panel().add(label("Picture in detail", "heading"), table, row(close, button("Reset all", table::reset)));
        open(page("shade").add(content), done, table.first());
    }

    /** What the keys and the buttons of a gamepad do in a race. */
    void showControls(Runnable back) {
        ControlsTable<KartAction> table = new ControlsTable<>(getApplication().getInputManager(), controls,
                "Choose a key or button to change it. Escape and Start always open the menu.", () -> {
                    controls.bindings().write(records::setText);
                    records.save();
                    play(select);
                });
        table.onMove(() -> play(move));
        Button done = button("Back", back);
        done.addClass("primary");
        UiElement content = panel().add(label("Controls", "heading"), table,
                label("Drift in a bend: the sparks turn green, gold and pink, and letting go gives a boost.", "small"),
                label("Drifts, mangoes, jumps and close calls fill the lantern, which powers your ability.", "small"),
                label("In split screen, each half of the keyboard has its own keys. They are shown when you join.", "small"),
                row(done, button("Reset all", table::reset)));
        open(page("shade").add(content), back, done);
    }

    private Switch help(String text, String setting) {
        Switch help = new Switch(text, records.isOn(setting));
        help.onChange(on -> {
            records.setOn(setting, on);
            applyHelp();
            play(select);
        });
        help.on(EventType.FOCUS, event -> play(move));
        return help;
    }

    // ---------------------------------------------------------------- choices

    /** @param friends whether the player wants to choose with whom */
    private void playOnline(boolean friends) {
        withFriends = friends;
        chooseOnlineDriver();
    }

    void chooseOnlineDriver() {
        goesOnline = true;
        chooseDriver();
    }

    private void chooseDriver(RaceSetup.Mode wanted) {
        mode = wanted;
        goesOnline = false;
        chooseDriver();
    }

    private void chooseDriver() {
        UiElement grid = new UiElement().addClass("drivers").css("display: grid");
        Label name = label("", "heading");
        Label ability = label("", "ability");
        Label words = label("", "wrap");
        words.css("width: 340sp; height: 74sp");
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
            if (goesOnline && withFriends) {
                online.showEntrance();
            } else if (goesOnline) {
                online.startQuick();
            } else if (mode == RaceSetup.Mode.CUP) {
                chooseLevel();
            } else {
                chooseTrack();
            }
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
                stat("Handling", handling), stat("Weight", weight), ability, words);
        boolean isQuick = goesOnline && !withFriends;
        if (isQuick) {
            facts.add(label("Players you meet online, and the public servers that find them, see your internet address.",
                    "small", "wrap").css("width: 340sp"));
        }
        boolean isSpecial = mode == RaceSetup.Mode.HEIST || mode == RaceSetup.Mode.MEDDLER;
        Runnable back = isSpecial && !goesOnline ? this::showSpecial : this::showTitle;
        facts.add(row(button("Back", back),
                button(isQuick ? "Find a race" : "Next", next).addClass("primary")));
        UiElement content = page("choice").add(label("Choose your driver", "heading"), row(grid, facts).css(
                "gap: 22px; align-items: start; margin: 14px 0 0 0"));
        open(content, back, null);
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

    /** @return the buttons for how good the rivals are */
    UiElement levels(Runnable changed) {
        return segments(List.of(LEVELS), level, number -> {
            level = number;
            records.setNumber("level", level);
            changed.run();
        });
    }

    /** @return buttons in a row, one of which is chosen */
    UiElement segments(List<String> names, int chosen, IntConsumer choose) {
        UiElement segments = new UiElement().addClass("segments");
        List<Button> buttons = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            int number = i;
            Button button = button(names.get(i), () -> {
                for (int k = 0; k < buttons.size(); k++) {
                    buttons.get(k).setState("checked", k == number);
                }
                choose.accept(number);
            });
            button.setState("checked", i == chosen);
            buttons.add(button);
            segments.add(button);
        }
        return segments;
    }

    /** Lets several players choose whether they play a heist with or against each other. */
    private UiElement teams() {
        UiElement choice = new UiElement().addClass("segments");
        Label who = label("", "small");
        List<Button> buttons = new ArrayList<>();
        Runnable show = () -> {
            buttons.get(0).setState("checked", together);
            buttons.get(1).setState("checked", !together);
            List<Driver> all = drivers();
            StringBuilder[] names = {new StringBuilder(), new StringBuilder()};
            for (int i = 0; i < all.size(); i++) {
                StringBuilder side = names[together ? 0 : i % 2];
                side.append(side.length() == 0 ? "" : " and ").append(firstName(all.get(i)));
            }
            who.setText(names[0] + " against " + (together ? "the computer" : names[1]));
        };
        for (boolean each : new boolean[]{true, false}) {
            Button button = button(each ? "One team" : "Two teams", () -> {
                together = each;
                show.run();
            });
            buttons.add(button);
            choice.add(button);
        }
        show.run();
        return new UiElement().css("gap: 6px").add(choice, who);
    }

    private static String placeText(int place) {
        switch (place) {
            case 1:
                return "1st place";
            case 2:
                return "2nd place";
            case 3:
                return "3rd place";
            default:
                return place + "th place";
        }
    }

    /** The page before a cup. */
    private void chooseLevel() {
        backdrop.showDriver(driver);
        UiElement list = new UiElement().css("gap: 4px");
        List<Label> names = new ArrayList<>();
        for (int i = 0; i < CUP_TRACKS; i++) {
            names.add(label("", "name"));
            list.add(new UiElement().addClass("line").add(label(i + 1 + ".", "rank"), names.get(i)));
        }
        Label best = new Label("");
        Runnable look = () -> {
            int place = records.cupPlace(CUPS.get(chosenCup), level);
            best.setText(place == 0 ? "not driven yet" : placeText(place));
            for (int i = 0; i < CUP_TRACKS; i++) {
                names.get(i).setText(load(cupTracks().get(i)).definition().name);
            }
        };
        look.run();
        Runnable back = beforeTrack();
        Button go = button("Go!", () -> {
            records.save();
            startCup();
        });
        go.addClass("primary");
        Label words = label("Four races against the same " + (party == null ? "seven " : "") + "rivals. The winner of a race gets 10 points, the last one 1.",
                "wrap");
        UiElement cups = new UiElement().addClass("segments");
        List<Button> cupButtons = new ArrayList<>();
        for (int i = 0; i < CUPS.size(); i++) {
            int number = i;
            Button button = button(CUPS.get(i), () -> {
                chosenCup = number;
                for (int k = 0; k < cupButtons.size(); k++) {
                    cupButtons.get(k).setState("checked", k == number);
                }
                look.run();
            });
            button.setState("checked", i == chosenCup);
            cupButtons.add(button);
            cups.add(button);
        }
        UiElement facts = panel().addClass("narrow").add(cups, words, list,
                new UiElement().addClass("record").add(label("Best result", "small"), best), levels(look),
                row(button("Back", back), go));
        open(page("choice").add(label("Choose a cup", "heading"), facts.css("margin: 14px 0 0 0; align-self: start")), back, go);
    }

    /** @return the tracks of the chosen cup */
    private List<String> cupTracks() {
        return tracks.subList(chosenCup * CUP_TRACKS, (chosenCup + 1) * CUP_TRACKS);
    }

    private void startCup() {
        cupLevel = level;
        cup = new Cup(CUPS.get(chosenCup), cupTracks(), drivers(), SKILLS[level], System.nanoTime());
        start(cup.nextRace(System.nanoTime()));
    }

    private void chooseTrack() {
        backdrop.showDriver(driver);
        Label idea = label("", "wrap");
        idea.css("width: 380sp; height: 54sp");
        Label name = label("", "heading");
        Label trial = new Label("");
        Label lap = new Label("");
        TrackMap map = new TrackMap();
        UiElement list = new UiElement().addClass("tracks");
        List<Button> buttons = new ArrayList<>();
        // Whether the focus is beside the tracks, on what comes next.
        boolean[] beside = {false};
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
            trial.setText(best == null ? "none yet"
                    : RaceDisplay.formatTime(best.time) + " by " + best.driver.label);
            float bestLap = records.bestLap(chosen, loaded);
            lap.setText(bestLap > 0f ? RaceDisplay.formatTime(bestLap) : "none yet");
        };
        // What a click on a track leads to.
        Button[] after = new Button[1];
        for (String each : tracks) {
            Button button = new Button(load(each).definition().name);
            button.on(EventType.POINTER_ENTER, event -> beside[0] = false);
            button.on(EventType.FOCUS, event -> {
                if (beside[0] && !each.equals(track)) {
                    // The way back leads to the chosen track, not to the nearest one.
                    ui.getInput().setFocus(buttons.get(tracks.indexOf(track)), true);
                    return;
                }
                beside[0] = false;
                play(move);
                look.accept(each);
            });
            button.onClick(event -> {
                play(select);
                look.accept(each);
                ui.getInput().setFocus(after[0], !pointing);
            });
            buttons.add(button);
            list.add(button);
        }
        UiElement facts = panel().add(name, idea, map.css("align-self: center"));
        if (mode == RaceSetup.Mode.RACE || mode == RaceSetup.Mode.TIME_TRIAL) {
            facts.add(new UiElement().addClass("record").add(label("Best trial", "small"), trial),
                    new UiElement().addClass("record").add(label("Best lap", "small"), lap));
        }
        Consumer<Spatial> leaveTracks = next -> ((UiElement) next).on(EventType.FOCUS, event -> beside[0] = true);
        if (mode != RaceSetup.Mode.TIME_TRIAL) {
            UiElement levels = levels(() -> ui.getInput().setFocus(after[0], !pointing));
            levels.getChildren().forEach(leaveTracks);
            facts.add(levels);
        }
        if (mode == RaceSetup.Mode.HEIST && party != null) {
            UiElement teams = teams();
            ((UiElement) teams.getChild(0)).getChildren().forEach(leaveTracks);
            facts.add(teams);
        }
        Runnable back = beforeTrack();
        Button go = button("Go!", this::begin);
        go.addClass("primary");
        after[0] = go;
        Button leave = button("Back", back);
        List.of(leave, go).forEach(leaveTracks);
        facts.add(row(leave, go));
        UiElement content = page("choice").add(
                label(mode == RaceSetup.Mode.RACE ? "Choose a track" : mode == RaceSetup.Mode.HEIST ? "Mango Heist"
                        : mode == RaceSetup.Mode.MEDDLER ? "Meddler"
                        : "Time trial", "heading"),
                row(list, facts).css("gap: 22px; align-items: start; margin: 14px 0 0 0"));
        open(content, back, null);
        look.accept(track);
        ui.getInput().setFocus(buttons.get(tracks.indexOf(track)), true);
    }

    // ------------------------------------------------------------------- race

    private void begin() {
        records.save();
        start(mode == RaceSetup.Mode.TIME_TRIAL ? RaceSetup.timeTrial(track, driver)
                : RaceSetup.forPlayers(mode, track, drivers(), SKILLS[level], System.nanoTime()).inOneTeam(together));
    }

    private void start(RaceSetup setup) {
        start(() -> new RaceState(setup, records, party == null ? List.of(controls) : party.controls()));
    }

    /** @param next makes the race after the words that it is loading are visible, or gives null if it is over */
    void start(Supplier<RaceState> next) {
        loading(() -> {
            if (music != null) {
                music.stop();
            }
            if (backdrop != null) {
                backdrop.dispose();
                backdrop = null;
            }
            leaveRace();
            race = next.get();
            given.clear();
            if (race == null) {
                // It has ended already.
                return;
            }
            getStateManager().attach(race);
            // The race takes its time to load during the next frame, behind this page.
            work = () -> {
                close();
                getApplication().getInputManager().setCursorVisible(false);
                race.takeHeld();
            };
            workDelay = 2;
        });
    }

    /** A race for somebody who has found nobody online. */
    void raceComputer(RaceSetup.Mode wanted) {
        String any = tracks.get((int) (Math.random() * tracks.size()));
        start(RaceSetup.forPlayer(wanted, any, driver, SKILLS[level], System.nanoTime()));
        instead = true;
    }

    private void leaveRace() {
        resultLines = null;
        shownResults = null;
        inStandings = false;
        if (race != null) {
            getStateManager().detach(race);
            race = null;
        }
    }

    private void again() {
        RaceSetup setup = race.setup();
        start(setup.mode == RaceSetup.Mode.TIME_TRIAL ? setup
                : RaceSetup.forPlayers(setup.mode, setup.track, setup.drivers.subList(0, setup.players), setup.difficulty, System.nanoTime())
                        .inOneTeam(setup.together));
    }

    private void showPause() {
        Button go = button("Continue", this::resume);
        go.addClass("primary");
        UiElement content = panel().add(label("Pause", "heading"));
        List<Party.Member> missing = party == null ? List.of() : party.missing();
        for (Party.Member member : missing) {
            content.add(label("The gamepad of " + firstName(member.driver) + " is gone.", "small"));
        }
        if (!missing.isEmpty()) {
            content.add(label("Plug it in again, or another one.", "small"));
        }
        content.add(go);
        if (cup == null) {
            // In a cup every race counts.
            content.add(button("Start again", this::again));
        }
        content.add(button("Controls", party == null ? () -> showControls(this::showPause) : () -> showKeys(this::showPause)),
                button("Options", () -> showOptions(this::showPause)),
                button(cup == null ? "Leave" : "Give up the cup", this::showTitleSoon));
        open(page("shade").add(content), this::resume, go);
        shownMissing = missing;
    }

    private void showResults() {
        resultLines = new UiElement().css("gap: 3px");
        Button again = cup == null ? button("Once more", this::again) : button("Next", this::finishCupRace);
        again.addClass("primary");
        boolean isOnline = race.setup().online;
        List<UiElement> after = isOnline ? online.afterRace() : List.of(again);
        String title = "Results";
        if (race.setup().mode == RaceSetup.Mode.TIME_TRIAL) {
            title = race.isNewRecord() ? "New record!" : "Time trial";
        } else if (race.race().heist() != null) {
            int winner = race.race().heist().winner();
            title = party != null ? teamName(winner) + " won!" : isOurs(winner) ? "Your team won!" : "The rivals won";
        } else {
            for (Kart kart : race.players()) {
                if (kart.finishPlace == 1) {
                    title = (party == null ? "You" : firstName(race.view().driver(kart))) + " won!";
                }
            }
        }
        UiElement buttons = row(after.toArray(new UiElement[0])).css("margin: 10px 0 0 0");
        if (instead) {
            Button search = button("Play online again", () -> {
                instead = false;
                backToMenu(online::startQuick);
            });
            search.addClass("primary");
            again.removeClass("primary");
            buttons.add(search);
            after = List.of(search);
        }
        if (cup == null && !isOnline) {
            buttons.add(button("Menu", this::showTitleSoon));
        }
        UiElement content = panel().add(label(title, "heading"), resultLines, buttons);
        // The next race of a quick match comes by itself, so a hasty press should not end it.
        open(page("shade").add(content), null, online.isQuick() ? null : after.get(0));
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
        Heist heist = race.race().heist();
        if (heist != null) {
            int team = Heist.teamOf(player);
            fillTeam(heist, team, party == null ? "Your team" : teamName(team));
            fillTeam(heist, 1 - team, party == null ? "Rivals" : teamName(1 - team));
            if (heist.points(0) == heist.points(1)) {
                resultLines.add(label("Even on points. " + (party != null ? teamName(heist.winner())
                        : isOurs(heist.winner()) ? "You" : "They") + " had it or came closest at the end.", "small"));
            }
            return;
        }
        for (Kart kart : race.race().standings()) {
            String time = kart.finished ? RaceDisplay.formatTime(kart.finishTime) : "...";
            line(kart.rank + ".", race.nameOf(kart),
                    cup == null ? time : time + "   +" + Cup.pointsFor(kart.rank), race.players().contains(kart));
        }
    }

    /** Whoever is still driving gets the points for the present place. */
    private void finishCupRace() {
        List<Driver> order = new ArrayList<>();
        for (Kart kart : race.race().standings()) {
            order.add(race.view().driver(kart));
        }
        cup.finishRace(order);
        showStandings();
    }

    /** The points of a cup after a race. */
    private void showStandings() {
        resultLines = new UiElement().css("gap: 3px");
        shownResults = null;
        List<Driver> standings = cup.standings();
        for (int i = 0; i < standings.size(); i++) {
            Driver each = standings.get(i);
            line(i + 1 + ".", each.label, "+" + cup.lastPoints(each) + "   " + cup.points(each), cup.players().contains(each));
        }
        Button next = cup.isOver() ? button("To the podium", this::showPodiumSoon)
                : button("Next race", () -> start(cup.nextRace(System.nanoTime())));
        next.addClass("primary");
        UiElement content = panel().add(label("After race " + cup.racesDone() + " of " + cup.tracks.size(), "heading"),
                resultLines);
        if (!cup.isOver()) {
            content.add(label("Next: " + load(cup.tracks.get(cup.racesDone())).definition().name, "small"));
        }
        content.add(row(next).css("margin: 10px 0 0 0"));
        // Nothing fills these lines in later.
        resultLines = null;
        inStandings = true;
        open(page("shade").add(content), null, next);
    }

    private void showPodiumSoon() {
        Cup done = cup;
        cup = null;
        loading(() -> {
            leaveRace();
            work = () -> {
                backdrop = new Backdrop(getApplication(), load(done.tracks.get(0)), records.picture());
                if (music != null) {
                    music.play();
                }
                showPodium(done);
            };
            workDelay = 2;
        });
    }

    private void showPodium(Cup done) {
        List<Driver> standings = done.standings();
        backdrop.showPodium(standings);
        play(fanfare);
        play(applause);
        Driver first = Collections.min(done.players(), Comparator.comparing(done::placeOf));
        int place = done.placeOf(first);
        boolean isBest = records.offerCupPlace(done.name, cupLevel, place);
        records.save();
        UiElement lines = new UiElement().css("gap: 3px");
        for (int i = 0; i < 3; i++) {
            Driver each = standings.get(i);
            lines.add(resultLine(i + 1 + ".", each.label, Integer.toString(done.points(each)),
                    done.players().contains(each)));
        }
        for (Driver each : standings.subList(3, standings.size())) {
            if (done.players().contains(each)) {
                lines.add(resultLine(done.placeOf(each) + ".", each.label, Integer.toString(done.points(each)), true));
            }
        }
        Button again = button("Once more", () -> {
            driver = done.players().get(0);
            level = cupLevel;
            startCup();
        });
        again.addClass("primary");
        UiElement facts = panel().addClass("narrow").add(lines);
        if (isBest) {
            facts.add(label("Your best result on this level", "ability"));
        }
        facts.add(row(again, button("Menu", party == null ? this::showTitle : this::showKinds)).css("margin: 10px 0 0 0"));
        String title = place == 1 ? (party == null ? "You" : firstName(first)) + " won the " + done.name + "!"
                : (party == null ? "" : firstName(first) + ": ") + placeText(place) + " in the " + done.name;
        open(page("choice").add(label(title, "heading"), facts.css("margin: 14px 0 0 0; align-self: start")),
                party == null ? this::showTitle : this::showKinds, again);
    }

    private boolean isOurs(int team) {
        return team == Heist.teamOf(race.player());
    }

    /** @return the names of the players in a team, for several at this computer */
    private String teamName(int team) {
        StringBuilder names = new StringBuilder();
        for (Kart kart : race.players()) {
            if (Heist.teamOf(kart) == team) {
                names.append(names.length() == 0 ? "" : " and ").append(firstName(race.view().driver(kart)));
            }
        }
        return names.length() == 0 ? "The computer" : "Team " + names;
    }

    /** Shows the points of a team and who has made them. */
    private void fillTeam(Heist heist, int team, String name) {
        UiElement head = resultLine("", name, heist.points(team) + (heist.points(team) == 1 ? " point" : " points"), false);
        resultLines.add(head.addClass(isOurs(team) ? "ours" : "theirs"));
        for (Kart kart : race.race().standings()) {
            if (Heist.teamOf(kart) == team) {
                int count = heist.deliveries(kart);
                line("", race.nameOf(kart), count == 0 ? "" : count == 1 ? "1 mango" : count + " mangoes",
                        race.players().contains(kart));
            }
        }
    }

    private void line(String rank, String name, String time, boolean highlighted) {
        resultLines.add(resultLine(rank, name, time, highlighted));
    }

    private static UiElement resultLine(String rank, String name, String time, boolean highlighted) {
        UiElement line = new UiElement().addClass("line").add(label(rank, "rank"), label(name, "name"), label(time));
        if (highlighted) {
            line.addClass("player");
        }
        return line;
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
            case "cup":
            case "mandrill":
                chosenCup = name.equals("cup") ? 0 : 1;
                mode = RaceSetup.Mode.CUP;
                chooseLevel();
                break;
            case "standings":
                cup = captureCup();
                showStandings();
                break;
            case "podium":
                showPodium(captureCup());
                break;
            case "options":
                showOptions(this::showTitle);
                break;
            case "friends":
                showFriends();
                break;
            case "join":
            case "kinds":
                showJoin();
                party.join(party.all().get(0), Driver.values()[0]);
                party.join(party.all().get(1), Driver.values()[3]);
                joining.run();
                if (name.equals("kinds")) {
                    showKinds();
                }
                break;
            case "keys":
                showForCapture("join");
                showKeys(this::showTitle);
                break;
            case "teams":
                showForCapture("join");
                mode = RaceSetup.Mode.HEIST;
                chooseTrack();
                break;
            case "special":
                showSpecial();
                break;
            case "picture":
                showPicture(this::showTitle);
                break;
            case "controls":
                showControls(this::showTitle);
                break;
            case "pause":
                togglePause();
                break;
            default:
                break;
        }
    }

    /** @return a cup after four races, for pictures */
    private Cup captureCup() {
        Cup made = new Cup(CUPS.get(chosenCup), cupTracks(), List.of(driver), 0.6f, 5L);
        for (int i = 0; i < CUP_TRACKS; i++) {
            List<Driver> order = made.standings();
            Collections.rotate(order.subList(0, 4), i);
            made.finishRace(order);
        }
        return made;
    }

    /** @return whether nothing is loading */
    boolean isReady() {
        return isInitialized() && work == null;
    }
}
