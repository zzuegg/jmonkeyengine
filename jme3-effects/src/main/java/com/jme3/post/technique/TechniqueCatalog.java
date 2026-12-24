/*
 * Copyright (c) 2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.post.technique;

import com.jme3.renderer.Renderer;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlot;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.RenderTechnique;
import com.jme3.renderer.framegraph.technique.ProbeGlobalIllumination;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Lists which techniques can be used in which slot of a {@link FrameGraph}, for example for
 * the settings menu of a game or for an editor. A new catalog holds the techniques of the
 * engine that work without further information, and more can be added:
 * <pre>
 * TechniqueCatalog catalog = new TechniqueCatalog();
 * catalog.add(RenderSlots.BLOOM, "Anime glow", AnimeBloom::new);
 * for (TechniqueCatalog.Choice choice : catalog.getChoices(RenderSlots.BLOOM)) {
 *     menu.add(choice.getName(), () -&gt; choice.use(graph));
 * }
 * </pre>
 * How good and how slow they are is up to {@link FrameGraph#setQuality}.
 */
public class TechniqueCatalog {

    /** A technique that can be used in a slot. */
    public static final class Choice {

        private final RenderSlot slot;
        private final String name;
        private final Supplier<? extends RenderTechnique> factory;

        private Choice(RenderSlot slot, String name, Supplier<? extends RenderTechnique> factory) {
            this.slot = slot;
            this.name = name;
            this.factory = factory;
        }

        public RenderSlot getSlot() {
            return slot;
        }

        /**
         * Returns the name to show to players, in English.
         *
         * @return the name, unique in its slot (not null)
         */
        public String getName() {
            return name;
        }

        /**
         * Creates the technique with its default settings.
         *
         * @return a new instance
         */
        public RenderTechnique create() {
            return Objects.requireNonNull(factory.get(), "technique");
        }

        /**
         * Tests whether the technique works on this computer.
         *
         * @param renderer the renderer of the application (not null)
         * @return true if it works
         */
        public boolean isSupported(Renderer renderer) {
            return create().isSupported(renderer);
        }

        /**
         * Puts a new instance into the slot, in place of all techniques that are there.
         *
         * @param graph the graph to change (not null)
         * @return the new technique
         */
        public RenderTechnique use(FrameGraph graph) {
            RenderTechnique technique = create();
            graph.setTechnique(slot, technique);
            return technique;
        }

        @Override
        public String toString() {
            return slot + ": " + name;
        }
    }

    private final Map<RenderSlot, Map<String, Choice>> choices = new LinkedHashMap<>();

    /** Creates a catalog with the techniques of the engine. */
    public TechniqueCatalog() {
        add(RenderSlots.AMBIENT_OCCLUSION, "Fast", FastAmbientOcclusion::new);
        add(RenderSlots.AMBIENT_OCCLUSION, "Ground truth", GroundTruthAmbientOcclusion::new);
        add(RenderSlots.AMBIENT_OCCLUSION, "Ray traced", RayTracedAmbientOcclusion::new);
        add(RenderSlots.GLOBAL_ILLUMINATION, "Light probes", ProbeGlobalIllumination::new);
        add(RenderSlots.GLOBAL_ILLUMINATION, "Screen space", ScreenSpaceGlobalIllumination::new);
        add(RenderSlots.SUBSURFACE_SCATTERING, "Separable", SubsurfaceScattering::new);
        add(RenderSlots.SUBSURFACE_SCATTERING, "Disc", DiscSubsurfaceScattering::new);
        add(RenderSlots.REFLECTIONS, "Screen space", ScreenSpaceReflections::new);
        add(RenderSlots.REFLECTIONS, "Flat mirrors", PlanarReflections::new);
        add(RenderSlots.REFLECTIONS, "Ray traced", RayTracedReflections::new);
        add(RenderSlots.VOLUMETRICS, "Volumetric light", VolumetricLight::new);
        add(RenderSlots.VOLUMETRICS, "Height fog", HeightFog::new);
        add(RenderSlots.ANTI_ALIASING, "Temporal", TemporalAntiAliasing::new);
        add(RenderSlots.ANTI_ALIASING, "SMAA", Smaa::new);
        add(RenderSlots.ANTI_ALIASING, "FXAA", Fxaa::new);
        add(RenderSlots.ANTI_ALIASING, "Upscaling only", SpatialUpscaling::new);
        add(RenderSlots.DEPTH_OF_FIELD, "Lens", DepthOfField::new);
        add(RenderSlots.DEPTH_OF_FIELD, "Fast", FastDepthOfField::new);
        add(RenderSlots.MOTION_BLUR, "Shutter", MotionBlur::new);
        add(RenderSlots.MOTION_BLUR, "Fast", FastMotionBlur::new);
        add(RenderSlots.EXPOSURE, "Automatic", AutoExposure::new);
        add(RenderSlots.EXPOSURE, "Average", AverageExposure::new);
        add(RenderSlots.EXPOSURE, "Camera", CameraExposure::new);
        add(RenderSlots.BLOOM, "Soft", MipBloom::new);
        add(RenderSlots.BLOOM, "Lens with streaks", FftBloom::new);
        add(RenderSlots.BLOOM, "Neon", ThresholdBloom::new);
        add(RenderSlots.LENS_FLARES, "Reflections", LensFlares::new);
        add(RenderSlots.TONE_MAPPING, "AgX", () -> new ToneMapping(ToneMapping.Curve.AGX));
        add(RenderSlots.TONE_MAPPING, "AgX punchy", () -> new ToneMapping(ToneMapping.Curve.AGX_PUNCHY));
        add(RenderSlots.TONE_MAPPING, "ACES", () -> new ToneMapping(ToneMapping.Curve.ACES));
        add(RenderSlots.TONE_MAPPING, "Neutral", () -> new ToneMapping(ToneMapping.Curve.NEUTRAL));
        add(RenderSlots.TONE_MAPPING, "Filmic", () -> new ToneMapping(ToneMapping.Curve.FILMIC));
        add(RenderSlots.TONE_MAPPING, "Reinhard", () -> new ToneMapping(ToneMapping.Curve.REINHARD));
        add(RenderSlots.TONE_MAPPING, "AgX, local", LocalToneMapping::new);
        add(RenderSlots.SHARPENING, "Crisp", Sharpening::new);
        add(RenderSlots.LENS_EFFECTS, "Film", LensEffects::new);
    }

    /**
     * Adds a technique, or replaces the one with the same name in the same slot.
     *
     * @param slot the slot it is for (not null)
     * @param name the name to show to players (not null)
     * @param factory creates a new instance each time (not null)
     */
    public final void add(RenderSlot slot, String name, Supplier<? extends RenderTechnique> factory) {
        Objects.requireNonNull(slot, "slot");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(factory, "factory");
        choices.computeIfAbsent(slot, key -> new LinkedHashMap<>()).put(name, new Choice(slot, name, factory));
    }

    /**
     * Removes a technique.
     *
     * @param slot the slot it is for
     * @param name its name
     * @return false if there was none
     */
    public boolean remove(RenderSlot slot, String name) {
        Map<String, Choice> inSlot = choices.get(slot);
        if (inSlot == null || inSlot.remove(name) == null) {
            return false;
        }
        if (inSlot.isEmpty()) {
            choices.remove(slot);
        }
        return true;
    }

    /**
     * Returns the slots that have at least one technique.
     *
     * @return an unmodifiable view, in the order they were added
     */
    public Collection<RenderSlot> getSlots() {
        return Collections.unmodifiableSet(choices.keySet());
    }

    /**
     * Returns the techniques for a slot.
     *
     * @param slot the slot
     * @return a new list, empty if there are none
     */
    public List<Choice> getChoices(RenderSlot slot) {
        return new ArrayList<>(choices.getOrDefault(slot, Collections.emptyMap()).values());
    }

    /**
     * Finds a technique, for example from the saved settings of a game.
     *
     * @param slot the slot it is for
     * @param name its name
     * @return the technique, or null if there is none with this name
     */
    public Choice find(RenderSlot slot, String name) {
        return choices.getOrDefault(slot, Collections.emptyMap()).get(name);
    }
}
