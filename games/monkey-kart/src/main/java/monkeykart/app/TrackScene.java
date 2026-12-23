package monkeykart.app;

import com.jme3.app.Application;
import com.jme3.environment.FastLightProbeFactory;
import com.jme3.light.LightProbe;
import com.jme3.math.Vector3f;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.filters.FXAAFilter;
import com.jme3.post.filters.KHRToneMapFilter;
import com.jme3.post.filters.SoftBloomFilter;
import com.jme3.renderer.Camera;
import com.jme3.scene.Node;
import com.jme3.texture.Image;
import monkeykart.track.Track;
import monkeykart.view.GradeFilter;
import monkeykart.view.TrackView;
import org.jmonkeyengine.games.shared.world.SunShadowFilter;

/** A track with its light and everything that makes the picture, for races and for menus. */
final class TrackScene {

    private final Application app;
    private final TrackView view;
    private final Node node = new Node("Scene") {
        @Override
        public void updateLogicalState(float tpf) {
            // Holds animations and particles while the race is paused.
            super.updateLogicalState(paused ? 0f : tpf);
        }
    };
    private final FilterPostProcessor filters;
    private boolean paused;
    private boolean lit;

    TrackScene(Application app, Track track) {
        this.app = app;
        view = new TrackView(app.getAssetManager(), track);
        node.attachChild(view.node());
        node.attachChild(view.sky());
        node.addLight(view.sun());

        Camera camera = app.getCamera();
        camera.setFrustumPerspective(62f, camera.getWidth() / (float) camera.getHeight(), 0.2f, 1500f);
        app.getRenderer().setDefaultAnisotropicFilter(8);
        filters = new FilterPostProcessor(app.getAssetManager());
        filters.setFrameBufferFormat(Image.Format.RGBA16F);
        // Leaves are thinner than a pixel in the distance and flicker without several samples.
        filters.setNumSamples(4);
        // Unlike a shadow renderer, this does not draw everything that receives shadows once more.
        SunShadowFilter shadows = new SunShadowFilter(app.getAssetManager(), 2048, 3);
        shadows.setLight(view.sun());
        shadows.getRenderer().setShadowZExtend(150f);
        shadows.getRenderer().setShadowZFadeLength(30f);
        shadows.getRenderer().setLambda(0.75f);
        shadows.getRenderer().setRenderBackFacesShadows(false);
        filters.addFilter(shadows);
        SoftBloomFilter bloom = new SoftBloomFilter();
        bloom.setGlowFactor(0.045f);
        filters.addFilter(bloom);
        filters.addFilter(new KHRToneMapFilter());
        filters.addFilter(new GradeFilter(1.4f, 1.15f));
        filters.addFilter(new FXAAFilter());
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
        app.getViewPort().addProcessor(filters);
    }

    void hide() {
        node.removeFromParent();
        app.getViewPort().removeProcessor(filters);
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
