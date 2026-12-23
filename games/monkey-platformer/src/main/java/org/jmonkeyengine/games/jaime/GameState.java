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
    private boolean paused;

    /**
     * @param levelName the name of a level, or "playground"
     * @param script plays instead of a person; null for the real controls
     */
    public GameState(String levelName, Consumer<InputFrame> script) {
        this.levelName = levelName;
        this.script = script;
    }

    @Override
    protected void initialize(Application application) {
        app = (SimpleApplication) application;
        AssetManager assets = app.getAssetManager();
        if (levelName.equals("playground")) {
            scene = Playground.build(assets);
        } else {
            scene = (Node) assets.loadModel("Levels/" + levelName + "/" + levelName + ".gltf");
        }
        Level level = new Level(scene);
        PlainScenery.add(assets, scene, app.getViewPort());
        sounds = new Sounds(assets, app.getAudioRenderer() == null);
        hud = new Hud(assets, app.getCamera().getWidth(), app.getCamera().getHeight());
        session = new Session(assets, level, sounds, hud);
        app.getCamera().setFrustumPerspective(58, (float) app.getCamera().getWidth() / app.getCamera().getHeight(), .1f, 700);
        controls = new Controls();
    }

    @Override
    protected void onEnable() {
        app.getRootNode().attachChild(scene);
        app.getGuiNode().attachChild(hud.getNode());
        app.getInputManager().addRawInputListener(controls);
        app.getInputManager().setCursorVisible(false);
        sounds.music("Sounds/MangoCove.ogg");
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
    }

    @Override
    public void update(float tpf) {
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
