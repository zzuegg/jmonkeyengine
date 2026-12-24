package org.jmonkeyengine.games.shared.world;

import com.jme3.asset.AssetManager;
import com.jme3.light.DirectionalLight;
import com.jme3.math.FastMath;
import com.jme3.post.technique.AdaptiveExposure;
import com.jme3.post.technique.Bloom;
import com.jme3.post.technique.FastAmbientOcclusion;
import com.jme3.post.technique.FogTechnique;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.LensBlur;
import com.jme3.post.technique.ScreenSpaceGlobalIllumination;
import com.jme3.post.technique.TechniqueCatalog;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ThresholdBloom;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.ForwardTransparency;
import com.jme3.renderer.framegraph.technique.GBufferGeometry;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;

/**
 * The way both games draw a world: any number of lamps, soft shadows of the sun, ambient occlusion that leaves sunlight
 * alone, edges smoothed over time, and glow and exposure in the full range of brightness.
 *
 * <p>All parts are techniques of a {@link FrameGraph}, and players can choose versions of them, see {@link PictureStage}.
 * What a material needs for them is written in ShaderLib/SceneLight.glsllib. Lamps are normal point and spot lights with a
 * radius; there is no limit for one object as long as its material takes part.
 */
public final class WorldGraph {

    /** The transparent bucket: glass, fur and halos, which lie under the sea and in the fog. */
    public static final RenderSlot COVERED = new RenderSlot("Covered");
    /** Fog and hanging water, over the sea and under the translucent bucket with its dust, spray and mist. */
    public static final RenderSlot AIR = new RenderSlot("Air");
    /** How far the picture adapts to its brightness, in stops. Nights stay dark. */
    private static final float DARKEN_AT_MOST = 0.1f;
    private static final float BRIGHTEN_AT_MOST = 0.1f;
    /** How far corners darken each other, in metres. */
    private static final float OCCLUSION_RADIUS = 1.6f;
    /** How much ambient light the materials of the engine are taken to have, as in ShaderLib/AmbientShare.glsllib. */
    private static final float UNKNOWN_AMBIENT_SHARE = 0.36f;

    /** Real lenses need a wide aperture for a blur that can be seen from some metres away. */
    private static final float F_STOP = 0.2f;
    /** Players still have to see what comes, so the blur stays small. Relative to the height of the picture. */
    private static final float MOST_BLUR = 0.006f;
    /** Haze hides half of what is this many metres away. */
    private static final float HAZE_DISTANCE = 450f;
    /** How far the beams in the haze reach, in metres. */
    private static final float BEAM_DISTANCE = 120f;
    /** Neon adds light, unlike the other kinds of glow. */
    private static final float NEON = 5f;

    /**
     * What a game wants from its picture, whatever the player chooses.
     *
     * @param glow the part of the light that glows
     * @param exposure how much brighter the picture is, in stops
     * @param focusHeight what the camera looks at, as a part of the height of the picture from below
     * @param isWide whether the player moves fast through a wide and flat world
     */
    public record Look(float glow, float exposure, float focusHeight, boolean isWide) {
    }

    private WorldGraph() {
    }

    /** @return whether the hardware can draw this way. If not, nothing but the level changes the picture. */
    public static boolean isSupported(Renderer renderer) {
        return new CascadedSunShadows(new DirectionalLight()).isSupported(renderer)
                && new ForwardPlusLighting().isSupported(renderer) && new TemporalAntiAliasing().isSupported(renderer)
                && new ToneMapping().isSupported(renderer);
    }

    /**
     * Creates a graph for a view port.
     *
     * @param assets loads the shaders
     * @param renderer tells what the hardware can do
     * @param sun the light that casts shadows
     * @param settings what the player has chosen
     * @param look what the game wants
     * @return the graph, or null if the hardware can't do it
     */
    public static FrameGraph create(AssetManager assets, Renderer renderer, DirectionalLight sun, PictureSettings settings,
            Look look) {
        if (!isSupported(renderer)) {
            return null;
        }
        CascadedSunShadows shadows = new CascadedSunShadows(sun);
        ForwardPlusLighting lighting = new ForwardPlusLighting();
        FrameGraph graph = new FrameGraph(assets);
        shadows.setMapSize(settings.level() == Quality.LOW ? 1024 : 2048);
        if (settings.level().compareTo(Quality.HIGH) >= 0) {
            shadows.setCascadeCount(4);
        } else {
            shadows.setCascadeCount(2);
            shadows.setMaxSoftness(0f);
        }
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        graph.setTechnique(RenderSlots.LIGHTING, lighting);

        graph.addSlotBefore(RenderSlots.WATER, COVERED);
        graph.addSlotAfter(RenderSlots.WATER, AIR);
        graph.setTechnique(COVERED, new ForwardTransparency(Bucket.Transparent));
        graph.setTechnique(RenderSlots.TRANSPARENCY, new ForwardTransparency(Bucket.Translucent));
        for (PictureStage stage : PictureStage.values()) {
            apply(graph, stage, settings.get(stage), look);
        }
        return graph;
    }

    /**
     * Changes a graph that is in use to other choices for the same level. Stages that stay the same keep what they
     * know from earlier pictures.
     *
     * @param graph a graph that this class has created
     * @param before what the player had chosen
     * @param now what the player has chosen
     * @param look what the game wants
     */
    public static void change(FrameGraph graph, PictureSettings before, PictureSettings now, Look look) {
        if (before.level() != now.level()) {
            throw new IllegalArgumentException("Another level needs another graph: " + before + ", " + now);
        }
        for (PictureStage stage : PictureStage.values()) {
            if (!before.get(stage).equals(now.get(stage))) {
                apply(graph, stage, now.get(stage), look);
            }
        }
    }

    private static void apply(FrameGraph graph, PictureStage stage, PictureSettings.Choice choice, Look look) {
        if (stage == PictureStage.SIZE) {
            graph.setRenderScale(renderScale(choice.version()));
            return;
        }
        TechniqueCatalog.Choice found = stage.find(choice.version());
        RenderTechnique technique = found == null ? null : found.create();
        if (technique != null) {
            technique.setQuality(choice.quality());
            adjust(technique, look);
        }
        graph.setTechnique(stage.slot(), technique);
        if (stage == PictureStage.BOUNCED_LIGHT) {
            // Only this one reads what the surfaces are like from the picture.
            graph.setTechnique(RenderSlots.GEOMETRY,
                    technique instanceof ScreenSpaceGlobalIllumination ? new GBufferGeometry() : null);
        }
    }

    /** @return how wide the drawn picture is, compared to the finished one */
    public static float renderScale(String version) {
        return switch (version) {
            case PictureStage.HALF -> 0.5f;
            case PictureStage.TWO_THIRDS -> 0.67f;
            default -> 1f;
        };
    }

    /** Fits a technique to the materials and sizes of the games. */
    private static void adjust(RenderTechnique technique, Look look) {
        if (technique instanceof GroundTruthAmbientOcclusion occlusion) {
            occlusion.setAmbientShareInAlpha(true);
            occlusion.setUnknownAmbientShare(UNKNOWN_AMBIENT_SHARE);
            occlusion.setRadius(OCCLUSION_RADIUS);
        } else if (technique instanceof FastAmbientOcclusion occlusion) {
            occlusion.setAmbientShareInAlpha(true);
            occlusion.setUnknownAmbientShare(UNKNOWN_AMBIENT_SHARE);
            occlusion.setRadius(OCCLUSION_RADIUS);
        } else if (technique instanceof ProbeGlobalIllumination bouncedLight) {
            bouncedLight.setLevels(3);
            if (look.isWide()) {
                // Light has to be there before the player is.
                bouncedLight.setSpacing(4f);
                bouncedLight.setProbeCount(16, 4, 16);
            } else {
                bouncedLight.setSpacing(2f);
            }
            // Shade under trees is a little brighter than in reality, as in the other settings.
            bouncedLight.setIntensity(1.4f);
            bouncedLight.setSmallestObject(4.5f);
            bouncedLight.setDrawCallsPerFrame(1000);
            // The models for far away are enough.
            bouncedLight.setFilter(geometry -> !Integer.valueOf(InstanceCulling.NEAR).equals(
                    geometry.getUserData(InstanceCulling.DETAIL)));
        } else if (technique instanceof FogTechnique haze) {
            haze.setDensity(FastMath.log(2f) / HAZE_DISTANCE);
            haze.setDistance(BEAM_DISTANCE);
        } else if (technique instanceof LensBlur lens) {
            lens.setFStop(F_STOP);
            lens.setMaxRadius(MOST_BLUR);
            lens.setFocusPoint(0.5f, look.focusHeight());
        } else if (technique instanceof AdaptiveExposure exposure) {
            exposure.setLimits(-DARKEN_AT_MOST, BRIGHTEN_AT_MOST);
        } else if (technique instanceof ThresholdBloom neon) {
            neon.setIntensity(NEON * look.glow());
        } else if (technique instanceof Bloom glow) {
            glow.setIntensity(look.glow());
        } else if (technique instanceof ToneMapping colors) {
            colors.setExposure(look.exposure());
        }
    }

    /**
     * Fits what depends on sizes to how close the camera is.
     *
     * @param graph a graph that this class has created
     * @param scale 1 for a person, less when everything is seen from nearer
     */
    public static void setViewScale(FrameGraph graph, float scale) {
        RenderTechnique occlusion = graph.getTechnique(RenderSlots.AMBIENT_OCCLUSION);
        if (occlusion instanceof GroundTruthAmbientOcclusion exact) {
            exact.setRadius(OCCLUSION_RADIUS * scale);
        } else if (occlusion instanceof FastAmbientOcclusion fast) {
            fast.setRadius(OCCLUSION_RADIUS * scale);
        }
        if (graph.getTechnique(RenderSlots.DEPTH_OF_FIELD) instanceof LensBlur lens) {
            lens.setUnitsPerMeter(scale);
        }
    }

    /**
     * Chooses what depth of field shows sharply. Does nothing if the player has turned it off.
     *
     * @param graph a graph that this class has created
     * @param x 0 for the left edge of the picture, 1 for the right one
     * @param y 0 for the bottom, 1 for the top
     */
    static void setFocusPoint(FrameGraph graph, float x, float y) {
        if (graph.getTechnique(RenderSlots.DEPTH_OF_FIELD) instanceof LensBlur lens) {
            lens.setFocusPoint(FastMath.saturate(x), FastMath.saturate(y));
        }
    }
}
