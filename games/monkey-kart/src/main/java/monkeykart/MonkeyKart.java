package monkeykart;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.input.Joystick;
import com.jme3.input.JoystickAxis;
import com.jme3.input.JoystickButton;
import com.jme3.input.KeyInput;
import com.jme3.input.RawInputListenerAdapter;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.input.event.JoyAxisEvent;
import com.jme3.input.event.JoyButtonEvent;
import com.jme3.input.event.KeyInputEvent;
import com.jme3.input.event.MouseMotionEvent;
import com.jme3.input.event.NavigationEvent;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeSystem;
import com.jme3.ui.UiState;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import monkeykart.app.KartAction;
import monkeykart.app.Menus;
import monkeykart.app.RaceSetup;
import monkeykart.app.Records;
import monkeykart.track.TrackLoader;
import org.jmonkeyengine.games.shared.controls.PlayerControls;
import org.jmonkeyengine.games.shared.desktop.GameStart;
import org.jmonkeyengine.games.shared.desktop.SpeedReport;

/** Canopy Kart: monkeys race karts through the jungle. */
public class MonkeyKart extends SimpleApplication implements ActionListener {

    private static final String TITLE = "Canopy Kart";
    private static final String PAUSE = "Game.Pause";
    /** More than that of the user interface, which is 100. */
    private static final int START_PRIORITY = 200;
    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;

    private final RaceSetup first;
    private final Path folder;
    private final PlayerControls<KartAction> controls = new PlayerControls<>(KartAction.class, KartAction.bindings());
    private Menus menus;
    private boolean isPausePressed;
    private boolean isEscapePressed;

    /**
     * @param first a race to begin with, or null for the title
     * @param folder where to keep records and options, or null to forget them
     */
    public MonkeyKart(RaceSetup first, Path folder) {
        super(new AppState[0]);
        this.first = first;
        this.folder = folder;
    }

    public static void main(String[] args) {
        Path folder = recordsFolder();
        GameStart.run(TITLE, folder, () -> play(folder));
    }

    private static void play(Path folder) {
        MonkeyKart game = new MonkeyKart(null, folder);
        AppSettings settings = settings();
        fillScreen(settings, new Records(folder).isOn("full"));
        settings.setResizable(true);
        settings.setVSync(true);
        settings.setUseJoysticks(true);
        // Unknown gamepads and wheels work once the player has chosen their buttons.
        settings.setJoysticksMapper(AppSettings.JOYSTICKS_XBOX_WITH_FALLBACK_MAPPER);
        GameStart.chooseRenderer(settings);
        game.setSettings(settings);
        game.start();
    }

    /** @return where to keep records and options, or null if there is no such place */
    private static Path recordsFolder() {
        try {
            File storage = JmeSystem.getStorageFolder(JmeSystem.StorageFolderType.Internal);
            return storage == null ? null : storage.toPath().resolve("CanopyKart");
        } catch (UnsupportedOperationException e) {
            return null;
        }
    }

    public static AppSettings settings() {
        AppSettings settings = new AppSettings(true);
        settings.setTitle(TITLE);
        settings.setResolution(WIDTH, HEIGHT);
        settings.setGammaCorrection(true);
        return settings;
    }

    private static void fillScreen(AppSettings settings, boolean full) {
        settings.setFullscreen(full);
        // No size means the size of the screen.
        settings.setResolution(full ? -1 : WIDTH, full ? -1 : HEIGHT);
        settings.setWindowSize(settings.getWidth(), settings.getHeight());
    }

    /** Fills the whole screen, or goes back to a window. */
    public void setFullScreen(boolean full) {
        if (context.getSettings().isFullscreen() != full) {
            AppSettings changed = new AppSettings(false);
            changed.copyFrom(context.getSettings());
            fillScreen(changed, full);
            setSettings(changed);
            restart();
        }
    }

    @Override
    public void simpleInitApp() {
        assetManager.registerLoader(TrackLoader.class, "track");
        if (inputManager.hasMapping(INPUT_MAPPING_EXIT)) {
            // Escape opens the pause menu instead.
            inputManager.deleteMapping(INPUT_MAPPING_EXIT);
        }
        UiState ui = new UiState();
        Records records = new Records(folder);
        controls.bindings().read(name -> records.text(name, null));
        if (inputManager.getJoysticks() != null) {
            controls.expect(inputManager.getJoysticks());
        }
        menus = new Menus(ui, records, tracks(), first, controls);
        stateManager.attachAll(ui, menus, new SpeedReport(TITLE, Path.of(System.getProperty("user.home")), this::describePicture));
        inputManager.addMapping(PAUSE, new KeyTrigger(KeyInput.KEY_ESCAPE));
        inputManager.addListener(this, PAUSE);
        // Before the menus, which take all buttons of a gamepad while they are open.
        inputManager.addRawInputListener(controls, START_PRIORITY + 1);
        inputManager.addJoystickConnectionListener(controls);
        inputManager.addRawInputListener(new RawInputListenerAdapter() {
            private float stickX;
            private float stickY;

            @Override
            public void onNavigation(NavigationEvent event) {
                if (menus.isJoining()) {
                    event.setConsumed();
                    return;
                }
                NavigationEvent.Action action = event.getAction();
                boolean isDirection = action == NavigationEvent.Action.LEFT || action == NavigationEvent.Action.RIGHT
                        || action == NavigationEvent.Action.UP || action == NavigationEvent.Action.DOWN;
                if (isDirection && event.isPressed() && menus.isSteering(Math.max(Math.abs(stickX), Math.abs(stickY)) < 0.3f)) {
                    event.setConsumed();
                }
            }

            @Override
            public void onMouseMotionEvent(MouseMotionEvent event) {
                if (Math.abs(event.getDX()) + Math.abs(event.getDY()) > 1) {
                    menus.setPointing(true);
                }
            }

            @Override
            public void onKeyEvent(KeyInputEvent event) {
                if (event.isPressed()) {
                    menus.setPointing(false);
                }
            }

            @Override
            public void onJoyAxisEvent(JoyAxisEvent event) {
                if (Math.abs(event.getValue()) > 0.5f) {
                    menus.setPointing(false);
                }
                String axis = event.getAxis().getLogicalId();
                if (JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_X.equals(axis)) {
                    stickX = event.getValue();
                } else if (JoystickAxis.AXIS_XBOX_LEFT_THUMB_STICK_Y.equals(axis)) {
                    stickY = event.getValue();
                }
                if (Math.max(Math.abs(stickX), Math.abs(stickY)) < 0.3f) {
                    menus.isSteering(true);
                }
            }

            @Override
            public void onJoyButtonEvent(JoyButtonEvent event) {
                if (event.isPressed()) {
                    menus.setPointing(false);
                }
                if (event.isPressed() && JoystickButton.BUTTON_XBOX_START.equals(event.getButton().getLogicalId())) {
                    isPausePressed = true;
                    event.setConsumed();
                }
            }
        }, START_PRIORITY);
    }

    @Override
    public void simpleUpdate(float tpf) {
        // Not while the events arrive, because the new menu would get those that follow.
        if (isPausePressed) {
            isPausePressed = false;
            menus.togglePause();
        }
        if (isEscapePressed) {
            isEscapePressed = false;
            menus.escape();
        }
        if (controls.take(KartAction.PAUSE)) {
            menus.pause();
        }
    }

    private String describePicture() {
        return menus.race() == null ? "menu"
                : menus.race().trackName() + ", picture quality " + menus.race().quality();
    }

    protected final Menus menus() {
        return menus;
    }

    @Override
    public void loseFocus() {
        super.loseFocus();
        controls.clear();
        if (menus != null) {
            menus.releaseAll();
        }
    }

    @Override
    public void onAction(String name, boolean pressed, float tpf) {
        isEscapePressed |= pressed;
    }

    /** @return the tracks, in the order of the cup */
    public static List<String> tracks() {
        return List.of("LagoonLoop", "DrumTemple", "CanopySwitchyard", "ClockworkCarnival", "FrostcapRun", "EmberCaldera",
                "CloudMonastery", "BigTop");
    }
}
