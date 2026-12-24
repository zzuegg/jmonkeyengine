package org.jmonkeyengine.games.shared.world;

import com.jme3.app.Application;
import com.jme3.app.SimpleApplication;
import com.jme3.app.state.BaseAppState;
import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.environment.EnvironmentProbeControl;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.post.Filter;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.FilterTechnique;
import com.jme3.post.filters.FXAAFilter;
import com.jme3.post.filters.KHRToneMapFilter;
import com.jme3.post.filters.SoftBloomFilter;
import com.jme3.post.filters.TranslucentBucketFilter;
import com.jme3.post.ssao.SSAOFilter;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.control.AbstractControl;
import com.jme3.scene.instancing.InstancedGeometry;
import com.jme3.scene.shape.Box;
import com.jme3.texture.Image;
import com.jme3.water.WaterFilter;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * The light and air of a level: sun, sky, ambient light from the sky, shadows, sea and post effects. Without any changes
 * it looks like a warm late morning by the sea.
 *
 * <p>A {@link FrameGraph} draws the picture: any number of lamps, soft shadows, ambient occlusion that leaves sunlight
 * alone, sea and air in the full range of brightness, and edges smoothed over time. Players can choose other versions of
 * its parts, see {@link PictureSettings}. Hardware that can't do this uses the plain path of the engine with a
 * {@link FilterPostProcessor}, and so does low quality in simple levels, see {@link #setSimple}. Materials need a few
 * parameters for both, see ShaderLib/SceneLight.glsllib.
 *
 * <p>Attach it to any application and everything under the root node is lit. All parts can be adjusted or switched off
 * for slower machines through {@link Quality} and the getters.
 */
public class DaylightState extends BaseAppState {

    /** How much work goes into the picture. */
    public enum Quality {
        /** Like medium, with two shadow maps of 1024, the fastest effects, light models and little grass. */
        LOW(14f, 9f, 22f, 1),
        /** Two shadow maps of 2048, and two thirds of the pixels each way, scaled up over time. */
        MEDIUM(24f, 14f, 34f, 1),
        /** Four shadow maps of 2048, finer occlusion and sea reflections, grass far into the distance. */
        HIGH(38f, 20f, 46f, 4),
        /** Like high, and light bounces from surface to surface. For fast computers. */
        ULTRA(38f, 20f, 46f, 4);

        private final float detailDistance;
        private final float grassDetailDistance;
        private final float grassDistance;
        /** Without a frame graph. */
        private final int samples;

        Quality(float detailDistance, float grassDetailDistance, float grassDistance, int samples) {
            this.detailDistance = detailDistance;
            this.grassDetailDistance = grassDetailDistance;
            this.grassDistance = grassDistance;
            this.samples = samples;
        }

        /**
         * Returns how far away full models are used.
         *
         * @return the distance in world units
         */
        public float getDetailDistance() {
            return detailDistance;
        }

        /**
         * Returns how far away full tufts of grass are used.
         *
         * @return the distance in world units
         */
        public float getGrassDetailDistance() {
            return grassDetailDistance;
        }

        /**
         * Returns where the grass ends.
         *
         * @return the distance in world units
         */
        public float getGrassDistance() {
            return grassDistance;
        }
    }

    /**
     * The most lights that may reach one object with low quality. More need a second pass, which breaks the shadows of
     * the sun.
     */
    public static final int LIGHTS_PER_PASS = 8;
    private static final float AMBIENT_BOOST = 1.25f;
    private static final float SHADOW_DISTANCE = 140f;
    private static final float SHADOW_FADE = 25f;
    private static final float SHADOW_LAMBDA = 0.72f;
    private static final float GLOW = 0.035f;
    /** The name that the {@link WaterFilter} gives to the view that it mirrors. */
    private static final String MIRROR_VIEW = "reflectionView";
    private static final float PLAIN_OCCLUSION_RADIUS = 1.1f;

    /** Players mostly look at the hero, who is a bit below the middle. */
    private static final float FOCUS_HEIGHT = 0.45f;

    private final Quality quality;
    private PictureSettings picture;
    private final Vector3f sunDirection = new Vector3f(-0.52f, -0.74f, -0.43f).normalizeLocal();
    private final ColorRGBA sunColor = new ColorRGBA(4.7f, 4.15f, 3.35f, 1f);
    private final Map<String, ColorRGBA> skyColors = new HashMap<>();
    private final ColorRGBA seaColor = new ColorRGBA(0.01f, 0.23f, 0.27f, 1f);
    private final ColorRGBA deepSeaColor = new ColorRGBA(0.003f, 0.045f, 0.12f, 1f);
    private final ColorRGBA seaLight = new ColorRGBA(1f, 0.95f, 0.85f, 1f);
    private final ColorRGBA shadeColor = new ColorRGBA(1f, 1f, 1f, 1f);
    private float cloudCoverage = -1f;
    /** The color of the sun in the sky, null for that of its light. */
    private ColorRGBA sunHue;
    private float sunGlow = 1f;
    private float exposure;
    private float viewScale = 1f;
    /** False until the state is attached, and if the hardware can't do it. */
    private boolean canUseGraph;
    private float shadowStrength = 1f;
    private float seaHeight;
    private boolean seaEnabled = true;
    private boolean isSimple;

    private DirectionalLight sun;
    /** The part of the sun that shines through pale shadows in the frame graph. */
    private DirectionalLight paleSun;
    private Node skies;
    private Geometry sky;
    /** What the sea mirrors, null without a sea. */
    private Geometry mirroredSky;
    private EnvironmentProbeControl probe;
    private FrameGraph graph;
    private FilterPostProcessor post;
    private SunShadowFilter shadows;
    private SSAOFilter occlusion;
    private WaterFilter sea;
    private Filter air;
    private int framesUntilSun = 2;
    private int previousBatchSize = 1;
    private BiFunction<Camera, Geometry, Boolean> previousCulling;

    /** Creates the state with high quality. */
    public DaylightState() {
        this(Quality.HIGH);
    }

    /**
     * Creates the state.
     *
     * @param quality how much work goes into the picture
     */
    public DaylightState(Quality quality) {
        this(new PictureSettings(quality));
    }

    /**
     * Creates the state.
     *
     * @param picture what the player has chosen
     */
    public DaylightState(PictureSettings picture) {
        this.quality = picture.level();
        this.picture = picture;
    }

    /**
     * Changes single stages of the picture while the state is attached.
     *
     * @param picture other choices for the same level
     * @return false if this can't be done without a new state
     */
    public boolean setPicture(PictureSettings picture) {
        if (picture.level() != quality || canUseGraph && isPlain(picture) != (graph == null)) {
            return false;
        }
        if (graph != null) {
            WorldGraph.change(graph, this.picture, picture, createLook());
            WorldGraph.setViewScale(graph, viewScale);
        }
        this.picture = picture;
        return true;
    }

    private boolean isPlain(PictureSettings settings) {
        return quality == Quality.LOW && (isSimple || !seaEnabled) && !settings.hasOwn();
    }

    /**
     * Chooses what depth of field shows sharply, if the player has turned it on. Call it in every frame when the hero does
     * not stand in the middle of the picture. A new choice of the player starts in the middle again.
     *
     * @param x 0 for the left edge of the picture, 1 for the right one
     * @param y 0 for the bottom, 1 for the top
     */
    public void setFocusPoint(float x, float y) {
        if (graph != null) {
            WorldGraph.setFocusPoint(graph, x, y);
        }
    }

    private WorldGraph.Look createLook() {
        return new WorldGraph.Look(GLOW, exposure, FOCUS_HEIGHT, false);
    }

    /**
     * Sets the height of the sea. Has to be called before the state is attached.
     *
     * @param height the world height of the calm sea
     */
    public void setSeaHeight(float height) {
        this.seaHeight = height;
    }

    /**
     * Turns the sea off for levels without one. Has to be called before the state is attached.
     *
     * @param enabled false to draw no sea
     */
    public void setSeaEnabled(boolean enabled) {
        this.seaEnabled = enabled;
    }

    /**
     * Tells that there is little to draw for each pixel, as in levels without a sea. Scaling the picture up takes longer
     * than drawing all of it then, so low quality uses the plain path. Has to be called before the state is attached.
     *
     * @param simple true for a level where measurements show that this is faster
     */
    public void setSimple(boolean simple) {
        isSimple = simple;
    }

    /**
     * Returns the direction that sunlight travels.
     *
     * @return the live vector, to be set before the state is attached
     */
    public Vector3f getSunDirection() {
        return sunDirection;
    }

    /**
     * Sets the light of the sun, for other times of the day. While the state is attached this moves the sun, its
     * shadows and the glow around it in the sky, as often as once per picture. The ambient light stays as it was when
     * the state was attached, because baking it takes too long to do all the time.
     *
     * @param direction the direction that sunlight travels, of any length
     * @param color its color and strength; around 4.5 at noon
     */
    public void setSun(Vector3f direction, ColorRGBA color) {
        sunDirection.set(direction).normalizeLocal();
        sunColor.set(color);
        if (sun != null) {
            applySun();
            sky.getMaterial().setVector3("SunDirection", sunDirection);
            if (mirroredSky != null) {
                mirroredSky.getMaterial().setVector3("SunDirection", sunDirection);
            }
        }
        applySunGlow();
        if (sea != null) {
            sea.setLightDirection(sunDirection);
        }
    }

    /**
     * Sets how the sun is seen in the sky: its disc, the glow around it and its path on the sea. Without this it has the
     * color of its light in full strength, so a sun that rises or sets needs both. Can be called as often as once per
     * picture.
     *
     * @param color its color; only the ratio of the parts counts, so it can't be black
     * @param glow 0 for none, 1 is usual
     */
    public void setSunGlow(ColorRGBA color, float glow) {
        sunHue = color.clone();
        sunGlow = FastMath.saturate(glow);
        applySunGlow();
    }

    /**
     * Returns how the sun is seen in the sky.
     *
     * @return its color, with a strongest part from 0 to 1
     */
    public ColorRGBA getSunGlow() {
        return skyColors.getOrDefault("SunColor", ColorRGBA.White).clone();
    }

    private void applySunGlow() {
        ColorRGBA hue = sunHue == null ? sunColor : sunHue;
        float strongest = Math.max(Math.max(hue.r, hue.g), Math.max(hue.b, 1e-4f));
        ColorRGBA seen = hue.mult(sunGlow / strongest);
        seen.a = 1f;
        skyColors.put("SunColor", seen);
        applySkyColors();
    }

    /**
     * Sets how dark the shadows of the sun are, as often as once per picture.
     *
     * @param strength 1 for shadows without any sunlight, less for pale ones
     */
    public void setShadowStrength(float strength) {
        shadowStrength = FastMath.clamp(strength, 0f, 1f);
        applySun();
    }

    private void applySun() {
        if (sun == null) {
            return;
        }
        sun.setDirection(sunDirection);
        if (graph == null) {
            sun.setColor(sunColor);
            shadows.getRenderer().setShadowIntensity(shadowStrength);
        } else {
            sun.setColor(sunColor.mult(shadowStrength));
            paleSun.setColor(sunColor.mult(1f - shadowStrength));
            // A light with the direction of the sun would have the same shadows.
            paleSun.setDirection(sunDirection.add(0.004f, 0f, -0.004f).normalizeLocal());
            paleSun.setEnabled(shadowStrength < 1f);
        }
    }

    /**
     * Sets the color that the shadows of the sun take on with low quality, where they only darken the finished picture.
     * With the others, shade has the color of the sky by itself. Has to be called before the state is attached.
     *
     * @param color the color, multiplied with that of the surface; white is usual
     */
    public void setShadeColor(ColorRGBA color) {
        shadeColor.set(color);
    }

    /**
     * Sets the colors of the sky, which also decide the ambient light. While the state is attached this only changes
     * the sky that is seen, see {@link #setSun}.
     *
     * @param zenith the color straight above
     * @param horizon the color at the horizon, which also colors distant clouds
     * @param sea the color below the horizon
     */
    public void setSkyColors(ColorRGBA zenith, ColorRGBA horizon, ColorRGBA sea) {
        skyColors.put("Zenith", zenith.clone());
        skyColors.put("Horizon", horizon.clone());
        skyColors.put("Sea", sea.clone());
        applySkyColors();
    }

    private void applySkyColors() {
        if (sky != null) {
            skyColors.forEach(sky.getMaterial()::setColor);
        }
        if (mirroredSky != null) {
            skyColors.forEach(mirroredSky.getMaterial()::setColor);
        }
    }

    /**
     * Sets the look of the clouds. Has to be called before the state is attached.
     *
     * @param lit the color where the sun reaches them
     * @param shaded the color on their dark side
     * @param coverage how much of the sky they cover, from 0 to 1; 0.46 is usual
     */
    public void setClouds(ColorRGBA lit, ColorRGBA shaded, float coverage) {
        skyColors.put("CloudLight", lit.clone());
        skyColors.put("CloudShade", shaded.clone());
        cloudCoverage = coverage;
    }

    /**
     * Sets the colors of the water. Has to be called before the state is attached.
     *
     * @param shallow the color of shallow water
     * @param deep the color of deep water
     * @param light the color of the sunlight on the waves
     */
    public void setSeaColors(ColorRGBA shallow, ColorRGBA deep, ColorRGBA light) {
        seaColor.set(shallow);
        deepSeaColor.set(deep);
        seaLight.set(light);
    }

    /**
     * Makes the whole picture brighter or darker. Has to be called before the state is attached.
     *
     * @param stops how much; each step up doubles the light, 0 is usual
     */
    public void setExposure(float stops) {
        exposure = stops;
    }

    /**
     * Adds a filter for the air, such as {@link FogBankFilter}. It covers land and sea, but not dust, mist and sparks.
     * Has to be called before the state is attached.
     *
     * @param air the filter, or null for clear air
     */
    public void setAir(Filter air) {
        this.air = air;
    }

    /**
     * Returns the quality.
     *
     * @return how much work goes into the picture
     */
    public Quality getQuality() {
        return quality;
    }

    /**
     * Fits shadows and dark corners to how close the camera is, for games that also show their world from very near.
     *
     * @param scale 1 for a person, less when everything is seen from nearer
     */
    public void setViewScale(float scale) {
        viewScale = scale;
        if (graph != null) {
            graph.getTechnique(CascadedSunShadows.class).setDistance(SHADOW_DISTANCE * scale);
            WorldGraph.setViewScale(graph, scale);
        }
        if (shadows != null) {
            shadows.getRenderer().setShadowZExtend(SHADOW_DISTANCE * scale);
            shadows.getRenderer().setShadowZFadeLength(SHADOW_FADE * scale);
        }
        if (occlusion != null) {
            occlusion.setSampleRadius(PLAIN_OCCLUSION_RADIUS * scale);
        }
    }

    /**
     * Returns the frame graph, to change techniques.
     *
     * @return the graph, or null before initialization, with low quality in a simple level, or if the hardware can't use it
     */
    public FrameGraph getFrameGraph() {
        return graph;
    }

    /**
     * Returns the post processor, to add more filters.
     *
     * @return the processor, or null before initialization or with a frame graph
     */
    public FilterPostProcessor getPostProcessor() {
        return post;
    }

    /**
     * Returns the sea.
     *
     * @return the filter, or null without a sea
     */
    public WaterFilter getSea() {
        return sea;
    }

    @Override
    protected void initialize(Application app) {
        AssetManager assets = app.getAssetManager();
        framesUntilSun = 2;
        sun = new DirectionalLight(sunDirection, sunColor);

        Material skyMaterial = assets.loadMaterial("Materials/Nature/Sky.j3m");
        skyMaterial.setVector3("SunDirection", sunDirection);
        skyColors.forEach(skyMaterial::setColor);
        if (cloudCoverage >= 0f) {
            skyMaterial.setFloat("Coverage", cloudCoverage);
        }
        skyMaterial.setFloat("SunDisc", 0f);
        skyMaterial.setFloat("Brightness", AMBIENT_BOOST);
        sky = createSky("sky", skyMaterial);

        probe = new EnvironmentProbeControl(assets, 128);
        probe.tag(sky);
        // The sky changes after the bake. If the display restarts, the first result is used again.
        probe.setRequiredSavableResults(true);

        if (seaEnabled) {
            sea = createSea();
            Material mirrored = skyMaterial.clone();
            mirrored.setBoolean("Mirrored", true);
            mirroredSky = createSky("mirrored sky", mirrored);
        }
        skies = new Node("skies");
        skies.setCullHint(CullHint.Never);
        skies.setShadowMode(ShadowMode.Off);
        skies.addControl(new SkyChoice());
        skies.attachChild(sky);
        if (mirroredSky != null) {
            skies.attachChild(mirroredSky);
        }
        canUseGraph = WorldGraph.isSupported(app.getRenderer());
        graph = isPlain(picture) ? null : createGraph(assets, app.getRenderer());
        if (graph == null) {
            createPost(assets);
        }
        applySun();
    }

    private static Geometry createSky(String name, Material material) {
        Geometry result = new Geometry(name, new Box(1, 1, 1));
        result.setMaterial(material);
        result.setQueueBucket(RenderQueue.Bucket.Sky);
        result.setCullHint(CullHint.Never);
        result.setShadowMode(ShadowMode.Off);
        result.setModelBound(new BoundingBox(Vector3f.ZERO, 1, 1, 1));
        return result;
    }

    /** Shows the sea its own sky. Sits on their parent, because controls of hidden objects are not asked. */
    private final class SkyChoice extends AbstractControl {
        @Override
        protected void controlUpdate(float tpf) {
            // depends only on who looks
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
            if (mirroredSky != null) {
                boolean mirror = MIRROR_VIEW.equals(vp.getName());
                sky.setCullHint(mirror ? CullHint.Always : CullHint.Never);
                mirroredSky.setCullHint(mirror ? CullHint.Never : CullHint.Always);
            }
        }
    }

    /** Returns null if the hardware can't do it. */
    private FrameGraph createGraph(AssetManager assets, Renderer renderer) {
        FrameGraph result = WorldGraph.create(assets, renderer, sun, picture, createLook());
        if (result == null) {
            return null;
        }
        CascadedSunShadows sunShadows = result.getTechnique(CascadedSunShadows.class);
        sunShadows.setDistance(SHADOW_DISTANCE);
        sunShadows.setSplitLambda(SHADOW_LAMBDA);
        if (seaEnabled) {
            result.setTechnique(RenderSlots.WATER, new FilterTechnique(sea));
        }
        if (air != null) {
            result.setTechnique(WorldGraph.AIR, new FilterTechnique(air));
        }
        paleSun = new DirectionalLight();
        return result;
    }

    private void createPost(AssetManager assets) {
        int shadowSize = quality == Quality.LOW ? 1024 : 2048;
        shadows = new SunShadowFilter(assets, shadowSize, Math.min(quality.ordinal() + 2, 4));
        shadows.setLight(sun);
        shadows.setShadeColor(shadeColor);
        shadows.getRenderer().setLambda(SHADOW_LAMBDA);
        shadows.getRenderer().setShadowZExtend(SHADOW_DISTANCE);
        shadows.getRenderer().setShadowZFadeLength(SHADOW_FADE);
        shadows.getRenderer().setEdgesThickness(3);

        post = new FilterPostProcessor(assets);
        post.setNumSamples(quality.samples);
        post.setFrameBufferFormat(Image.Format.RGBA16F); // alpha carries the share of ambient light
        post.addFilter(shadows);
        if (quality != Quality.LOW) {
            occlusion = new SSAOFilter(PLAIN_OCCLUSION_RADIUS, 2.0f, 0.35f, 0.12f);
            occlusion.setApproximateNormals(true); // saves drawing the whole scene once more
            post.addFilter(occlusion);
        }
        if (seaEnabled) {
            post.addFilter(sea);
        }
        if (air != null) {
            post.addFilter(air);
        }
        // Dust, spray and mist come after the sea, which would paint over them.
        post.addFilter(new TranslucentBucketFilter());
        SoftBloomFilter bloom = new SoftBloomFilter();
        bloom.setGlowFactor(GLOW);
        post.addFilter(bloom);
        KHRToneMapFilter toneMap = new KHRToneMapFilter();
        toneMap.setExposure(new Vector3f(exposure, exposure, exposure));
        post.addFilter(toneMap);
        post.addFilter(new FXAAFilter());
    }

    private WaterFilter createSea() {
        WaterFilter filter = new WaterFilter(((SimpleApplication) getApplication()).getRootNode(), sunDirection);
        filter.setWaterHeight(seaHeight);
        filter.setLightColor(seaLight);
        filter.setWaterColor(seaColor);
        filter.setDeepWaterColor(deepSeaColor);
        filter.setColorExtinction(new Vector3f(5f, 11f, 16f));
        filter.setWaterTransparency(0.22f);
        filter.setMaxAmplitude(0.35f);
        filter.setWaveScale(0.012f);
        filter.setSpeed(0.55f);
        // only at the edge of the water: with more, a swimmer just below the surface turns white
        filter.setFoamExistence(new Vector3f(0.02f, 0.13f, 0.6f));
        filter.setFoamIntensity(0.32f);
        filter.setShoreHardness(0.8f);
        filter.setRefractionStrength(0.05f);
        filter.setRefractionConstant(0.12f);
        filter.setSunScale(1.6f);
        filter.setShininess(0.25f);
        filter.setCausticsIntensity(0.35f);
        filter.setWindDirection(new Vector2f(0.7f, 0.4f));
        filter.setUseHQShoreline(quality != Quality.LOW);
        filter.setReflectionMapSize(quality.compareTo(Quality.HIGH) >= 0 ? 1024 : 512);
        return filter;
    }

    @Override
    protected void cleanup(Application app) {
        sun = null;
        paleSun = null;
        skies = null;
        sky = null;
        mirroredSky = null;
        probe = null;
        sea = null;
        shadows = null;
        occlusion = null;
        post = null;
        graph = null;
    }

    @Override
    protected void onEnable() {
        Node root = ((SimpleApplication) getApplication()).getRootNode();
        RenderManager renderManager = getApplication().getRenderManager();
        previousBatchSize = renderManager.getSinglePassLightBatchSize();
        renderManager.setSinglePassLightBatchSize(LIGHTS_PER_PASS);
        previousCulling = InstancedGeometry.getInstanceCullingFunction();
        InstancedGeometry.setInstanceCullingFunction(new InstanceCulling(
                getApplication().getCamera(), quality.getDetailDistance()));
        root.addLight(sun);
        root.attachChild(skies);
        root.addControl(probe);
        if (graph == null) {
            getApplication().getViewPort().addProcessor(post);
        } else {
            root.addLight(paleSun);
            getApplication().getViewPort().setPipeline(graph);
        }
    }

    @Override
    protected void onDisable() {
        Node root = ((SimpleApplication) getApplication()).getRootNode();
        getApplication().getRenderManager().setSinglePassLightBatchSize(previousBatchSize);
        InstancedGeometry.setInstanceCullingFunction(previousCulling);
        if (graph == null) {
            getApplication().getViewPort().removeProcessor(post);
        } else {
            root.removeLight(paleSun);
            getApplication().getViewPort().setPipeline(null);
            graph.cleanup(getApplication().getRenderManager());
        }
        root.removeControl(probe);
        root.removeLight(probe);
        skies.removeFromParent();
        root.removeLight(sun);
    }

    @Override
    public void update(float tpf) {
        // The probe is baked in the first frame without the sun disc, because the sun is a light already.
        if (framesUntilSun > 0 && --framesUntilSun == 0) {
            sky.getMaterial().setFloat("SunDisc", 30f);
            if (mirroredSky != null) {
                mirroredSky.getMaterial().setFloat("SunDisc", 30f);
                mirroredSky.getMaterial().setFloat("Brightness", 1f);
            }
            sky.getMaterial().setFloat("Brightness", 1f);
        }
    }
}
