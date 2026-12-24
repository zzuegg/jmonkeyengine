package org.jmonkeyengine.games.shared.world;

import com.jme3.asset.AssetManager;
import com.jme3.light.DirectionalLight;
import com.jme3.post.technique.AutoExposure;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.ForwardPlusLighting;
import com.jme3.renderer.framegraph.technique.ForwardTransparency;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import org.jmonkeyengine.games.shared.world.DaylightState.Quality;

/**
 * The way both games draw a world with medium and high quality: any number of lamps, soft shadows of the sun, ambient
 * occlusion that leaves sunlight alone, edges smoothed over time, and glow and exposure in the full range of brightness.
 *
 * <p>All parts are techniques of a {@link FrameGraph} and can be adjusted, replaced or removed. What a material needs
 * for them is written in ShaderLib/SceneLight.glsllib. Lamps are normal point and spot lights with a radius; there is no
 * limit for one object as long as its material takes part.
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
    static final float OCCLUSION_RADIUS = 1.6f;
    /** How much ambient light the materials of the engine are taken to have, as in ShaderLib/AmbientShare.glsllib. */
    private static final float UNKNOWN_AMBIENT_SHARE = 0.36f;

    /** Medium quality draws a smaller picture, and the anti-aliasing puts a full one together from several of them. */
    private static final float MEDIUM_RENDER_SCALE = 0.67f;

    private WorldGraph() {
    }

    /**
     * Creates a graph for a view port.
     *
     * @param assets loads the shaders
     * @param renderer tells what the hardware can do
     * @param sun the light that casts shadows
     * @param quality medium or better; low is meant for the plain path of the engine
     * @return the graph, or null if the hardware can't do it
     */
    public static FrameGraph create(AssetManager assets, Renderer renderer, DirectionalLight sun, Quality quality) {
        CascadedSunShadows shadows = new CascadedSunShadows(sun);
        ForwardPlusLighting lighting = new ForwardPlusLighting();
        TemporalAntiAliasing antiAliasing = new TemporalAntiAliasing();
        ToneMapping toneMapping = new ToneMapping(ToneMapping.Curve.NEUTRAL);
        if (!shadows.isSupported(renderer) || !lighting.isSupported(renderer) || !antiAliasing.isSupported(renderer)
                || !toneMapping.isSupported(renderer)) {
            return null;
        }
        FrameGraph graph = new FrameGraph(assets);
        shadows.setMapSize(2048);
        boolean detailed = quality.compareTo(Quality.HIGH) >= 0;
        if (detailed) {
            shadows.setCascadeCount(4);
        } else {
            shadows.setCascadeCount(2);
            shadows.setMaxSoftness(0f);
            graph.setRenderScale(MEDIUM_RENDER_SCALE);
        }
        graph.setTechnique(RenderSlots.SHADOWS, shadows);
        graph.setTechnique(RenderSlots.LIGHTING, lighting);
        if (quality == Quality.ULTRA) {
            ProbeGlobalIllumination bouncedLight = new ProbeGlobalIllumination();
            bouncedLight.setSpacing(2f);
            bouncedLight.setLevels(3);
            // Shade under trees is a little brighter than in reality, as in the other settings.
            bouncedLight.setIntensity(1.4f);
            bouncedLight.setSmallestObject(4.5f);
            bouncedLight.setDrawCallsPerFrame(1000);
            // The models for far away are enough.
            bouncedLight.setFilter(geometry -> !Integer.valueOf(InstanceCulling.NEAR).equals(
                    geometry.getUserData(InstanceCulling.DETAIL)));
            // Left out if the hardware can't do it.
            graph.setTechnique(RenderSlots.GLOBAL_ILLUMINATION, bouncedLight);
        }

        GroundTruthAmbientOcclusion occlusion = new GroundTruthAmbientOcclusion();
        occlusion.setAmbientShareInAlpha(true);
        occlusion.setUnknownAmbientShare(UNKNOWN_AMBIENT_SHARE);
        occlusion.setRadius(OCCLUSION_RADIUS);
        occlusion.setQuality(detailed ? com.jme3.renderer.framegraph.Quality.HIGH
                : com.jme3.renderer.framegraph.Quality.LOW);
        graph.setTechnique(RenderSlots.AMBIENT_OCCLUSION, occlusion);

        graph.addSlotBefore(RenderSlots.WATER, COVERED);
        graph.addSlotAfter(RenderSlots.WATER, AIR);
        graph.setTechnique(COVERED, new ForwardTransparency(Bucket.Transparent));
        graph.setTechnique(RenderSlots.TRANSPARENCY, new ForwardTransparency(Bucket.Translucent));

        graph.setTechnique(RenderSlots.ANTI_ALIASING, antiAliasing);
        AutoExposure exposure = new AutoExposure();
        exposure.setLimits(-DARKEN_AT_MOST, BRIGHTEN_AT_MOST);
        graph.setTechnique(RenderSlots.EXPOSURE, exposure);
        graph.setTechnique(RenderSlots.BLOOM, new MipBloom());
        graph.setTechnique(RenderSlots.TONE_MAPPING, toneMapping);
        return graph;
    }
}
