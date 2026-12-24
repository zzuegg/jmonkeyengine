package monkeykart.app;

import com.jme3.app.Application;
import com.jme3.environment.FastLightProbeFactory;
import com.jme3.light.LightProbe;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.FilterTechnique;
import com.jme3.post.filters.FXAAFilter;
import com.jme3.post.filters.KHRToneMapFilter;
import com.jme3.post.filters.SoftBloomFilter;
import com.jme3.renderer.Camera;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.scene.Node;
import com.jme3.texture.Image;
import java.util.ArrayList;
import java.util.List;
import monkeykart.track.Track;
import monkeykart.view.GradeFilter;
import monkeykart.view.TrackView;
import org.jmonkeyengine.games.shared.world.CoarseShapes;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;
import org.jmonkeyengine.games.shared.world.PictureSettings;
import org.jmonkeyengine.games.shared.world.PictureStage;
import org.jmonkeyengine.games.shared.world.SunShadowFilter;
import org.jmonkeyengine.games.shared.world.WorldGraph;

/** A track with its light and everything that makes the picture, for races and for menus. */
final class TrackScene {

    private static final float SHADOW_DISTANCE = 150f;
    private static final float SHADOW_LAMBDA = 0.75f;
    private static final float GLOW = 0.045f;
    /** The camera looks over the kart, which has to stay sharp. */
    private static final float FOCUS_HEIGHT = 0.33f;
    private static final WorldGraph.Look LOOK = new WorldGraph.Look(GLOW, 0f, FOCUS_HEIGHT, true);
    private static final float CONTRAST = 1.4f;
    private static final float SATURATION = 1.15f;

    private final Application app;
    private final TrackView view;
    private final Node node = new Node("Scene") {
        @Override
        public void updateLogicalState(float tpf) {
            // Holds animations and particles while the race is paused.
            super.updateLogicalState(paused ? 0f : tpf);
        }
    };
    /** What each player sees. One for the menus and for a player alone. */
    private final List<Screen> screens = new ArrayList<>();
    private PictureSettings picture;
    private boolean paused;
    private boolean lit;

    /** One picture of the scene, in the window or in a part of it. */
    private static final class Screen {
        final Camera camera;
        /** Null for the first, which uses that of the application. */
        ViewPort port;
        /** Null with low quality, or if the hardware can't use it. */
        FrameGraph graph;
        /** Null with a graph. */
        FilterPostProcessor filters;
        final GradeFilter grade = new GradeFilter(CONTRAST, SATURATION);

        Screen(Camera camera) {
            this.camera = camera;
        }
    }

    TrackScene(Application app, Track track, PictureSettings picture) {
        this(app, track, picture, 1);
    }

    /** @param players how many of them share the window */
    TrackScene(Application app, Track track, PictureSettings picture, int players) {
        this.app = app;
        view = new TrackView(app.getAssetManager(), track);
        CoarseShapes.add(view.node());
        node.attachChild(view.node());
        node.attachChild(view.sky());
        node.addLight(view.sun());

        for (int i = 0; i < players; i++) {
            Camera camera = i == 0 ? app.getCamera() : app.getCamera().clone();
            Vector4f part = SplitScreen.part(i, players);
            camera.setViewPort(part.x, part.x + part.z, part.y, part.y + part.w);
            camera.setFrustumPerspective(62f, camera.getWidth() / (float) camera.getHeight(), 0.2f, 1500f);
            screens.add(new Screen(camera));
        }
        app.getRenderer().setDefaultAnisotropicFilter(8);
        setPicture(picture);
    }

    /** Sets how much work goes into the picture, also while it is drawn. */
    void setPicture(PictureSettings picture) {
        PictureSettings before = this.picture;
        if (picture.equals(before)) {
            return;
        }
        this.picture = picture;
        if (before != null && before.level() == picture.level() && screens.get(0).graph != null) {
            PictureSettings now = affordable(picture);
            for (Screen screen : screens) {
                WorldGraph.change(screen.graph, affordable(before), now, LOOK);
                screen.graph.setRenderScale(renderScale(picture));
            }
            return;
        }
        boolean shown = node.getParent() != null;
        if (shown) {
            disconnect();
        }
        for (Screen screen : screens) {
            screen.graph = createGraph(affordable(picture), screen.grade);
            if (screen.graph != null) {
                screen.graph.setRenderScale(renderScale(picture));
            }
            screen.filters = screen.graph == null ? createFilters(screen.grade) : null;
        }
        // Without a graph every lamp makes everything slower that it reaches.
        view.setLampsLit(screens.get(0).graph != null);
        if (shown) {
            connect();
        }
    }

    /** @return what each of the pictures gets, with everything that the player has chosen */
    private PictureSettings affordable(PictureSettings wanted) {
        return wanted.withLevel(SplitScreen.affordable(wanted.level(), screens.size()));
    }

    private float renderScale(PictureSettings wanted) {
        if (screens.size() == 1 || wanted.isOwn(PictureStage.SIZE)) {
            return WorldGraph.renderScale(wanted.get(PictureStage.SIZE).version());
        }
        // Small pictures need all of their pixels.
        return wanted.level().compareTo(Quality.HIGH) < 0 ? 0.8f : 1f;
    }

    /** @return null if the hardware can't use one */
    private FrameGraph createGraph(PictureSettings picture, GradeFilter grade) {
        FrameGraph graph = WorldGraph.create(app.getAssetManager(), app.getRenderer(), view.sun(), picture, LOOK);
        if (graph != null) {
            CascadedSunShadows shadows = graph.getTechnique(CascadedSunShadows.class);
            shadows.setDistance(SHADOW_DISTANCE);
            shadows.setSplitLambda(SHADOW_LAMBDA);
            graph.setTechnique(RenderSlots.FINISHING, new FilterTechnique(grade));
        }
        return graph;
    }

    private FilterPostProcessor createFilters(GradeFilter grade) {
        FilterPostProcessor filters = new FilterPostProcessor(app.getAssetManager());
        filters.setFrameBufferFormat(Image.Format.RGBA16F);
        // Leaves are thinner than a pixel in the distance and flicker without several samples.
        filters.setNumSamples(4);
        // Unlike a shadow renderer, this does not draw everything that receives shadows once more.
        SunShadowFilter shadows = new SunShadowFilter(app.getAssetManager(), 2048, 3);
        shadows.setLight(view.sun());
        shadows.getRenderer().setShadowZExtend(SHADOW_DISTANCE);
        shadows.getRenderer().setShadowZFadeLength(30f);
        shadows.getRenderer().setLambda(SHADOW_LAMBDA);
        shadows.getRenderer().setRenderBackFacesShadows(false);
        filters.addFilter(shadows);
        SoftBloomFilter bloom = new SoftBloomFilter();
        bloom.setGlowFactor(GLOW);
        filters.addFilter(bloom);
        filters.addFilter(new KHRToneMapFilter());
        filters.addFilter(grade);
        filters.addFilter(new FXAAFilter());
        return filters;
    }

    Node node() {
        return node;
    }

    TrackView view() {
        return view;
    }

    void setPaused(boolean paused) {
        this.paused = paused;
    }

    /** @return the camera of a player, from 0 */
    Camera camera(int player) {
        return screens.get(player).camera;
    }

    /** Turns the picture of a player around its upright middle. @param turn from 1 as usual to -1 mirrored */
    void setTurn(int player, float turn) {
        screens.get(player).grade.setTurn(turn);
    }

    /** Starts drawing it. */
    void show(Node root) {
        root.attachChild(node);
        for (Screen screen : screens.subList(1, screens.size())) {
            screen.port = app.getRenderManager().createMainView("Player", screen.camera);
            // Only clears its own part.
            screen.port.setClearFlags(true, true, false);
            screen.port.attachScene(root);
        }
        connect();
    }

    void hide() {
        node.removeFromParent();
        disconnect();
        for (Screen screen : screens.subList(1, screens.size())) {
            app.getRenderManager().removeMainView(screen.port);
            screen.port = null;
        }
        app.getCamera().setViewPort(0f, 1f, 0f, 1f);
    }

    private ViewPort portOf(Screen screen) {
        return screen.port == null ? app.getViewPort() : screen.port;
    }

    private void connect() {
        for (Screen screen : screens) {
            if (screen.graph == null) {
                portOf(screen).addProcessor(screen.filters);
            } else {
                portOf(screen).setPipeline(screen.graph);
            }
        }
    }

    private void disconnect() {
        for (Screen screen : screens) {
            if (screen.graph == null) {
                portOf(screen).removeProcessor(screen.filters);
            } else {
                portOf(screen).setPipeline(null);
                screen.graph.cleanup(app.getRenderManager());
            }
        }
    }

    /** Moves what belongs to the track. */
    void update(float tpf, int stage, int openRoads) {
        view.update(tpf, stage, openRoads);
        view.hideDistant(eyes());
    }

    /** @return where the cameras are */
    List<Vector3f> eyes() {
        List<Vector3f> eyes = new ArrayList<>();
        for (Screen screen : screens) {
            eyes.add(screen.camera.getLocation());
        }
        return eyes;
    }

    /**
     * Captures the sky as ambient light, once. Shaders that use the time only work after the first
     * frame in jMonkeyEngine 3.10, so this cannot happen before that.
     */
    void light() {
        if (lit) {
            return;
        }
        lit = true;
        LightProbe probe = FastLightProbeFactory.makeProbe(app.getRenderManager(), app.getAssetManager(), 128,
                Vector3f.ZERO, 1f, 1000f, view.sky());
        probe.getArea().setRadius(1e5f);
        node.addLight(probe);
    }
}
