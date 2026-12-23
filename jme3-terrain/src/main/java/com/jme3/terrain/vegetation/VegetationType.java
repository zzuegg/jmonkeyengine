/*
 * Copyright (c) 2009-2026 jMonkeyEngine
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
package com.jme3.terrain.vegetation;

import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.export.Savable;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.renderer.queue.RenderQueue.ShadowMode;
import com.jme3.scene.Spatial;
import com.jme3.terrain.Terrain;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * One kind of plant or rock: what it looks like at each distance, and the rules for where it
 * grows.
 *
 * <pre>
 * VegetationType pine = new VegetationType("pine");
 * pine.addModel(assetManager.loadModel("Models/Pine/Pine.j3o"), 40f);
 * pine.addModel(assetManager.loadModel("Models/Pine/PineSimple.j3o"), 150f);
 * pine.setImpostor((Impostor) assetManager.loadAsset("Models/Pine/PineImpostor.j3o"), 2000f);
 * pine.setDensity(0.02f);
 * pine.setHeightRange(10f, 400f, 30f);
 * pine.setSlopeRange(0f, 35f * FastMath.DEG_TO_RAD, 5f * FastMath.DEG_TO_RAD);
 * vegetation.addType(pine);
 * </pre>
 *
 * <p>Changes have no effect on a {@link Vegetation} that the type was already added to, until
 * {@link Vegetation#refresh()} is called.
 */
public class VegetationType implements Savable, Cloneable {

    /**
     * How a plant stands on sloping ground.
     */
    public enum Alignment {
        /** It stands upright, like a tree. */
        Upright,
        /** Its base follows the ground, but it still grows upward. This suits grass. */
        Shear,
        /** It is tilted with the ground, like a rock. */
        Tilt
    }

    private static final Logger logger = Logger.getLogger(VegetationType.class.getName());

    private String name;
    private List<Spatial> models = new ArrayList<>();
    private List<Integer> meshLods = new ArrayList<>();
    private List<Float> distances = new ArrayList<>();
    private Impostor impostor;
    private float impostorDistance;

    private float density = 0.01f;
    private float minHeight = Float.NEGATIVE_INFINITY;
    private float maxHeight = Float.POSITIVE_INFINITY;
    private float heightFade;
    private float minSlope;
    private float maxSlope = FastMath.HALF_PI;
    private float slopeFade;
    private float patchSize;
    private float patchCoverage = 1f;
    private List<VegetationMask> masks = new ArrayList<>();
    private List<Boolean> maskInverted = new ArrayList<>();

    private float irregularity = 0.8f;
    private float minScale = 0.8f;
    private float maxScale = 1.2f;
    private float sinkDepth;
    private Alignment alignment = Alignment.Upright;

    private float thinningStart = 0.7f;
    private float bend = 0.05f;
    private float sway = 0.3f;
    private float flutter = 0.3f;
    private float colorVariation = 0.15f;
    private ColorRGBA translucency = new ColorRGBA(0.8f, 1f, 0.35f, 1f);
    private ShadowMode shadowMode = ShadowMode.CastAndReceive;

    /**
     * For serialization only. Do not use.
     */
    protected VegetationType() {
    }

    /**
     * Creates a type without any models.
     *
     * @param name the name. Together with the seed of the {@link Vegetation}, it determines where
     *     the plants grow, so two types should not share a name.
     */
    public VegetationType(String name) {
        this.name = name;
    }

    /**
     * Returns the name.
     *
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Adds the next level of detail. The first one is used near the camera.
     *
     * @param model the model (alias created). Its origin is placed on the ground. Materials are
     *     converted to one for plants, which knows the most common parameters of PBRLighting,
     *     Lighting and Unshaded.
     * @param distance how far from the camera this level is used, in world units
     */
    public void addModel(Spatial model, float distance) {
        addModel(model, 0, distance);
    }

    /**
     * Adds the next level of detail, taken from a model whose meshes have several of them.
     *
     * @param model the model (alias created)
     * @param meshLod the level of detail of the meshes, 0 being the finest. Meshes with fewer
     *     levels use their last one.
     * @param distance how far from the camera this level is used, in world units
     * @see com.jme3.scene.Mesh#getNumLodLevels()
     */
    public void addModel(Spatial model, int meshLod, float distance) {
        if (model == null) {
            throw new IllegalArgumentException("The model can't be null.");
        }
        float previous = distances.isEmpty() ? 0f : distances.get(distances.size() - 1);
        if (!(distance > previous) || Float.isInfinite(distance)) {
            throw new IllegalArgumentException("The distance must be greater than that of the"
                    + " previous level: " + distance);
        }
        models.add(model);
        meshLods.add(meshLod);
        distances.add(distance);
    }

    /**
     * Returns the number of models that were added.
     *
     * @return the number of levels of detail, without the impostor
     */
    public int getNumModels() {
        return models.size();
    }

    /**
     * Returns the model of a level of detail.
     *
     * @param index the level, 0 for the one that is used near the camera
     * @return the pre-existing instance
     */
    public Spatial getModel(int index) {
        return models.get(index);
    }

    /**
     * Returns the level of detail of the meshes of a model.
     *
     * @param index the level, 0 for the one that is used near the camera
     * @return the level of the meshes, 0 being the finest
     */
    public int getMeshLod(int index) {
        return meshLods.get(index);
    }

    /**
     * Returns how far from the camera a level of detail is used.
     *
     * @param index the level, 0 for the one that is used near the camera
     * @return the distance in world units
     */
    public float getDistance(int index) {
        return distances.get(index);
    }

    /**
     * Removes all models, so that others can be added. This has no effect on a {@link Vegetation}
     * until {@link Vegetation#refresh()} is called.
     */
    public void clearModels() {
        models.clear();
        meshLods.clear();
        distances.clear();
    }

    /**
     * Sets the flat images that replace the last model in the distance.
     *
     * @param impostor the impostor (alias created), or null for none
     * @param distance how far from the camera it is used, in world units
     * @see ImpostorBaker
     */
    public void setImpostor(Impostor impostor, float distance) {
        this.impostor = impostor;
        this.impostorDistance = distance;
    }

    /**
     * Returns the flat images that are shown in the distance.
     *
     * @return the pre-existing instance, or null
     */
    public Impostor getImpostor() {
        return impostor;
    }

    /**
     * Returns how far the impostor is used.
     *
     * @return the distance in world units
     */
    public float getImpostorDistance() {
        return impostorDistance;
    }

    /**
     * Sets how many plants grow where all rules allow it.
     *
     * @param density the number per square world unit (&gt;0, default=0.01)
     */
    public void setDensity(float density) {
        if (!(density > 0f) || Float.isInfinite(density)) {
            throw new IllegalArgumentException("The density must be positive: " + density);
        }
        this.density = density;
    }

    /**
     * Returns how many plants grow where all rules allow it.
     *
     * @return the number per square world unit
     */
    public float getDensity() {
        return density;
    }

    /**
     * Limits the height of the ground.
     *
     * @param min the lowest height in world space
     * @param max the highest height in world space
     * @param fade the distance, inside the range, over which plants become sparse
     */
    public void setHeightRange(float min, float max, float fade) {
        this.minHeight = min;
        this.maxHeight = max;
        this.heightFade = fade;
    }

    /**
     * Limits the slope of the ground.
     *
     * @param min the least slope in radians, or 0 to include flat ground without fading
     * @param max the greatest slope, in radians
     * @param fade the angle, inside the range, over which plants become sparse
     */
    public void setSlopeRange(float min, float max, float fade) {
        this.minSlope = min;
        this.maxSlope = max;
        this.slopeFade = fade;
    }

    /**
     * Lets plants grow in patches, with clearings between them.
     *
     * @param size the typical size of a patch in world units, or 0 for no patches
     * @param coverage the approximate fraction of the ground to cover, from 0 to 1
     */
    public void setPatches(float size, float coverage) {
        this.patchSize = size;
        this.patchCoverage = coverage;
    }

    /**
     * Adds a mask. The densities of all masks are multiplied.
     *
     * @param mask the mask (alias created)
     * @param inverted true to grow plants where the mask is 0. For a terrain material whose
     *     layers cover the earlier ones, add the layer to grow on, and the later ones inverted.
     */
    public void addMask(VegetationMask mask, boolean inverted) {
        if (mask == null) {
            throw new IllegalArgumentException("The mask can't be null.");
        }
        masks.add(mask);
        maskInverted.add(inverted);
    }

    /**
     * Sets how far plants stray from a regular grid.
     *
     * @param irregularity from 0 for rows, as in an orchard, to 1 (default=0.8)
     */
    public void setIrregularity(float irregularity) {
        this.irregularity = FastMath.saturate(irregularity);
    }

    /**
     * Sets the range of random sizes.
     *
     * @param min the least scale (&gt;0, default=0.8)
     * @param max the greatest scale (default=1.2)
     */
    public void setScale(float min, float max) {
        if (!(min > 0f) || !(max >= min)) {
            throw new IllegalArgumentException("Invalid scale: " + min + " to " + max);
        }
        this.minScale = min;
        this.maxScale = max;
    }

    /**
     * Returns the greatest scale.
     *
     * @return the scale
     */
    public float getMaxScale() {
        return maxScale;
    }

    /**
     * Sets how deep the origin of the model lies in the ground, so that no gap shows below it on
     * a slope.
     *
     * @param depth the depth in units of the model (default=0)
     */
    public void setSinkDepth(float depth) {
        this.sinkDepth = depth;
    }

    /**
     * Sets how plants stand on a slope.
     *
     * @param alignment the kind of alignment (not null, default=Upright)
     */
    public void setAlignment(Alignment alignment) {
        this.alignment = alignment;
    }

    /**
     * Returns how plants stand on a slope.
     *
     * @return the kind of alignment
     */
    public Alignment getAlignment() {
        return alignment;
    }

    /**
     * Sets where plants begin to disappear one by one, so that they don't end at a visible line.
     * Grass can start early, since it becomes wider in return.
     *
     * @param fraction the fraction of the greatest distance (from 0 to 1, default=0.7)
     */
    public void setThinningStart(float fraction) {
        this.thinningStart = Math.min(FastMath.saturate(fraction), 0.99f);
    }

    /**
     * Returns where plants begin to disappear one by one.
     *
     * @return the fraction of the greatest distance
     */
    public float getThinningStart() {
        return thinningStart;
    }

    /**
     * Sets how the wind moves a plant.
     *
     * @param bend how far its top leans over in a breeze, relative to its height (default=0.05)
     * @param sway how much its branches move up and down (default=0.3)
     * @param flutter how much its leaves tremble (default=0.3)
     */
    public void setWindResponse(float bend, float sway, float flutter) {
        this.bend = bend;
        this.sway = sway;
        this.flutter = flutter;
    }

    /**
     * Returns how much the branches of a plant move up and down.
     *
     * @return the strength, 0 for none
     */
    public float getSway() {
        return sway;
    }

    /**
     * Returns how much the leaves of a plant tremble.
     *
     * @return the strength, 0 for none
     */
    public float getFlutter() {
        return flutter;
    }

    /**
     * Sets how much the color differs between plants.
     *
     * @param variation from 0 to 1 (default=0.15)
     */
    public void setColorVariation(float variation) {
        this.colorVariation = variation;
    }

    /**
     * Returns how much the color differs between plants.
     *
     * @return the variation
     */
    public float getColorVariation() {
        return colorVariation;
    }

    /**
     * Sets the light that shines through leaves, which are the parts whose material has an alpha
     * threshold. It is multiplied with their color. Black turns it off.
     *
     * @param color the color (unaffected, default=yellowish green)
     */
    public void setTranslucency(ColorRGBA color) {
        this.translucency.set(color);
    }

    /**
     * Returns the light that shines through leaves.
     *
     * @return the pre-existing color
     */
    public ColorRGBA getTranslucency() {
        return translucency;
    }

    /**
     * Sets whether plants cast and receive shadows. Grass looks fine and draws faster if it only
     * receives them.
     *
     * @param shadowMode the mode (default=CastAndReceive)
     */
    public void setShadowMode(ShadowMode shadowMode) {
        this.shadowMode = shadowMode;
    }

    /**
     * Returns whether plants cast and receive shadows.
     *
     * @return the mode
     */
    public ShadowMode getShadowMode() {
        return shadowMode;
    }

    /**
     * Returns the least slope on which plants grow.
     *
     * @return the slope in radians
     */
    public float getMinSlope() {
        return minSlope;
    }

    /**
     * Returns how much the slope changes while the plants become fewer.
     *
     * @return the difference in radians
     */
    public float getSlopeFade() {
        return slopeFade;
    }

    /**
     * Returns the greatest slope on which plants grow.
     *
     * @return the slope in radians
     */
    public float getMaxSlope() {
        return maxSlope;
    }

    /**
     * Returns the size of the patches in which plants grow.
     *
     * @return the size in world units, or 0 if they grow everywhere
     */
    public float getPatchSize() {
        return patchSize;
    }

    /**
     * Returns how much of the ground is covered with patches.
     *
     * @return the fraction from 0 to 1
     */
    public float getPatchCoverage() {
        return patchCoverage;
    }

    /**
     * Returns how much plants bend in the wind.
     *
     * @return the strength, 0 for none
     */
    public float getBend() {
        return bend;
    }

    /**
     * Returns the number of masks that were added.
     *
     * @return the number of masks
     */
    public int getNumMasks() {
        return masks.size();
    }

    /**
     * Returns a mask.
     *
     * @param index the index of the mask
     * @return the pre-existing instance
     */
    public VegetationMask getMask(int index) {
        return masks.get(index);
    }

    /**
     * Returns whether plants grow where a mask is 0.
     *
     * @param index the index of the mask
     * @return true if the mask is inverted
     */
    public boolean isMaskInverted(int index) {
        return maskInverted.get(index);
    }

    /**
     * Removes all masks. This has no effect on a {@link Vegetation} until
     * {@link Vegetation#refresh()} is called.
     */
    public void clearMasks() {
        masks.clear();
        maskInverted.clear();
    }

    // ---- rules, evaluated by Placement ----

    float getIrregularity() {
        return irregularity;
    }

    /**
     * Returns how deep plants stand in the ground.
     *
     * @return the depth in world units, for a plant of normal size
     */
    public float getSinkDepth() {
        return sinkDepth;
    }

    /**
     * Returns the size of the smallest plants.
     *
     * @return the scale of their model
     */
    public float getMinScale() {
        return minScale;
    }

    /**
     * Returns the density at a position as far as it doesn't depend on the ground.
     */
    float getMaskDensity(long seed, double x, double z) {
        float result = 1f;
        if (patchSize > 0f && patchCoverage < 1f) {
            float noise = 0.65f * PlacementRandom.noise(seed, x / patchSize, z / patchSize)
                    + 0.35f * PlacementRandom.noise(seed + 1, 2.7 * x / patchSize, 2.7 * z / patchSize);
            // Most values are close to the middle. This spreads them evenly.
            float even = 1f / (1f + (float) Math.exp((0.5f - noise) / 0.1f));
            result = fade((even - 1f + patchCoverage) + 0.08f, 0.16f);
        }
        for (int i = 0; i < masks.size() && result > 0f; i++) {
            float value = masks.get(i).getDensity((float) x, (float) z);
            result *= maskInverted.get(i) ? 1f - value : value;
        }
        return result;
    }

    /**
     * Lets masks take over the place of their terrain, on the thread that updates the scene.
     */
    void prepareMasks() {
        for (VegetationMask mask : masks) {
            if (mask instanceof TerrainLayerMask) {
                ((TerrainLayerMask) mask).prepare();
            }
        }
    }

    /**
     * Replaces the terrains that masks read.
     */
    void replaceTerrains(UnaryOperator<Terrain> replacement) {
        masks.replaceAll(mask -> mask instanceof TerrainLayerMask
                ? ((TerrainLayerMask) mask).replaceTerrain(replacement) : mask);
    }

    /**
     * Returns the density for the given ground.
     *
     * @param slope the slope in radians
     */
    float getGroundDensity(float height, float slope) {
        float result = fade(height - minHeight, heightFade) * fade(maxHeight - height, heightFade)
                * fade(maxSlope - slope, slopeFade);
        // No ground is flatter than 0, so there is nothing to fade to.
        return minSlope > 0f ? result * fade(slope - minSlope, slopeFade) : result;
    }

    private static float fade(float distance, float range) {
        if (distance < 0f) {
            return 0f;
        }
        return distance < range ? distance / range : 1f;
    }

    /**
     * Copies the type. The models, the impostor and the masks are shared.
     *
     * @return a new instance
     */
    @Override
    public VegetationType clone() {
        try {
            VegetationType clone = (VegetationType) super.clone();
            clone.models = new ArrayList<>(models);
            clone.meshLods = new ArrayList<>(meshLods);
            clone.distances = new ArrayList<>(distances);
            clone.masks = new ArrayList<>(masks);
            clone.maskInverted = new ArrayList<>(maskInverted);
            clone.translucency = translucency.clone();
            return clone;
        } catch (CloneNotSupportedException exception) {
            throw new AssertionError(exception);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        OutputCapsule capsule = ex.getCapsule(this);
        capsule.write(name, "name", null);
        int numModels = models.size();
        int[] lods = new int[numModels];
        float[] ranges = new float[numModels];
        for (int i = 0; i < numModels; i++) {
            lods[i] = meshLods.get(i);
            ranges[i] = distances.get(i);
        }
        capsule.write(models.toArray(new Spatial[0]), "models", null);
        capsule.write(lods, "meshLods", null);
        capsule.write(ranges, "distances", null);
        capsule.write(impostor, "impostor", null);
        capsule.write(impostorDistance, "impostorDistance", 0f);
        capsule.write(density, "density", 0.01f);
        capsule.write(minHeight, "minHeight", Float.NEGATIVE_INFINITY);
        capsule.write(maxHeight, "maxHeight", Float.POSITIVE_INFINITY);
        capsule.write(heightFade, "heightFade", 0f);
        capsule.write(minSlope, "minSlope", 0f);
        capsule.write(maxSlope, "maxSlope", FastMath.HALF_PI);
        capsule.write(slopeFade, "slopeFade", 0f);
        capsule.write(patchSize, "patchSize", 0f);
        capsule.write(patchCoverage, "patchCoverage", 1f);
        Savable[] savableMasks = new Savable[masks.size()];
        boolean[] inverted = new boolean[masks.size()];
        for (int i = 0; i < savableMasks.length; i++) {
            if (!(masks.get(i) instanceof Savable)) {
                throw new IOException("The vegetation type " + name + " can't be saved, because its"
                        + " mask doesn't implement Savable: " + masks.get(i).getClass().getName());
            }
            savableMasks[i] = (Savable) masks.get(i);
            inverted[i] = maskInverted.get(i);
        }
        capsule.write(savableMasks, "masks", null);
        capsule.write(inverted, "maskInverted", null);
        capsule.write(irregularity, "irregularity", 0.8f);
        capsule.write(minScale, "minScale", 0.8f);
        capsule.write(maxScale, "maxScale", 1.2f);
        capsule.write(sinkDepth, "sinkDepth", 0f);
        capsule.write(alignment, "alignment", Alignment.Upright);
        capsule.write(thinningStart, "thinningStart", 0.7f);
        capsule.write(bend, "bend", 0.05f);
        capsule.write(sway, "sway", 0.3f);
        capsule.write(flutter, "flutter", 0.3f);
        capsule.write(colorVariation, "colorVariation", 0.15f);
        capsule.write(translucency, "translucency", null);
        capsule.write(shadowMode, "shadowMode", ShadowMode.CastAndReceive);
    }

    @Override
    public void read(JmeImporter im) throws IOException {
        InputCapsule capsule = im.getCapsule(this);
        name = capsule.readString("name", null);
        Savable[] savedModels = capsule.readSavableArray("models", new Savable[0]);
        int[] lods = capsule.readIntArray("meshLods", null);
        float[] ranges = capsule.readFloatArray("distances", null);
        for (int i = 0; i < savedModels.length; i++) {
            if (savedModels[i] == null) {
                // For instance a link to a model whose file is missing.
                logger.log(Level.WARNING, "A model of the plants {0} could not be loaded.", name);
                continue;
            }
            models.add((Spatial) savedModels[i]);
            meshLods.add(lods[i]);
            distances.add(ranges[i]);
        }
        impostor = (Impostor) capsule.readSavable("impostor", null);
        impostorDistance = capsule.readFloat("impostorDistance", 0f);
        density = capsule.readFloat("density", 0.01f);
        minHeight = capsule.readFloat("minHeight", Float.NEGATIVE_INFINITY);
        maxHeight = capsule.readFloat("maxHeight", Float.POSITIVE_INFINITY);
        heightFade = capsule.readFloat("heightFade", 0f);
        minSlope = capsule.readFloat("minSlope", 0f);
        maxSlope = capsule.readFloat("maxSlope", FastMath.HALF_PI);
        slopeFade = capsule.readFloat("slopeFade", 0f);
        patchSize = capsule.readFloat("patchSize", 0f);
        patchCoverage = capsule.readFloat("patchCoverage", 1f);
        Savable[] savedMasks = capsule.readSavableArray("masks", new Savable[0]);
        boolean[] inverted = capsule.readBooleanArray("maskInverted", null);
        for (int i = 0; i < savedMasks.length; i++) {
            masks.add((VegetationMask) savedMasks[i]);
            maskInverted.add(inverted[i]);
        }
        irregularity = capsule.readFloat("irregularity", 0.8f);
        minScale = capsule.readFloat("minScale", 0.8f);
        maxScale = capsule.readFloat("maxScale", 1.2f);
        sinkDepth = capsule.readFloat("sinkDepth", 0f);
        alignment = capsule.readEnum("alignment", Alignment.class, Alignment.Upright);
        thinningStart = capsule.readFloat("thinningStart", 0.7f);
        bend = capsule.readFloat("bend", 0.05f);
        sway = capsule.readFloat("sway", 0.3f);
        flutter = capsule.readFloat("flutter", 0.3f);
        colorVariation = capsule.readFloat("colorVariation", 0.15f);
        translucency = (ColorRGBA) capsule.readSavable("translucency", translucency);
        shadowMode = capsule.readEnum("shadowMode", ShadowMode.class, ShadowMode.CastAndReceive);
    }
}
