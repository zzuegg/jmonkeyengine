package org.jmonkeyengine.games.jaime;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.math.FastMath;
import com.jme3.math.Vector3f;
import com.jme3.post.SceneProcessor;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import java.util.function.Consumer;
import org.jmonkeyengine.games.jaime.input.Action;
import org.jmonkeyengine.games.jaime.input.Controls;
import org.jmonkeyengine.games.jaime.input.InputFrame;
import org.jmonkeyengine.games.jaime.save.Options;
import org.jmonkeyengine.games.jaime.save.Progress;
import org.jmonkeyengine.games.jaime.ui.GameUi;
import org.jmonkeyengine.games.jaime.ui.Hud;
import org.jmonkeyengine.games.jaime.world.Level;
import org.jmonkeyengine.games.jaime.world.Playground;
import org.jmonkeyengine.games.jaime.worlds.World;
import org.jmonkeyengine.games.jaime.worlds.WorldRules;
import org.jmonkeyengine.games.jaime.worlds.harbor.Story;
import org.jmonkeyengine.games.jaime.worlds.harbor.HarborRules;
import org.jmonkeyengine.games.shared.world.DaylightState;
import org.jmonkeyengine.games.shared.world.PictureSettings;

/** Plays one level, or shows it behind the title. Needs a {@link GameUi} that was attached before. */
public final class GameState extends BaseAppState {

    private static final float QUIET = .45f;

    private final String levelName;
    private final Consumer<InputFrame> player;
    private final boolean portrait;
    private final Progress progress;
    private final OrbitCamera camera = new OrbitCamera();
    private SimpleApplication app;
    private Controls controls;
    private Node scene;
    private Session session;
    private Hud hud;
    private Sounds sounds;
    private DaylightState daylight;
    private Options options = new Options();
    private PictureSettings shownPicture;
    private SceneProcessor shadows;
    private boolean paused;
    private float portraitTime;
    private Story story;

    private GameState(String levelName, Consumer<InputFrame> player, Controls controls, boolean portrait, Progress progress) {
        this.levelName = levelName;
        this.player = player;
        this.controls = controls;
        this.portrait = portrait;
        this.progress = progress;
    }

    /**
     * A level for a person to play.
     *
     * @param levelName the name of a level, or "playground"
     * @param progress what the player has reached; new lanterns are added to it
     */
    public static GameState play(String levelName, Controls controls, Progress progress) {
        return new GameState(levelName, controls::read, controls, false, progress);
    }

    /** A level that a script plays. */
    public static GameState script(String levelName, Consumer<InputFrame> script) {
        return script(levelName, script, Progress.withAllAbilities());
    }

    /** A level that a script plays, after the player has reached something. */
    public static GameState script(String levelName, Consumer<InputFrame> script, Progress progress) {
        return new GameState(levelName, script, new Controls(), false, progress);
    }

    /** Jaime stands on the right of the picture and waits for the game to begin. */
    public static GameState portrait(String levelName) {
        return new GameState(levelName, InputFrame::clear, new Controls(), true, new Progress());
    }

    /** The beginning or the end of the game, which plays by itself. */
    public static GameState story(Story story, Progress progress) {
        GameState state = new GameState(World.LANTERN_HARBOR.getLevel(), InputFrame::clear, new Controls(), true, progress);
        state.story = story;
        return state;
    }

    /** Takes over what the player likes. The state keeps the object; call it again after a change. */
    public void setOptions(Options options) {
        this.options = options;
        if (session != null) {
            applyOptions();
        }
    }

    private void applyOptions() {
        controls.setSensitivity(options.cameraSpeed);
        controls.setInvertY(options.invertY);
        camera.setFollows(options.cameraFollows);
        sounds.setVolumes(options.soundVolume, options.musicVolume);
        session.getPlayer().setGentle(options.gentle);
        hud.setReducedMotion(options.reducedMotion);
        if (daylight != null && !options.getPicture().equals(shownPicture)) {
            if (daylight.setPicture(options.getPicture())) {
                shownPicture = options.getPicture();
            } else {
                getStateManager().detach(daylight);
                light();
            }
        }
    }

    @Override
    protected void initialize(Application application) {
        app = (SimpleApplication) application;
        AssetManager assets = app.getAssetManager();
        WorldRules rules = story != null ? new HarborRules(story) : WorldRules.of(levelName);
        scene = levelName.equals("playground") ? Playground.build(assets) : rules.scene(assets);
        boolean plain = scene != null;
        if (!plain) {
            scene = IslandScenery.load(assets, levelName, options.quality, app.getCamera());
        }
        Level level = new Level(scene);
        sounds = new Sounds(assets, app.getAudioRenderer() == null);
        hud = new Hud(controls);
        session = new Session(assets, level, rules, app.getCamera(), sounds, hud, progress, levelName);
        if (plain && !rules.wantsDaylight()) {
            shadows = PlainScenery.add(assets, scene, app.getViewPort());
        } else {
            light();
        }
        if (portrait && story == null && daylight != null) {
            // the sun shines in his face
            Vector3f sun = daylight.getSunDirection();
            session.getPlayer().place(level.getSpawn(), FastMath.atan2(-sun.x, -sun.z) - .5f);
        }
        applyOptions();
    }

    /** Lights the level. The quality of plants in the distance only changes with the next level. */
    private void light() {
        shownPicture = options.getPicture();
        daylight = IslandScenery.daylight(session.getLevel().getSeaLevel(), shownPicture);
        session.getRules().light(daylight);
        getStateManager().attach(daylight);
    }

    @Override
    protected void onEnable() {
        app.getRootNode().attachChild(scene);
        if (!portrait) {
            getState(GameUi.class, true).getScreen().add(hud.getRoot());
        }
        if (session.getRules().music() != null) {
            sounds.music(session.getRules().music());
        }
    }

    @Override
    protected void onDisable() {
        sounds.stopMusic();
        sounds.stopLoops();
        hud.getRoot().removeFromParent();
        scene.removeFromParent();
    }

    @Override
    protected void cleanup(Application application) {
        // the scene goes with the state
        if (daylight != null) {
            getStateManager().detach(daylight);
        }
        if (shadows != null) {
            app.getViewPort().removeProcessor(shadows);
        }
    }

    /** Stops the time, for a menu. */
    public void setPaused(boolean paused) {
        this.paused = paused;
        sounds.fadeMusic(paused ? QUIET : 1);
    }

    @Override
    public void update(float tpf) {
        var cam = app.getCamera();
        cam.setFrustumPerspective(58, (float) cam.getWidth() / cam.getHeight(), .1f * camera.getScale(), 1200);
        if (paused) {
            return;
        }
        if (story != null) {
            session.update(tpf, player, 0);
            story.look(cam);
            return;
        }
        if (portrait) {
            session.update(tpf, player, 0);
            portraitTime += tpf;
            camera.portrait(cam, session.getView().getNode().getLocalTranslation(), session.getPlayer().getFacing(), portraitTime);
            if (daylight != null) {
                // He stands beside the middle of the picture. A lens has to look at his face.
                Vector3f face = cam.getScreenCoordinates(session.getView().getNode().getLocalTranslation().add(0, .8f, 0));
                daylight.setFocusPoint(face.x / cam.getWidth(), face.y / cam.getHeight());
            }
            return;
        }
        if (controls.take(Action.CENTER)) {
            camera.placeBehind(session.getPlayer().getFacing());
        }
        camera.turn(controls.takeLookX(tpf), controls.takeLookY(tpf));
        camera.zoom(controls.takeZoom());
        if (controls.take(Action.ZOOM)) {
            camera.changeDistance();
        }
        session.update(tpf, player, camera.getYaw());
        camera.shift(session.takeCameraShift());
        if (session.takeCameraReset()) {
            camera.placeBehind(session.getPlayer().getFacing());
        }
        if (session.getSight() != null) {
            camera.keepInView(session.getSight());
        }
        if (session.getPartner() != null) {
            camera.talkTo(session.getPartner().getPlace());
        }
        camera.setExtraDistance(session.getRules().getCameraDistance());
        Vector3f shown = session.getView().getNode().getLocalTranslation();
        camera.update(cam, session.getLevel().getWorld(), session.getPlayer(), shown, tpf);
        session.getView().getNode().setCullHint(camera.isInside() ? Spatial.CullHint.Always : Spatial.CullHint.Inherit);
        hud.update(session, tpf);
    }

    /** What is over the picture, or null before the state is initialized. */
    public Hud getHud() {
        return hud;
    }

    /** The session, or null before the state is initialized. */
    public Session getSession() {
        return session;
    }

    /** The story that is told, or null while the game is played. */
    public Story getStory() {
        return story;
    }

    public OrbitCamera getCamera() {
        return camera;
    }
}
