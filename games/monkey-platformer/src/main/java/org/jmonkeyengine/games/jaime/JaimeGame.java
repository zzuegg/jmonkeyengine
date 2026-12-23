package org.jmonkeyengine.games.jaime;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.ConstantVerifierState;
import com.jme3.audio.AudioListenerState;
import com.jme3.system.AppSettings;

/** Jaime and the Lost Lanterns. */
public final class JaimeGame extends SimpleApplication {

    private final String level;

    private JaimeGame(String level) {
        super(new ConstantVerifierState(), new AudioListenerState());
        this.level = level;
    }

    public static void main(String[] args) {
        JaimeGame game = new JaimeGame(args.length > 0 ? args[0] : "playground");
        AppSettings settings = new AppSettings(true);
        settings.setTitle("Jaime and the Lost Lanterns");
        settings.setResolution(1280, 720);
        settings.setResizable(true);
        settings.setVSync(true);
        settings.setSamples(4);
        settings.setUseJoysticks(true);
        settings.setGammaCorrection(true);
        game.setSettings(settings);
        game.setShowSettings(false);
        game.start();
    }

    @Override
    public void simpleInitApp() {
        inputManager.deleteMapping(INPUT_MAPPING_EXIT);          // Esc pauses
        stateManager.attach(new GameState(level, null));
    }
}
