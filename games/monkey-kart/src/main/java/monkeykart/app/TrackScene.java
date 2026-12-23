package monkeykart.app;

import com.jme3.app.Application;
import com.jme3.environment.FastLightProbeFactory;
import com.jme3.light.LightProbe;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.FilterTechnique;
import com.jme3.post.filters.FXAAFilter;
import com.jme3.post.filters.KHRToneMapFilter;
import com.jme3.post.filters.SoftBloomFilter;
import com.jme3.post.technique.MipBloom;
import com.jme3.renderer.Camera;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.scene.Node;
import com.jme3.texture.Image;
import monkeykart.track.Track;
import monkeykart.view.GradeFilter;
import monkeykart.view.TrackView;
import org.jmonkeyengine.games.shared.world.CoarseShapes;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;
import org.jmonkeyengine.games.shared.world.SunShadowFilter;
import org.jmonkeyengine.games.shared.world.WorldGraph;

/** A track with its light and everything that makes the picture, for races and for menus. */
final class TrackScene {

    private static final float SHADOW_DISTANCE = 150f;
    private static final float SHADOW_LAMBDA = 0.75f;
    private static final float GLOW = 0.045f;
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
    /** Null with low quality, or if the hardware can't use it. */
    private FrameGraph graph;
    /** Null with a graph. */
    private FilterPostProcessor filters;
    private Quality quality;
    private boolean paused;
    private boolean lit;

    TrackScene(Application app, Track track, Quality quality) {
        this.app = app;
        view = new TrackView(app.getAssetManager(), track);
        CoarseShapes.add(view.node());
        node.attachChild(view.node());
        node.attachChild(view.sky());
        node.addLight(view.sun());

        Camera camera = app.getCamera();
        camera.setFrustumPerspective(62f, camera.getWidth() / (float) camera.getHeight(), 0.2f, 1500f);
        app.getRenderer().setDefaultAnisotropicFilter(8);
        setQuality(quality);
    }

    /** Sets how much work goes into the picture, also while it is drawn. */
    void setQuality(Quality quality) {
        if (this.quality == quality) {
            return;
        }
        this.quality = quality;
        boolean shown = node.getParent() != null;
        if (shown) {
            disconnect();
        }
        graph = quality == Quality.LOW ? null
                : WorldGraph.create(app.getAssetManager(), app.getRenderer(), view.sun(), quality);
        filters = graph == null ? createFilters() : null;
        // Without a graph every lamp makes everything slower that it reaches.
        view.setLampsLit(graph != null);
        if (graph != null) {
            CascadedSunShadows shadows = graph.getTechnique(CascadedSunShadows.class);
            shadows.setDistance(SHADOW_DISTANCE);
            shadows.setSplitLambda(SHADOW_LAMBDA);
            graph.getTechnique(MipBloom.class).setIntensity(GLOW);
            ProbeGlobalIllumination bouncedLight = graph.getTechnique(ProbeGlobalIllumination.class);
            if (bouncedLight != null) {
                // The karts are fast, and a track is flatter and has fewer corners than an island.
                bouncedLight.setSpacing(4f);
                bouncedLight.setProbeCount(16, 4, 16);
            }
            graph.setTechnique(RenderSlots.FINISHING, new FilterTechnique(new GradeFilter(CONTRAST, SATURATION)));
        }
        if (shown) {
            connect();
        }
    }

    private FilterPostProcessor createFilters() {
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
        filters.addFilter(new GradeFilter(CONTRAST, SATURATION));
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

    /** Starts drawing it. */
    void show(Node root) {
        root.attachChild(node);
        connect();
    }

    void hide() {
        node.removeFromParent();
        disconnect();
    }

    private void connect() {
        if (graph == null) {
            app.getViewPort().addProcessor(filters);
        } else {
            app.getViewPort().setPipeline(graph);
        }
    }

    private void disconnect() {
        if (graph == null) {
            app.getViewPort().removeProcessor(filters);
        } else {
            app.getViewPort().setPipeline(null);
            graph.cleanup(app.getRenderManager());
        }
    }

    /** Moves what belongs to the track. */
    void update(float tpf, int stage, int openRoads) {
        view.update(tpf, stage, openRoads);
        view.hideDistant(app.getCamera().getLocation());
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
