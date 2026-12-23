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
package com.jme3.renderer.framegraph.technique;

import com.jme3.asset.AssetManager;
import com.jme3.asset.TextureKey;
import com.jme3.light.AreaLight;
import com.jme3.light.DefaultLightFilter;
import com.jme3.light.Light;
import com.jme3.light.LightProbe;
import com.jme3.light.LightFilter;
import com.jme3.light.LightList;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamOverride;
import com.jme3.material.Material;
import com.jme3.material.TechniqueDef;
import com.jme3.renderer.Camera;
import com.jme3.renderer.Caps;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.LampShadowMaps;
import com.jme3.renderer.framegraph.PassContext;
import com.jme3.renderer.framegraph.PassExecutor;
import com.jme3.renderer.framegraph.ReflectionProbes;
import com.jme3.renderer.framegraph.TextureUnits;
import com.jme3.renderer.queue.GeometryList;
import com.jme3.renderer.queue.RenderQueue.Bucket;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.shader.VarType;
import com.jme3.texture.Texture;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.SafeArrayList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Lets objects that are drawn with their own materials find their point and spot lights
 * for each pixel, instead of getting a list of lights for each object. That is faster
 * with many lights, and large objects can be lit by any number of them.
 * <p>
 * A lighting technique calls {@link #update} in {@code postQueue()} and publishes this
 * object as {@link com.jme3.renderer.framegraph.FrameKeys#CLUSTERED_LIGHTS}. Passes draw
 * through {@link #render}. The picture is the same as without it, with one exception: if
 * more lights reach an object than fit into one pass, its other lights are added with
 * {@link com.jme3.material.RenderState.BlendMode#AlphaAdditive} without clusters, which is
 * too dark if the object is not opaque. With clusters there is only one pass.
 * <p>
 * A material takes part if its technique has a define for the parameter
 * {@value #LIGHTS_PARAM}. {@code Common/ShaderLib/ClusteredLights.glsllib} and
 * {@code Common/ShaderLib/Lights.slang} tell how to write one. These objects get their
 * lights as usual:
 * <ul>
 * <li>Objects with other materials, and objects whose material has VertexLighting,
 * ColorRamp or EnvMap, which exist in Lighting.j3md.</li>
 * <li>Objects with so many textures that the hardware has no room for two more, see
 * {@link TextureUnits}.</li>
 * <li>Lights that belong to a node which does not contain all visible objects.</li>
 * <li>If a view port shows several scenes, the objects of all but the largest one.</li>
 * <li>All objects, if the render manager has a {@link LightFilter} other than
 * {@link DefaultLightFilter}, a forced material or a forced technique.</li>
 * </ul>
 * Made for up to about a thousand lights: more work, but finding their clusters takes long.
 */
public final class ClusteredLights {

    /**
     * The material parameter that turns the clustered lights on.
     */
    public static final String LIGHTS_PARAM = "ClusterLights";

    /**
     * With these parameters of Lighting.j3md, vertices are lit, or a light also changes
     * points that it does not reach.
     */
    private static final String[] EXCLUDED_PARAMS = {"VertexLighting", "ColorRamp", "EnvMap"};
    static final String AREA_TABLE_PARAM = "AreaLightTable";
    private static final String[] AREA_TEXTURE_PARAMS = {LIGHTS_PARAM, "ClusterIndices", AREA_TABLE_PARAM};
    /** The parameters that need a texture unit. */
    private static final String[] TEXTURE_PARAMS = {LIGHTS_PARAM, "ClusterIndices"};
    private static final Bucket[] BUCKETS = {Bucket.Opaque, Bucket.Transparent, Bucket.Translucent};

    /** All objects with the same lights. */
    private static final class Owner {
        /** The root, or an object with lights of its own. */
        final Spatial spatial;
        final Spatial root;
        final int depth;
        int size;
        /** The lights that are not in clusters, or null if not known yet. */
        LightList others;
        boolean sort;
        /** The same without light probes, or null if the object has to use its own. */
        LightList withoutProbes;
        boolean checkedProbes;

        Owner(Spatial spatial) {
            this.spatial = spatial;
            Spatial top = spatial;
            int steps = 0;
            while (top.getParent() != null) {
                top = top.getParent();
                steps++;
            }
            root = top;
            depth = steps;
        }
    }

    /** Leaves out the lights of the clusters, and turns the clusters on or off. */
    private final class Filter implements LightFilter {
        private LightFilter original;

        @Override
        public void setCamera(Camera camera) {
            if (original != null) {
                original.setCamera(camera);
            }
        }

        @Override
        public void filterLights(Geometry geometry, LightList filteredLightList) {
            // Otherwise it would count as one of the textures of this object.
            areaOverride.setEnabled(false);
            for (MatParamOverride override : reflectionOverrides) {
                override.setEnabled(false);
            }
            Owner owner = owners.get(findLightOwner(geometry));
            LightList lights = owner == null || owner.root != common.root || !isSupported(geometry)
                    ? null : getOthers(owner);
            boolean clustered = lights != null;
            boolean local = clustered && canUseReflections(geometry, owner);
            for (MatParamOverride override : reflectionOverrides) {
                override.setEnabled(local);
            }
            for (int i = 0; i < overrides.length; i++) {
                overrides[i].setEnabled(clustered);
            }
            areaOverride.setEnabled(clustered && canUseAreaLights(geometry));
            if (!clustered) {
                lights = geometry.getWorldLightList();
            } else {
                uploadClusters();
                if (local) {
                    lights = owner.withoutProbes;
                } else if (owner.sort) {
                    // The filter relies on it to find the closest probes.
                    lights.setOwner(geometry);
                    lights.sort(true);
                }
            }
            if (original != null) {
                ((DefaultLightFilter) original).filterLights(geometry, lights, filteredLightList);
            } else {
                for (int i = 0; i < lights.size(); i++) {
                    filteredLightList.add(lights.get(i));
                }
            }
        }
    }

    private final AssetManager assetManager;
    private final LightClusters clusters = new LightClusters();
    private final Filter filter = new Filter();
    /** The table for area lights. */
    private final MatParamOverride areaOverride = new MatParamOverride(VarType.Texture2D, AREA_TABLE_PARAM, null);
    private final MatParamOverride[] overrides = {
            new MatParamOverride(VarType.Texture2D, LIGHTS_PARAM, clusters.lightTexture.texture),
            new MatParamOverride(VarType.Texture2D, TEXTURE_PARAMS[1], clusters.indexTexture.texture),
            new MatParamOverride(VarType.Matrix4, "ClusterMatrix", clusters.viewToCluster),
            new MatParamOverride(VarType.Vector4, "ClusterInfo", clusters.info)};
    private final MatParamOverride[] reflectionOverrides = {
            new MatParamOverride(VarType.Texture2D, ReflectionProbes.MAP_PARAM, null),
            new MatParamOverride(VarType.Vector4, "LocalReflectionInfo", clusters.probeInfo)};
    private final Map<Spatial, Owner> owners = new IdentityHashMap<>();
    /** The lights in the clusters, which are lights of {@link #common}. */
    private final List<Light> lights = new ArrayList<>();
    /** The closest one that contains all others of the same scene. */
    private Owner common;
    private RenderManager renderManager;
    private ViewPort viewPort;
    private Predicate<Geometry> opaqueFilter;
    /** The camera of the running pass. */
    private Camera camera;
    private LampShadowMaps shadows;
    private ReflectionProbes reflections;
    private boolean uploaded;
    private boolean hasAreaLights;
    private Texture areaLightTable;

    /**
     * Creates an instance that leaves out {@link AreaLight}.
     */
    public ClusteredLights() {
        this(null);
    }

    /**
     * Creates an instance for all kinds of lights.
     *
     * @param assetManager to load what area lights need, or null to leave them out
     */
    public ClusteredLights(AssetManager assetManager) {
        this.assetManager = assetManager;
    }

    /**
     * Tests whether the hardware can use clustered lights.
     *
     * @param renderer the renderer (not null)
     * @return true if it is supported
     */
    public static boolean isSupported(Renderer renderer) {
        EnumSet<Caps> caps = renderer.getCaps();
        return (caps.contains(Caps.GLSL150) || caps.contains(Caps.OpenGLES30)) && caps.contains(Caps.FloatTexture);
    }

    /**
     * Chooses the lights for the clusters, which are those that all visible objects of
     * the scene have in common. Call it once per frame, before {@link #render}.
     *
     * @param viewPort the view port, after its objects were added to the queue (not null)
     * @param renderManager the render manager (not null)
     */
    public void update(ViewPort viewPort, RenderManager renderManager) {
        update(viewPort, renderManager, null);
    }

    /**
     * Like {@link #update(ViewPort, RenderManager)}, if not all objects will be drawn
     * through {@link #render}.
     *
     * @param viewPort the view port, after its objects were added to the queue (not null)
     * @param renderManager the render manager (not null)
     * @param opaqueFilter returns true for the opaque objects that will be drawn, or null
     *     for all
     */
    public void update(ViewPort viewPort, RenderManager renderManager, Predicate<Geometry> opaqueFilter) {
        this.viewPort = viewPort;
        this.renderManager = renderManager;
        this.opaqueFilter = opaqueFilter;
        owners.clear();
        lights.clear();
        hasAreaLights = false;
        common = null;
        uploaded = false;
        for (Bucket bucket : BUCKETS) {
            GeometryList objects = viewPort.getQueue().getList(bucket);
            for (int i = 0; i < objects.size(); i++) {
                Geometry geometry = objects.get(i);
                if (geometry.getWorldLightList().size() > 0
                        && (bucket != Bucket.Opaque || opaqueFilter == null || opaqueFilter.test(geometry))
                        && isSupported(geometry)) {
                    Spatial spatial = findLightOwner(geometry);
                    Owner owner = owners.get(spatial);
                    if (owner == null) {
                        owner = new Owner(spatial);
                        owners.put(spatial, owner);
                    }
                    owner.size++;
                }
            }
        }
        if (owners.isEmpty()) {
            return;
        }

        Spatial root = findLargestScene();
        for (Owner owner : owners.values()) {
            if (owner.root == root) {
                common = common == null ? owner : findCommon(common, owner);
            }
        }
        // The nodes of a scene add to the lights of their parent.
        LightList all = common.spatial.getWorldLightList();
        common.others = new LightList(null);
        for (int i = 0; i < all.size(); i++) {
            Light light = all.get(i);
            if (!light.isEnabled()) {
                continue;
            }
            if (light instanceof PointLight || light instanceof SpotLight || light instanceof AreaLight) {
                hasAreaLights |= light instanceof AreaLight;
                lights.add(light);
            } else {
                common.others.add(light);
            }
        }
        common.sort = hasSeveralProbes(common.others);
    }

    /** Returns the root of the scene with most objects. */
    private Spatial findLargestScene() {
        Map<Spatial, Integer> sizes = new IdentityHashMap<>();
        Spatial largest = null;
        int largestSize = 0;
        for (Owner owner : owners.values()) {
            int size = sizes.merge(owner.root, owner.size, Integer::sum);
            if (size > largestSize) {
                largestSize = size;
                largest = owner.root;
            }
        }
        return largest;
    }

    /** Finds the closest object with lights above or at two others of the same scene. */
    private static Owner findCommon(Owner a, Owner b) {
        Spatial s = a.spatial;
        Spatial t = b.spatial;
        for (int i = a.depth; i > b.depth; i--) {
            s = s.getParent();
        }
        for (int i = b.depth; i > a.depth; i--) {
            t = t.getParent();
        }
        while (s != t) {
            s = s.getParent();
            t = t.getParent();
        }
        s = findLightOwner(s);
        return s == a.spatial ? a : s == b.spatial ? b : new Owner(s);
    }

    /** Returns the lights of an owner that are not in the clusters. */
    private LightList getOthers(Owner owner) {
        if (owner.others == null) {
            owner.others = new LightList(null);
            for (int i = 0; i < common.others.size(); i++) {
                owner.others.add(common.others.get(i));
            }
            for (Spatial spatial = owner.spatial; spatial != common.spatial; spatial = spatial.getParent()) {
                LightList local = spatial.getLocalLightList();
                for (int i = 0; i < local.size(); i++) {
                    if (!local.get(i).isGlobal()) {
                        owner.others.add(local.get(i));
                    }
                }
            }
            owner.sort = hasSeveralProbes(owner.others);
        }
        return owner.others;
    }

    private static boolean hasSeveralProbes(LightList list) {
        int probes = 0;
        for (int i = 0; i < list.size(); i++) {
            probes += list.get(i).getType() == Light.Type.Probe ? 1 : 0;
        }
        return probes > 1;
    }

    /**
     * Returns the lights in the clusters of this frame.
     *
     * @return the pre-existing list, unmodifiable
     */
    public List<Light> getLights() {
        return Collections.unmodifiableList(lights);
    }

    /**
     * Runs a pass that draws objects of the scene with their own materials. They find the
     * lights of {@link #update} themselves.
     *
     * @param context the context of the pass (not null)
     * @param executor draws the objects (not null)
     */
    public void render(PassContext context, PassExecutor executor) {
        render(context, null, executor);
    }

    /**
     * Like {@link #render(PassContext, PassExecutor)}, with shadows of these lights. Also
     * call {@link LampShadowMaps#bindToScene} for the pass. All passes of a frame must use
     * the same shadows.
     *
     * @param context the context of the pass (not null)
     * @param shadows the shadow maps, or null for none
     * @param executor draws the objects (not null)
     */
    public void render(PassContext context, LampShadowMaps shadows, PassExecutor executor) {
        render(context, shadows, null, executor);
    }

    /**
     * Like {@link #render(PassContext, LampShadowMaps, PassExecutor)}, and lets objects find
     * their light probes for each pixel too. The pass has to {@link ReflectionProbes#read} them.
     * All passes of a frame must use the same ones.
     *
     * @param context the context of the pass (not null)
     * @param shadows the shadow maps, or null for none
     * @param reflections the light probes, or null to use the closest ones of each object
     * @param executor draws the objects (not null)
     */
    public void render(PassContext context, LampShadowMaps shadows, ReflectionProbes reflections,
            PassExecutor executor) {
        RenderManager manager = context.getRenderManager();
        LightFilter original = manager.getLightFilter();
        if (viewPort != context.getViewPort()) {
            // Another view port was rendered in the middle of this one.
            update(context.getViewPort(), manager, opaqueFilter);
        }
        boolean hasProbes = reflections != null && !reflections.getProbes().isEmpty();
        if (common == null || lights.isEmpty() && !hasProbes
                || original != null && !(original instanceof DefaultLightFilter)) {
            executor.execute(context);
            return;
        }
        camera = context.getCamera();
        this.shadows = shadows;
        this.reflections = hasProbes ? reflections : null;
        if (hasProbes) {
            reflectionOverrides[0].setValue(context.getTexture(reflections.getMap()));
            for (MatParamOverride override : reflectionOverrides) {
                override.setEnabled(false);
                manager.addForcedMatParam(override);
            }
        }
        filter.original = original;
        for (MatParamOverride override : overrides) {
            override.setEnabled(false);
            manager.addForcedMatParam(override);
        }
        if (hasAreaLights && assetManager != null) {
            if (areaLightTable == null) {
                areaLightTable = loadAreaLightTable(assetManager);
                areaOverride.setValue(areaLightTable);
            }
            areaOverride.setEnabled(false);
            manager.addForcedMatParam(areaOverride);
        }
        manager.setLightFilter(filter);
        try {
            executor.execute(context);
        } finally {
            manager.setLightFilter(original);
            for (MatParamOverride override : overrides) {
                manager.removeForcedMatParam(override);
            }
            manager.removeForcedMatParam(areaOverride);
            for (MatParamOverride override : reflectionOverrides) {
                manager.removeForcedMatParam(override);
            }
            filter.original = null;
            camera = null;
            this.shadows = null;
            this.reflections = null;
        }
    }

    /** Only with room for the texture, which takes the place of those of the light probes. */
    private boolean canUseReflections(Geometry geometry, Owner owner) {
        if (reflections == null
                || geometry.getMaterial().getMaterialDef().getMaterialParam(ReflectionProbes.MAP_PARAM) == null
                || geometry.getMaterial().getActiveTechnique().getDef()
                .getShaderParamDefine(ReflectionProbes.MAP_PARAM) == null) {
            return false;
        }
        if (!owner.checkedProbes) {
            owner.checkedProbes = true;
            if (reflections.isRightFor(owner.others)) {
                owner.withoutProbes = new LightList(null);
                for (int i = 0; i < owner.others.size(); i++) {
                    if (!(owner.others.get(i) instanceof LightProbe)) {
                        owner.withoutProbes.add(owner.others.get(i));
                    }
                }
            }
        }
        return owner.withoutProbes != null;
    }

    /** Only when an object needs them. */
    private void uploadClusters() {
        if (!uploaded) {
            clusters.update(camera, lights, null, shadows, reflections);
            uploaded = true;
        }
    }

    /**
     * Puts lights into clusters and sets them on the material of a fullscreen pass, which
     * reads them with {@code Common/ShaderLib/ClusteredLights.glsllib}. An alternative to
     * {@link #update} and {@link #render}. Use separate instances for both.
     *
     * @param material the material, with the four parameters that the shader library
     *     lists (not null)
     * @param camera the camera (not null)
     * @param lights the lights. Directional lights are part of all clusters. Ambient lights
     *     and light probes are ignored. (not null)
     */
    public void apply(Material material, Camera camera, List<Light> lights) {
        apply(material, camera, lights, null);
    }

    /**
     * Like {@link #apply(Material, Camera, List)}, for a shader that also reads the shadows of
     * point and spot lights with {@code Common/ShaderLib/LampShadows.glsllib}.
     *
     * @param material the material (not null)
     * @param camera the camera (not null)
     * @param lights the lights (not null)
     * @param lampShadows the shadow maps, which the pass has to bind, or null
     */
    public void apply(Material material, Camera camera, List<Light> lights, LampShadowMaps lampShadows) {
        clusters.update(camera, lights, null, lampShadows);
        material.setTexture(LIGHTS_PARAM, clusters.lightTexture.texture);
        material.setTexture("ClusterIndices", clusters.indexTexture.texture);
        material.setMatrix4("ClusterMatrix", clusters.viewToCluster);
        material.setVector4("ClusterInfo", clusters.info);
    }

    /**
     * Frees the textures and forgets the scene.
     */
    public void cleanup() {
        clusters.dispose();
        owners.clear();
        lights.clear();
        common = null;
        renderManager = null;
        viewPort = null;
        opaqueFilter = null;
        uploaded = false;
    }

    /**
     * Loads the table that shaders need for area lights.
     */
    static Texture loadAreaLightTable(AssetManager assetManager) {
        Texture table = assetManager.loadTexture(new TextureKey("Common/Textures/AreaLight.dds", false));
        table.getImage().setColorSpace(ColorSpace.Linear);
        table.setMinFilter(Texture.MinFilter.BilinearNoMipMaps);
        table.setMagFilter(Texture.MagFilter.Bilinear);
        table.setWrap(Texture.WrapMode.EdgeClamp);
        return table;
    }

    private boolean canUseAreaLights(Geometry geometry) {
        return hasAreaLights && assetManager != null
                && geometry.getMaterial().getMaterialDef().getMaterialParam(AREA_TABLE_PARAM) != null
                && TextureUnits.fit(geometry, renderManager, AREA_TEXTURE_PARAMS);
    }

    private boolean isSupported(Geometry geometry) {
        if (renderManager.getForcedMaterial() != null || renderManager.getForcedTechnique() != null) {
            return false;
        }
        Material material = geometry.getMaterial();
        if (material.getMaterialDef().getMaterialParam(LIGHTS_PARAM) == null) {
            return false;
        }
        if (material.getActiveTechnique() == null) {
            // Rendering would do it later. Which one it is depends on the light mode.
            material.selectTechnique(TechniqueDef.DEFAULT_TECHNIQUE_NAME, renderManager);
        }
        if (material.getActiveTechnique().getDef().getShaderParamDefine(LIGHTS_PARAM) == null) {
            return false;
        }
        for (String name : EXCLUDED_PARAMS) {
            Object value = getValue(geometry, name);
            if (value != null && !Boolean.FALSE.equals(value)) {
                return false;
            }
        }
        return TextureUnits.fit(geometry, renderManager, TEXTURE_PARAMS);
    }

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
     * Finds the closest object with lights of its own, or the root. Everything with the
     * same one has the same lights. Global lights are at the root, wherever they are added.
     */
    private static Spatial findLightOwner(Spatial spatial) {
        while (spatial.getParent() != null) {
            LightList local = spatial.getLocalLightList();
            for (int i = 0; i < local.size(); i++) {
                if (!local.get(i).isGlobal()) {
                    return spatial;
                }
            }
            spatial = spatial.getParent();
        }
        return spatial;
    }
}
