package org.jmonkeyengine.games.jaime;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.math.Vector3f;
import com.jme3.scene.Node;
import java.util.function.Consumer;
import org.jmonkeyengine.games.jaime.input.Controls;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.ui.Hud;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.world.Playground;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;

/** Plays one level. */
public final class GameState extends BaseAppState {

    private final String levelName;
    private final Consumer<InputFrame> script;
    private final OrbitCamera camera = new OrbitCamera();
    private SimpleApplication app;
    private Controls controls;
    private Node scene;
    private Session session;
    private Hud hud;
    private Sounds sounds;
    private DaylightState daylight;
    private Quality quality = Quality.HIGH;
    private boolean paused;

    /**
     * @param levelName the name of a level, or "playground"
     * @param script plays instead of a person; null for the real controls
     */
    public GameState(String levelName, Consumer<InputFrame> script) {
        this.levelName = levelName;
        this.script = script;
    }

    /** Sets how much work goes into the picture. Has to be called before the state is attached. */
    public void setQuality(Quality quality) {
        this.quality = quality;
    }

    @Override
    protected void initialize(Application application) {
        app = (SimpleApplication) application;
        AssetManager assets = app.getAssetManager();
        WorldRules rules = WorldRules.of(levelName);
        scene = levelName.equals("playground") ? Playground.build(assets) : rules.scene(assets);
        boolean plain = scene != null;
        if (!plain) {
            scene = IslandScenery.load(assets, levelName, quality, app.getCamera());
        }
        Level level = new Level(scene);
        if (plain) {
            PlainScenery.add(assets, scene, app.getViewPort());
        } else {
            daylight = IslandScenery.daylight(level.getSeaLevel(), quality);
            rules.light(daylight);
            getStateManager().attach(daylight);
        }
        sounds = new Sounds(assets, app.getAudioRenderer() == null);
        hud = new Hud(assets);
        session = new Session(assets, level, rules, app.getCamera(), sounds, hud);
        app.getCamera().setFrustumPerspective(58, (float) app.getCamera().getWidth() / app.getCamera().getHeight(), .1f, 1200);
        controls = new Controls();
    }

    @Override
    protected void onEnable() {
        app.getRootNode().attachChild(scene);
        app.getGuiNode().attachChild(hud.getNode());
        app.getInputManager().addRawInputListener(controls);
        app.getInputManager().setCursorVisible(false);
        if (session.getRules().music() != null) {
            sounds.music(session.getRules().music());
        }
    }

    @Override
    protected void onDisable() {
        sounds.stopMusic();
        app.getInputManager().removeRawInputListener(controls);
        app.getInputManager().setCursorVisible(true);
        hud.getNode().removeFromParent();
        scene.removeFromParent();
    }

    @Override
    protected void cleanup(Application application) {
        // the scene goes with the state
        if (daylight != null) {
            getStateManager().detach(daylight);
        }
    }

    @Override
    public void update(float tpf) {
        hud.resize(app.getCamera().getWidth(), app.getCamera().getHeight());
        if (controls.take(Controls.Action.PAUSE)) {
            paused = !paused;
            app.getInputManager().setCursorVisible(paused);
            hud.message(paused ? "Paused" : "", paused ? "Press Esc or Start to continue" : "", paused ? 1e6f : 0);
        }
        if (paused) {
            controls.flush();
            hud.update(session, tpf);
            return;
        }
        if (controls.take(Controls.Action.CENTER)) {
            camera.placeBehind(session.getPlayer().getFacing());
        }
        camera.turn(controls.takeLookX(tpf), controls.takeLookY(tpf));
        camera.zoom(controls.takeZoom());
        session.update(tpf, script != null ? script : controls::read, camera.getYaw());
        if (session.takeCameraReset()) {
            camera.placeBehind(session.getPlayer().getFacing());
        }
        Vector3f shown = session.getView().getNode().getLocalTranslation();
        camera.update(app.getCamera(), session.getLevel().getWorld(), session.getPlayer(), shown, tpf);
        hud.update(session, tpf);
    }

    public Session getSession() {
        return session;
    }

    public OrbitCamera getCamera() {
        return camera;
    }
}
