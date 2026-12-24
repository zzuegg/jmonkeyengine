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
package com.jme3.editor;

import com.jme3.asset.AssetManager;
import com.jme3.decal.Decal;
import com.jme3.decal.DecalTechnique;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.post.technique.GroundTruthAmbientOcclusion;
import com.jme3.post.technique.MipBloom;
import com.jme3.post.technique.TemporalAntiAliasing;
import com.jme3.post.technique.ToneMapping;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.framegraph.RenderSlots;
import com.jme3.renderer.framegraph.technique.CascadedSunShadows;
import com.jme3.renderer.framegraph.technique.DeferredLighting;
import com.jme3.renderer.framegraph.technique.ForwardLighting;
import com.jme3.renderer.framegraph.technique.LampShadows;
import com.jme3.scene.Spatial;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * How the view shows the scene: its lighting, the grid, and light for scenes
 * that have none. None of it becomes a part of the scene.
 */
final class SceneLook {

    /** The name of the light that shadows get in a scene without a sun, because they can't be without a light. */
    private static final String NO_SUN = "No sun";

    private final SceneDocument document;
    private final ViewPort viewPort;
    private final RenderManager renderManager;
    private final AssetManager assetManager;
    private final GridTechnique grid = new GridTechnique();
    private final DirectionalLight studioSun = new DirectionalLight(new Vector3f(0.7f, -1, -0.3f).normalizeLocal(),
            ColorRGBA.White.mult(2.2f));
    private final AmbientLight studioAmbient = new AmbientLight(new ColorRGBA(0.4f, 0.42f, 0.48f, 1));
    /** For scenes without a frame graph of their own. */
    private final FrameGraph usual;
    /** Costs time even without any decals, so it is off then. */
    private final List<DecalTechnique> usualDecals;
    /** Shows the plain colors of the materials. */
    private final FrameGraph plain;
    private FrameGraph graph;
    /** The shadows whose light is replaced while the scene is shown, the light they had, and the one they have now. */
    private CascadedSunShadows shadows;
    private DirectionalLight savedSun;
    private DirectionalLight shownSun;
    private final Supplier<LightProbe> skyMaker;
    private LightProbe studioSky;
    private boolean modern = true;
    private boolean studio = true;
    private boolean studioShown;
    private final SkyView sky;
    /** The light that is not a part of the scene. */
    private List<Light> added = List.of();
    private boolean playing;
    private final Mirrors mirrors = new Mirrors();

    SceneLook(SceneDocument document, ViewPort viewPort, RenderManager renderManager, AssetManager assetManager,
            Supplier<LightProbe> skyMaker, Function<Spatial, LightProbe> skyLighter) {
        this.document = document;
        this.viewPort = viewPort;
        this.renderManager = renderManager;
        this.skyMaker = skyMaker;
        this.assetManager = assetManager;
        sky = new SkyView(document, viewPort, renderManager, assetManager, skyLighter);
        studioSun.setName("Studio sun");
        viewPort.setBackgroundColor(new ColorRGBA(0.02f, 0.022f, 0.027f, 1));
        usual = create();
        plain = new FrameGraph(assetManager);
        plain.setTechnique(RenderSlots.DECALS, new DecalTechnique());
        usualDecals = List.of(usual.getTechnique(DecalTechnique.class), plain.getTechnique(DecalTechnique.class));
        document.onChange(() -> findDecals(document.getRoot()));
        findDecals(document.getRoot());
        plain.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping(ToneMapping.Curve.CLAMP));
        plain.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
        show(usual);
    }

    /** Makes the frame graph that scenes start with. */
    FrameGraph create() {
        FrameGraph result = new FrameGraph(assetManager);
        result.setTechnique(RenderSlots.LIGHTING, new DeferredLighting(), new ForwardLighting());
        result.setTechnique(RenderSlots.DECALS, new DecalTechnique());
        result.setTechnique(RenderSlots.AMBIENT_OCCLUSION, new GroundTruthAmbientOcclusion());
        result.setTechnique(RenderSlots.SHADOWS, createSunShadows());
        result.addTechnique(RenderSlots.SHADOWS, new LampShadows());
        result.setTechnique(RenderSlots.BLOOM, new MipBloom());
        result.setTechnique(RenderSlots.TONE_MAPPING, new ToneMapping());
        result.setTechnique(RenderSlots.ANTI_ALIASING, new TemporalAntiAliasing());
        return result;
    }

    /** Makes shadows of the sun of the scene, or of any sun that it gets later. */
    CascadedSunShadows createSunShadows() {
        DirectionalLight sun = document.getSun();
        if (sun == null) {
            sun = new DirectionalLight();
            sun.setName(NO_SUN);
        }
        return new CascadedSunShadows(sun);
    }

    /** Drawing them costs time, also if there are none. */
    private void findDecals(Spatial scene) {
        boolean[] found = new boolean[1];
        scene.depthFirstTraversal(part -> found[0] |= part instanceof Decal);
        usualDecals.forEach(technique -> technique.setEnabled(found[0]));
    }

    /** Tells whether decals can be seen. */
    boolean showsDecals() {
        FrameGraph own = document.getShownLighting();
        DecalTechnique technique = own == null ? null : own.getTechnique(DecalTechnique.class);
        return own == null || technique != null && technique.isEnabled();
    }

    private void show(FrameGraph next) {
        if (graph != null) {
            graph.removeTechnique(grid);
        }
        if (shadows != null && shadows.getLight() == shownSun) {
            shadows.setLight(savedSun);
        }
        shadows = null;
        if (graph != null && graph != next) {
            // It would keep its textures as large as the view.
            graph.cleanup(renderManager);
        }
        graph = next;
        viewPort.setPipeline(next);
        graph.addTechnique(RenderSlots.FINISHING, grid);
    }

    /**
     * Takes everything out of the frame graph of the scene that belongs to the
     * editor, before it is saved. The next frame has it again.
     */
    void release() {
        SceneSky.update(document);
        if (graph != null) {
            graph.removeTechnique(grid);
        }
        if (shadows != null && shadows.getLight() == shownSun) {
            // If its sun has been deleted, or it never had one, it belongs to the one that is there.
            boolean lost = NO_SUN.equals(savedSun.getName()) || document.knows(savedSun);
            DirectionalLight sun = document.getSun();
            shadows.setLight(isInScene(savedSun) || !lost || sun == null ? savedSun : sun);
            shownSun = shadows.getLight();
        }
    }

    SkyView getSky() {
        return sky;
    }

    private LightProbe getStudioSky() {
        if (studioSky == null) {
            studioSky = skyMaker.get();
        }
        return studioSky;
    }

    private boolean isInScene(DirectionalLight light) {
        return document.getLights().contains(light);
    }

    /** Lets the shadows follow the sun that is there, without changing which light the scene has chosen. */
    private void updateSun() {
        CascadedSunShadows now = graph.getTechnique(CascadedSunShadows.class);
        if (now != shadows || now != null && now.getLight() != shownSun) {
            shadows = now;
            savedSun = now == null ? null : now.getLight();
            shownSun = savedSun;
        }
        if (shadows == null) {
            return;
        }
        DirectionalLight next = savedSun;
        if (!isInScene(savedSun)) {
            DirectionalLight sun = studioShown ? studioSun : document.getSun();
            next = sun == null ? savedSun : sun;
        }
        if (next != shownSun) {
            shownSun = next;
            shadows.setLight(next);
        }
    }

    boolean isModern() {
        return modern;
    }

    /** Chooses between all effects of a modern game, and the plain colors of the materials. */
    void setModern(boolean modern) {
        this.modern = modern;
    }

    void setGridShown(boolean shown) {
        grid.setShown(shown);
    }

    /** Chooses whether scenes without lights are lit. */
    void setStudio(boolean on) {
        studio = on;
    }

    /** Tells whether the light in the picture is not a part of the scene. */
    boolean isStudioShown() {
        return studioShown;
    }

    /** Follows the lights of the scene. Call it once a frame. */
    void update() {
        sky.update();
        studioShown = studio && document.getLights().isEmpty() && SceneSky.of(document.getShown()) == null;
        LightProbe fromSky = sky.getLight();
        List<Light> wanted = studioShown ? List.of(studioSun, studioAmbient, getStudioSky())
                : fromSky != null ? List.of(fromSky) : List.of();
        if (!wanted.equals(added)) {
            added = wanted;
            document.setStudioLights(wanted);
        }
        if (document.getStage() != document.getRoot()) {
            // Controls of a game can add some at any time.
            findDecals(document.getStage());
            playing = true;
        } else if (playing) {
            findDecals(document.getRoot());
            playing = false;
        }
        FrameGraph own = document.getShownLighting();
        if (modern && Mirrors.isShown(own)) {
            mirrors.update(document.getShown());
        }
        FrameGraph next = !modern ? plain : own != null ? own : usual;
        if (next != graph || graph.getTechnique(GridTechnique.class) == null) {
            show(next);
        }
        updateSun();
    }
}
