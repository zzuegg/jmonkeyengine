package monkeykart.app;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.environment.FastLightProbeFactory;
import com.jme3.light.LightProbe;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.FXAAFilter;
import com.jme3.post.filters.KHRToneMapFilter;
import com.jme3.post.filters.SoftBloomFilter;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.scene.Node;
import com.jme3.shadow.DirectionalLightShadowRenderer;
import com.jme3.shadow.EdgeFilteringMode;
import com.jme3.texture.Image;
import java.util.ArrayList;
import java.util.List;
import monkeykart.race.Ability;
import monkeykart.race.Kart;
import monkeykart.race.Race;
import monkeykart.race.RaceEvent;
import monkeykart.track.Track;
import monkeykart.view.ChaseView;
import monkeykart.view.Driver;
import monkeykart.view.RaceView;
import monkeykart.view.TrackView;

/** Runs and shows one race. */
public final class RaceState extends BaseAppState {

    private final RaceSetup setup;
    private final Node scene = new Node("Race scene") {
        @Override
        public void updateLogicalState(float tpf) {
            // Holds animations and particles while the race is paused.
            super.updateLogicalState(paused ? 0f : tpf);
        }
    };
    private Race race;
    private RaceView view;
    private ChaseView chase;
    private Kart player;
    private DirectionalLightShadowRenderer shadows;
    private FilterPostProcessor filters;
    private TrackView trackView;
    private RaceDisplay display;
    /** Null when the game runs without sound. */
    private RaceSounds sounds;
    /** Null when the computer drives everyone. */
    private PlayerInput input;
    private boolean paused;
    private boolean drawn;
    private boolean lit;

    public RaceState(RaceSetup setup) {
        this.setup = setup;
    }

    @Override
    protected void initialize(Application app) {
        Track track = (Track) app.getAssetManager().loadAsset("Tracks/" + setup.track + ".track");
        race = new Race(track, setup.seed);
        List<Kart> karts = new ArrayList<>();
        // Players start at the back.
        for (int i = 0; i < setup.drivers.size(); i++) {
            Driver driver = setup.drivers.get(setup.drivers.size() - 1 - i);
            karts.add(race.addKart(driver.stats, driver.ability));
        }
        List<Driver> drivers = new ArrayList<>(setup.drivers);
        java.util.Collections.reverse(drivers);
        int computers = karts.size() - setup.players;
        for (int i = 0; i < computers; i++) {
            race.addComputer(karts.get(i), setup.difficulty + 0.3f * (0.5f - i / (float) Math.max(1, computers)));
        }
        player = karts.get(karts.size() - 1);

        trackView = new TrackView(app.getAssetManager(), track);
        view = new RaceView(app.getAssetManager(), race, drivers);
        scene.attachChild(trackView.node());
        scene.attachChild(trackView.sky());
        scene.attachChild(view.node());
        scene.addLight(trackView.sun());
        Camera camera = app.getCamera();
        camera.setFrustumPerspective(62f, camera.getWidth() / (float) camera.getHeight(), 0.2f, 1500f);
        chase = new ChaseView(camera, player, track);

        display = new RaceDisplay(app.getAssetManager(), race, player, drivers);
        if (app.getAudioRenderer() != null) {
            sounds = new RaceSounds(app.getAssetManager(), race, player);
            scene.attachChild(sounds.node());
        }
        if (setup.players > 0) {
            input = new PlayerInput(app.getInputManager());
        }

        app.getRenderer().setDefaultAnisotropicFilter(8);
        ViewPort viewPort = app.getViewPort();
        shadows = new DirectionalLightShadowRenderer(app.getAssetManager(), 2048, 4);
        shadows.setLight(trackView.sun());
        shadows.setShadowZExtend(170f);
        shadows.setShadowZFadeLength(30f);
        shadows.setLambda(0.75f);
        shadows.setShadowIntensity(0.62f);
        shadows.setEdgeFilteringMode(EdgeFilteringMode.PCFPOISSON);
        shadows.setEnabledStabilization(true);
        viewPort.addProcessor(shadows);

        filters = new FilterPostProcessor(app.getAssetManager());
        filters.setFrameBufferFormat(Image.Format.RGBA16F);
        // Leaves are thinner than a pixel in the distance and flicker without several samples.
        filters.setNumSamples(4);
        SoftBloomFilter bloom = new SoftBloomFilter();
        bloom.setGlowFactor(0.045f);
        filters.addFilter(bloom);
        filters.addFilter(new KHRToneMapFilter());
        filters.addFilter(new FXAAFilter());
        viewPort.addProcessor(filters);
    }

    public Race race() {
        return race;
    }

    public RaceView view() {
        return view;
    }

    /** @return the kart that the camera follows */
    public Kart player() {
        return player;
    }

    /**
     * Captures the sky as ambient light. Shaders that use the time only work after the first
     * frame in jMonkeyEngine 3.10, so this cannot happen during initialization.
     */
    private void captureSky() {
        LightProbe probe = FastLightProbeFactory.makeProbe(getApplication().getRenderManager(),
                getApplication().getAssetManager(), 128, Vector3f.ZERO, 1f, 1000f, trackView.sky());
        probe.getArea().setRadius(1e5f);
        scene.addLight(probe);
    }

    @Override
    public void postRender() {
        drawn = true;
    }

    @Override
    public void update(float tpf) {
        if (drawn && !lit) {
            lit = true;
            captureSky();
        }
        if (paused) {
            return;
        }
        if (input != null && !player.finished) {
            input.apply(player.input, tpf);
        }
        float progress = race.update(tpf);
        for (RaceEvent event : race.events()) {
            view.handle(event);
            display.handle(event);
            if (sounds != null) {
                sounds.handle(event);
            }
            if (event.kart == player) {
                shakeCamera(event);
            }
        }
        race.clearEvents();
        trackView.update(tpf, race.stage(), race.openRoads());
        view.update(tpf, progress);
        chase.update(tpf, view.position(player));
        display.update(tpf, getApplication().getCamera().getWidth(), getApplication().getCamera().getHeight());
        if (sounds != null) {
            sounds.update(tpf);
            Camera camera = getApplication().getCamera();
            getApplication().getListener().setLocation(camera.getLocation());
            getApplication().getListener().setRotation(camera.getRotation());
        }
    }

    /** Runs the race without showing it until a time on its clock. */
    void skipTo(float seconds) {
        while (race.clock() < seconds) {
            race.step();
        }
        race.clearEvents();
        trackView.update(0f, race.stage(), race.openRoads());
        chase.reset();
    }

    public boolean isPaused() {
        return paused;
    }

    public void setPaused(boolean pause) {
        if (pause == paused) {
            return;
        }
        paused = pause;
        if (input != null && !pause) {
            input.resume();
        }
        if (sounds != null) {
            if (pause) {
                sounds.pause();
            } else {
                sounds.resume();
            }
        }
    }

    /** @return whether the player has finished and the results are showing */
    public boolean isDone() {
        return display.isDone();
    }

    private void shakeCamera(RaceEvent event) {
        switch (event.type) {
            case ABILITY_USED:
                chase.shake(player.ability == Ability.CHEST_DRUM ? 0.8f : 0.15f);
                break;
            case SPIN_OUT:
                chase.shake(1f);
                break;
            case WALL_HIT:
                chase.shake(Math.min(1f, event.value / 14f));
                break;
            case LAND:
                chase.shake(Math.min(0.6f, event.value / 22f));
                break;
            default:
                break;
        }
    }

    @Override
    protected void onEnable() {
        ((SimpleApplication) getApplication()).getRootNode().attachChild(scene);
        ((SimpleApplication) getApplication()).getGuiNode().attachChild(display.node());
    }

    @Override
    protected void onDisable() {
        scene.removeFromParent();
        display.node().removeFromParent();
    }

    @Override
    protected void cleanup(Application app) {
        if (input != null) {
            input.dispose();
        }
        if (sounds != null) {
            sounds.stop();
        }
        app.getViewPort().removeProcessor(filters);
        app.getViewPort().removeProcessor(shadows);
    }
}
