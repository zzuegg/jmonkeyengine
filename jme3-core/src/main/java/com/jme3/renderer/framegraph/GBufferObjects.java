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
package com.jme3.renderer.framegraph;

import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingSphere;
import com.jme3.bounding.BoundingVolume;
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.light.LightProbe;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.MaterialDef;
import com.jme3.material.RenderState;
import com.jme3.material.TechniqueDef;
import com.jme3.math.ColorRGBA;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.util.SafeArrayList;
import com.jme3.util.TempVars;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Decides which opaque objects go into the G-buffer, and which lights light them.
 * <p>
 * An object goes into the G-buffer if its material definition has a technique named
 * {@value #TECHNIQUE}, it is drawn without blending, and none of its material
 * parameters needs something that the G-buffer cannot hold. The technique lists such
 * parameters among its defines, with names that start with {@value #FORWARD_ONLY}.
 * Of the Lighting material, objects whose ambient color is not a darker shade of their
 * diffuse color are left out too, and so are plants with leaves that glow and also let light
 * through.
 * <p>
 * In a scene graph, a light only lights the objects below the node it is attached
 * to, while a G-buffer has no nodes. Objects are therefore grouped by the lights they
 * and light probes they get. The largest group goes into the G-buffer, and all others are drawn with their
 * own materials and lights.
 */
public class GBufferObjects implements Predicate<Geometry> {

    /**
     * The name of the technique that fills the G-buffer.
     */
    public static final String TECHNIQUE = "GBuffer";
    /**
     * The beginning of the names of defines for parameters that keep an object out
     * of the G-buffer.
     */
    public static final String FORWARD_ONLY = "FORWARD_ONLY";

    private static final String SUBSURFACE_PARAM = "Subsurface";
    private static final String[] NO_PARAMS = new String[0];

    private static final int MAX_PROBES = 3;

    /** Objects with the same lights. */
    private static final class Owner {
        final List<LightProbe> probes = new ArrayList<>();
        final List<Group> groups = new ArrayList<>(1);
        /** Objects that light probes don't light. They go together with any of the groups. */
        Group withoutProbes;
        LightList lights;
    }

    /** Objects with the same lights and light probes. */
    private static final class Group {
        final Owner owner;
        /** One bit for each probe of the owner. */
        final long probes;
        int size;

        Group(Owner owner, long probes) {
            this.owner = owner;
            this.probes = probes;
        }

        /** Counts all objects that can be lit together with this group. */
        int getTotalSize() {
            Group more = owner.withoutProbes;
            return more == null || more == this ? size : size + more.size;
        }
    }

    private final Map<MaterialDef, String[]> forwardParams = new WeakHashMap<>();
    private final Map<Spatial, Owner> owners = new IdentityHashMap<>();
    private final List<Group> groupOfObject = new ArrayList<>();
    private final Set<Geometry> others = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<Light> lights = new ArrayList<>();
    private final List<LightProbe> probes = new ArrayList<>();
    private RenderManager renderManager;
    /** What the renderer could do when forwardParams was filled. */
    private EnumSet<Caps> caps = EnumSet.noneOf(Caps.class);
    private int size;
    private boolean scatteringLight;
    private boolean probesPerPixel;
    /** The value of probesPerPixel in the last update. */
    private boolean groupedForPixels;

    /**
     * Sorts the visible objects of a view port. Call it once per frame before the
     * G-buffer is filled.
     *
     * @param viewPort the view port (not null)
     * @param renderManager the render manager. Its forced material parameters are taken
     *     into account. With a forced material or technique, no object goes into the
     *     G-buffer. (not null)
     */
    public void update(ViewPort viewPort, RenderManager renderManager) {
        this.renderManager = renderManager;
        if (!caps.equals(renderManager.getRenderer().getCaps())) {
            // Slang can turn out to be missing while the application runs.
            caps = EnumSet.copyOf(renderManager.getRenderer().getCaps());
            forwardParams.clear();
        }
        others.clear();
        lights.clear();
        probes.clear();
        size = 0;
        scatteringLight = false;
        groupedForPixels = probesPerPixel;
        boolean forced = renderManager.getForcedMaterial() != null || renderManager.getForcedTechnique() != null;
        GeometryList opaque = viewPort.getQueue().getList(Bucket.Opaque);
        TempVars vars = TempVars.get();
        try {
            for (int i = 0; i < opaque.size(); i++) {
                Geometry geometry = opaque.get(i);
                Group group = null;
                if (!forced && accepts(geometry)) {
                    group = findGroup(geometry, viewPort.getCamera(), vars);
                    group.size++;
                }
                groupOfObject.add(group);
            }
        } finally {
            vars.release();
        }
        Group largest = null;
        for (int i = 0; i < groupOfObject.size(); i++) {
            Group group = groupOfObject.get(i);
            if (group != null && (largest == null || group.getTotalSize() > largest.getTotalSize())) {
                largest = group;
            }
        }
        for (int i = 0; i < opaque.size(); i++) {
            Group group = groupOfObject.get(i);
            if (group == null || group != largest && group != largest.owner.withoutProbes) {
                others.add(opaque.get(i));
            } else if (!scatteringLight) {
                Object strength = getValue(opaque.get(i), SUBSURFACE_PARAM);
                scatteringLight = strength instanceof Float && (Float) strength > 0f;
            }
        }
        if (largest != null) {
            size = largest.getTotalSize();
            LightList list = largest.owner.lights;
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).isEnabled()) {
                    lights.add(list.get(i));
                }
            }
            for (int i = 0; i < largest.owner.probes.size(); i++) {
                if (groupedForPixels || (largest.probes & 1L << i) != 0) {
                    probes.add(largest.owner.probes.get(i));
                }
            }
        }
        // Do not keep parts of the scene alive.
        owners.clear();
        groupOfObject.clear();
    }

    /**
     * Sets whether the lighting chooses the light probes for each pixel. Objects are then
     * not grouped by them, and {@link #getLightProbes()} returns all.
     *
     * @param probesPerPixel true for each pixel, false for each object (default false)
     */
    public void setProbesPerPixel(boolean probesPerPixel) {
        this.probesPerPixel = probesPerPixel;
    }

    /**
     * Sorts the objects again if {@link #setProbesPerPixel} was called with another value
     * since the update of this frame. Call it before the G-buffer is filled.
     *
     * @param viewPort the view port (not null)
     * @param renderManager the render manager (not null)
     * @return true if they were sorted again
     */
    public boolean refresh(ViewPort viewPort, RenderManager renderManager) {
        if (groupedForPixels == probesPerPixel) {
            return false;
        }
        update(viewPort, renderManager);
        return true;
    }

    private Group findGroup(Geometry geometry, Camera camera, TempVars vars) {
        Spatial spatial = findLightOwner(geometry);
        Owner owner = owners.get(spatial);
        if (owner == null) {
            owner = new Owner();
            owner.lights = geometry.getWorldLightList();
            for (int i = 0; i < owner.lights.size(); i++) {
                Light light = owner.lights.get(i);
                if (light instanceof LightProbe && light.isEnabled() && ((LightProbe) light).isReady()
                        && (groupedForPixels
                        || light.intersectsFrustum(camera, vars) && owner.probes.size() < 64)) {
                    owner.probes.add((LightProbe) light);
                }
            }
            owners.put(spatial, owner);
        }
        if (hasPhongColors(geometry.getMaterial())) {
            if (owner.withoutProbes == null) {
                owner.withoutProbes = new Group(owner, 0);
            }
            return owner.withoutProbes;
        }
        long probesOfObject = groupedForPixels ? 0 : findProbes(geometry, owner.probes, vars);
        for (int i = 0; i < owner.groups.size(); i++) {
            if (owner.groups.get(i).probes == probesOfObject) {
                return owner.groups.get(i);
            }
        }
        Group group = new Group(owner, probesOfObject);
        owner.groups.add(group);
        return group;
    }

    /**
     * Finds the closest probes that reach an object, like the default light filter.
     */
    private static long findProbes(Geometry geometry, List<LightProbe> probes, TempVars vars) {
        BoundingVolume bound = geometry.getWorldBound();
        long found = 0;
        for (int i = 0; i < probes.size(); i++) {
            LightProbe probe = probes.get(i);
            boolean reaches = true;
            if (bound instanceof BoundingBox) {
                reaches = probe.intersectsBox((BoundingBox) bound, vars);
            } else if (bound instanceof BoundingSphere && !Float.isInfinite(((BoundingSphere) bound).getRadius())) {
                reaches = probe.intersectsSphere((BoundingSphere) bound, vars);
            }
            if (reaches) {
                found |= 1L << i;
            }
        }
        while (Long.bitCount(found) > MAX_PROBES) {
            int farthest = 0;
            float largest = -1f;
            for (int i = 0; i < probes.size(); i++) {
                float distance = probes.get(i).getPosition().distanceSquared(bound.getCenter());
                if ((found & 1L << i) != 0 && distance > largest) {
                    largest = distance;
                    farthest = i;
                }
            }
            found &= ~(1L << farthest);
        }
        return found;
    }

    /**
     * Tests whether the material of an object can go into the G-buffer. Subclasses
     * can add conditions.
     *
     * @param geometry an opaque object (not null)
     * @return false to draw the object with its own technique
     */
    protected boolean accepts(Geometry geometry) {
        Material material = geometry.getMaterial();
        String[] params = forwardParams.computeIfAbsent(material.getMaterialDef(), this::findForwardParams);
        if (params == null) {
            return false;
        }
        RenderState state = material.getAdditionalRenderState();
        if (state.getBlendMode() != RenderState.BlendMode.Off || !state.isDepthTest()
                || !state.isDepthWrite() || !state.isColorWrite()) {
            return false;
        }
        for (String name : params) {
            Object value = getValue(geometry, name);
            if (value != null && !Boolean.FALSE.equals(value)) {
                return false;
            }
        }
        if (isGlowingLeaf(geometry)) {
            return false;
        }
        return !hasPhongColors(material)
                || !Boolean.TRUE.equals(getValue(geometry, "UseMaterialColors"))
                || canStoreAmbient(getValue(geometry, "Ambient"), getValue(geometry, "Diffuse"));
    }

    /**
     * Tests for light that shines through a leaf that has light of its own, too. The G-buffer has
     * the same place for both.
     */
    private boolean isGlowingLeaf(Geometry geometry) {
        Object translucency = getValue(geometry, "Translucency");
        if (!(translucency instanceof ColorRGBA) || isBlack((ColorRGBA) translucency)) {
            return false;
        }
        Object emissive = getValue(geometry, "Emissive");
        return emissive instanceof ColorRGBA ? !isBlack((ColorRGBA) emissive)
                : getValue(geometry, "EmissiveMap") != null;
    }

    private static boolean isBlack(ColorRGBA color) {
        return color.r <= 0f && color.g <= 0f && color.b <= 0f;
    }

    /** Tests for the light model of the Lighting material, which ignores light probes. */
    private static boolean hasPhongColors(Material material) {
        return material.getMaterialDef().getMaterialParam("UseMaterialColors") != null;
    }

    /**
     * Tests the colors of the Lighting material. The G-buffer only has room for one number that
     * tells how much ambient light the diffuse color reflects.
     */
    private static boolean canStoreAmbient(Object ambientColor, Object diffuseColor) {
        ColorRGBA ambient = ambientColor instanceof ColorRGBA ? (ColorRGBA) ambientColor : ColorRGBA.Black;
        ColorRGBA diffuse = diffuseColor instanceof ColorRGBA ? (ColorRGBA) diffuseColor : ColorRGBA.Black;
        float brightest = Math.max(diffuse.r, Math.max(diffuse.g, diffuse.b));
        float brightestAmbient = Math.max(ambient.r, Math.max(ambient.g, ambient.b));
        if (brightest > 1f || brightestAmbient > brightest) {
            return false;
        }
        float ratio = brightest > 0f ? brightestAmbient / brightest : 0f;
        return Math.abs(ambient.r - diffuse.r * ratio) < 0.01f
                && Math.abs(ambient.g - diffuse.g * ratio) < 0.01f
                && Math.abs(ambient.b - diffuse.b * ratio) < 0.01f;
    }

    /**
     * Returns the value that rendering uses for a material parameter.
     */
    private Object getValue(Geometry geometry, String name) {
        MatParam param = geometry.getMaterial().getParam(name);
        param = findOverride(geometry.getWorldMatParamOverrides(), name, param);
        param = findOverride(renderManager.getForcedMatParams(), name, param);
        return param == null ? null : param.getValue();
    }

    private static MatParam findOverride(SafeArrayList<MatParamOverride> overrides, String name, MatParam param) {
        for (int i = 0; i < overrides.size(); i++) {
            MatParamOverride override = overrides.get(i);
            if (override.isEnabled() && override.getName().equals(name)) {
                param = override;
            }
        }
        return param;
    }

    /**
     * Returns null if the material definition cannot fill a G-buffer.
     */
    private String[] findForwardParams(MaterialDef def) {
        List<TechniqueDef> techniques = def.getTechniqueDefs(TECHNIQUE);
        if (techniques == null || techniques.isEmpty()) {
            return null;
        }
        TechniqueDef technique = techniques.get(0);
        for (TechniqueDef other : techniques) {
            // The same choice as in Material.
            if (other.isSupported(def.getAssetManager(), caps) && (!technique.isSupported(def.getAssetManager(), caps)
                    || other.getWeight() > technique.getWeight())) {
                technique = other;
            }
        }
        List<String> names = new ArrayList<>();
        for (MatParam param : def.getMaterialParams()) {
            String define = technique.getShaderParamDefine(param.getName());
            if (define != null && define.startsWith(FORWARD_ONLY)) {
                names.add(param.getName());
            }
        }
        return names.toArray(NO_PARAMS);
    }

    /**
     * Finds the closest object with lights of its own. Everything with the same one
     * has the same lights.
     */
    private static Spatial findLightOwner(Spatial spatial) {
        while (spatial != null && spatial.getLocalLightList().size() == 0) {
            spatial = spatial.getParent();
        }
        return spatial;
    }

    /**
     * Tests whether an object is in the G-buffer of this frame.
     *
     * @param geometry a visible opaque object (not null)
     * @return true if it is
     */
    @Override
    public boolean test(Geometry geometry) {
        return !others.contains(geometry);
    }

    /**
     * Returns the enabled lights that light the G-buffer in this frame.
     *
     * @return the pre-existing list, unmodifiable
     */
    public List<Light> getLights() {
        return Collections.unmodifiableList(lights);
    }

    /**
     * Returns the light probes for the G-buffer in this frame: up to three, or all
     * after {@link #setProbesPerPixel}.
     *
     * @return the pre-existing list, unmodifiable
     */
    public List<LightProbe> getLightProbes() {
        return Collections.unmodifiableList(probes);
    }

    /**
     * Returns the number of objects in the G-buffer.
     *
     * @return the number of objects in this frame
     */
    public int size() {
        return size;
    }

    /**
     * Tests whether light gets into any object in the G-buffer and leaves it elsewhere.
     *
     * @return true if an object in this frame has the material parameter Subsurface
     */
    public boolean isScatteringLight() {
        return scatteringLight;
    }
}
