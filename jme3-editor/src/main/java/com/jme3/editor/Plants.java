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
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Geometry;
import com.jme3.scene.Node;
import com.jme3.scene.Spatial;
import com.jme3.terrain.Terrain;
import com.jme3.terrain.geomipmap.TerrainQuad;
import com.jme3.terrain.vegetation.GrassTuft;
import com.jme3.terrain.vegetation.Impostor;
import com.jme3.terrain.vegetation.ImpostorBaker;
import com.jme3.terrain.vegetation.TerrainLayerMask;
import com.jme3.terrain.vegetation.Vegetation;
import com.jme3.terrain.vegetation.VegetationGround;
import com.jme3.terrain.vegetation.VegetationMask;
import com.jme3.terrain.vegetation.VegetationType;
import java.util.ArrayList;
import java.util.List;

/** Makes and changes the plants that grow on a terrain. */
final class Plants {

    /** They grow on all layers of the terrain. */
    static final int EVERYWHERE = -1;
    /** How far away new models can be seen. */
    private static final float DISTANCE = 150;

    /** Farther away, flat pictures look the same as models. */
    private static final float FULL_MODELS = 60;

    /** Something that only a game can make tells where they grow. */
    static final int OTHER = -2;

    // Grass keeps in its model how it was made.
    private static final String HEIGHT = "grassHeight";
    private static final String COLOR = "grassColor";

    private Plants() {
    }

    /** Returns the plants of a terrain, or null if it has none. */
    static Vegetation of(TerrainGround ground, SceneDocument document) {
        for (Vegetation plants : document.getPlants()) {
            if (plants.getTerrain() == ground.getTerrain()) {
                return plants;
            }
        }
        return null;
    }

    static VegetationType createGrass(AssetManager assetManager, String name) {
        VegetationType grass = new VegetationType(name);
        setGrass(grass, assetManager, 0.42f, new ColorRGBA(0.15f, 0.24f, 0.05f, 1), 90);
        grass.setDensity(6);
        grass.setAlignment(VegetationType.Alignment.Shear);
        grass.setSlopeRange(0, 42 * FastMath.DEG_TO_RAD, 10 * FastMath.DEG_TO_RAD);
        grass.setThinningStart(0.12f);
        grass.setWindResponse(0.35f, 0, 0);
        grass.setScale(0.5f, 1.3f);
        // Shadows of single blades only flicker.
        grass.setShadowMode(ShadowMode.Receive);
        return grass;
    }

    static VegetationType create(Spatial model, String name) {
        VegetationType plant = new VegetationType(name);
        plant.addModel(model, DISTANCE);
        plant.setDensity(0.02f);
        plant.setSlopeRange(0, 35 * FastMath.DEG_TO_RAD, 10 * FastMath.DEG_TO_RAD);
        return plant;
    }

    /** Tells whether the plants are blades that the editor has made. */
    static boolean isGrass(VegetationType type) {
        return type.getNumModels() == 2 && type.getModel(0).getUserData(HEIGHT) instanceof Float
                && type.getModel(0).getUserData(COLOR) instanceof ColorRGBA;
    }

    static float getGrassHeight(VegetationType type) {
        return type.getModel(0).getUserData(HEIGHT);
    }

    /** Returns the color of the tips. */
    static ColorRGBA getGrassColor(VegetationType type) {
        return type.getModel(0).getUserData(COLOR);
    }

    static void setGrass(VegetationType type, AssetManager assetManager, float height, ColorRGBA color, float distance) {
        GrassTuft tuft = new GrassTuft();
        tuft.setNumBlades(48);
        tuft.setSize(0.45f, height, Math.max(0.004f, height * 0.038f));
        // Darker near the ground, where less light arrives.
        tuft.setColors(new ColorRGBA(color.r * 0.4f, color.g * 0.4f, color.b * 0.4f, 1), color);
        type.clearModels();
        for (int i = 0; i < 2; i++) {
            Geometry blades = tuft.create(assetManager, i == 0 ? 3 : 1);
            if (i == 0) {
                blades.setUserData(HEIGHT, height);
                blades.setUserData(COLOR, color.clone());
            }
            type.addModel(blades, i == 0 ? distance / 6 : distance);
        }
    }

    /** Returns how far away the last plants can be seen. */
    static float getDistance(VegetationType type) {
        int models = type.getNumModels();
        float last = models == 0 ? 0 : type.getDistance(models - 1);
        return type.getImpostor() == null ? last : Math.max(last, type.getImpostorDistance());
    }

    /** Returns all distances, to set them again. */
    static float[] getDistances(VegetationType type) {
        float[] result = new float[type.getNumModels() + 1];
        for (int i = 0; i < type.getNumModels(); i++) {
            result[i] = type.getDistance(i);
        }
        result[type.getNumModels()] = type.getImpostorDistance();
        return result;
    }

    /** Changes all distances. Does nothing if a model would end before the one in front of it. */
    static void setDistances(VegetationType type, float[] distances) {
        for (int i = 0; i < type.getNumModels(); i++) {
            // The type refuses these when its models are gone already.
            if (!(distances[i] > (i == 0 ? 0 : distances[i - 1])) || Float.isInfinite(distances[i])) {
                return;
            }
        }
        List<Spatial> models = new ArrayList<>();
        List<Integer> details = new ArrayList<>();
        for (int i = 0; i < type.getNumModels(); i++) {
            models.add(type.getModel(i));
            details.add(type.getMeshLod(i));
        }
        type.clearModels();
        for (int i = 0; i < models.size(); i++) {
            type.addModel(models.get(i), details.get(i), distances[i]);
        }
        if (type.getImpostor() != null) {
            type.setImpostor(type.getImpostor(), distances[models.size()]);
        }
    }

    /** Returns how far away the last model can be seen. Flat pictures can follow after it. */
    static float getModelDistance(VegetationType type) {
        return type.getNumModels() == 0 ? 0 : type.getDistance(type.getNumModels() - 1);
    }

    /** Takes pictures of a plant from all sides. */
    static Impostor bake(VegetationType type, AssetManager assetManager, RenderManager renderManager) {
        ImpostorBaker baker = new ImpostorBaker(assetManager);
        // They are saved with the scene, and twice the size would be four times as much.
        baker.setFrameSize(64);
        return baker.bake(renderManager, type.getModel(type.getNumModels() - 1));
    }

    /** Shows flat pictures far away, in one step that can be undone. The models are only used near the camera then. */
    static void addPictures(Vegetation plants, VegetationType type, Impostor pictures, SceneDocument document) {
        float[] before = getDistances(type);
        float far = getModelDistance(type);
        float near = Math.min(far, FULL_MODELS);
        float[] after = before.clone();
        for (int i = 0; i < type.getNumModels(); i++) {
            after[i] = before[i] * (near / far);
        }
        after[type.getNumModels()] = Math.max(far, near * 10);
        document.getHistory().run("flat pictures far away", () -> {
            type.setImpostor(pictures, 0);
            setDistances(type, after);
            plants.refresh();
        }, () -> {
            type.setImpostor(null, 0);
            setDistances(type, before);
            plants.refresh();
        });
    }

    /** Shows only the models again, about as far away as those of new plants, in one step that can be undone. */
    static void removePictures(Vegetation plants, VegetationType type, SceneDocument document) {
        Impostor pictures = type.getImpostor();
        float[] before = getDistances(type);
        float near = getModelDistance(type);
        float far = Math.max(near, Math.min(DISTANCE, type.getImpostorDistance()));
        float[] after = before.clone();
        for (int i = 0; i < type.getNumModels(); i++) {
            after[i] = before[i] * (far / near);
        }
        document.getHistory().run("no flat pictures", () -> {
            type.setImpostor(null, 0);
            setDistances(type, after);
            plants.refresh();
        }, () -> {
            type.setImpostor(pictures, 0);
            setDistances(type, before);
            plants.refresh();
        });
    }

    /** Returns the layer of the terrain on which plants grow, or {@link #EVERYWHERE} or {@link #OTHER}. */
    static int getLayer(VegetationType type, Terrain terrain) {
        if (type.getNumMasks() == 0) {
            return EVERYWHERE;
        }
        int found = OTHER;
        for (int i = 0; i < type.getNumMasks(); i++) {
            VegetationMask mask = type.getMask(i);
            if (!(mask instanceof TerrainLayerMask) || ((TerrainLayerMask) mask).getTerrain() != terrain) {
                return OTHER;
            }
            int layer = ((TerrainLayerMask) mask).getLayer();
            if (i == 0 && !type.isMaskInverted(0)) {
                found = layer;
            } else if (i == 0 || !type.isMaskInverted(i) || layer != found + i) {
                return OTHER;
            }
        }
        return type.getNumMasks() == TerrainLayers.MOST - found ? found : OTHER;
    }

    static void setLayer(VegetationType type, Terrain ground, int layer) {
        type.clearMasks();
        if (layer != EVERYWHERE) {
            TerrainQuad terrain = (TerrainQuad) ground;
            type.addMask(new TerrainLayerMask(terrain, layer), false);
            // The layers above it hide it. Those that don't exist yet hide nothing.
            for (int above = layer + 1; above < TerrainLayers.MOST; above++) {
                type.addMask(new TerrainLayerMask(terrain, above), true);
            }
        }
    }

    /** Changes where plants grow, in one step that can be undone. */
    static void moveToLayer(Vegetation plants, VegetationType type, int layer, SceneDocument document) {
        List<VegetationMask> masks = new ArrayList<>();
        List<Boolean> inverted = new ArrayList<>();
        for (int i = 0; i < type.getNumMasks(); i++) {
            masks.add(type.getMask(i));
            inverted.add(type.isMaskInverted(i));
        }
        document.getHistory().run("where plants grow", () -> {
            setLayer(type, plants.getTerrain(), layer);
            plants.refresh();
        }, () -> {
            type.clearMasks();
            for (int i = 0; i < masks.size(); i++) {
                type.addMask(masks.get(i), inverted.get(i));
            }
            plants.refresh();
        });
    }

    /**
     * Adds plants to a terrain, in one step that can be undone.
     *
     * @return false if the terrain is the whole scene, so that nothing can be beside it
     */
    static boolean add(TerrainGround ground, VegetationType type, SceneDocument document, AssetManager assetManager) {
        return add(ground, of(ground, document), type, document, assetManager);
    }

    /** Adds plants to those that are there already, if they are not null. */
    static boolean add(TerrainGround ground, Vegetation plants, VegetationType type, SceneDocument document,
            AssetManager assetManager) {
        if (plants != null) {
            List<VegetationType> before = plants.getTypes();
            List<VegetationType> after = new ArrayList<>(before);
            after.add(type);
            document.getHistory().run("add plants", () -> plants.setTypes(after), () -> plants.setTypes(before));
            return true;
        }
        TerrainQuad terrain = ground.getTerrain();
        Node parent = terrain.getParent();
        if (terrain == document.getRoot() || parent == null) {
            return false;
        }
        Vegetation next = new Vegetation("Plants", assetManager, terrain);
        next.addType(type);
        document.getHistory().run("add plants", () -> parent.attachChild(next), next::removeFromParent);
        return true;
    }

    /** Takes plants away, in one step that can be undone. */
    static void remove(Vegetation plants, VegetationType type, SceneDocument document) {
        List<VegetationType> before = plants.getTypes();
        List<VegetationType> after = new ArrayList<>(before);
        after.remove(type);
        Node parent = plants.getParent();
        int index = parent.getChildIndex(plants);
        document.getHistory().run("remove plants", () -> {
            if (after.isEmpty()) {
                plants.removeFromParent();
            } else {
                plants.setTypes(after);
            }
        }, () -> {
            if (after.isEmpty()) {
                parent.attachChildAt(plants, index);
            } else {
                plants.setTypes(before);
            }
        });
    }

    /**
     * Tries whether the engine can draw a model as a plant.
     *
     * @throws RuntimeException if it can't
     */
    static void check(VegetationType type, AssetManager assetManager) {
        VegetationGround nowhere = new VegetationGround() {
            @Override
            public float getSampleDistance() {
                return 1;
            }

            @Override
            public Reader createReader() {
                return (x, z) -> Float.NaN;
            }
        };
        Vegetation plants = new Vegetation("check", assetManager, nowhere);
        plants.addType(type);
        plants.setCamera(new Camera(1, 1));
        plants.setExecutor(task -> { });
        plants.updateLogicalState(0);
    }

    /** Lets plants grow again where the ground has changed. Until then, they stay as they are. */
    static void refresh(TerrainGround ground, SceneDocument document, float x0, float z0, float x1, float z1) {
        for (Vegetation plants : document.getPlants()) {
            if (plants.getTerrain() == ground.getTerrain()) {
                plants.refresh(x0, z0, x1, z1);
            }
        }
    }

    /** Lets all plants of a terrain grow again, after it got another material. */
    static void refresh(TerrainGround ground, SceneDocument document) {
        float all = Float.MAX_VALUE;
        refresh(ground, document, -all, -all, all, all);
    }
}
