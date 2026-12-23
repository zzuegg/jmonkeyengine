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
import com.jme3.environment.FastLightProbeFactory;
import com.jme3.light.LightProbe;
import com.jme3.material.Material;
import com.jme3.material.RenderState.FaceCullMode;
import com.jme3.math.ColorRGBA;
import com.jme3.math.Vector3f;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial.CullHint;
import com.jme3.scene.Spatial;
import com.jme3.scene.shape.Box;
import com.jme3.texture.TextureCubeMap;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Takes the pictures of the scene with which light probes light it. */
final class ProbeBaker {

    /** The width of the pictures. The engine makes sharper ones only for mirrors. */
    private static final int SIZE = 128;
    private static final float NEAR = 0.05f;
    private static final float FAR = 1000;

    private final SceneDocument document;
    private final SceneFiles files;
    private final RenderManager renderManager;
    private final AssetManager assetManager;
    private final Supplier<Geometry> skyMaker;

    /**
     * Creates it.
     *
     * @param skyMaker creates the sky of the scene, or null if it has none
     */
    ProbeBaker(SceneDocument document, SceneFiles files, RenderManager renderManager, AssetManager assetManager,
            Supplier<Geometry> skyMaker) {
        this.skyMaker = skyMaker;
        this.document = document;
        this.files = files;
        this.renderManager = renderManager;
        this.assetManager = assetManager;
    }

    /** What a probe has seen. */
    private static final class Picture {
        private final TextureCubeMap map;
        private final Vector3f[] coefficients;
        private final int mipMaps;
        private final boolean ready;

        private Picture(LightProbe probe) {
            map = probe.getPrefilteredEnvMap();
            coefficients = probe.getShCoeffs();
            mipMaps = probe.getNbMipMaps();
            ready = probe.isReady();
        }

        private void give(LightProbe probe) {
            probe.setPrefilteredMap(map);
            probe.setShCoeffs(coefficients);
            probe.setNbMipMaps(mipMaps);
            probe.setReady(ready);
        }
    }

    /** Creates a probe that has already seen the scene. */
    LightProbe create(Vector3f place, float radius) throws IOException {
        LightProbe probe = new LightProbe();
        probe.setPosition(place);
        probe.getArea().setRadius(radius);
        look(List.of(probe)).get(0).give(probe);
        return probe;
    }

    /** Lets probes look at the scene again, as one step for undo. */
    void bake(List<LightProbe> probes) throws IOException {
        if (probes.isEmpty()) {
            return;
        }
        List<Picture> before = new ArrayList<>();
        probes.forEach(probe -> before.add(new Picture(probe)));
        List<Picture> after = look(probes);
        document.getHistory().run(probes.size() == 1 ? "bake light probe" : "bake light probes",
                () -> give(probes, after), () -> give(probes, before));
    }

    private static void give(List<LightProbe> probes, List<Picture> pictures) {
        for (int i = 0; i < probes.size(); i++) {
            pictures.get(i).give(probes.get(i));
        }
    }

    /**
     * Looks at a copy, because the baker updates what it looks at. Only the lights
     * of the scene count: neither the studio light, nor what probes saw before.
     */
    private List<Picture> look(List<LightProbe> probes) throws IOException {
        Spatial copy = files.duplicate(document.getRoot());
        copy.depthFirstTraversal(part -> part.getLocalLightList().forEach(light -> {
            if (light instanceof LightProbe) {
                light.setEnabled(false);
            }
        }));
        // Where there is nothing, the baker sees pink.
        Material black = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        black.setColor("Color", ColorRGBA.Black);
        black.getAdditionalRenderState().setFaceCullMode(FaceCullMode.Off);
        Geometry nothing = new Geometry("Nothing", new Box(FAR / 2, FAR / 2, FAR / 2));
        nothing.setMaterial(black);
        nothing.setQueueBucket(Bucket.Sky);
        nothing.setCullHint(CullHint.Never);
        Node world = new Node("World");
        // First, so that the sky of the scene is drawn over it.
        world.attachChild(nothing);
        Geometry sky = skyMaker.get();
        if (sky != null) {
            world.attachChild(sky);
        }
        world.attachChild(copy);
        List<Picture> result = new ArrayList<>();
        for (LightProbe probe : probes) {
            nothing.setLocalTranslation(probe.getPosition());
            result.add(new Picture(FastLightProbeFactory.makeProbe(renderManager, assetManager, SIZE,
                    probe.getPosition().clone(), NEAR, FAR, world)));
        }
        return result;
    }
}
