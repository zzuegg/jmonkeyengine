package monkeykart;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.AppState;
import com.jme3.input.Joystick;
import com.jme3.input.JoystickButton;
import com.jme3.input.JoystickConnectionListener;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeSystem;
import com.jme3.ui.UiState;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import monkeykart.app.Menus;
import monkeykart.app.RaceSetup;
import monkeykart.app.Records;
import monkeykart.track.TrackLoader;

/** Canopy Kart: monkeys race karts through the jungle. */
public class MonkeyKart extends SimpleApplication implements ActionListener, JoystickConnectionListener {

    private static final String PAUSE = "Game.Pause";

    private final RaceSetup first;
    private final Path folder;
    private Menus menus;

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
        File storage = JmeSystem.getStorageFolder(JmeSystem.StorageFolderType.Internal);
        MonkeyKart game = new MonkeyKart(null, storage.toPath().resolve("CanopyKart"));
        AppSettings settings = settings();
        settings.setResizable(true);
        settings.setVSync(true);
        settings.setUseJoysticks(true);
        game.setSettings(settings);
        game.start();
    }

    public static AppSettings settings() {
        AppSettings settings = new AppSettings(true);
        settings.setTitle("Canopy Kart");
        settings.setResolution(1280, 720);
        settings.setGammaCorrection(true);
        return settings;
    }

    @Override
    public void simpleInitApp() {
        assetManager.registerLoader(TrackLoader.class, "track");
        if (inputManager.hasMapping(INPUT_MAPPING_EXIT)) {
            // Escape opens the pause menu instead.
            inputManager.deleteMapping(INPUT_MAPPING_EXIT);
        }
        UiState ui = new UiState();
        menus = new Menus(ui, new Records(folder), tracks(), first);
        stateManager.attachAll(ui, menus);
        inputManager.addMapping(PAUSE, new KeyTrigger(KeyInput.KEY_P), new KeyTrigger(KeyInput.KEY_ESCAPE));
        inputManager.addListener(this, PAUSE);
        Joystick[] joysticks = inputManager.getJoysticks();
        if (joysticks != null) {
            for (Joystick joystick : joysticks) {
                onConnected(joystick);
            }
        }
        inputManager.addJoystickConnectionListener(this);
    }

    protected final Menus menus() {
        return menus;
    }

    @Override
    public void onConnected(Joystick joystick) {
        JoystickButton start = joystick.getButton(JoystickButton.BUTTON_XBOX_START);
        if (start != null) {
            start.assignButton(PAUSE);
        }
    }

    @Override
    public void onDisconnected(Joystick joystick) {
        // The keyboard still works.
    }

    @Override
    public void onAction(String name, boolean pressed, float tpf) {
        if (pressed) {
            menus.togglePause();
        }
    }

    /** @return the tracks, in the order of the cup */
    public static List<String> tracks() {
        return List.of("LagoonLoop");
    }
}
