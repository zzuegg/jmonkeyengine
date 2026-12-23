package org.jmonkeyengine.games.jaime;

import com.jme3.app.Application;
import com.jme3.app.state.BaseAppState;
import com.jme3.input.InputManager;
import com.jme3.input.JoystickButton;
import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.math.FastMath;
import com.jme3.ui.UiElement;
import com.jme3.ui.style.Styles;
import com.jme3.ui.widget.Label;
import java.util.List;
import java.util.function.Consumer;
import org.jmonkeyengine.games.jaime.input.Controls;
import org.jmonkeyengine.games.jaime.save.Options;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.save.Storage;
import org.jmonkeyengine.games.jaime.ui.GameUi;
import org.jmonkeyengine.games.jaime.ui.Menus;
import org.jmonkeyengine.games.jaime.worlds.World;

/**
 * Leads through the game: title, saved games, worlds and pause. Needs a {@link GameUi} that was attached before.
 * Levels are loaded behind a dark screen with their name on it.
 */
public final class GameFlow extends BaseAppState {

    private static final float FADE = .35f;
    private static final float NAME_TIME = 1.6f;
    /** The user interface has 100. */
    private static final int BEFORE_MENUS = 200;

    private final Storage storage;
    private final String testLevel;
    private final Consumer<Options> display;
    private final Controls controls = new Controls();
    private final StartButton startButton = new StartButton();
    private final UiElement cover = new UiElement().id("cover");
    private final Label coverTitle = new Label("");
    private final Label coverMotto = new Label("");
    private Options options;
    private List<World> worlds;
    private Menus menus;
    private InputManager input;
    private GameState state;
    private String level;
    private Progress progress;
    private int slot = -1;
    private int savedLanterns;
    private boolean titleShown;
    private boolean paused;

    private float darkness = 1;
    private float darkTime;
    private float darkLength;
    private Runnable next;
    private boolean loading;

    /**
     * @param storage keeps the saved games
     * @param testLevel a level to start in at once and without saving, or null for the title
     * @param display changes the window when options for it were changed
     */
    public GameFlow(Storage storage, String testLevel, Consumer<Options> display) {
        this.storage = storage;
        this.testLevel = testLevel;
        this.display = display;
        options = storage.loadOptions();
    }

    @Override
    protected void initialize(Application app) {
        input = app.getInputManager();
        worlds = World.available(app.getAssetManager());
        GameUi ui = getState(GameUi.class, true);
        menus = new Menus(ui, this, controls);
        cover.add(coverTitle.addClass("big"), coverMotto.addClass("small"));
        ui.getScreen().add(cover);
        if (testLevel != null) {
            progress = Progress.withAllAbilities();
            enter(testLevel, "", "");
        } else {
            showTitle();
        }
    }

    @Override
    protected void onEnable() {
        if (input != null) {
            input.addRawInputListener(controls);
            input.addRawInputListener(startButton, BEFORE_MENUS);
        }
    }

    @Override
    protected void onDisable() {
        if (input != null) {
            input.removeRawInputListener(controls);
            input.removeRawInputListener(startButton);
            input.setCursorVisible(true);
        }
    }

    @Override
    protected void cleanup(Application app) {
        save();
        menus.close();
        cover.removeFromParent();
        if (state != null) {
            getStateManager().detach(state);
        }
    }

    // ------------------------------------------------- what the menus can do

    /** Saves and shows the title. */
    public void title() {
        if (!save()) {
            menus.unsaved();
            return;
        }
        showTitle();
    }

    /** Shows the title without saving. */
    public void showTitle() {
        progress = null;
        slot = -1;
        Progress latest = null;
        for (int i = 0; i < Storage.SLOTS && latest == null; i++) {
            latest = storage.loadProgress(i);
        }
        World behind = latest == null || latest.getLastWorld() == null ? null : World.of(latest.getLastWorld());
        String name = behind == null || !worlds.contains(behind) ? World.MANGO_COVE.getLevel() : behind.getLevel();
        change("", "", 0, () -> {
            titleShown = true;
            replace(GameState.portrait(name), name);
            menus.title();
        });
    }

    /** Goes on with a saved game, or starts a new one. */
    public void play(int chosen) {
        slot = chosen;
        progress = storage.loadProgress(chosen);
        if (progress == null) {
            progress = new Progress();
        }
        savedLanterns = progress.getLanternCount();
        if (progress.getLastWorld() == null || worlds.size() == 1) {
            visit(World.MANGO_COVE);
        } else {
            menus.worlds(progress, () -> {
                progress = null;
                slot = -1;
                menus.title();
            });
        }
    }

    public void visit(World world) {
        progress.setLastWorld(world.getLevel());
        save();
        enter(world.getLevel(), world.getTitle(), world.getMotto());
    }

    private void enter(String name, String title, String motto) {
        change(title, motto, title.isEmpty() ? 0 : NAME_TIME, () -> {
            titleShown = false;
            replace(GameState.play(name, controls, progress), name);
        });
    }

    /** Shows the end of the game. After it the player is back in the harbor, and can look for what is missing. */
    public void ending() {
        save();
        change("", "", 0, () -> {
            titleShown = true;
            replace(GameState.ending(progress), World.LANTERN_HARBOR.getLevel());
            menus.ending(() -> visit(World.LANTERN_HARBOR));
        });
    }

    /** Shows the end of a game that was not played, without saving it. */
    void showEnding(Progress finished) {
        progress = finished;
        slot = -1;
        ending();
    }

    public void pause() {
        if (paused || titleShown || next != null || darkness > 0 || state.getSession() == null) {
            return;
        }
        paused = true;
        save();
        state.setPaused(true);
        menus.pause();
    }

    public void resume() {
        paused = false;
        menus.close();
        controls.reset();
        state.setPaused(false);
    }

    public void returnToCheckpoint() {
        resume();
        state.getSession().returnToCheckpoint();
    }

    public void quit() {
        getApplication().stop();
    }

    /** The sound of a button. */
    public void click() {
        if (state != null && state.getSession() != null) {
            state.getSession().getSounds().play(Sounds.Id.MENU, getApplication().getCamera().getLocation(), .8f, .03f);
        }
    }

    /** Lets the player hear and see a change at once. */
    public void applyOptions() {
        if (state != null) {
            state.setOptions(options);
        }
    }

    /** Applies everything, the window too, and saves it. */
    public void keepOptions() {
        applyOptions();
        storage.save(options);
        display.accept(options);
    }

    public Storage getStorage() {
        return storage;
    }

    public Options getOptions() {
        return options;
    }

    public List<World> getWorlds() {
        return worlds;
    }

    /** The game that is played, or null at the title and in test levels. */
    public Progress getProgress() {
        return slot >= 0 ? progress : null;
    }

    // ------------------------------------------------------------- inside

    /** @return false if there was something to save and it did not work */
    private boolean save() {
        if (slot < 0 || progress == null) {
            return true;
        }
        savedLanterns = progress.getLanternCount();
        return storage.save(slot, progress);
    }

    /** Start closes the pause menu, too. While a menu is open, the user interface keeps such presses for itself. */
    private final class StartButton extends RawInputListenerAdapter {
        @Override
        public void onJoyButtonEvent(JoyButtonEvent evt) {
            if (paused && evt.isPressed() && JoystickButton.BUTTON_XBOX_START.equals(evt.getButton().getLogicalId())) {
                evt.setConsumed();
                getApplication().enqueue(GameFlow.this::resume);
            }
        }
    }

    private void replace(GameState with, String name) {
        if (state != null) {
            getStateManager().detach(state);
        }
        paused = false;
        controls.reset();
        level = name;
        state = with;
        state.setOptions(options);
        getStateManager().attach(state);
    }

    /** Turns the screen dark, does something that may take long, and shows the picture again. */
    private void change(String title, String motto, float length, Runnable action) {
        menus.close();
        coverTitle.setText(title);
        coverMotto.setText(motto);
        darkLength = length;
        next = action;
    }

    @Override
    public void update(float tpf) {
        if (state != null && state.getFestival() != null) {
            menus.tell(state.getFestival());
        }
        fade(Math.min(tpf, .2f));                          // the frame after loading is a long one
        if (input != null) {
            input.setCursorVisible(menus.isOpen() && !controls.isGamepad());
        }
        if (controls.take(Controls.Action.PAUSE)) {
            pause();
        }
        if (menus.isOpen() || next != null || loading) {
            controls.flush();
        } else if (progress != null) {
            progress.addSeconds(tpf);
            World to = state.getSession() == null ? null : state.getSession().getTravel();
            if (to != null && worlds.contains(to)) {
                visit(to);
                return;
            }
            if (state.getSession() != null && state.getSession().isWon() && worlds.contains(World.LANTERN_HARBOR)) {
                ending();
                return;
            }
            if (progress.getLanternCount() != savedLanterns) {
                if (!save()) {
                    state.getHud().hint("The game can't be saved. Is the disk full?");
                }
            }
        }
    }

    private void fade(float tpf) {
        if (next != null) {
            darkness = Math.min(1, darkness + tpf / FADE);
            if (darkness == 1) {
                darkTime += tpf;
                if (darkTime > .06f) {                        // the name was drawn at least once
                    Runnable action = next;
                    next = null;
                    loading = true;
                    darkTime = 0;
                    action.run();
                }
            }
        } else if (loading) {
            // the state starts in the next frame, and the first frames after that prepare the light
            darkTime += state.getSession() == null ? 0 : tpf;
            if (darkTime > Math.max(darkLength, .15f)) {
                loading = false;
                darkTime = 0;
            }
        } else if (darkness > 0) {
            darkness = Math.max(0, darkness - tpf / FADE);
        }
        if (cover.getStyle(Styles.OPACITY) != darkness) {
            cover.set(Styles.OPACITY, FastMath.clamp(darkness, 0, 1));
        }
        cover.setShown(darkness > 0);
    }

    /** The level on the screen. */
    public String getLevel() {
        return level;
    }

    public GameState getGame() {
        return state;
    }

    public Menus getMenus() {
        return menus;
    }
}
