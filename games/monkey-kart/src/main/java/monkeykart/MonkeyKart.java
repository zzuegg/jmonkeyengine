package monkeykart;

import com.jme3.app.SimpleApplication;
import com.jme3.input.Joystick;
import com.jme3.input.JoystickButton;
import com.jme3.input.JoystickConnectionListener;
import com.jme3.input.KeyInput;
import com.jme3.input.controls.ActionListener;
import com.jme3.input.controls.KeyTrigger;
import com.jme3.system.AppSettings;
import java.util.List;
import monkeykart.app.RaceSetup;
import monkeykart.app.RaceState;
import monkeykart.track.TrackLoader;

/** Canopy Kart: monkeys race karts through the jungle. */
public class MonkeyKart extends SimpleApplication implements ActionListener, JoystickConnectionListener {

    private final RaceSetup setup;

    public MonkeyKart(RaceSetup setup) {
        super(new com.jme3.app.state.AppState[0]);
        this.setup = setup;
    }

    public static void main(String[] args) {
        MonkeyKart game = new MonkeyKart(RaceSetup.quickRace("LagoonLoop"));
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
        stateManager.attach(new RaceState(setup));
        inputManager.addMapping("Game.Pause", new KeyTrigger(KeyInput.KEY_P));
        inputManager.addMapping("Game.Again", new KeyTrigger(KeyInput.KEY_RETURN));
        inputManager.addListener(this, "Game.Pause", "Game.Again");
        Joystick[] joysticks = inputManager.getJoysticks();
        if (joysticks != null) {
            for (Joystick joystick : joysticks) {
                onConnected(joystick);
            }
        }
        inputManager.addJoystickConnectionListener(this);
    }

    @Override
    public void onConnected(Joystick joystick) {
        JoystickButton start = joystick.getButton(JoystickButton.BUTTON_XBOX_START);
        if (start != null) {
            start.assignButton("Game.Pause");
            start.assignButton("Game.Again");
        }
    }

    @Override
    public void onDisconnected(Joystick joystick) {
        // The keyboard still works.
    }

    @Override
    public void onAction(String name, boolean pressed, float tpf) {
        RaceState race = stateManager.getState(RaceState.class);
        if (!pressed || race == null || !race.isInitialized()) {
            return;
        }
        if (race.isDone()) {
            if (name.equals("Game.Again")) {
                stateManager.detach(race);
                stateManager.attach(new RaceState(RaceSetup.quickRace(setup.track)));
            }
        } else if (name.equals("Game.Pause")) {
            race.setPaused(!race.isPaused());
        }
    }

    /** @return the tracks, in the order of the cup */
    public static List<String> tracks() {
        return List.of("LagoonLoop");
    }
}
