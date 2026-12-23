package org.jmonkeyengine.games.jaime;

import com.jme3.app.SimpleApplication;
import com.jme3.app.state.ConstantVerifierState;
import com.jme3.audio.AudioListenerState;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeSystem;
import java.nio.file.Path;
import org.jmonkeyengine.games.jaime.save.Options;
import org.jmonkeyengine.games.jaime.save.Storage;
import org.jmonkeyengine.games.jaime.ui.GameUi;
import org.jmonkeyengine.games.shared.desktop.GameStart;
import org.jmonkeyengine.games.shared.desktop.SpeedReport;

/** Jaime and the Lost Lanterns. */
public final class JaimeGame extends SimpleApplication {

    private static final String TITLE = "Jaime and the Lost Lanterns";
    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;

    private final GameFlow flow;

    private JaimeGame(Storage storage, String testLevel) {
        super(new ConstantVerifierState(), new AudioListenerState());
        flow = new GameFlow(storage, testLevel, this::changeDisplay);
    }

    /** @param args the name of a level to try without saving, or nothing for the whole game */
    public static void main(String[] args) {
        Path folder = JmeSystem.getStorageFolder().toPath().resolve("jaime-lost-lanterns");
        GameStart.run(TITLE, folder, () -> play(new Storage(folder), args));
    }

    private static void play(Storage storage, String[] args) {
        JaimeGame game = new JaimeGame(storage, args.length > 0 ? args[0] : null);
        AppSettings settings = new AppSettings(true);
        settings.setTitle(TITLE);
        settings.setResizable(true);
        settings.setSamples(4);
        settings.setUseJoysticks(true);
        settings.setGammaCorrection(true);
        apply(storage.loadOptions(), settings);
        GameStart.chooseRenderer(settings);
        game.setSettings(settings);
        game.setShowSettings(false);
        game.start();
    }

    private static void apply(Options options, AppSettings settings) {
        settings.setVSync(options.verticalSync);
        settings.setFullscreen(options.fullscreen);
        // no size means the size of the screen
        settings.setResolution(options.fullscreen ? -1 : WIDTH, options.fullscreen ? -1 : HEIGHT);
        settings.setWindowSize(settings.getWidth(), settings.getHeight());
    }

    private void changeDisplay(Options options) {
        AppSettings now = context.getSettings();
        if (now.isFullscreen() != options.fullscreen || now.isVSync() != options.verticalSync) {
            AppSettings changed = new AppSettings(false);
            changed.copyFrom(now);
            boolean resized = now.isFullscreen() != options.fullscreen;
            apply(options, changed);
            if (!resized) {
                changed.setResolution(now.getWidth(), now.getHeight());
                changed.setWindowSize(now.getWindowWidth(), now.getWindowHeight());
            }
            setSettings(changed);
            restart();
        }
    }

    @Override
    public void simpleInitApp() {
        inputManager.deleteMapping(INPUT_MAPPING_EXIT);          // Esc pauses
        stateManager.attach(new GameUi());
        stateManager.attach(flow);
        stateManager.attach(new SpeedReport(TITLE, Path.of(System.getProperty("user.home")), this::describePicture));
    }

    private String describePicture() {
        String level = flow.getLevel();
        return (level == null ? "menu" : level) + ", picture quality " + flow.getOptions().quality;
    }

    @Override
    public void loseFocus() {
        super.loseFocus();
        enqueue(flow::pause);
    }
}
